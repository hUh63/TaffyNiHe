package com.soreverse.mcp.engine

import com.soreverse.mcp.core.RustCore
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.math.min

class ElfParser(private val data: ByteArray) {
    fun parse(): ElfFile {
        require(data.size >= 16 && data[0] == 0x7f.toByte() && data[1] == 'E'.code.toByte() && data[2] == 'L'.code.toByte() && data[3] == 'F'.code.toByte()) {
            "Not an ELF file"
        }
        val bits = if (data[4].toInt() == 2) 64 else 32
        val little = data[5].toInt() != 2
        val r = Reader(data, little)
        val type = r.u16(16)
        val machine = r.u16(18)
        val entry = if (bits == 64) r.u64(24) else r.u32(24)
        val phoff = if (bits == 64) r.u64(32) else r.u32(28)
        val shoff = if (bits == 64) r.u64(40) else r.u32(32)
        val phentsize = r.u16(if (bits == 64) 54 else 42)
        val phnum = r.u16(if (bits == 64) 56 else 44)
        val shentsize = if (bits == 64) r.u16(58) else r.u16(46)
        val shnum = if (bits == 64) r.u16(60) else r.u16(48)
        val shstrndx = if (bits == 64) r.u16(62) else r.u16(50)

        // 程序头：段账本、W+X 判定、PT_DYNAMIC 定位、PT_LOAD 地址布局全依赖它。
        // 此前只有 LIEF 后端会填 ElfFile.programHeaders，纯 Kotlin 解析路径（无 native
        // 可用、或查看未支持的架构时）恒为空 → 依赖它的结论会静默退化成「无数据」。
        // e_phentsize/e_phnum 是文件里的裸值，按合法宽度与合理条数夹住，防畸形文件把循环撑爆。
        val pHdrStride = if (phentsize in 32..256) phentsize else if (bits == 64) 56 else 32
        val phLimit = phnum.coerceIn(0, 4096)
        val programHeaders = (0 until phLimit).mapNotNull { idx ->
            val off = (phoff + idx.toLong() * pHdrStride).toInt()
            if (off < 0 || off + pHdrStride > data.size) return@mapNotNull null
            ProgramHeaderInfo(
                type = r.u32(off),
                flags = if (bits == 64) r.u32(off + 4) else r.u32(off + 24),
                offset = if (bits == 64) r.u64(off + 8) else r.u32(off + 4),
                vaddr = if (bits == 64) r.u64(off + 16) else r.u32(off + 8),
                paddr = if (bits == 64) r.u64(off + 24) else r.u32(off + 12),
                filesz = if (bits == 64) r.u64(off + 32) else r.u32(off + 16),
                memsz = if (bits == 64) r.u64(off + 40) else r.u32(off + 20),
                align = if (bits == 64) r.u64(off + 48) else r.u32(off + 28),
            )
        }

        val rawSections = (0 until shnum).map { idx ->
            val off = (shoff + idx.toLong() * shentsize).toInt()
            RawSection(
                nameOffset = r.u32(off).toInt(),
                type = r.u32(off + 4),
                flags = if (bits == 64) r.u64(off + 8) else r.u32(off + 8),
                addr = if (bits == 64) r.u64(off + 16) else r.u32(off + 12),
                offset = if (bits == 64) r.u64(off + 24) else r.u32(off + 16),
                size = if (bits == 64) r.u64(off + 32) else r.u32(off + 20),
                link = if (bits == 64) r.u32(off + 40).toInt() else r.u32(off + 24).toInt(),
                info = if (bits == 64) r.u32(off + 44).toInt() else r.u32(off + 28).toInt(),
                addralign = if (bits == 64) r.u64(off + 48) else r.u32(off + 32),
                entsize = if (bits == 64) r.u64(off + 56) else r.u32(off + 36),
            )
        }
        val shstr = rawSections.getOrNull(shstrndx)?.bytes(data) ?: ByteArray(0)
        val sections = rawSections.map {
            SectionInfo(
                name = cstr(shstr, it.nameOffset),
                type = it.type,
                flags = it.flags,
                addr = it.addr,
                offset = it.offset,
                size = it.size,
                link = it.link,
                info = it.info,
                addralign = it.addralign,
                entsize = it.entsize,
            )
        }
        val symbols = mutableListOf<SymbolInfo>()
        val dynSymbols = mutableListOf<SymbolInfo>()
        // 原始下标保真：重定位的 symIndex 指向**未被过滤**的符号表条目。ELF 的
        // .dynsym[0] 一定是空名符号，一旦按「名字为空就跳过」来收集，列表整体前移
        // 一格，所有重定位的符号名都会错位（实测 libandroidx.graphics.path.so：
        // .rela.dyn 里每条 R_AARCH64_RELATIVE 都被标成 __cxa_finalize，
        // .rela.plt 里 free 被标成 JNI_OnLoad）。这两个表按原始下标存，不参与展示。
        val rawSymbols = ArrayList<SymbolInfo?>()
        val rawDynSymbols = ArrayList<SymbolInfo?>()
        for ((index, sec) in sections.withIndex()) {
            if (sec.type != 2L && sec.type != 11L) continue
            val strtab = sections.getOrNull(sec.link)?.let { sectionBytes(it) } ?: ByteArray(0)
            // 上限：伪造 entsize=1 + size=0x7FFFFFFF 会让循环跑 21 亿次（CPU 占满、不抛异常）
            val count = if (sec.entsize > 0) {
                val bySize = sec.size / sec.entsize
                val byFile = data.size.toLong() / sec.entsize
                bySize.coerceAtMost(byFile).coerceAtMost(1_000_000L).toInt().coerceAtLeast(0)
            } else 0
            val dest = if (sec.type == 11L) dynSymbols else symbols
            val raw = if (sec.type == 11L) rawDynSymbols else rawSymbols
            for (i in 0 until count) {
                val off = (sec.offset + i * sec.entsize).toInt()
                if (off < 0 || off >= data.size) continue
                val nameOffset: Int
                val info: Int
                val other: Int
                val shndx: Int
                val value: Long
                val size: Long
                if (bits == 64) {
                    nameOffset = r.u32(off).toInt()
                    info = r.u8(off + 4)
                    other = r.u8(off + 5)
                    shndx = r.u16(off + 6)
                    value = r.u64(off + 8)
                    size = r.u64(off + 16)
                } else {
                    nameOffset = r.u32(off).toInt()
                    value = r.u32(off + 4)
                    size = r.u32(off + 8)
                    info = r.u8(off + 12)
                    other = r.u8(off + 13)
                    shndx = r.u16(off + 14)
                }
                val name = cstr(strtab, nameOffset)
                val bind = when (info ushr 4) { 0 -> "LOCAL"; 1 -> "GLOBAL"; 2 -> "WEAK"; else -> "OTHER" }
                val typ = when (info and 0xf) { 0 -> "NOTYPE"; 1 -> "OBJECT"; 2 -> "FUNC"; 6 -> "TLS"; else -> "OTHER" }
                val vis = when (other and 0x3) { 0 -> "DEFAULT"; 1 -> "INTERNAL"; 2 -> "HIDDEN"; 3 -> "PROTECTED"; else -> "DEFAULT" }
                val sym = SymbolInfo(name, bind, typ, vis, shndx, value, size, shndx == 0, bind != "LOCAL" && shndx != 0)
                while (raw.size <= i) raw.add(null)
                raw[i] = sym
                if (name.isEmpty()) continue
                dest += sym
            }
        }
        val relocs = mutableListOf<RelocInfo>()
        // 重定位的 section 语义 = 它**作用于**哪个节（与 native LIEF 的 reloc.section() 一致），
        // 不是它来自哪张重定位表。概览里的 PLT 桩计数只认 contains("plt")，两条路径必须同语义。
        fun sectionOfVa(va: Long): String {
            if (va <= 0) return ""
            for (sec in sections) {
                if (sec.addr > 0 && va >= sec.addr && va - sec.addr < sec.size) return sec.name
            }
            return ""
        }
        for (sec in sections) {
            if (sec.type != 9L && sec.type != 4L) continue
            val symtab = if (sec.link in sections.indices) {
                val linked = sections[sec.link]
                if (linked.type == 11L) rawDynSymbols else rawSymbols
            } else rawSymbols + rawDynSymbols
            // 上限：伪造 entsize=1 + size=0x7FFFFFFF 会让循环跑 21 亿次（CPU 占满、不抛异常）
            val count = if (sec.entsize > 0) {
                val bySize = sec.size / sec.entsize
                val byFile = data.size.toLong() / sec.entsize
                bySize.coerceAtMost(byFile).coerceAtMost(1_000_000L).toInt().coerceAtLeast(0)
            } else 0
            for (i in 0 until count) {
                val off = (sec.offset + i * sec.entsize).toInt()
                val relocOffset: Long
                val info: Long
                val addend: Long
                if (bits == 64) {
                    relocOffset = r.u64(off)
                    info = r.u64(off + 8)
                    addend = if (sec.type == 4L) r.s64(off + 16) else 0L
                } else {
                    relocOffset = r.u32(off)
                    info = r.u32(off + 4)
                    addend = if (sec.type == 4L) r.s32(off + 8).toLong() else 0L
                }
                val symIndex = if (bits == 64) (info ushr 32).toInt() else (info ushr 8).toInt()
                val relocType = if (bits == 64) info and 0xffffffffL else info and 0xff
                relocs += RelocInfo(
                    sectionOfVa(relocOffset).ifEmpty { sec.name },
                    relocOffset,
                    relocType,
                    symtab.getOrNull(symIndex)?.name.orEmpty(),
                    addend,
                )
            }
        }
        val strings = mutableListOf<StringInfo>()
        for (sec in sections) {
            if (sec.name !in setOf(".rodata", ".strtab", ".dynstr")) continue
            extractStrings(sectionBytes(sec), sec.offset, sec.name, strings)
        }
        val dynamicEntries = parseDynamicEntries(r, bits, programHeaders, sections)
        return ElfFile(
            data,
            bits,
            little,
            type,
            machine,
            entry,
            sections,
            symbols,
            dynSymbols,
            relocs,
            strings,
            programHeaders = programHeaders,
            dynamicEntries = dynamicEntries,
            symbolVersions = ElfGnuVersions.parse(data, sections),
        )
    }

