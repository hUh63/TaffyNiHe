package com.soreverse.mcp

import android.content.Context
import com.soreverse.mcp.core.ReadLimits
import com.soreverse.mcp.core.readTextCapped
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 一个分析任务：围绕一个主文件（APK 或 SO）的持续分析记录。任务记录持久化，不保存内存现场。 */
internal data class TaskRecord(
    val id: String,
    var title: String,
    var kind: String,          // "apk" | "so" | "mixed" | "vdisplay"
    var mainPath: String,      // 主文件路径（content:// 或绝对路径）
    var mainName: String,      // 主文件名
    var createdAt: Long,
    var updatedAt: Long,
    var status: String,        // "active" | "completed"
    var notes: String = "",    // 用户备注
    /**
     * 上次停在分析页的哪个视图（functions / disasm / search …）。
     * 「继续」任务时直接回到这个位置，省掉每次重新点导航——空串表示未记录。
     */
    var lastView: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("kind", kind)
        .put("mainPath", mainPath).put("mainName", mainName)
        .put("createdAt", createdAt).put("updatedAt", updatedAt)
        .put("status", status).put("notes", notes).put("lastView", lastView)

    companion object {
        fun fromJson(o: JSONObject): TaskRecord = TaskRecord(
            id = o.optString("id"),
            title = o.optString("title"),
            kind = o.optString("kind"),
            mainPath = o.optString("mainPath"),
            mainName = o.optString("mainName"),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt"),
            status = o.optString("status"),
            notes = o.optString("notes"),
            lastView = o.optString("lastView"),
        )
    }
}

/** 分析工作区 + 任务的统一状态。由 SoReverseApp remember 持有，跨页共享。 */
internal class WorkspaceState(private val context: Context) {
    // 工具页状态（六个工具的独立 UI 状态 + 共享工作区）
    val tools = ToolPagesState()

    // 当前任务
    var currentTaskId by mutableStateOf<String?>(null)

    // 所有任务（含历史）
    var tasks by mutableStateOf<List<TaskRecord>>(emptyList())

    // 当前活跃工具（分析页左侧选中）；默认不选，展开工具列表后由用户选择
    var activeTool by mutableStateOf("")

    private val storeFile: File = File(context.filesDir, "analysis-tasks.json")

    init {
        loadTasks()
    }

    fun currentTask(): TaskRecord? = tasks.firstOrNull { it.id == currentTaskId }

