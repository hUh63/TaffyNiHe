package com.soreverse.mcp

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatIndentDecrease
import androidx.compose.material.icons.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 编辑器「命令系统」——借鉴 Xed-Editor 的 Command / CommandProvider / ToolbarConfiguration 三层设计。
 *
 * Xed 的做法是：所有编辑动作都是 `Command` 对象（带 id / 标签 / 可用性 / 是否开关态 / 长按重复），
 * 工具条与键盘上方键行**都只是命令 id 的列表**，顺序持久化在 SharedPreferences 里，
 * 因此"自定义工具条、命令面板、快捷键"都是天然能力，不需要改 UI 代码。
 *
 * 我们照此拆成三层：
 *  - [EditorHost]：编辑器向命令暴露的最小能力面（状态 + 通用原语 + 页面级动作分发）。
 *  - [EditorCommand]：一条命令（纯数据 + lambda，无 Android 依赖之外的东西）。
 *  - [EditorCommands]：中央注册表（`ALL`，按 id 查找）+ 工具条顺序持久化（`order/setOrder/add/remove/reset`）。
 *
 * 行级/文本级动作全部委托给 [EditorTextOps]（纯函数，可单测）。
 */
internal interface EditorHost {
    val text: String
    val selStart: Int
    val selEnd: Int
    val lang: CodeHighlighter.Lang
    val canUndo: Boolean
    val canRedo: Boolean
    val zh: Boolean
    val hasSelection: Boolean get() = selEnd > selStart

    /** 记录一次撤销点（写文本前调用）。 */
    fun recordUndo()

    /** 替换全文并把光标置于 caret。 */
    fun setText(newText: String, caret: Int)

    /** 往控制台写一行说明。 */
    fun say(msg: String)

    /** 页面级动作分发（保存/运行/查找/跳转/剪贴板/AI/面板/视图开关…）。 */
    fun act(id: String)

    /** 读视图开关状态（供开关型命令的 isOn 判定）。 */
    fun flag(name: String): Boolean = false
}

/** 一条编辑器命令。 */
internal class EditorCommand(
    val id: String,
    val zh: String,
    val en: String,
    val group: String,
    // 工具条/命令面板按钮图标（Exbin 风格：图标 + 短动词）。为 null 时按钮只显示文字，保持原样。
    val icon: ImageVector? = null,
    val repeatOnHold: Boolean = false,
    /** 开关型命令的当前状态（用于工具条高亮）。 */
    val isOn: (EditorHost) -> Boolean = { false },
    val enabled: (EditorHost) -> Boolean = { true },
    val perform: (EditorHost) -> Unit,
) {
    fun label(zh: Boolean): String = if (zh) this.zh else en

    /** 长按命令（可空）。 */
    var onLongPress: ((EditorHost) -> Unit)? = null

    /** 命令面板里的分组名。 */
    fun groupLabel(zh: Boolean): String = when (group) {
        EditorCommands.G_EDIT -> if (zh) "编辑" else "Edit"
        EditorCommands.G_LINE -> if (zh) "行操作" else "Lines"
        EditorCommands.G_CASE -> if (zh) "大小写 / 格式化" else "Case / Format"
        EditorCommands.G_FILE -> if (zh) "文件" else "File"
        EditorCommands.G_NAV -> if (zh) "导航" else "Navigation"
        EditorCommands.G_VIEW -> if (zh) "视图" else "View"
        EditorCommands.G_AI -> if (zh) "代码智能" else "Intelligence"
        EditorCommands.G_PANEL -> if (zh) "面板" else "Panels"
        else -> if (zh) "其他" else "Other"
    }
}

/** 编辑器命令注册表 + 工具条顺序。 */
internal object EditorCommands {

    const val G_EDIT = "edit"
    const val G_LINE = "line"
    const val G_CASE = "case"
    const val G_FILE = "file"
    const val G_NAV = "nav"
    const val G_VIEW = "view"
    const val G_AI = "ai"
    const val G_PANEL = "panel"

    /** 默认工具条（用户可在命令面板里增删/排序，顺序落到 SharedPreferences）。 */
    const val DEFAULT_TOOLBAR = "edit.undo|edit.redo|line.indent|line.outdent|line.comment|file.save|nav.find|panel.console"