    /**
     * PT_DYNAMIC 优先、SHT_DYNAMIC 兜底，读到 DT_NULL 或区间结束为止。
     *
     * 这段是 DT_NEEDED / DT_FLAGS / DT_SONAME 等审计结论的唯一来源：没有它，
     * 「依赖库」「BIND_NOW」「RELRO 是否真的生效」都只能靠猜。区间按文件长度夹住，
     * 防伪造 p_filesz 把读取推出数组外。
     */
    private fun parseDynamicEntries(
        r: Reader,
        bits: Int,
        programHeaders: List<ProgramHeaderInfo>,
        sections: List<SectionInfo>,
    ): List<DynamicEntryInfo> {
        val dynamicPhdr = programHeaders.firstOrNull { it.type == 2L }
        val dynamicSection = sections.firstOrNull { it.type == 6L }
        val offset = dynamicPhdr?.offset ?: dynamicSection?.offset
        val size = dynamicPhdr?.filesz ?: dynamicSection?.size
        if (offset == null || size == null || offset < 0 || size <= 0) return emptyList()
        val entrySize = if (bits == 64) 16 else 8
        val start = offset.coerceIn(0L, data.size.toLong()).toInt()
        val end = min(data.size.toLong(), offset + size).toInt()
        val out = mutableListOf<DynamicEntryInfo>()
        var off = start
        while (off + entrySize <= end) {
            val tag = if (bits == 64) r.s64(off) else r.s32(off).toLong()
            val value = if (bits == 64) r.u64(off + 8) else r.u32(off + 4)
            out += DynamicEntryInfo(tag, value)
            if (tag == 0L) break
            off += entrySize
        }
        return out
    }

