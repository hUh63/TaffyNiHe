package com.soreverse.mcp

/**
 * 编辑器兼容类型（原 `CodeMirrorView.kt` 的遗留）。
 *
 * 渲染层已经是 sora-editor，但界面层与诊断/选区打交道的形状沿用这一对数据类：
 * 它们只描述「选区 + 文档规模」和「一条行级诊断」，与具体内核无关。
 * 保留独立文件是为了把 CM6 的 WebView 桥接代码（19KB）和 840KB 的 cm.js 资产一起删掉。
 */

/** 一条行级诊断（LSP 侧只有行号，所以整行标记，不去猜字符范围）。 */
internal data class CmDiag(val line1: Int, val severity: Int, val message: String) {
    companion object {
        const val ERROR = 0
        const val WARNING = 1
        const val INFO = 2
    }
}

/** 选区 + 文档规模。只有它进 Compose state 时会随光标频繁变化，所以刻意做小（行/列 1 基）。 */
internal data class CmSel(
    val a: Int = 0,
    val b: Int = 0,
    val line: Int = 1,
    val col: Int = 1,
    val lines: Int = 1,
    val len: Int = 0,
) {
    val hasSelection: Boolean get() = b > a
    val min: Int get() = a
    val max: Int get() = b
}
