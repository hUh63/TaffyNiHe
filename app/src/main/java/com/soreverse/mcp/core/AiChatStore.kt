package com.soreverse.mcp.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * AI 对话的会话模型与落盘。
 *
 * 为什么单独做一套而不是复用 DeepReportStore：深度分析的报告是按「被分析文件」组织的，
 * 而通用对话是用户自己的聊天记录——两者生命周期、清理策略都不同（报告随工作区走，
 * 聊天不该被清临时目录顺手删掉）。
 *
 * 存储形态：`filesDir/ai-chats/<sessionId>.json`，一条会话一个文件。这样「删除某条会话」
 * 就是删一个文件，不需要重写整份索引；列表按文件 mtime 排序即可。
 */
internal data class AiChatMsg(
    val id: Long,
    /** `user` / `assistant`。 */
    val role: String,
    val text: String,
    val error: String = "",
)

internal data class AiChatSession(
    val id: Long,
    val title: String,
    val updatedAt: Long,
    val messages: List<AiChatMsg>,
    /** 置顶：列表里排在最前（不受 updatedAt 影响）。 */
    val pinned: Boolean = false,
)

internal object AiChatStore {

    /** 最多保留的会话数：超出时删最旧的，避免聊天记录无限长胖。 */
    private const val MAX_SESSIONS = 80

    /** 单条会话文件上限：超过就不再往里追加（避免一个畸形文件把列表页拖死）。 */
    private const val MAX_SESSION_BYTES = 8L * 1024 * 1024

    private fun dir(context: Context): File =
        File(context.filesDir, "ai-chats").apply { runCatching { mkdirs() } }

    private fun fileOf(context: Context, id: Long): File = File(dir(context), "$id.json")

    fun list(context: Context): List<AiChatSession> {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching {
                if (f.length() > MAX_SESSION_BYTES) return@runCatching null
                parse(JSONObject(f.readText()))
            }.getOrNull()
        }.sortedWith(compareByDescending<AiChatSession> { it.pinned }.thenByDescending { it.updatedAt })
    }

    fun load(context: Context, id: Long): AiChatSession? = runCatching {
        val f = fileOf(context, id)
        if (!f.exists() || f.length() > MAX_SESSION_BYTES) return null
        parse(JSONObject(f.readText()))
    }.getOrNull()

    fun save(context: Context, session: AiChatSession) {
        val json = JSONObject()
            .put("id", session.id)
            .put("title", session.title)
            .put("updatedAt", session.updatedAt)
            .put("pinned", session.pinned)
            .put("messages", JSONArray().apply {
                session.messages.forEach { m ->
                    put(
                        JSONObject()
                            .put("id", m.id)
                            .put("role", m.role)
                            .put("text", m.text)
                            .put("error", m.error),
                    )
                }
            })
        AtomicWrite.bytes(fileOf(context, session.id), json.toString().toByteArray())
        prune(context)
    }

    fun delete(context: Context, id: Long) {
        runCatching { fileOf(context, id).delete() }
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** 用第一条用户消息生成标题（去掉换行、截断），比「未命名对话」可辨识得多。 */
    fun deriveTitle(text: String): String {
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() } ?: ""
        val cleaned = line.replace(Regex("\\s+"), " ")
        return if (cleaned.length <= 24) cleaned.ifBlank { "新对话" } else cleaned.take(24) + "…"
    }

    /** 重命名会话；空白标题视为无效（保留原标题，避免列表出现无名条目）。 */
    fun rename(context: Context, id: Long, title: String) {
        val clean = title.trim().take(80)
        if (clean.isEmpty()) return
        val s = load(context, id) ?: return
        save(context, s.copy(title = clean))
    }

    /** 置顶 / 取消置顶。不改 updatedAt：置顶不是「最近使用」。 */
    fun setPinned(context: Context, id: Long, pinned: Boolean) {
        val s = load(context, id) ?: return
        save(context, s.copy(pinned = pinned))
    }

    private fun prune(context: Context) {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        if (files.size <= MAX_SESSIONS) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_SESSIONS)
            .forEach { runCatching { it.delete() } }
    }

    private fun parse(o: JSONObject): AiChatSession? {
        val id = o.optLong("id", 0L)
        if (id == 0L) return null
        val arr = o.optJSONArray("messages") ?: JSONArray()
        val msgs = ArrayList<AiChatMsg>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            msgs.add(
                AiChatMsg(
                    id = m.optLong("id", 0L),
                    role = m.optString("role", "user"),
                    text = m.optString("text", ""),
                    error = m.optString("error", ""),
                ),
            )
        }
        return AiChatSession(
            id = id,
            title = o.optString("title", "新对话"),
            updatedAt = o.optLong("updatedAt", 0L),
            messages = msgs,
            pinned = o.optBoolean("pinned", false),
        )
    }
}