    private const val PREFS = "taffy_editor_prefs"
    private const val KEY_TOOLBAR = "editor_toolbar_order"
    private const val KEY_CONFIRM_EXIT = "editor_confirm_exit"

    /** 离开编辑器前是否二次确认（有未保存内容时）。 */
    fun confirmOnExit(ctx: Context): Boolean =
        runCatching { prefs(ctx).getBoolean(KEY_CONFIRM_EXIT, true) }.getOrDefault(true)

    fun setConfirmOnExit(ctx: Context, value: Boolean) {
        runCatching { prefs(ctx).edit().putBoolean(KEY_CONFIRM_EXIT, value).apply() }
    }

    /** 语言相关的注释前缀。 */
    fun commentPrefix(lang: CodeHighlighter.Lang): String = when (lang) {
        CodeHighlighter.Lang.PYTHON, CodeHighlighter.Lang.SHELL, CodeHighlighter.Lang.SMALI -> "# "
        CodeHighlighter.Lang.XML -> "<!-- "
        // 汇编（ARM/x86 通用）用分号；armasm 的 @ 只在 Windows 侧，不追
        CodeHighlighter.Lang.ASM -> "; "
        else -> "// "
    }

    private fun useTab(lang: CodeHighlighter.Lang): Boolean =
        lang == CodeHighlighter.Lang.SHELL || lang == CodeHighlighter.Lang.SMALI

    private fun writeText(h: EditorHost, res: Pair<String, Int>) {
        h.recordUndo()
        h.setText(res.first, res.second)
    }

