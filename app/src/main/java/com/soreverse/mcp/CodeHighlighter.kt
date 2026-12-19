package com.soreverse.mcp

/**
 * 编辑器语法高亮的语言枚举（编辑器页 / 命令系统 / 语法包共用）。
 *
 * v1.6.0 起编辑器渲染层换成 WebView + CodeMirror 6，实际着色由 CM6 语法包完成；
 * 原先基于 AnnotatedString 的 highlight / highlightWithPack 实现（约 250 行）已无调用方，
 * 于 v1.8.51 清理掉（留下 Lang 与两个状态开关，编辑器页仍在读写）。
 */
object CodeHighlighter {

    enum class Lang(val ext: String) {
        PYTHON("py"), SHELL("sh"), JSON("json"),
        SMALI("smali"), C("c"), JAVA("java"), XML("xml"), MD("md"), ASM("s"),
        EXT("ext"),   // 语法包扩展语言（EditorSyntaxPacks 安装的插件语言）
        TEXT("txt");

        companion object {
            /** 按文件扩展名推断语言（内置语言优先，其次语法包扩展语言）。 */
            fun fromExt(ext: String): Lang {
                val e = ext.lowercase()
                val builtin = when (e) {
                    "py", "pyw" -> PYTHON
                    "sh", "bash", "zsh" -> SHELL
                    "json" -> JSON
                    "smali" -> SMALI
                    "c", "h", "cpp", "cc", "hpp", "cxx" -> C
                    "java", "kt", "kts" -> JAVA
                    "xml", "html", "svg" -> XML
                    "md", "markdown" -> MD
                    // 反汇编导出的 .s / .asm：塔菲是逆向工具，这类文件很常见
                    "s", "asm", "arm", "aarch64" -> ASM
                    "txt" -> TEXT
                    else -> null
                }
                if (builtin != null) return builtin
                return if (com.soreverse.mcp.core.EditorSyntaxPacks.forExt(e) != null) EXT else TEXT
            }
        }
    }

    /** EXT 模式当前生效的语法包（编辑器页根据文件扩展名或手动选择设置）。 */
    @Volatile
    var activePack: com.soreverse.mcp.core.EditorSyntaxPacks.SyntaxPack? = null

    /**
     * 语法配色随主题切换：深色用 VSCode-Dark 系，浅色用 One-Light 系。
     * CodeHighlighter 是纯 object（无 Compose 上下文），由编辑器在渲染前设置本开关。
     */
    @Volatile
    var useDarkPalette: Boolean = true
}
