package com.soreverse.mcp

import java.util.UUID

/**
 * 编辑器标签（不可变）。
 *
 * 关键字段是 [savedCode] —— 「磁盘上那份内容」的副本。只有它才能算出每个标签**自己**的
 * 未保存状态：旧模型只有 `code`，切换标签时把 `savedCode` 一律设成 `code`，
 * 切走再切回未保存标记就消失了（用户以为已保存，实际没落盘）。
 *
 * [uid] 让每份草稿有独立身份：草稿的 checkpoint / 自动会话键必须唯一，
 * 旧实现用 `"untitled/" + currentFile`（currentFile 为 null）→ 所有草稿共用一个键，互相污染。
 */
internal data class EditorTab(
    val name: String,
    val path: String?,
    val code: String,
    val mode: CodeHighlighter.Lang,
    val untitled: Boolean = false,
    val savedCode: String = code,
    val uid: String = UUID.randomUUID().toString(),
) {
    /** 当前标签是否有未保存修改。 */
    val dirty: Boolean get() = code != savedCode

    /** checkpoint / 自动会话的唯一键：有路径用路径，草稿用 uid。 */
    val key: String get() = path ?: "untitled/$uid"
}

/** 标签集合的纯函数操作（不碰 Compose / 文件系统，可直接单测）。 */
internal object EditorTabs {

    fun blank(zh: Boolean): EditorTab =
        EditorTab(if (zh) "草稿" else "Draft", null, "", CodeHighlighter.Lang.PYTHON, true, "")

    /**
     * 打开一个文件：同路径已存在就**切过去**（旧实现静默 return，用户点两次没反应）。
     * 返回新的标签列表与目标下标。
     */
    fun open(
        tabs: List<EditorTab>,
        name: String,
        path: String?,
        code: String,
        savedCode: String = code,
        mode: CodeHighlighter.Lang = CodeHighlighter.Lang.PYTHON,
    ): Pair<List<EditorTab>, Int> {
        if (path != null) {
            val i = tabs.indexOfFirst { it.path == path }
            if (i >= 0) return tabs to i
        }
        return (tabs + EditorTab(name, path, code, mode, path == null, savedCode)) to tabs.size
    }

    /** 原地更新某个标签的若干字段（null 表示不改）。 */
    fun update(
        tabs: List<EditorTab>,
        i: Int,
        code: String? = null,
        savedCode: String? = null,
        mode: CodeHighlighter.Lang? = null,
        name: String? = null,
        path: String? = null,
        untitled: Boolean? = null,
    ): List<EditorTab> {
        if (i !in tabs.indices) return tabs
        val t = tabs[i]
        return tabs.toMutableList().also {
            it[i] = t.copy(
                code = code ?: t.code,
                savedCode = savedCode ?: t.savedCode,
                mode = mode ?: t.mode,
                name = name ?: t.name,
                path = path ?: t.path,
                untitled = untitled ?: t.untitled,
            )
        }
    }

    /**
     * 关闭某个标签，返回（新标签列表, 新的选中下标）。
     * 关掉最后一个时补一份空草稿，保证永远至少有一个可编辑标签。
     */
    fun close(tabs: List<EditorTab>, active: Int, i: Int, zh: Boolean): Pair<List<EditorTab>, Int> {
        if (i !in tabs.indices) return tabs to active
        val nt = tabs.toMutableList().also { it.removeAt(i) }
        if (nt.isEmpty()) return listOf(blank(zh)) to 0
        val na = when {
            i < active -> active - 1
            i == active -> active.coerceAtMost(nt.size - 1)
            else -> active
        }.coerceIn(0, nt.size - 1)
        return nt to na
    }

    /**
     * 文件名消毒：标签名可能是「草稿」「Draft」或带 `/`、`..`，直接当备份文件名会撞车或写失败。
     * 保留中英文、数字、`_-.`，其余替换成 `_`，截断到 48 字符。
     */
    // 预编译：差异标记每 400ms 调一次 [safeFileBase]，不能在调用点现编正则。
    private val SAFE_FILE_RE = Regex("[^A-Za-z0-9_.\\u4e00-\\u9fa5-]")

    fun safeFileBase(name: String): String =
        name.replace(SAFE_FILE_RE, "_").take(48).ifBlank { "draft" }
}