    /** 全部命令。 */
    val ALL: List<EditorCommand> = listOf(
        // ── 编辑 ──
        EditorCommand("edit.undo", "撤销", "Undo", G_EDIT, icon = Icons.AutoMirrored.Filled.Undo, enabled = { it.canUndo }) { it.act("undo") },
        EditorCommand("edit.redo", "重做", "Redo", G_EDIT, icon = Icons.AutoMirrored.Filled.Redo, enabled = { it.canRedo }) { it.act("redo") },
        // ── 行操作 ──
        EditorCommand("line.indent", "缩进", "Indent", G_LINE, icon = Icons.Filled.FormatIndentIncrease) { h ->
            writeText(h, EditorTextOps.indent(h.text, h.selStart, h.selEnd, false, useTab(h.lang)))
        },
        EditorCommand("line.outdent", "取消缩进", "Outdent", G_LINE, icon = Icons.Filled.FormatIndentDecrease) { h ->
            writeText(h, EditorTextOps.indent(h.text, h.selStart, h.selEnd, true, useTab(h.lang)))
        },
        EditorCommand("line.comment", "注释", "Comment", G_LINE, icon = Icons.Filled.Code) { h ->
            writeText(h, EditorTextOps.toggleComment(h.text, h.selStart, h.selEnd, commentPrefix(h.lang)))
        },
        EditorCommand("line.dup", "复制行", "Duplicate line", G_LINE, icon = Icons.Filled.ContentCopy) { h ->
            writeText(h, EditorTextOps.duplicateLines(h.text, h.selStart, h.selEnd))
        },
        EditorCommand("line.up", "上移行", "Move line up", G_LINE, icon = Icons.Filled.ArrowUpward, repeatOnHold = true) { h ->
            writeText(h, EditorTextOps.moveLines(h.text, h.selStart, h.selEnd, -1))
        },
        EditorCommand("line.down", "下移行", "Move line down", G_LINE, icon = Icons.Filled.ArrowDownward, repeatOnHold = true) { h ->
            writeText(h, EditorTextOps.moveLines(h.text, h.selStart, h.selEnd, 1))
        },
        EditorCommand("line.del", "删除行", "Delete line", G_LINE, icon = Icons.Filled.Delete) { h ->
            writeText(h, EditorTextOps.deleteLines(h.text, h.selStart, h.selEnd))
        },
        EditorCommand("line.sortAsc", "行排序 ↑", "Sort lines A→Z", G_LINE, icon = Icons.AutoMirrored.Filled.Sort, enabled = { it.text.contains('\n') }) { h ->
            writeText(h, EditorTextOps.sortLines(h.text, h.selStart, h.selEnd, desc = false))
        },
        EditorCommand("line.sortDesc", "行排序 ↓", "Sort lines Z→A", G_LINE, icon = Icons.AutoMirrored.Filled.Sort, enabled = { it.text.contains('\n') }) { h ->
            writeText(h, EditorTextOps.sortLines(h.text, h.selStart, h.selEnd, desc = true))
        },
        // 列编辑的可行形态：选中多行 → 在同一个列位插入同一段文本（对齐到最浅缩进）。
        // 真多光标要自绘布局，这里是「批量加属性/修饰符/前缀」的 90% 场景。
        EditorCommand("line.multiinsert", "多行同列插入", "Multi-line insert", G_LINE, icon = Icons.Filled.NoteAdd, enabled = { it.text.contains('\n') }) { h ->
            h.act("line:multiinsert")
        },
        // ── 大小写 / 格式化 ──
        EditorCommand("case.upper", "转大写", "UPPER", G_CASE, icon = Icons.Filled.TextFields, enabled = { it.hasSelection }) { h ->
            writeText(h, EditorTextOps.changeCase(h.text, h.selStart, h.selEnd, true))
        },
        EditorCommand("case.lower", "转小写", "lower", G_CASE, icon = Icons.Filled.TextFields, enabled = { it.hasSelection }) { h ->
            writeText(h, EditorTextOps.changeCase(h.text, h.selStart, h.selEnd, false))
        },
        EditorCommand("case.format", "格式化", "Format", G_CASE, icon = Icons.Filled.AutoFixHigh) { h ->
            when (h.lang) {
                CodeHighlighter.Lang.JSON -> {
                    val pretty = EditorTextOps.formatJson(h.text)
                    if (pretty != null) {
                        writeText(h, pretty to 0)
                        h.say("[已格式化 JSON]")
                    } else {
                        h.say("[JSON 无效，无法格式化]")
                    }
                }
                CodeHighlighter.Lang.XML -> {
                    val pretty = EditorTextOps.formatXml(h.text)
                    if (pretty != null) {
                        writeText(h, pretty to 0)
                        h.say("[已格式化 XML]")
                    } else {
                        // 不写回半截结果：结构不完整时缩进可能把标签错位，比不格式化更糟
                        h.say("[XML 结构不完整（标签/注释未闭合），无法格式化]")
                    }
                }
                else -> {
                    writeText(h, EditorTextOps.trimTrailing(h.text) to h.selStart)
                    h.say("[已清理行尾空白]")
                }
            }
        },
        // ── 文件 ──
        EditorCommand("file.save", "保存", "Save", G_FILE, icon = Icons.Filled.Save, enabled = { it.text.isNotBlank() }) { it.act("save") },
        EditorCommand("file.open", "打开文件", "Open file", G_FILE, icon = Icons.Filled.FolderOpen) { it.act("open") },
        EditorCommand("file.new", "新建文件", "New file", G_FILE, icon = Icons.Filled.NoteAdd) { it.act("new") },
        EditorCommand("file.rollback", "回滚备份", "Restore backup", G_FILE, icon = Icons.Filled.Restore, enabled = { true }) { it.act("rollback") },
        // ── 导航 ──
        EditorCommand("nav.find", "查找替换", "Find / Replace", G_NAV, icon = Icons.Filled.FindReplace) { it.act("find") },
        EditorCommand("nav.jump", "跳转（行/偏移/符号）", "Go to (line/offset/symbol)", G_NAV, icon = Icons.Filled.MyLocation) { it.act("jump") },
        EditorCommand("nav.outline", "符号大纲", "Symbol outline", G_NAV, icon = Icons.AutoMirrored.Filled.Toc) { it.act("panel:outline") },
        // ── 视图 ──
        EditorCommand("view.linenums", "行号", "Line numbers", G_VIEW, icon = Icons.AutoMirrored.Filled.List, isOn = { it.flag("linenums") }) { it.act("toggle:linenums") },
        EditorCommand("view.readonly", "只读", "Read only", G_VIEW, icon = Icons.Filled.Lock, isOn = { it.flag("readonly") }) { it.act("toggle:readonly") },
        EditorCommand("view.windowed", "窗口化查看", "Windowed view", G_VIEW, icon = Icons.Filled.AspectRatio, isOn = { it.flag("windowed") }) { it.act("toggle:windowed") },
        EditorCommand("view.keys", "符号键行", "Keys row", G_VIEW, icon = Icons.Filled.Keyboard, isOn = { it.flag("keys") }) { it.act("toggle:keys") },
        // 打字手感与结构导航（吸收自 sora-editor demo 的行为，不引入它的渲染层）
        EditorCommand("view.pairs", "自动配对括号", "Auto pairs", G_VIEW, icon = Icons.Filled.Code, isOn = { it.flag("pairs") }) { it.act("toggle:pairs") },
        EditorCommand("view.autoindent", "自动缩进", "Auto indent", G_VIEW, icon = Icons.Filled.FormatIndentIncrease, isOn = { it.flag("autoindent") }) { it.act("toggle:autoindent") },
        EditorCommand("view.wrap", "自动换行", "Word wrap", G_VIEW, icon = Icons.Filled.AspectRatio, isOn = { it.flag("wrap") }) { it.act("toggle:wrap") },
        // sora 0.24 没有缩进参考线能力：置灰，避免「点了什么都不发生」的假按钮
        EditorCommand("view.guides", "缩进参考线（当前内核不支持）", "Indent guides (unsupported)", G_VIEW, icon = Icons.Filled.FormatIndentIncrease, enabled = { false }) { it.act("toggle:guides") },
        EditorCommand("nav.bracket", "跳到配对括号", "Jump to match", G_NAV, icon = Icons.Filled.MyLocation) { it.act("nav:bracket") },
        // 折叠：CM6 自带 foldAll/unfoldAll，关掉行号也照样能折（折叠槽是独立 gutter）
        // sora 没有「隐藏行」的折叠内核：置灰（行号槽三角仍由 EditorAnalyzer 的 CodeBlock 绘制），
        // 需要按块移动时用下面的「上一块 / 下一块」。
        EditorCommand("view.foldall", "折叠全部（当前内核不支持）", "Fold all (unsupported)", G_VIEW, icon = Icons.Filled.KeyboardArrowUp, enabled = { false }) { it.act("fold:all") },
        EditorCommand("view.unfoldall", "展开全部（当前内核不支持）", "Unfold all (unsupported)", G_VIEW, icon = Icons.Filled.KeyboardArrowDown, enabled = { false }) { it.act("fold:none") },
        EditorCommand("view.foldcur", "折叠当前块（当前内核不支持）", "Toggle fold (unsupported)", G_VIEW, icon = Icons.Filled.Code, enabled = { false }) { it.act("fold:current") },
        EditorCommand("nav.prevblock", "上一块", "Prev block", G_NAV, icon = Icons.Filled.ArrowUpward) { it.act("nav:prevblock") },
        EditorCommand("nav.nextblock", "下一块", "Next block", G_NAV, icon = Icons.Filled.ArrowDownward) { it.act("nav:nextblock") },
        EditorCommand("nav.block", "选中所在块", "Select block", G_NAV, icon = Icons.Filled.SelectAll) { it.act("nav:block") },
        EditorCommand("nav.blockcard", "当前块卡片", "Block card", G_NAV, icon = Icons.Filled.Info) { it.act("nav:blockcard") },
        // ── 代码智能 ──
        EditorCommand("ai.complete", "补全", "Complete", G_AI, icon = Icons.Filled.AutoAwesome, enabled = { it.lang == CodeHighlighter.Lang.PYTHON }) { it.act("ai:complete") },
        EditorCommand("ai.hover", "文档", "Hover doc", G_AI, icon = Icons.Filled.Info, enabled = { it.lang == CodeHighlighter.Lang.PYTHON }) { it.act("ai:hover") },
        EditorCommand("ai.defs", "跳转定义", "Go to definition", G_AI, icon = Icons.AutoMirrored.Filled.ArrowForward, enabled = { it.lang == CodeHighlighter.Lang.PYTHON }) { it.act("ai:defs") },
        EditorCommand("ai.diag", "诊断", "Diagnostics", G_AI, icon = Icons.Filled.Warning, enabled = { it.lang == CodeHighlighter.Lang.PYTHON }) { it.act("ai:diag") },
        EditorCommand("ai.ask", "AI 助手", "AI assist", G_AI, icon = Icons.AutoMirrored.Filled.Chat) { it.act("ai:ask") },
        EditorCommand("ai.packs", "语法包管理", "Syntax packs", G_AI, icon = Icons.Filled.Extension) { it.act("packs") },
        // ── 面板 ──
        EditorCommand("panel.console", "控制台", "Console", G_PANEL, icon = Icons.Filled.Computer) { it.act("panel:console") },
        EditorCommand("panel.files", "工作区文件", "Workspace files", G_PANEL, icon = Icons.Filled.Folder) { it.act("panel:files") },
        EditorCommand("nav.selectall", "全选", "Select all", G_EDIT, icon = Icons.Filled.SelectAll) { it.act("selectall") },
        EditorCommand("edit.copy", "复制", "Copy", G_EDIT, icon = Icons.Filled.ContentCopy, enabled = { it.hasSelection }) { it.act("copy") },
        EditorCommand("edit.cut", "剪切", "Cut", G_EDIT, icon = Icons.Filled.ContentCut, enabled = { it.hasSelection }) { it.act("cut") },
        EditorCommand("edit.paste", "粘贴", "Paste", G_EDIT, icon = Icons.Filled.ContentPaste) { it.act("paste") },
    )