    private fun loadTasks() {
        var savedCurrent: String? = null
        tasks = runCatching {
            val root = JSONObject(storeFile.readTextCapped(ReadLimits.META_JSON_BYTES))
            savedCurrent = root.optString("currentTaskId").takeIf { it.isNotBlank() }
            val arr = root.optJSONArray("tasks") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { TaskRecord.fromJson(it) } }
        }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }
        // 上次停在哪条任务就回到哪条。原来一律取「第一个 active」：多任务并行时重启后
        // 当前任务会被悄悄换成别的文件，点「继续分析」打开的就不是用户以为的那份。
        currentTaskId = savedCurrent?.takeIf { id -> tasks.any { it.id == id } }
            ?: tasks.firstOrNull { it.status == "active" }?.id
    }

    private fun persist() {
        runCatching {
            val arr = JSONArray()
            tasks.forEach { arr.put(it.toJson()) }
            // 原子写：按旧写法写一半被杀会留下半截 JSON，下次启动整份任务历史都读不出来
            com.soreverse.mcp.core.AtomicWrite.text(
                storeFile,
                JSONObject().put("tasks", arr).put("currentTaskId", currentTaskId ?: "").toString(),
            )
        }
    }

    /** 新建或切换到某个任务。 */
    fun useTask(task: TaskRecord) {
        currentTaskId = task.id
        if (tasks.none { it.id == task.id }) {
            tasks = listOf(task) + tasks
        }
        persist()
    }

    /** 新建任务（围绕主文件）。 */
    fun createTask(title: String, kind: String, mainPath: String, mainName: String): TaskRecord {
        val now = System.currentTimeMillis()
        val task = TaskRecord(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { mainName },
            kind = kind,
            mainPath = mainPath,
            mainName = mainName,
            createdAt = now,
            updatedAt = now,
            status = "active",
        )
        currentTaskId = task.id
        tasks = listOf(task) + tasks
        persist()
        return task
    }

    /** 标记任务完成。 */
    fun completeTask(id: String) {
        setTasksStatus(setOf(id), "completed")
    }

    /**
     * 重新打开（进行中）一条已完成任务。
     *
     * 「完成」此前只有状态字段、没有任何入口，任务一旦被标完成就再也回不到进行中；
     * 重新打开时同时把它设为当前任务，避免用户还要再去点一次「继续」。
     */
    fun reopenTask(id: String) {
        setTasksStatus(setOf(id), "active")
        if (tasks.any { it.id == id }) currentTaskId = id
        persist()
    }

    /**
     * 批量设置任务状态（"active" | "completed"），一次 persist，返回**实际变更**条数。
     * 状态本来就一致的任务不计入，避免「已选 3 条 → 提示已处理 3 条」这种虚报。
     */
    fun setTasksStatus(ids: Set<String>, status: String): Int {
        if (ids.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var changed = 0
        tasks = tasks.map {
            if (it.id in ids && it.status != status) {
                changed++
                it.copy(status = status, updatedAt = now)
            } else it
        }
        if (changed > 0) {
            // 重开后把第一条成功变更的任务设为当前任务（原来 currentTaskId 可能指向别的或为 null）
            if (status == "active") {
                currentTaskId = tasks.firstOrNull { it.id in ids && it.status == "active" }?.id ?: currentTaskId
            } else {
                // 当前任务被标成完成：指针落到剩下的进行中任务，没有就清空。
                // 否则 currentTask() 会继续返回一条「已完成」任务，界面上出现「当前任务是历史」的错位。
                val cur = currentTaskId
                if (cur != null && cur in ids) {
                    currentTaskId = tasks.firstOrNull { it.status == "active" }?.id
                }
            }
            persist()
        }
        return changed
    }

    /** 清除（删除）任务。 */
    fun deleteTask(id: String) {
        tasks = tasks.filterNot { it.id == id }
        if (currentTaskId == id) currentTaskId = null
        persist()
    }

    /**
     * 批量删除任务记录（多选删除），一次 persist，返回实际删除条数。
     * 只删记录，不动原文件；当前任务若在被删集合里，指针一并清空。
     */
    fun deleteTasks(ids: Set<String>): Int {
        if (ids.isEmpty()) return 0
        val keep = tasks.filterNot { it.id in ids }
        val removed = tasks.size - keep.size
        if (removed > 0) {
            tasks = keep
            val cur = currentTaskId
            if (cur != null && cur in ids) currentTaskId = null
            persist()
        }
        return removed
    }

    /**
     * 清理已完成/历史任务，返回删除条数。
     *
     * 进行中（status == "active"）的任务保留；只删记录，不动原文件。
     * 一次性 persist()，避免逐条删除写多次盘。
     */
    fun clearFinishedTasks(): Int {
        val keep = tasks.filter { it.status == "active" }
        val removed = tasks.size - keep.size
        if (removed > 0) {
            tasks = keep
            // 当前任务若正好被清掉（历史态被删），指针要跟着清，否则「继续」会指向不存在的记录
            if (currentTaskId != null && keep.none { it.id == currentTaskId }) currentTaskId = null
            persist()
        }
        return removed
    }

    /**
     * 记录「当前任务上次停在哪个视图」。
     *
     * 只在值真的变化时写盘：分析页切视图很频繁（点函数、点导航都会变），
     * 每切一次就 persist 一次小 JSON 没必要；比较是纯内存操作。
     */
    fun touchLastView(view: String) {
        val id = currentTaskId ?: return
        if (view.isBlank()) return
        val cur = tasks.firstOrNull { it.id == id } ?: return
        if (cur.lastView == view) return
        tasks = tasks.map { if (it.id == id) it.copy(lastView = view) else it }
        persist()
    }

    /**
     * 记录一次虚拟屏后台脚本运行（任务历史 / 首页「最近」）。
     *
     * - 同一条脚本（jobId）复用同一条记录（id = `vd-<jobId>`），重跑只刷新结果与时间，
     *   不在列表里堆出一串一模一样的卡；
     * - 不设置 currentTaskId：虚拟屏脚本不是「围绕某个文件的分析任务」，不能把用户
     *   当前正在分析的文件顶掉；
     * - [reportPath] 指向本次运行的 Markdown 报告，报告被清理后记录仍在（只是打不开原文）。
     */
    fun recordVirtualDisplayRun(
        jobId: String,
        name: String,
        ok: Boolean,
        note: String,
        reportPath: String,
    ): TaskRecord? {
        if (jobId.isBlank()) return null
        val id = "vd-$jobId"
        val now = System.currentTimeMillis()
        val title = "虚拟屏 · " + name.ifBlank { jobId }
        val status = if (ok) "completed" else "active"
        val existing = tasks.firstOrNull { it.id == id }
        val rec = if (existing != null) {
            existing.copy(
                title = title,
                mainPath = reportPath,
                mainName = name.ifBlank { jobId },
                updatedAt = now,
                status = status,
                notes = note,
            )
        } else {
            TaskRecord(
                id = id,
                title = title,
                kind = KIND_VDISPLAY,
                mainPath = reportPath,
                mainName = name.ifBlank { jobId },
                createdAt = now,
                updatedAt = now,
                status = status,
                notes = note,
            )
        }
        tasks = if (existing != null) tasks.map { if (it.id == id) rec else it } else listOf(rec) + tasks
        persist()
        return rec
    }

    /** 继续未完成任务：切回该任务并设为当前。 */
    fun continueTask(id: String) {
        if (tasks.none { it.id == id }) return
        // 与「重新打开」同一条实现：都是「把任务置为进行中并设为当前」
        reopenTask(id)
    }

    companion object {
        /** 虚拟屏后台脚本运行记录（TaskRecord.kind）。 */
        const val KIND_VDISPLAY = "vdisplay"
    }
}
