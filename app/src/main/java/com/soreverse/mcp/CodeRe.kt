package com.soreverse.mcp

/**
 * 反汇编 / 伪 C 渲染热路径共用的预编译正则。
 *
 * 这些正则原来都写在「每行、每个 token」的判定里（`tk.matches(Regex("..."))`）。
 * 一屏 200 条指令、每行 8 个 token，就等于每帧上千次 `Regex(...)` 构造：
 * 每次都要分配 Pattern 对象并走一遍解析，指令一多就是滚动掉帧与 GC 抖动。
 * 正则内容完全固定，编译一次复用即可（对象初始化时一次性构造）。
 */
internal object CodeRe {
    /** 2 个以上空白：hexdump 行「偏移 / 字节 / ASCII」的分段。 */
    val ws2 = Regex("\\s{2,}")

    /** 单个以上空白：助记符与操作数分界。 */
    val ws1 = Regex("\\s+")

    /** hexdump 行首偏移。 */
    val hexOffset = Regex("[0-9a-fA-F]{4,16}")

    /** 助记符（小写字母开头，允许 `.w` / `.s` 这类后缀）。 */
    val mnemonic = Regex("[a-z][a-z0-9.]*")

    /** 0x 前缀的地址 / 立即数。 */
    val hexImm = Regex("0x[0-9a-fA-F]+")

    /** 裸地址 token（可带 0x 前缀、可带结尾冒号）。 */
    val addrTok = Regex("(0x)?[0-9a-fA-F]{4,16}:?")

    /** 通用寄存器名（arm64 / arm32 / x86 / x86_64 常见集合）。 */
    val regTok = Regex("(x|w|q|d|s|v)[0-9]{1,2}|sp|lr|pc|wzr|xzr|fp|rax|rbx|rcx|rdx|rsi|rdi")

    /** 行首地址前缀：`0x1234: ` / `1234: `，后跟空白。 */
    val addrPrefix = Regex("^(0x[0-9a-fA-F]+|[0-9a-fA-F]{4,16})\\s*:?\\s+")

    /** 表达式里出现的 0x 地址（≥4 位，避免把 `#0x1` 这类小常量当地址）。 */
    val codeAddr = Regex("0x[0-9a-fA-F]{4,}")

    /** `0x1234: 指令` 形式。 */
    val addrColonInsn = Regex("^(0x[0-9a-fA-F]+):?\\s+(.*)$")

    /** hexdump 一行的字节列：`ff 83 02 d1`。 */
    val hexBytesTok = Regex("^[0-9a-fA-F]{2}(?:\\s*[0-9a-fA-F]{2})*$")

    /** 立即数常量：`#123` / `#0x1f`。 */
    val immConst = Regex("#(0x[0-9a-fA-F]+|[0-9]+)")

    /** rizin 自动命名 `sub_1234`。 */
    val subName = Regex("^sub_[0-9A-Fa-f]{4,}$")

    /** java 引擎伪 C 的块标签行：`label_1234:`。 */
    val labelAddr = Regex("^label_([0-9a-fA-F]+):?$")

    /** 行首的 0x 地址（含可选冒号）。 */
    val addrHead0x = Regex("^0x[0-9a-fA-F]+\\s*:?\\s*")

    /** 行首的裸十六进制地址（含可选冒号）。 */
    val addrHeadBare = Regex("^[0-9a-fA-F]{4,16}\\s*:?\\s*")

    /** 操作数描述：w/x 系通用寄存器。 */
    val genReg = Regex("^[wx]\\d{1,2}$")

    /** 零寄存器 wzr / xzr。 */
    val zeroReg = Regex("^[wW]zr$|^[xX]zr$")

    /** 链接寄存器 lr / x30。 */
    val lrReg = Regex("^(lr|x30)$", RegexOption.IGNORE_CASE)

    /** 帧指针 fp / x29。 */
    val fpReg = Regex("^(fp|x29)$", RegexOption.IGNORE_CASE)

    /** 程序计数器 pc / x15。 */
    val pcReg = Regex("^(pc|x15)$", RegexOption.IGNORE_CASE)

    /** SIMD / 浮点寄存器 v0-q31。 */
    val simdReg = Regex("^[vqds]\\d{1,2}$", RegexOption.IGNORE_CASE)

    /** 寄存器列表 `{x0, x1}`。 */
    val regList = Regex("^\\{.*\\}$")

    /** 十进制立即数。 */
    val decImm = Regex("^\\d+$")

    /**
     * 伪 C 逐行分色用的 token 正则：字符串字面量 / 字符字面量 / 0x 常量 / 十进制数 / 标识符。
     * 反编译器一屏几百行，原来每行都重新编译一遍这条长正则。
     */
    val pseudoToken = Regex(
        "(\"(?:\\\\.|[^\"\\\\])*\")|('(?:\\\\.|[^'\\\\])*')|(0x[0-9a-fA-F]+)|(\\b\\d+\\b)|([A-Za-z_][A-Za-z0-9_]*)"
    )
}