    fun byId(id: String): EditorCommand? = ALL.firstOrNull { it.id == id }

    // ── 工具条顺序（持久化）──

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun order(ctx: Context): List<String> {
        val raw = runCatching { prefs(ctx).getString(KEY_TOOLBAR, null) }.getOrNull()
        val ids = if (raw.isNullOrBlank()) DEFAULT_TOOLBAR.split("|") else raw.split("|")
        val valid = ids.filter { it.isNotBlank() && byId(it) != null }
        return if (valid.isEmpty()) DEFAULT_TOOLBAR.split("|") else valid
    }

    fun setOrder(ctx: Context, ids: List<String>) {
        runCatching { prefs(ctx).edit().putString(KEY_TOOLBAR, ids.filter { byId(it) != null }.joinToString("|")).apply() }
    }

    fun addToToolbar(ctx: Context, id: String, index: Int? = null) {
        if (byId(id) == null) return
        val cur = order(ctx).toMutableList()
        cur.remove(id)
        val at = (index ?: cur.size).coerceIn(0, cur.size)
        cur.add(at, id)
        setOrder(ctx, cur)
    }

    fun removeFromToolbar(ctx: Context, id: String) {
        setOrder(ctx, order(ctx).filter { it != id })
    }

    fun toggleInToolbar(ctx: Context, id: String) {
        if (order(ctx).contains(id)) removeFromToolbar(ctx, id) else addToToolbar(ctx, id)
    }