    private fun sectionBytes(section: SectionInfo): ByteArray {
        if (section.offset < 0 || section.size <= 0) return ByteArray(0)
        val start = section.offset.coerceIn(0L, data.size.toLong()).toInt()
        // 两点：①size 可能大于 Int.MAX_VALUE（u64 读出来的），先按文件长度夹住；
        // ②即便夹过，start + size 仍能溢出 Int 回绕成负数（start=1000, size=0x7FFFFF00 即可），
        // 那时 copyOfRange(start, 负数) 直接抛 IllegalArgumentException —— 畸形 sh_size 就能崩。
        val sizeCap = section.size.coerceAtMost(data.size.toLong())
        val end = min(data.size.toLong(), start.toLong() + sizeCap).toInt()
        return if (end > start) data.copyOfRange(start, end) else ByteArray(0)
    }

    private fun extractStrings(bytes: ByteArray, base: Long, section: String, out: MutableList<StringInfo>) {
        // Rust 路径：NUL 分段 + 严格 UTF-8 校验一次完成；不可用回退原循环。
        val rustScan = RustCore.scanUtf8Strings(bytes, 0, bytes.size, 4)
        if (rustScan != null) {
            var k = 0
            while (k + 1 < rustScan.size) {
                val s = rustScan[k]
                emitStringCandidate(bytes, s, s + rustScan[k + 1], base, section, out, knownUtf8 = true)
                k += 2
            }
            return
        }
        var start = 0
        var i = 0
        while (i <= bytes.size) {
            if (i == bytes.size || bytes[i] == 0.toByte()) {
                emitStringCandidate(bytes, start, i, base, section, out)
                start = i + 1
            }
            i++
        }
    }

