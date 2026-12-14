package com.soreverse.mcp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * 任务页：围绕主文件（APK / SO）的持续分析记录 —— 当前任务 + 历史任务。
 *
 * 版式（v1.5.1 重做）：顶部一行标题 + 统计；每张任务卡是「类型图标 + 两行名称 + 状态胶囊 + 元信息条 + 底部操作条」，
 * 名称去掉 `picked_<hex>_` 前缀后完整展示（旧版把整串放进 maxLines=1 的标题里，只剩 `picked_a4323abd_libandr...`）。
 *
 * 「继续」的语义是**真的接着做**：重新打开任务记录里的主文件、重建共享工作区，再切回分析页，
 * 而不是只把状态改成 active。原文件被移动/删除，或 content:// 授权已过期时，卡片会直接给出
 * 原因并禁用「继续」，同时提供「重新选文件」入口。
 */
@Composable
internal fun TasksPage(
    t: UiText,
    state: WorkspaceState,
    resumingTaskId: String? = null,
    onContinueTask: (String) -> Unit,
    onGoAnalyze: () -> Unit = {},
    /** 任务已并入首页：从首页进来时顶栏给返回；为空则不显示（保留独立使用的可能）。 */
    onBack: (() -> Unit)? = null,
) {
    val zh = t.zh
    // 任务多了以后按「类型 + 关键词」收窄：文件名很长，翻列表找一条很费劲
    var query by rememberSaveable { mutableStateOf("") }
    var kindFilter by rememberSaveable { mutableStateOf("") }  // ""=全部, "apk", "so"
    fun matches(task: TaskRecord): Boolean {
        if (kindFilter.isNotEmpty() && task.kind != kindFilter) return false
        if (query.isBlank()) return true
        val name = taskDisplayName(task)
        return name.contains(query, true) || task.mainName.contains(query, true)
    }
    // 分组内按更新时间降序：状态切换会刷新 updatedAt，但列表本身不重排，
    // 不排序时刚处理过的任务会留在原来的位置，看起来像「没生效」
    val active = state.tasks.filter { it.status == "active" && matches(it) }.sortedByDescending { it.updatedAt }
    val done = state.tasks.filter { it.status != "active" && matches(it) }.sortedByDescending { it.updatedAt }
    var pendingClear by remember { mutableStateOf<TaskRecord?>(null) }
    var confirmClearFinished by remember { mutableStateOf(false) }
    // 多选删除：历史里往往有一批不再需要的记录，「清理历史」只能清已完成的，
    // 想删几个进行中的旧任务只能一个个点。
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    // 顶栏统一走 ScreenHeader（56dp TopAppBar + titleMedium）：原来是页面内的 22sp 大标题，
    // 和首页/对话页/设置页的字号档位都不一致，而且滚动时会被一起卷走、不吸顶。
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = if (zh) "任务" else "Tasks",
            subtitle = when {
                query.isBlank() && kindFilter.isEmpty() ->
                    if (zh) "围绕同一个文件的分析记录，随时接着做" else "Analysis records you can resume anytime"
                // 有筛选时必须说清「筛出几条 / 一共几条」，否则只看到 2 条容易以为记录丢了
                else -> if (zh) "筛选出 ${active.size + done.size} 条 / 共 ${state.tasks.size} 条"
                else "${active.size + done.size} of ${state.tasks.size} tasks"
            },
            showBack = onBack != null,
            onBack = onBack,
            trailing = {
                if (selecting) {
                    CountPill(text = if (zh) "已选 ${selectedIds.size}" else "${selectedIds.size} selected")
                    // 批量动作放在列表上方的操作条里：三个动作 + 计数挤进 56dp 顶栏会把标题压没
                    IconButton(onClick = { selecting = false; selectedIds = emptySet() }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = if (zh) "退出选择" else "Exit selection",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    CountPill(
                        text = if (zh) "进行中 ${active.size} · 历史 ${done.size}"
                        else "${active.size} active · ${done.size} history",
                    )
                    if (state.tasks.isNotEmpty()) {
                        androidx.compose.material3.TextButton(
                            onClick = { selecting = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) { Text(if (zh) "选择" else "Select", fontSize = AppText.label) }
                    }
                    // 历史越攒越多，一条条点删除很烦：给一次性清理（只删记录，不动原文件、不动进行中）
                    if (done.isNotEmpty()) {
                        androidx.compose.material3.IconButton(onClick = { confirmClearFinished = true }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = if (zh) "清理历史任务" else "Clear finished tasks",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            },
        )
        if (state.tasks.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(AppShape.sm),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    placeholder = {
                        Text(
                            if (zh) "搜索任务名 / 文件名" else "Search name / file",
                            fontSize = AppText.label,
                            maxLines = 1,
                        )
                    },
                )
                listOf("" to (if (zh) "全部" else "All"), "apk" to "APK", "so" to "SO").forEach { (key, label) ->
                    FilterChip(
                        selected = kindFilter == key,
                        onClick = { kindFilter = key },
                        label = { Text(label, fontSize = AppText.label) },
                    )
                }
            }
        }
        if (selecting) {
            val selActive = state.tasks.count { it.id in selectedIds && it.status == "active" }
            val selDone = selectedIds.size - selActive
            fun batchToast(n: Int, verbZh: String, verbEn: String) {
                android.widget.Toast.makeText(
                    context,
                    if (n > 0) {
                        if (zh) "已$verbZh $n 条" else "$verbEn $n"
                    } else {
                        if (zh) "没有需要变更的任务" else "Nothing to change"
                    },
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (zh) "批量操作" else "Batch",
                    fontSize = AppText.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.TextButton(
                    onClick = { batchToast(state.setTasksStatus(selectedIds, "completed"), "标记完成", "Marked done") },
                    enabled = selActive > 0,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text(if (zh) "标记完成" else "Mark done", fontSize = AppText.label) }
                androidx.compose.material3.TextButton(
                    onClick = { batchToast(state.setTasksStatus(selectedIds, "active"), "重新打开", "Reopened") },
                    enabled = selDone > 0,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text(if (zh) "重新打开" else "Reopen", fontSize = AppText.label) }
                androidx.compose.material3.TextButton(
                    onClick = { if (selectedIds.isNotEmpty()) confirmBatchDelete = true },
                    enabled = selectedIds.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        if (zh) "删除" else "Delete",
                        fontSize = AppText.label,
                        color = if (selectedIds.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        if (active.isEmpty() && done.isEmpty()) {
            item {
                if (state.tasks.isEmpty()) EmptyTasks(zh, onGoAnalyze)
                else EmptyState(
                    title = if (zh) "没有匹配的任务" else "No matching tasks",
                    hint = if (zh) "换个关键词或类型筛选（当前：${if (query.isBlank()) "无关键词" else query} · ${kindFilter.ifBlank { "全部类型" }}）"
                    else "Try another keyword or type (now: ${query.ifBlank { "no keyword" }} · ${kindFilter.ifBlank { "all types" }})",
                    primaryLabel = if (zh) "清除筛选" else "Clear filter",
                    onPrimary = { query = ""; kindFilter = "" },
                )
            }
        }
        if (active.isNotEmpty()) {
            item { SectionLabel(if (zh) "当前任务" else "Active", active.size) }
            items(active, key = { it.id }) { task ->
                TaskCard(
                    task = task, zh = zh, resuming = resumingTaskId == task.id,
                    onContinue = { onContinueTask(task.id) },
                    onClear = { pendingClear = task },
                    onToggleStatus = {
                        state.completeTask(task.id)
                        android.widget.Toast.makeText(
                            context,
                            if (zh) "已标记完成" else "Marked done",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onGoAnalyze = onGoAnalyze,
                    selecting = selecting,
                    selected = task.id in selectedIds,
                    onToggleSelect = {
                        selectedIds = if (task.id in selectedIds) selectedIds - task.id else selectedIds + task.id
                    },
                )
            }
        }
        if (done.isNotEmpty()) {
            item { SectionLabel(if (zh) "历史任务" else "History", done.size) }
            items(done, key = { it.id }) { task ->
                TaskCard(
                    task = task, zh = zh, resuming = resumingTaskId == task.id,
                    onContinue = { onContinueTask(task.id) },
                    onClear = { pendingClear = task },
                    onToggleStatus = {
                        state.reopenTask(task.id)
                        android.widget.Toast.makeText(
                            context,
                            if (zh) "已重新打开" else "Reopened",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onGoAnalyze = onGoAnalyze,
                    selecting = selecting,
                    selected = task.id in selectedIds,
                    onToggleSelect = {
                        selectedIds = if (task.id in selectedIds) selectedIds - task.id else selectedIds + task.id
                    },
                )
            }
        }
        }
    }

    if (confirmClearFinished) {
        ConfirmDialog(
            title = if (zh) "清理历史任务？" else "Clear finished tasks?",
            message = if (zh) "将删除 ${done.size} 条已完成任务的记录（进行中的保留，原文件不动）。"
            else "Deletes ${done.size} finished task records. Active tasks and files stay untouched.",
            confirmText = if (zh) "清理" else "Clear",
            onConfirm = {
                val n = state.clearFinishedTasks()
                confirmClearFinished = false
                android.widget.Toast.makeText(
                    context,
                    if (zh) "已清理 $n 条记录" else "Cleared $n records",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
            onDismiss = { confirmClearFinished = false },
        )
    }

    if (confirmBatchDelete) {
        ConfirmDialog(
            title = if (zh) "删除 ${selectedIds.size} 条任务记录？" else "Delete ${selectedIds.size} task records?",
            message = if (zh) "只删记录，不动原文件；此操作不可恢复。" else "Records only; files stay untouched. This cannot be undone.",
            confirmText = if (zh) "删除" else "Delete",
            onConfirm = {
                val n = state.deleteTasks(selectedIds)
                confirmBatchDelete = false
                selecting = false
                selectedIds = emptySet()
                android.widget.Toast.makeText(
                    context,
                    if (zh) "已删除 $n 条记录" else "Deleted $n records",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
            onDismiss = { confirmBatchDelete = false },
        )
    }

    pendingClear?.let { target ->
        ConfirmDialog(
            title = if (zh) "删除任务记录？" else "Delete task record?",
            message = if (zh) "将删除「${taskDisplayName(target)}」的任务记录，此操作不可恢复（不会动原文件）。"
            else "This permanently deletes the record of \"${taskDisplayName(target)}\". The original file is not touched.",
            confirmText = if (zh) "删除" else "Delete",
            onConfirm = { state.deleteTask(target.id); pendingClear = null },
            onDismiss = { pendingClear = null },
        )
    }
}

@Composable
private fun CountPill(text: String) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(AppShape.pill),
        color = cs.surfaceVariant,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SectionLabel(text: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text,
            fontSize = AppText.body,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(AppShape.pill),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Text(
                "$count",
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                fontSize = AppText.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyTasks(zh: Boolean, onGoAnalyze: () -> Unit) {
    // 统一空态（图形 + 标题 + 说明 + 主操作）：原来是手绘的 📭 emoji 版，和其他页不一致。
    EmptyState(
        title = if (zh) "还没有任务" else "No tasks yet",
        hint = if (zh) "在分析页选择一个 APK / SO 就会自动生成任务记录，之后可以随时回到这里继续。"
        else "Pick an APK / SO in the analysis page to create a task record; come back here anytime to continue.",
        primaryLabel = if (zh) "去分析页选文件" else "Pick a file",
        onPrimary = onGoAnalyze,
        modifier = Modifier.fillMaxWidth().padding(top = 56.dp),
    )
}

/** 分析页视图 key → 展示名（复用侧栏导航的短标签；查不到就原样显示）。 */
private fun lastViewLabel(view: String, zh: Boolean): String {
    val item = analysisNavItems.firstOrNull { it.key == view }
    return when {
        item != null -> if (zh) item.short else item.en
        else -> view
    }
}

/** `picked_a4323abd_libandroidx.graphics.path.so` → `libandroidx.graphics.path.so`。 */
private fun taskDisplayName(task: TaskRecord): String {
    val raw = task.title.ifBlank { task.mainName }
    val cleaned = raw.replace(Regex("^picked_[0-9a-fA-F]{6,12}_"), "")
    return cleaned.ifBlank { raw }
}

@Composable
private fun TaskCard(
    task: TaskRecord,
    zh: Boolean,
    resuming: Boolean,
    onContinue: () -> Unit,
    onClear: () -> Unit,
    /** 进行中 → 标记完成；已完成 → 重新打开。 */
    onToggleStatus: () -> Unit,
    onGoAnalyze: () -> Unit,
    /** 多选模式：整卡点击切换选中，底部按钮全部禁用避免误触。 */
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    // 虚拟屏后台脚本运行记录：没有「主文件」可校验，说明文案用运行结果（notes）
    val isVd = task.kind == WorkspaceState.KIND_VDISPLAY
    val info = remember(task.mainPath, task.kind, task.notes) {
        if (isVd) {
            TaskFileInfo("", if (zh) "后台脚本" else "Script", true, task.notes.takeIf { it.isNotBlank() })
        } else {
            taskFileInfo(task.mainPath, zh)
        }
    }
    val display = remember(task.id, task.title, task.mainName) { taskDisplayName(task) }
    val kindIcon: ImageVector = when (task.kind) {
        "apk" -> Icons.Filled.Inventory2
        "so" -> Icons.Filled.Memory
        WorkspaceState.KIND_VDISPLAY -> Icons.Filled.PlayArrow
        else -> Icons.Filled.Description
    }
    val kindLabel = when (task.kind) {
        "apk" -> "APK"
        "so" -> "SO"
        WorkspaceState.KIND_VDISPLAY -> "VD"
        else -> "MIX"
    }
    val kindColor: Color = when (task.kind) {
        "apk" -> cs.primary
        "so" -> cs.tertiary
        else -> cs.secondary
    }
    val isActive = task.status == "active"

    Surface(
        shape = RoundedCornerShape(AppShape.md),
        // Exbin 的卡片没有描边：靠 surfaceVariant 比背景亮一档来分层，
        // 再叠 1dp outlineVariant 会变成「带框的浅色块」，一张页面出现七八个就很吵。
        color = cs.surfaceVariant,
        modifier = Modifier.fillMaxWidth().then(
            if (selecting) Modifier.clickable { onToggleSelect() } else Modifier,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 11.dp, bottom = 8.dp)) {
            if (selecting) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (zh) "选择此任务" else "Select this task",
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // 类型图标块
                Box(
                    // 图标块用「卡内凹陷」（surface 比卡片暗一档），类型色只留在图标本身：
                    // 三块 16% 透明彩色底叠在浅卡上，两两不同的色相会互相打架。
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(cs.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(kindIcon, contentDescription = null, tint = kindColor, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        display,
                        fontSize = AppText.bodyStrong,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (isVd) task.mainName.ifBlank { task.notes }
                        else if (task.mainPath.startsWith("content://") || task.mainPath.startsWith("http"))
                            (if (zh) "外部文档（URI 引用）" else "External document (URI)")
                        else task.mainPath.substringAfterLast('/').ifBlank { task.mainPath },
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    text = if (isActive) (if (zh) "进行中" else "Active") else (if (zh) "已完成" else "Done"),
                    active = isActive,
                )
            }
            // 元信息条
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaChip(kindLabel, kindColor)
                MetaChip(info.size)
                MetaChip(info.stateText)
                MetaChip(if (zh) "更新 ${formatTaskTime(task.updatedAt)}" else "upd ${formatTaskTime(task.updatedAt)}")
                // 「继续」会回到这个视图，提前告诉用户上次停在哪
                if (task.lastView.isNotBlank()) {
                    MetaChip((if (zh) "上次 " else "at ") + lastViewLabel(task.lastView, zh))
                }
            }
            info.hint?.let {
                Box(Modifier.padding(top = 8.dp)) {
                    InlineHint(it, tone = if (info.resumable) HintTone.Neutral else HintTone.Error)
                }
            }
            HorizontalDivider(
                Modifier.padding(top = 9.dp),
                color = cs.outlineVariant.copy(alpha = 0.45f),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左组动作会随「文件是否可恢复」增减，窄屏上容易把右侧主按钮挤出屏幕，
                // 所以左组用 FlowRow，放不下就换行而不是截断。
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(
                        onClick = onClear,
                        enabled = !selecting,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(AppShape.sm),
                    ) { Text(if (zh) "清除" else "Clear", fontSize = AppText.body) }
                    TextButton(
                        onClick = onToggleStatus,
                        enabled = !selecting,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(AppShape.sm),
                    ) {
                        Text(
                            if (isActive) (if (zh) "标记完成" else "Mark done") else (if (zh) "重新打开" else "Reopen"),
                            fontSize = AppText.body,
                        )
                    }
                    if (!info.resumable) {
                        OutlinedButton(
                            onClick = onGoAnalyze,
                            enabled = !selecting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(AppShape.sm),
                        ) { Text(if (zh) "重新选文件" else "Re-pick", fontSize = AppText.body) }
                    }
                    // 复制主文件路径：排查「继续分析」打不开时，第一件事是确认记录的路径
                    if (task.mainPath.isNotBlank()) {
                        IconButton(
                            enabled = !selecting,
                            onClick = {
                                copyToClipboard(context, task.mainPath)
                                android.widget.Toast.makeText(
                                    context,
                                    if (zh) "已复制路径" else "Path copied",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = if (zh) "复制主文件路径" else "Copy file path",
                                modifier = Modifier.size(16.dp),
                                tint = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
                Button(
                    onClick = onContinue,
                    enabled = info.resumable && !resuming && !selecting,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(AppShape.sm),
                ) {
                    if (resuming) {
                        CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(
                        if (isVd) (if (zh) "打开虚拟屏" else "Open display") else (if (zh) "继续分析" else "Continue"),
                        fontSize = AppText.body,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, active: Boolean) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(AppShape.pill),
        color = if (active) cs.primaryContainer else cs.surface,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = AppText.label,
            fontWeight = FontWeight.Medium,
            color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MetaChip(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    if (text.isBlank()) return
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            fontSize = AppText.label,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 任务主文件的可继续性判定：绝对路径按文件系统核对，URI 交给引擎（授权过期时会在打开时报错）。 */
private class TaskFileInfo(
    val size: String,
    val stateText: String,
    val resumable: Boolean,
    val hint: String?,
)

private fun taskFileInfo(path: String, zh: Boolean): TaskFileInfo {
    val p = path.trim()
    if (p.isBlank()) {
        return TaskFileInfo("--", if (zh) "无路径" else "no path", true,
            if (zh) "该任务未记录主文件路径，继续后请在分析页重新选择文件" else "No recorded main file; pick one after continuing")
    }
    if (p.startsWith("content://") || p.startsWith("http")) {
        return TaskFileInfo("--", if (zh) "URI 引用" else "URI", true, null)
    }
    val f = runCatching { File(p) }.getOrNull()
    if (f == null || !f.exists() || !f.isFile) {
        return TaskFileInfo("--", if (zh) "文件已失效" else "missing", false,
            if (zh) "原文件已不存在，无法继续；可用「重新选文件」指定新位置" else "The original file is gone; use Re-pick to point at a new one")
    }
    return TaskFileInfo(taskSizeText(f.length()), if (zh) "文件就绪" else "ready", true, null)
}

private fun taskSizeText(n: Long): String = when {
    n >= (1L shl 20) -> "%.1f MB".format(n / 1048576.0)
    n >= 1024L -> "%.1f KB".format(n / 1024.0)
    else -> "$n B"
}

private fun formatTaskTime(millis: Long): String {
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(millis))
}