    fun moveInToolbar(ctx: Context, id: String, dy: Int) {
        val cur = order(ctx).toMutableList()
        val i = cur.indexOf(id)
        if (i < 0) return
        val j = (i + dy).coerceIn(0, cur.size - 1)
        if (i == j) return
        cur.removeAt(i)
        cur.add(j, id)
        setOrder(ctx, cur)
    }

    fun resetToolbar(ctx: Context) = setOrder(ctx, DEFAULT_TOOLBAR.split("|"))

    /** 按分组组织的命令列表（命令面板用）。 */
    fun grouped(): List<Pair<String, List<EditorCommand>>> =
        listOf(G_EDIT, G_LINE, G_CASE, G_FILE, G_NAV, G_VIEW, G_AI, G_PANEL)
            .map { g -> g to ALL.filter { it.group == g } }
}

/**
 * 编辑器会话状态（跨 composable 共享）：
 * 编辑器（SettingsEditorPage）写入 [dirty]，MainActivity 在切换底部导航时读取，用于「离开前确认」。
 */
internal object EditorSession {
    /** 当前是否存在未保存内容。 */
    var dirty by mutableStateOf(false)

    /** 离开编辑器时是否二次确认（由编辑器页的「更多」菜单开关，持久化在 taffy_editor_prefs）。 */
    var confirmOnExit by mutableStateOf(true)
}
