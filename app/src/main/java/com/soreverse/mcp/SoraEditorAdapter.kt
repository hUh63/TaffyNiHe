package com.soreverse.mcp

import androidx.compose.runtime.mutableStateOf

/**
 * sora-editor 的「CM6 兼容门面」。
 *
 * 编辑器页（[SettingsEditorPage]）的业务代码此前是围绕 `CodeMirrorHandle` 的 API 写的：
 * 全文读写、选区、撤销/重做、诊断、差异标记、块跳转、就绪状态。现在渲染层换回
 * sora-editor（Xed-Editor 用的就是它），这里把同一套 API 映射到 [SoraEditorHandle]，
 * 页面逻辑一行都不用改。
 *
 * 能力边界（sora 0.24 的真实限制，不是偷懒）：
 * - 折叠：库没有「隐藏行」的折叠内核，[foldAll] / [unfoldAll] / [toggleFoldAtCursor]
 *   是空操作；[jumpBlock] 改用词法分析器回填的块起始行做「上一块 / 下一块」跳转。
 *   行号槽上的折叠三角仍由 [EditorAnalyzer] 产出的 CodeBlock 绘制。
 * - [setLanguage]：语言由 `SoraEditorView(lang = ...)` 驱动，这里只做签名兼容。
 */
internal class SoraEditorAdapter {

    val handle = SoraEditorHandle()

    /** 选区 + 文档规模（与 CM6 版同结构，行/列 1 基）。 */
    val sel = mutableStateOf(CmSel())

    /** 节流文本快照：每次编辑器回传全文时更新，派生计算（大纲/计数/差异）挂它上面。 */
    val snapText = mutableStateOf("")

    /** 编辑器 View 是否已挂载（用来盖「加载中…」占位）。 */
    val readyState = mutableStateOf(false)

    var lang: CodeHighlighter.Lang = CodeHighlighter.Lang.TEXT

    // 注意：属性名不能叫 gutter/wrap —— 会和下面的 setGutter/setWordWrap 撞 JVM 签名。
    private var gutterOn = true
    private var wrapOn = false

    /** CM6 时代把 WebView 的日志丢进控制台；sora 没有 JS 层，留个空钩子。 */
    var onLog: ((String) -> Unit)? = null

    private var diff: Map<Int, EditorDiffMarks.Mark> = emptyMap()

    init {
        handle.onAttach = { readyState.value = it }
    }

    fun currentText(): String = handle.currentText()

    /** 光标在编辑区内的像素坐标（x, y=行顶），补全弹层贴光标用。 */
    fun cursorPoint(): Pair<Float, Float> = handle.cursorPoint()

    fun setText(text: String, caret: Int = -1) {
        handle.setText(text, caret)
        snapText.value = text
        syncSel()
    }

    fun applyText(text: String, caret: Int = -1) {
        handle.applyText(text, caret)
        snapText.value = text
        syncSel()
    }

    fun setSelectionOffsets(start: Int, end: Int, visible: Boolean = true) {
        handle.setSelectionOffsets(start, end, visible)
        syncSel()
    }

    /** 撤销/重做可用性（CM6 版是 State，这里保持同形状，事件回调时刷新）。 */
    val canUndo = mutableStateOf(false)
    val canRedo = mutableStateOf(false)

    private fun syncUR() {
        canUndo.value = handle.canUndo()
        canRedo.value = handle.canRedo()
    }

    fun undo() {
        handle.undo()
        snapText.value = handle.currentText()
        syncSel()
        syncUR()
    }

    fun redo() {
        handle.redo()
        snapText.value = handle.currentText()
        syncSel()
        syncUR()
    }

    fun foldAll() = Unit

    fun unfoldAll() = Unit

    fun toggleFoldAtCursor() = Unit

    /** 上一块 / 下一块：按词法分析出的块起始行跳（sora 没有真折叠，这是等价能力）。 */
    fun jumpBlock(dir: Int) {
        val starts = handle.blockStarts()
        if (starts.isEmpty()) return
        val cur = handle.cursorLine0()
        val target = if (dir >= 0) starts.firstOrNull { it > cur } ?: starts.last()
        else starts.lastOrNull { it < cur } ?: starts.first()
        handle.scrollToLine(target)
        syncSel()
    }

    fun setLanguage(name: String) {
        // 语言由 SoraEditorView(lang = ...) 驱动
    }

    fun setGutter(on: Boolean) {
        gutterOn = on
    }

    fun setWordWrap(on: Boolean) {
        wrapOn = on
    }

    fun setDiffMarks(marks: List<Triple<Int, String, String>>) {
        diff = marks.associate { (line, kind, _) ->
            line to when (kind) {
                "add" -> EditorDiffMarks.Mark.ADDED
                "mod" -> EditorDiffMarks.Mark.MODIFIED
                else -> EditorDiffMarks.Mark.DELETED
            }
        }
    }

    fun setDiagnostics(items: List<CmDiag>) {
        handle.setDiagnostics(items.map { SoraDiag(it.line1, it.severity, it.message) })
    }

    fun focus() {
        runCatching { handle.editor?.requestFocus() }
    }

    /** 编辑器回传文本/选区（[SoraEditorView] 的 onTextChanged 驱动）。text 为 null 表示只同步选区。 */
    fun onEditorText(text: String?, a: Int, b: Int) {
        if (text != null) snapText.value = text
        val e = handle.editor
        sel.value = CmSel(
            a = a,
            b = b,
            line = (e?.cursor?.leftLine ?: 0) + 1,
            col = (e?.cursor?.leftColumn ?: 0) + 1,
            lines = e?.text?.lineCount ?: 1,
            len = e?.text?.length ?: 0,
        )
        syncUR()
    }

    /** 光标移动（不改变文本时也同步行/列）。 */
    fun onCursor(line0: Int, col0: Int) {
        val (a, b) = handle.selectionOffsets()
        val e = handle.editor
        sel.value = CmSel(
            a = a,
            b = b,
            line = line0 + 1,
            col = col0 + 1,
            lines = e?.text?.lineCount ?: 1,
            len = e?.text?.length ?: 0,
        )
        syncUR()
    }

    private fun syncSel() {
        val (a, b) = handle.selectionOffsets()
        val e = handle.editor
        sel.value = CmSel(
            a = a,
            b = b,
            line = (e?.cursor?.leftLine ?: 0) + 1,
            col = (e?.cursor?.leftColumn ?: 0) + 1,
            lines = e?.text?.lineCount ?: 1,
            len = e?.text?.length ?: 0,
        )
        syncUR()
    }
}
