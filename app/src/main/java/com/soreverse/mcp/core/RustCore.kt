package com.soreverse.mcp.core

/**
 * Rust 核心库（`libtaffy_core.so`）的 JNI 桥 + 同语义 Kotlin fallback。
 *
 * 为什么这样做：
 *  - 算法密集的热路径（整份 SO 的 CRC32 指纹、带通配符的字节模式搜索、工具名编辑距离、
 *    虚拟屏脚本决策）下沉到 Rust：无 GC、无边界检查开销、slicing-by-8 / 首字节预筛，
 *    同数据量下比 Kotlin 循环快一个数量级（实测见 `rust/taffy_core/examples/bench.rs`）。
 *  - **每个函数都可回落**：库没打进 APK（旧 jniLibs）、JNI 异常、输入含非 BMP 字符
 *    （JNI modified UTF-8 的 CESU-8 问题）时返回 `null`，调用方继续走原 Kotlin 实现。
 *    因此 Rust 化不改变任何功能与边界行为，只有快慢之分。
 *  - 跨 JNI 只传扁平类型（ByteArray / IntArray / String / Int / Long），
 *    Java 字符串用 `\u0001` 作为分隔符（`\u0000` 在 modified UTF-8 里会被编码成两字节）。
 */
internal object RustCore {

    private const val SEP = '\u0001'
    private const val SEP_STR = "\u0001"

    private val loaded: Boolean = try {
        System.loadLibrary("taffy_core")
        true
    } catch (t: Throwable) {
        AppLog.w("RustCore", "libtaffy_core 不可用，全部走 Kotlin 实现: ${t.javaClass.simpleName}")
        false
    }

    private val roundPlans = try {
        VirtualDisplayScript.RoundPlan.values()
    } catch (t: Throwable) {
        emptyArray()
    }

    val available: Boolean get() = loaded

    private external fun nativeVersion(): Int
    private external fun nativeCrc32(data: ByteArray, offset: Int, length: Int): Long
    private external fun nativeByteSearch(
        data: ByteArray,
        values: ByteArray,
        masks: ByteArray,
        start: Int,
        end: Int,
        maxHits: Int,
    ): IntArray?

    private external fun nativeScanUtf8Strings(
        data: ByteArray,
        from: Int,
        to: Int,
        minLen: Int,
    ): IntArray?

    private external fun nativeXorDexCandidates(
        data: ByteArray,
        plain: Boolean,
        xor1: Boolean,
        xorn: Boolean,
        maxHits: Int,
    ): IntArray?

    private external fun nativeScanUtf16LeRuns(
        data: ByteArray,
        from: Int,
        to: Int,
        minLen: Int,
    ): IntArray?

    private external fun nativeFindBytes(haystack: ByteArray, needle: ByteArray, from: Int): Int
    private external fun nativeFirstDiff(a: ByteArray, b: ByteArray, ao: Long, bo: Long, size: Long): Long
    private external fun nativeXorApply(data: ByteArray, offset: Int, size: Int, key: ByteArray): ByteArray?

    private external fun nativeHexEncode(bytes: ByteArray): String?
    private external fun nativeHexDecode(text: String): ByteArray?
    private external fun nativeHexBytes(bytes: ByteArray): String?
    private external fun nativeStrDecryptRank(data: ByteArray): IntArray?
    private external fun nativeDiffRanges(a: ByteArray, b: ByteArray): IntArray?
    private external fun nativeCountNeedles(data: ByteArray, blob: ByteArray, count: Int): IntArray?
    private external fun nativeFormatJson(text: String): String?
    private external fun nativeHexdump(data: ByteArray, base: Long): String?
    private external fun nativeLineDiff(oldText: String, newText: String, maxLines: Int): IntArray?

    private external fun nativeEntropy(data: ByteArray, offset: Int, length: Int): Double
    private external fun nativeEntropyBuckets(data: ByteArray, bucketCount: Int): DoubleArray?

    private external fun nativeSuggestNames(query: String, candidates: String, max: Int): String?
    private external fun nativeInterpolate(raw: String, keys: String, values: String): String?
    private external fun nativePickHit(lines: String, keyword: String): Int
    private external fun nativeNextRound(
        roundOk: Boolean,
        round: Int,
        maxRounds: Int,
        keepGoing: Boolean,
    ): Int