    private fun emitStringCandidate(
        bytes: ByteArray, start: Int, end: Int, base: Long, section: String, out: MutableList<StringInfo>,
        knownUtf8: Boolean = false,
    ) {
        if (end - start < 4) return
        val size = end - start
        // Rust 路径已做过严格 UTF-8 校验：直接按偏移解码，免 copyOfRange + 新建 CharsetDecoder（一 SO 上万个字符串）
        val text = if (knownUtf8) String(bytes, start, size, Charsets.UTF_8) else runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes.copyOfRange(start, end)))
                .toString()
        }.getOrNull() ?: return
        val clean = text.takeWhile { it == '\t' || it == '\n' || it == '\r' || !it.isISOControl() }.trimEnd()
        if (clean.length < 2) return
        val useful = clean.any { it.isLetterOrDigit() || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
        val mostlyText = clean.count { it == '\t' || it == '\n' || it == '\r' || !it.isISOControl() } >= clean.length
        if (useful && mostlyText) {
            out += StringInfo(base + start, clean.take(1024), size, section)
        }
    }

    private fun cstr(bytes: ByteArray, offset: Int): String {
        if (offset < 0 || offset >= bytes.size) return ""
        var end = offset
        while (end < bytes.size && bytes[end] != 0.toByte()) end++
        return bytes.copyOfRange(offset, end).toString(Charsets.UTF_8)
    }

    private data class RawSection(
        val nameOffset: Int,
        val type: Long,
        val flags: Long,
        val addr: Long,
        val offset: Long,
        val size: Long,
        val link: Int,
        val info: Int,
        val addralign: Long,
        val entsize: Long,
    ) {
        fun bytes(data: ByteArray): ByteArray {
            // 与 sectionBytes 同款：offset/size 都是 u64，start + size 必须走 Long，否则回绕成负数崩溃
            if (offset < 0 || size <= 0) return ByteArray(0)
            val start = offset.coerceIn(0L, data.size.toLong()).toInt()
            val end = min(data.size.toLong(), start.toLong() + size.coerceAtMost(data.size.toLong())).toInt()
            return if (end > start) data.copyOfRange(start, end) else ByteArray(0)
        }
    }

    /** 零分配整数读取：旧实现每读一个字段就 new 一个 HeapByteBuffer（10 万符号 × 6 次 = 十万级短命对象）。 */
    private class Reader(private val bytes: ByteArray, private val little: Boolean) {
        /** 越界检查：畸形 ELF 的 sh_offset/size 会把读取推到文件外，旧实现直接 IndexOutOfBounds。 */
        private fun has(o: Int, n: Int): Boolean = o >= 0 && n >= 0 && o <= bytes.size - n
        private fun b(o: Int): Int = bytes[o].toInt() and 0xff

        fun u8(o: Int): Int = if (has(o, 1)) b(o) else 0
        fun u16(o: Int): Int = if (!has(o, 2)) 0 else {
            val b0 = b(o); val b1 = b(o + 1)
            if (little) b0 or (b1 shl 8) else (b0 shl 8) or b1
        }
        /** o 处 4 字节，调用方已保证 has(o, 4)。 */
        private fun raw32(o: Int): Int = if (little)
            b(o) or (b(o + 1) shl 8) or (b(o + 2) shl 16) or (b(o + 3) shl 24)
        else
            (b(o) shl 24) or (b(o + 1) shl 16) or (b(o + 2) shl 8) or b(o + 3)
        fun u32(o: Int): Long = if (has(o, 4)) raw32(o).toLong() and 0xffffffffL else 0L
        fun s32(o: Int): Int = if (has(o, 4)) raw32(o) else 0
        fun u64(o: Int): Long = if (!has(o, 8)) 0L else {
            val lo = raw32(if (little) o else o + 4).toLong() and 0xffffffffL
            val hi = raw32(if (little) o + 4 else o).toLong() and 0xffffffffL
            (hi shl 32) or lo
        }
        fun s64(o: Int): Long = u64(o)
    }
}