    /** 库版本号（0 = 库未加载）。供设置页自检/埋点使用。 */
    fun version(): Int =
        if (!loaded) 0 else runCatching { nativeVersion() }.getOrDefault(0)

    /** 非 BMP 字符（代理对）在 JNI modified UTF-8 里是 CESU-8，交给 Rust 会失真 → 走 fallback。 */
    private fun hasSurrogate(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            if (s[i].isSurrogate()) return true
            i++
        }
        return false
    }

    /**
     * CRC32（IEEE 802.3）。返回 0..0xFFFFFFFF 的无符号值。
     * 10 MiB 数据 Rust 路径约 5 ms（1.8 GiB/s），Kotlin fallback 走 `java.util.zip.CRC32`。
     */
    fun crc32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Long {
        if (length <= 0 || offset < 0 || offset + length > data.size) {
            // 空区间 / 非法区间：CRC32 定义上等价于空输入
            val crc = java.util.zip.CRC32()
            if (length > 0 && offset >= 0 && offset < data.size && offset + length <= data.size) {
                crc.update(data, offset, length)
            }
            return crc.value
        }
        if (loaded) {
            val v = runCatching { nativeCrc32(data, offset, length) }.getOrNull()
            if (v != null) return v
        }
        val crc = java.util.zip.CRC32()
        if (offset == 0 && length == data.size) crc.update(data) else crc.update(data, offset, length)
        return crc.value
    }

    /**
     * 带掩码的字节模式搜索：返回命中偏移（非重叠、最多 [maxHits] 个）。
     * 返回 `null` 表示 Rust 不可用或输入无效，调用方走 Kotlin 循环。
     */
    fun byteSearch(
        data: ByteArray,
        values: ByteArray,
        masks: ByteArray,
        start: Int,
        end: Int,
        maxHits: Int,
    ): IntArray? {
        if (!loaded || values.isEmpty() || values.size != masks.size || maxHits <= 0) return null
        if (start < 0 || end < start) return null
        return runCatching { nativeByteSearch(data, values, masks, start, end, maxHits) }.getOrNull()
    }

    /**
     * 扫描 `data[from, to)` 里 NUL 分隔、长度 >= [minLen]、严格合法 UTF-8 的片段，
     * 返回扁平 `[off, len, ...]`（off 相对 data 起点）；`null` 表示走 Kotlin 实现。
     *
     * 用于 .rodata 字符串抽取：原实现逐字节 while 循环 + 每个候选一次 `copyOfRange` + 严格 UTF-8 解码，
     * 这里一次 pin 住输入扫完（不发散、零拷贝），打分/去重仍在 Kotlin 侧。
     */
    fun scanUtf8Strings(data: ByteArray, from: Int, to: Int, minLen: Int = 4): IntArray? {
        if (!loaded || minLen < 0 || from < 0 || to < from || to > data.size) return null
        return runCatching { nativeScanUtf8Strings(data, from, to, minLen) }.getOrNull()
    }

    /**
     * UTF-16LE 可打印 ASCII 串候选扫描（`StringCensus.utf16LeStrings`）：返回扁平 `[off, len, ...]`
     * （命中 i+=2 / 未命中 i+=1，与旧实现一致）；`null` = 走 Kotlin 实现。
     */
    fun scanUtf16LeRuns(data: ByteArray, from: Int, to: Int, minLen: Int = 8): IntArray? {
        if (!loaded || minLen < 0 || from < 0 || to < from || to > data.size) return null
        return runCatching { nativeScanUtf16LeRuns(data, from, to, minLen) }.getOrNull()
    }

    /**
     * Shannon 熵（bits/byte）与 `ElfOverviewBuilder.calcEntropy` 同式。
     * 返回 `null` 表示走 Kotlin 实现（库不可用 / 非法区间 / 库返回 NaN）。
     */
    fun entropy(data: ByteArray, offset: Int, length: Int): Double? {
        if (!loaded || length <= 0 || offset < 0 || offset >= data.size) return null
        val v = runCatching { nativeEntropy(data, offset, length) }.getOrNull() ?: return null
        return if (v.isNaN()) null else v
    }

    /** 整份数据按 [bucketCount] 等分的熵数组；`null` 走 Kotlin 实现。 */
    fun entropyBuckets(data: ByteArray, bucketCount: Int): List<Double>? {
        if (!loaded || data.isEmpty() || bucketCount <= 0) return null
        val arr = runCatching { nativeEntropyBuckets(data, bucketCount) }.getOrNull() ?: return null
        return arr.toList()
    }

    /**
     * XOR-DEX 候选扫描：返回扁平 `[off, mode(0 plain / 1 xor1 / 2 xorN), keyLen, k0, k1, k2, k3]`。
     * 只做无分配的廉价头部校验（magic → 版本 → header_size → endian → file_size），
     * adler32/sha1 双校验仍在 Kotlin `XorDexScanner.evaluate`；`null` = 走 Kotlin 实现。
     */
    fun xorDexCandidates(
        data: ByteArray,
        plain: Boolean,
        xor1: Boolean,
        xorn: Boolean,
        maxHits: Int,
    ): IntArray? {
        if (!loaded || maxHits <= 0 || (!plain && !xor1 && !xorn)) return null
        return runCatching { nativeXorDexCandidates(data, plain, xor1, xorn, maxHits) }.getOrNull()
    }

    /**
     * 精确子串查找：返回下标 / -1 未找到；`null` = 走 Kotlin 实现（库不可用 / 非法入参）。
     * 原 Kotlin `CryptoFingerprint.indexOf` 是朴素 O(n*m) 逐字节比较，Rust 版首字节预筛。
     */
    fun findBytes(haystack: ByteArray, needle: ByteArray, from: Int): Int? {
        if (!loaded || needle.isEmpty() || from < 0 || from > haystack.size) return null
        val v = runCatching { nativeFindBytes(haystack, needle, from) }.getOrNull() ?: return null
        return if (v == -2) null else v
    }

    /**
     * 首个不同字节的相对偏移：`-1` = 完全相同或越界（调用方当 null）；`null` = 走 Kotlin 实现。
     */
    fun firstDiff(a: ByteArray, ao: Long, b: ByteArray, bo: Long, size: Long): Long? {
        if (!loaded || ao < 0L || bo < 0L || size <= 0L) return null
        val v = runCatching { nativeFirstDiff(a, b, ao, bo, size) }.getOrNull() ?: return null
        return if (v == -2L) null else v
    }

    /** 逐字节 XOR 还原（key 为空即拷贝）；`null` = 走 Kotlin 实现。 */
    fun xorApply(data: ByteArray, offset: Int, size: Int, key: ByteArray): ByteArray? {
        if (!loaded || size <= 0 || offset < 0) return null
        if (offset.toLong() + size > data.size) return null
        return runCatching { nativeXorApply(data, offset, size, key) }.getOrNull()
    }

    /**
     * 工具名纠错：返回前 [limit] 个候选（已按距离/名字排好序）。
     * 返回 `null` 表示走 Kotlin 实现；返回空列表表示「确实没有候选」。
     */
    fun suggestNames(query: String, known: Collection<String>, limit: Int): List<String>? {
        if (!loaded || known.isEmpty() || limit <= 0) return null
        if (hasSurrogate(query)) return null
        val sb = StringBuilder()
        for (k in known) {
            if (hasSurrogate(k) || k.indexOf(SEP) >= 0) return null
            if (sb.isNotEmpty()) sb.append(SEP)
            sb.append(k)
        }
        val out = runCatching { nativeSuggestNames(query, sb.toString(), limit) }.getOrNull() ?: return null
        if (out.isEmpty()) return emptyList()
        return out.split(SEP)
    }

    /**
     * 虚拟屏脚本 `{{name}}` 占位符替换。返回 `null` 走 Kotlin 实现。
     * 注意 Map 迭代顺序必须保持（Kotlin `LinkedHashMap` / `mapOf` 都是插入序）。
     */
    fun interpolate(raw: String, vars: Map<String, String>): String? {
        if (!loaded || vars.isEmpty()) return null
        if (!raw.contains("{{")) return raw
        if (hasSurrogate(raw)) return null
        val keys = StringBuilder()
        val values = StringBuilder()
        for ((k, v) in vars) {
            if (k.isEmpty() || hasSurrogate(k) || hasSurrogate(v)) return null
            if (k.indexOf(SEP) >= 0 || v.indexOf(SEP) >= 0) return null
            if (keys.isNotEmpty()) {
                keys.append(SEP)
                values.append(SEP)
            }
            keys.append(k)
            values.append(v)
        }
        return runCatching { nativeInterpolate(raw, keys.toString(), values.toString()) }.getOrNull()
    }

    /**
     * 日志尾部取最后一条包含关键字的行（忽略大小写），返回行下标：
     * `-1` = 没命中；`>= 0` = 命中；`null` = 走 Kotlin 实现。
     */
    fun pickHitIndex(lines: List<String>, keyword: String): Int? {
        if (!loaded || lines.isEmpty()) return null
        if (keyword.isEmpty() || keyword.indexOf('\n') >= 0 || hasSurrogate(keyword)) return null
        for (l in lines) if (l.indexOf('\n') >= 0) return null
        val joined = lines.joinToString("\n")
        val idx = runCatching { nativePickHit(joined, keyword) }.getOrNull() ?: return null
        return if (idx == -2) null else idx
    }

    /** 周期脚本一轮结束后的走向；`null` = 走 Kotlin 实现。 */
    fun nextRound(
        roundOk: Boolean,
        round: Int,
        maxRounds: Int,
        keepGoing: Boolean,
    ): VirtualDisplayScript.RoundPlan? {
        if (!loaded || roundPlans.size != 4) return null
        val idx = runCatching { nativeNextRound(roundOk, round, maxRounds, keepGoing) }.getOrNull()
            ?: return null
        if (idx !in 0..3) return null
        return roundPlans[idx]
    }

    /**
     * 字节 → 小写十六进制串（`HexCodec.hex`）。`null` = 走 Kotlin 实现（库不可用 / 空输入）。
     * 1 MiB 输入约 1.5 ms（≈1.3 GiB/s 输出）。
     */
    fun hexEncode(bytes: ByteArray): String? {
        if (!loaded || bytes.isEmpty()) return null
        return runCatching { nativeHexEncode(bytes) }.getOrNull()
    }

    /**
     * 十六进制串 → 字节（`HexCodec.bytes`）。
     * `null` = 本层不处理（库不可用 / 空串 / 含非 ASCII 字符 —— Kotlin 的 `Character.digit`
     * 会把 Unicode 数字也算 0..15，这种边角交给 fallback 保证行为一致）；
     * 空数组 = 输入无效（对应 `HexCodec.bytes` 的 `null`）；非空 = 解码结果。
     */
    fun hexDecode(text: String): ByteArray? {
        if (!loaded || text.isEmpty()) return null
        return runCatching { nativeHexDecode(text) }.getOrNull()
    }

    /**
     * 字节 → 大写、空格分隔十六进制串（`PatchByteUtils.hexBytes`：`"%02X"` 空格拼接）。
     * `null` = 走 Kotlin 实现（库不可用 / 异常）；空数组返回空串。
     * 1 MiB 输入约 1.75 ms（1.7 GiB/s 输出），原来是每字节一次 `String.format`。
     */
    fun hexBytesSpaced(bytes: ByteArray): String? {
        if (!loaded) return null
        return runCatching { nativeHexBytes(bytes) }.getOrNull()
    }

    /**
     * 字符串解密单字节候选排序（`StringDecryptor.recover` 的 1280 个候选）。
     * 返回扁平 `[algo, key, ...]`（algo: 0 xor / 1 add / 2 sub / 3 rol / 4 ror），
     * 已过滤 `textualRatio >= 0.70 && printableRatio >= 0.75` 并按 (textual, printable)
     * 降序稳定排序 —— 与 Kotlin 的 `compareByDescending{textual}.thenByDescending{printable}`
     * 等价（稳定排序 + 同一 sweep 顺序）；空数组 = 没有候选通过闸门。
     * `null` = 走 Kotlin 全量实现（库不可用 / 异常）。
     */
    fun strDecryptRank(data: ByteArray): IntArray? {
        if (!loaded || data.isEmpty()) return null
        return runCatching { nativeStrDecryptRank(data) }.getOrNull()
    }

    /**
     * 差异区间（`PatchByteUtils.byteDiffRanges`）：扁平 `[start, end, ...]`（半开区间）。
     * 空数组 = 完全相同；`null` = 走 Kotlin 实现。
     */
    fun diffRanges(a: ByteArray, b: ByteArray): IntArray? {
        if (!loaded) return null
        return runCatching { nativeDiffRanges(a, b) }.getOrNull()
    }

    /**
     * 多关键字出现次数统计（`GuardSignatures.scanBytes` 的 countOf 批量版）。
     *
     * 每个 needle 按 ISO-8859-1 单字节编码（= Kotlin `String(bytes, ISO_8859_1)` 里与字节一一对应的字符），
     * 以 0x00 分隔拼成一个 blob 一次传入：32 MiB 输入 × 36 个特征一次遍历（原实现先造一份
     * 32 MiB 的 String，再对每个 needle 整段 `indexOf`）。与 `countOf` 同语义：不重叠、上限 999。
     *
     * `null` = 走 Kotlin 实现（库不可用 / 异常 / needle 含 NUL 或 >0xFF 的字符）。
     */
    fun countNeedles(data: ByteArray, needles: List<String>): IntArray? {
        if (!loaded || data.isEmpty() || needles.isEmpty()) return null
        var size = 0
        for (n in needles) {
            for (c in n) {
                if (c.code == 0 || c.code > 0xFF) return null
            }
            size += n.length + 1
        }
        val blob = ByteArray(size)
        var p = 0
        for (n in needles) {
            for (c in n) {
                blob[p++] = c.code.toByte()
            }
            p++ // 0x00 分隔
        }
        return runCatching { nativeCountNeedles(data, blob, needles.size) }.getOrNull()
    }

    /**
     * JSON 校验 + 美化（`EditorTextOps.formatJson` 里的 JsonPretty）。
     *
     * `null` = 走 Kotlin 实现（库不可用 / 异常 / 非 BMP 或含 NUL 的输入 / 非法 JSON）。
     * 非法 JSON 在 Kotlin 实现里同样返回 null，所以统一回落没有语义差异；含 Unicode 数字的
     * 畸形输入 Rust 路径按严格 JSON 拒绝（回落后的原实现会放过，结果仍只是多一次原解析）。
     */
    fun formatJson(text: String): String? {
        if (!loaded || text.isEmpty() || hasSurrogate(text) || text.indexOf('\u0000') >= 0) return null
        return runCatching { nativeFormatJson(text) }.getOrNull()
    }

    /**
     * hex dump 文本（`core/HexDump.text`，原 `AnalysisWorkspace.hexDumpBytes`）。
     * 空数组返回空串；`null` = 走 Kotlin 实现（库不可用 / 异常）。
     */
    fun hexdump(bytes: ByteArray, base: Long = 0L): String? {
        if (!loaded) return null
        if (bytes.isEmpty()) return ""
        return runCatching { nativeHexdump(bytes, base) }.getOrNull()
    }

    /**
     * 编辑器行级差异标记（[EditorDiffMarks.diff]）。返回扁平 `[行号(1-based), 标记]` 对
     * （标记 0=新增 1=修改 2=删除，行号升序）；`null` = 走 Kotlin 实现（库不可用 / 异常 /
     * 非 BMP 输入 / 行数超过 `maxLines`）。行数超限在原实现里同样不画标记，回落无语义差异。
     */
    fun lineDiff(oldText: String, newText: String, maxLines: Int): IntArray? {
        if (!loaded || maxLines <= 0) return null
        if (hasSurrogate(oldText) || hasSurrogate(newText)) return null
        return runCatching { nativeLineDiff(oldText, newText, maxLines) }.getOrNull()
    }
}
