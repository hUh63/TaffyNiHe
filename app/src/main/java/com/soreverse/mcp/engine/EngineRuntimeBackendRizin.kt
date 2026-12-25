package com.soreverse.mcp.engine

import com.soreverse.mcp.core.MemoryPressure
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.RzCmdKind
import com.soreverse.mcp.core.RustCore
import com.soreverse.mcp.core.classifyRzCommand
import com.soreverse.mcp.core.err
import com.soreverse.mcp.core.ok
import com.soreverse.mcp.nativecore.NativeEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 字节内容变了之后必须调用一次（hex / 汇编 / 符号补丁、undo / redo / rollback / append）。
 *
 * 两件事都要做，少一件就会看到「补丁打了但反汇编没变」：
 * ① 清 Kotlin 侧命令缓存 —— key 里的内容指纹只取首尾各 2KB，**中间等长补丁改不动它**；
 * ② 丢掉 native 侧共享 RzCore —— 它 cache 着从临时文件 load 的旧字节，重建才会重新读。
 *
 * 旧 .so 没有 rzReleaseShared 符号时走 runCatching 静默降级（只影响 arm64 快速包）。
 */
internal fun invalidateRizinAfterEdit() = releaseRizinSharedAnalysis()

/**
 * 释放 native 共享 RzCore 与只读缓存（关闭工作区 / 清缓存 / 引擎关闭时调用）。
 * 共享 core 把整份 SO 的解析结果 + 分析数据库常驻内存（6.7MB 的 SO 可达数十 MB），
 * 不主动释放就会一直挂到下一个不同文件为止。
 */
internal fun releaseRizinSharedAnalysis() {
    RzCmdCache.clear()
    RzQueryCache.clear()
    runCatching { NativeEngine.active().releaseSharedAnalysis() }
}

internal fun EngineRuntime.rzAnalyze(workspaceId: String, editSessionId: String = ""): JSONObject = guarded {
    RzCmdCache.clear()
    RzQueryCache.clear()
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val result = NativeEngine.active().analyze(bytes, elf.architecture)
    ok(JSONObject(result).put("workspaceId", workspaceId).put("architecture", elf.architecture))
}

internal fun EngineRuntime.rzFunctions(workspaceId: String, editSessionId: String = "", limit: Int = SettingsStore(context).defaultLimit, cursor: String = ""): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val result = nativeFunctionsRaw(bytes, elf.architecture)
    val arr = runCatching { JSONArray(result) }.getOrNull()
    if (arr != null && arr.length() > 0) {
        val wsName = workspaces[workspaceId]?.source?.name ?: "lib.so"
        val list = (0 until arr.length()).map {
            val item = arr.getJSONObject(it)
            val name = item.optString("name")
            val start = item.optLong("addr") and -2L
            item.put("locator", "so_function:$wsName!$name@${hex(start)}")
                .put("startAddr", hex(start))
                .put("endAddr", hex(start + item.optLong("size")))
                .put("kind", rizinFunctionKind(elf, item))
        }
        return@guarded page("functions", list, limit, cursor).put("workspaceId", workspaceId).put("architecture", elf.architecture).put("source", "rizin")
    }
    val wsName = workspaces[workspaceId]?.source?.name ?: "lib.so"
    val fallback = (elf.symbols + elf.dynSymbols)
        .filter { it.type == "FUNC" && !it.imported }
        .map { JSONObject().put("locator", "so_function:$wsName!${it.name}@${hex(it.value and -2L)}").put("name", it.name).put("offset", it.value and -2L).put("addr", it.value and -2L).put("startAddr", hex(it.value and -2L)).put("endAddr", hex((it.value and -2L) + it.size)).put("size", it.size).put("calls", 0).put("kind", functionKind(elf, it)).put("source", "lief-dynsym-fallback") }
    val warning = if (arr == null) "Rizin function JSON could not be parsed; using LIEF exported FUNC symbols as fallback." else "Rizin returned no functions; using LIEF exported FUNC symbols as fallback."
    page("functions", fallback, limit, cursor).put("workspaceId", workspaceId).put("architecture", elf.architecture).put("source", "lief-dynsym-fallback").put("warning", warning)
}

internal fun EngineRuntime.rzCfg(workspaceId: String, editSessionId: String, locator: String): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val name = LocatorParser.target(locator, "so_function")
    val sym = (elf.symbols + elf.dynSymbols).firstOrNull { it.name == name }
    val funcVa = resolveCodeAddress(bytes, elf, locator) ?: return@guarded err("FUNCTION_NOT_FOUND", "Function or address could not be resolved", "locator", locator)
    validateCodeAddress(elf, funcVa, false)?.let { return@guarded it }
    val cfgKey = "cfg|" + elf.architecture + "|" + rzContentStamp(bytes) + "|" + funcVa
    val cachedCfg = RzQueryCache.get(cfgKey)
    val result = cachedCfg ?: NativeEngine.active().cfg(bytes, elf.architecture, funcVa)
    // error 结果不进缓存：`function_not_found` 往往只是「这个地址还没被分析」，跑过 aa/af
    // 之后同一地址就能出图；把失败结果缓存下来会让用户永远看不到那张图。
    if (cachedCfg == null && result.isNotEmpty() && !result.contains("\"error\"")) {
        RzQueryCache.put(cfgKey, result)
    }
    val payload = JSONObject(result).put("workspaceId", workspaceId).put("functionName", name).put("functionVa", hex(funcVa))
    normalizeCfgPayload(payload, elf)
    if (payload.has("error")) return@guarded err("RIZIN_CFG_FAILED", payload.optString("error", "Rizin CFG failed"), "locator", locator, "payload" to payload)
    ok(payload)
}

internal fun EngineRuntime.rzXrefs(workspaceId: String, editSessionId: String, locator: String, direction: String = "to"): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val name = LocatorParser.normalizeSymbol(LocatorParser.target(locator, if (locator.startsWith("so_function:")) "so_function" else "so_symbol"))
    val bareName = name.removePrefix("sym.imp.").removePrefix("sym.")
    val sym = (elf.symbols + elf.dynSymbols).firstOrNull {
        it.name == name || it.name == bareName || it.name == "sym.imp.$bareName" || it.name == "sym.$bareName"
    }
    val importHints = rizinImportStubHints(workspaceId, editSessionId, elf)
    val pltStubVa = importHints.entries.firstOrNull {
        it.value == bareName || it.value == name || "sym.imp.${it.value}" == name
    }?.key
    val atVa = LocatorParser.address(locator)
        ?: LocatorParser.hex(locator)
        ?: resolveCodeAddress(bytes, elf, locator)
        ?: sym?.value?.and(-2L)?.takeIf { it > 0 }
        ?: pltStubVa
        ?: return@guarded err("SYMBOL_NOT_FOUND", "Symbol not found and locator has no address or PLT fallback", "locator", locator)
    val xrefKey = "xref|" + elf.architecture + "|" + rzContentStamp(bytes) + "|" + atVa + "|" + direction
    val result = RzQueryCache.get(xrefKey)
        ?: NativeEngine.active().xrefs(bytes, elf.architecture, atVa, direction).also {
            if (it.isNotEmpty()) RzQueryCache.put(xrefKey, it)
        }
    val payload = JSONObject(result)
    val xrefs = payload.optJSONArray("xrefs") ?: JSONArray().also { payload.put("xrefs", it) }
    val seen = HashSet<String>()
    for (i in 0 until xrefs.length()) {
        val item = xrefs.getJSONObject(i)
        if (!item.has("sourceType")) item.put("sourceType", "direct")
        if (!item.has("type") || item.optString("type").isBlank()) item.put("type", "code")
        seen += "${item.optLong("from")}:${item.optLong("to")}:${item.optString("sourceType", item.optString("type"))}:${item.optString("direction")}"
    }
    val relocations = elf.relocations.filter {
        it.symbol == bareName || it.symbol == name || it.symbol == "sym.imp.$bareName" ||
            (LocatorParser.hex(locator) != null && it.offset == atVa) || it.offset == atVa
    }
    val gotSlots = relocations.map { it.offset }.toMutableSet()
    if (direction == "to" || direction == "both") {
        relocations.forEach { relocation ->
            val key = "${relocation.offset}:$atVa:relocation:incoming"
            if (seen.add(key)) {
                xrefs.put(
                    JSONObject()
                        .put("from", relocation.offset)
                        .put("to", atVa)
                        .put("type", "relocation")
                        .put("sourceType", "relocation")
                        .put("direction", "incoming")
                        .put("section", relocation.section)
                        .put("symbol", relocation.symbol)
                        .put("evidence", "${relocation.section} relocation maps ${hex(relocation.offset)} to $bareName"),
                )
            }
        }
        if (elf.architecture == "arm64") {
            val targets = (gotSlots + atVa + listOfNotNull(pltStubVa)).toSet()
            aarch64ComputedXrefs(bytes, elf, targets).forEach { item ->
                val key = "${item.optLong("from")}:${item.optLong("to")}:${item.optString("sourceType")}:incoming"
                if (seen.add(key)) xrefs.put(item)
                if (item.optString("sourceType") == "got") gotSlots += item.optLong("to")
            }
            // Direct BL/B to function body. BL to PLT stub is classified as plt_call.
            if (pltStubVa != null) {
                aarch64BranchXrefs(bytes, elf, setOf(pltStubVa)).forEach { item ->
                    item.put("to", atVa)
                    item.put("pltStub", hex(pltStubVa))
                    item.put("sourceType", "plt_call")
                    item.put("type", "plt_call")
                    item.put("evidence", "AArch64 BL to PLT stub ${hex(pltStubVa)} for $bareName")
                    val key = "${item.optLong("from")}:$atVa:plt_call:incoming"
                    if (seen.add(key)) xrefs.put(item)
                }
            }
            // Direct BL/B to the resolved target itself (non-PLT body / local function).
            aarch64BranchXrefs(bytes, elf, setOf(atVa)).forEach { item ->
                if (pltStubVa != null && item.optLong("to") == pltStubVa) return@forEach
                val key = "${item.optLong("from")}:${item.optLong("to")}:direct_call:incoming"
                if (seen.add(key)) xrefs.put(item)
            }
            // LDR from GOT then BLR Xn (indirect call through GOT).
            aarch64GotBlrXrefs(bytes, elf, gotSlots, atVa, bareName).forEach { item ->
                val key = "${item.optLong("from")}:${item.optLong("to")}:${item.optString("sourceType")}:incoming"
                if (seen.add(key)) xrefs.put(item)
            }
        }
    }
    val bySource = JSONObject()
    for (i in 0 until xrefs.length()) {
        val st = xrefs.getJSONObject(i).optString("sourceType", "direct")
        bySource.put(st, bySource.optInt(st, 0) + 1)
    }
    ok(
        payload
            .put("workspaceId", workspaceId)
            .put("symbolName", bareName)
            .put("direction", direction)
            .put("atVa", hex(atVa))
            .put("pltStubVa", pltStubVa?.let(::hex) ?: JSONObject.NULL)
            .put("resolvedVia", when {
                sym?.imported == true && sym.value == 0L -> "plt_stub"
                pltStubVa != null && atVa == pltStubVa -> "plt_stub"
                else -> "locator"
            })
            .put("relocationSlots", JSONArray(relocations.map { hex(it.offset) }))
            .put("sourceTypeCounts", bySource)
            .put("xrefCount", xrefs.length())
            .put("sourceTypeLegend", JSONObject()
                .put("direct", "Rizin analysis graph edge")
                .put("relocation", "ELF relocation slot")
                .put("got", "ADRP+LDR GOT load")
                .put("computed", "ADRP+ADD computed address")
                .put("direct_call", "direct BL/B to target")
                .put("plt_call", "BL to PLT stub of target")
                .put("got_call", "BLR through GOT slot of target")),
    )
}

private fun EngineRuntime.setOfNotNull(vararg values: Long?): Set<Long> = values.filterNotNull().toSet()

private fun EngineRuntime.aarch64ComputedXrefs(bytes: ByteArray, elf: ElfFile, targets: Set<Long>): List<JSONObject> {
    if (targets.isEmpty()) return emptyList()
    val found = ArrayList<JSONObject>()
    elf.sections.filter { it.flags and 0x4L != 0L && it.size >= 8 }.forEach { section ->
        val start = section.offset.toInt().coerceAtLeast(0)
        val end = (section.offset + section.size).coerceAtMost(bytes.size.toLong()).toInt()
        var offset = start
        while (offset + 8 <= end) {
            val adrp = littleEndianInt(bytes, offset)
            if (adrp and 0x9f000000.toInt() == 0x90000000.toInt()) {
                val register = adrp and 0x1f
                val imm21 = (((adrp ushr 5) and 0x7ffff) shl 2) or ((adrp ushr 29) and 0x3)
                val signed = if (imm21 and 0x100000 != 0) imm21 or -0x200000 else imm21
                val instructionVa = section.addr + (offset - start)
                val page = (instructionVa and -0x1000L) + (signed.toLong() shl 12)
                for (lookAhead in 1..4) {
                    val nextOffset = offset + lookAhead * 4
                    if (nextOffset + 4 > end) break
                    val next = littleEndianInt(bytes, nextOffset)
                    val baseRegister = (next ushr 5) and 0x1f
                    if (baseRegister != register) continue
                    val addImmediate = next and 0x7f000000 == 0x11000000
                    val loadUnsigned = next and 0x3b000000 == 0x39000000 && next and 0x00400000 != 0
                    if (!addImmediate && !loadUnsigned) continue
                    val immediate = (next ushr 10) and 0xfff
                    val scale = if (addImmediate) if (next and 0x00400000 != 0) 4096L else 1L else 1L shl ((next ushr 30) and 0x3)
                    val target = page + immediate * scale
                    if (target !in targets) continue
                    val sourceType = if (loadUnsigned) "got" else "computed"
                    found += JSONObject()
                        .put("from", instructionVa)
                        .put("to", target)
                        .put("type", sourceType)
                        .put("sourceType", sourceType)
                        .put("direction", "incoming")
                        .put("pairAddress", hex(section.addr + (nextOffset - start)))
                        .put("evidence", "AArch64 ADRP + ${if (loadUnsigned) "LDR" else "ADD"} resolves to ${hex(target)}")
                }
            }
            offset += 4
        }
    }
    return found
}

/** Direct AArch64 BL/B (imm26) call/jump edges to exact targets (function body or PLT stub). */
private fun EngineRuntime.aarch64BranchXrefs(bytes: ByteArray, elf: ElfFile, targets: Set<Long>): List<JSONObject> {
    if (targets.isEmpty()) return emptyList()
    val found = ArrayList<JSONObject>()
    elf.sections.filter { it.flags and 0x4L != 0L && it.size >= 4 }.forEach { section ->
        val start = section.offset.toInt().coerceAtLeast(0)
        val end = (section.offset + section.size).coerceAtMost(bytes.size.toLong()).toInt() and -4
        var offset = start and -4
        while (offset + 4 <= end) {
            val insn = littleEndianInt(bytes, offset)
            val isBl = insn and 0xFC000000.toInt() == 0x94000000.toInt()
            val isB = insn and 0xFC000000.toInt() == 0x14000000.toInt()
            if (isBl || isB) {
                var imm = insn and 0x03FFFFFF
                if (imm and 0x02000000 != 0) imm = imm or -0x04000000
                val instructionVa = section.addr + (offset - start)
                val target = instructionVa + (imm.toLong() shl 2)
                if (target in targets) {
                    found += JSONObject()
                        .put("from", instructionVa)
                        .put("to", target)
                        .put("type", if (isBl) "call" else "branch")
                        .put("sourceType", "direct_call")
                        .put("direction", "incoming")
                        .put("evidence", "AArch64 ${if (isBl) "BL" else "B"} ${hex(instructionVa)} -> ${hex(target)}")
                }
            }
            offset += 4
        }
    }
    return found
}

/**
 * Recover call sites that load a GOT slot then BLR:
 * ADRP+LDR Xt, [Xn, #off] ... BLR Xt  where the GOT slot belongs to [gotSlots].
 */
private fun EngineRuntime.aarch64GotBlrXrefs(bytes: ByteArray, elf: ElfFile, gotSlots: Set<Long>, symbolVa: Long, symbolName: String): List<JSONObject> {
    if (gotSlots.isEmpty()) return emptyList()
    val found = ArrayList<JSONObject>()
    elf.sections.filter { it.flags and 0x4L != 0L && it.size >= 8 }.forEach { section ->
        val start = section.offset.toInt().coerceAtLeast(0)
        val end = (section.offset + section.size).coerceAtMost(bytes.size.toLong()).toInt()
        // Map: register -> (gotSlot, loadVa) recently materialised in a local window.
        val live = HashMap<Int, Pair<Long, Long>>()
        var offset = start and -4
        while (offset + 4 <= end) {
            val insn = littleEndianInt(bytes, offset)
            val instructionVa = section.addr + (offset - start)
            // Expire stale register tags after ~24 instructions.
            live.entries.removeAll { instructionVa - it.value.second > 0x60 }
            if (insn and 0x9f000000.toInt() == 0x90000000.toInt()) {
                val register = insn and 0x1f
                val imm21 = (((insn ushr 5) and 0x7ffff) shl 2) or ((insn ushr 29) and 0x3)
                val signed = if (imm21 and 0x100000 != 0) imm21 or -0x200000 else imm21
                val page = (instructionVa and -0x1000L) + (signed.toLong() shl 12)
                for (lookAhead in 1..4) {
                    val nextOffset = offset + lookAhead * 4
                    if (nextOffset + 4 > end) break
                    val next = littleEndianInt(bytes, nextOffset)
                    val baseRegister = (next ushr 5) and 0x1f
                    if (baseRegister != register) continue
                    val loadUnsigned = next and 0x3b000000 == 0x39000000 && next and 0x00400000 != 0
                    if (!loadUnsigned) continue
                    val dest = next and 0x1f
                    val immediate = (next ushr 10) and 0xfff
                    val scale = 1L shl ((next ushr 30) and 0x3)
                    val target = page + immediate * scale
                    if (target in gotSlots) {
                        live[dest] = target to (section.addr + (nextOffset - start))
                    }
                }
            }
            // BLR Xn
            if (insn and 0xFFFFFC1F.toInt() == 0xD63F0000.toInt()) {
                val rn = (insn ushr 5) and 0x1f
                val hit = live[rn]
                if (hit != null) {
                    found += JSONObject()
                        .put("from", instructionVa)
                        .put("to", symbolVa)
                        .put("type", "got_call")
                        .put("sourceType", "got_call")
                        .put("direction", "incoming")
                        .put("gotSlot", hex(hit.first))
                        .put("pairAddress", hex(hit.second))
                        .put("evidence", "AArch64 LDR GOT ${hex(hit.first)} + BLR X$rn for $symbolName")
                }
            }
            // MOV Xd, Xm keeps tag if source tagged
            if (insn and 0xFFE0FFE0.toInt() == 0xAA0003E0.toInt()) {
                val rm = (insn ushr 16) and 0x1f
                val rd = insn and 0x1f
                live[rm]?.let { live[rd] = it }
            }
            offset += 4
        }
    }
    return found
}

internal fun EngineRuntime.rzSearchBytes(workspaceId: String, editSessionId: String, pattern: String, fromVa: Long = 0, toVa: Long = 0): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val result = NativeEngine.active().searchBytes(bytes, elf.architecture, pattern, fromVa, toVa)
    val payload = JSONObject(result).put("workspaceId", workspaceId).put("pattern", pattern).put("architecture", elf.architecture)
    val nativeHits = payload.optJSONArray("hits") ?: JSONArray()
    enrichRizinSearchHits(elf, nativeHits)
    if (nativeHits.length() > 0) return@guarded ok(payload.put("backend", "rizin"))
    if (!payload.has("error")) return@guarded ok(payload.put("backend", "rizin"))
    val fallbackHits = fallbackByteSearch(bytes, elf, pattern, fromVa, toVa)
    if (payload.has("error") && fallbackHits.length() == 0) return@guarded err("RIZIN_SEARCH_FAILED", payload.optString("error", "Rizin byte search failed"), "pattern", pattern, "payload" to payload)
    ok(JSONObject()
        .put("hits", fallbackHits)
        .put("workspaceId", workspaceId)
        .put("pattern", pattern)
        .put("architecture", elf.architecture)
        .put("backend", "file-fallback")
        .put("nativeHitCount", 0)
        .put("nativeError", payload.optString("error", "")))
}

internal fun EngineRuntime.rzScanCrypto(workspaceId: String, editSessionId: String = ""): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val result = NativeEngine.active().scanCrypto(bytes, elf.architecture)
    ok(JSONObject(result).put("workspaceId", workspaceId).put("architecture", elf.architecture))
}

internal fun EngineRuntime.rzEsilStep(workspaceId: String, editSessionId: String, locator: String, stepCount: Int = 1): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val name = LocatorParser.target(locator, "so_function")
    val sym = (elf.symbols + elf.dynSymbols).firstOrNull { it.name == name }
    val startVa = resolveCodeAddress(bytes, elf, locator) ?: return@guarded err("FUNCTION_NOT_FOUND", "Function or address could not be resolved", "locator", locator)
    val result = NativeEngine.active().esilStep(bytes, elf.architecture, startVa, stepCount.coerceIn(1, 1000))
    ok(JSONObject(result).put("workspaceId", workspaceId).put("functionName", name).put("startVa", hex(startVa)).put("stepCount", stepCount))
}

internal fun EngineRuntime.rzDiff(workspaceIdA: String, editSessionIdA: String, workspaceIdB: String, editSessionIdB: String): JSONObject = guarded {
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    val bytesA = dataFor(workspaceIdA, editSessionIdA)
    val bytesB = dataFor(workspaceIdB, editSessionIdB)
    if (maxOf(bytesA.size, bytesB.size) <= 1024 * 1024) {
        val ranges = PatchByteUtils.byteDiffRanges(bytesA, bytesB)
        return@guarded ok(JSONObject()
            .put("workspaceIdA", workspaceIdA)
            .put("workspaceIdB", workspaceIdB)
            .put("diffBackend", "fast-byte-diff")
            .put("diffRangeCount", ranges.length())
            .put("diffRanges", ranges)
            .put("sha256A", sha256(bytesA))
            .put("sha256B", sha256(bytesB)))
    }
    val result = NativeEngine.active().diff(bytesA, bytesB)
    ok(JSONObject(result).put("workspaceIdA", workspaceIdA).put("workspaceIdB", workspaceIdB).put("diffBackend", "rizin"))
}

/**
 * 只读命令结果缓存。
 *
 * 切页签、重进页面、点刷新都会重发同样的命令，而 native 每次 `rzCommand` 都要
 * 新建 RzCore 并跑一遍 `rz_core_analysis_all`（6.7MB 的 SO 要 3~10 秒）。
 * 命中缓存 = 0 成本。
 *
 * 失效靠两件事：① key 里带内容指纹（编辑后字节变 → 自动换 key）
 * ② 执行会改变分析状态的命令（aa/af/aac/ax…）时整个清空。
 */
private object RzCmdCache {
    private val map = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 16
    }

    fun get(key: String): String? = synchronized(map) { map[key] }

    fun put(key: String, value: String) {
        if (value.length > 1_500_000) return   // 单条超 1.5MB 不缓存，别吃内存
        synchronized(map) { map[key] = value }
    }

    fun clear() = synchronized(map) { map.clear() }
}

/**
 * 函数列表的 native 结果（JSON 数组字符串），按内容指纹缓存。
 *
 * 三个调用方（rzFunctions / rizinFunctions / rizinImportStubHints）以前各跑一次
 * 「新建 RzCore + rz_core_analysis_all」，而 rzXrefs 内部就会调 rizinImportStubHints ——
 * 一次交叉引用查询等于两遍全量分析（6.7 MB 的 SO 各 3~10 秒）。
 */
private fun nativeFunctionsRaw(bytes: ByteArray, arch: String): String {
    val key = "fn|" + arch + "|" + rzContentStamp(bytes)
    RzQueryCache.get(key)?.let { return it }
    val raw = NativeEngine.active().functions(bytes, arch)
    if (raw.isNotEmpty()) RzQueryCache.put(key, raw)
    return raw
}

/** 内容指纹：长度 + 首尾各 2KB。编辑后字节变化会换 key，无需手动失效。 */
private fun quickHash(b: ByteArray): Long {
    var h = -3750763034362895579L
    val n = b.size
    val k = if (n < 2048) n else 2048
    var i = 0
    while (i < k) { h = h xor (b[i].toLong() and 0xFF); h *= 1099511628211L; i++ }
    if (n > k) {
        i = n - k
        while (i < n) { h = h xor (b[i].toLong() and 0xFF); h *= 1099511628211L; i++ }
    }
    return h xor n.toLong()
}

internal fun EngineRuntime.rzCommand(
    workspaceId: String,
    editSessionId: String = "",
    command: String,
    unsafe: Boolean = false,
): JSONObject = guarded {
    // 写命令一律不缓存；只读命令按白名单缓存；陌生命令既不缓存也不清空（保守）。
    val kind = if (unsafe) RzCmdKind.MUTATING else classifyRzCommand(command)
    val mutating = kind == RzCmdKind.MUTATING
    val key = if (kind != RzCmdKind.READ_ONLY || command.length > 512) {
        ""
    } else {
        // key 必须带 workspaceId：内容指纹只取首尾各 2KB，两个只差中间代码段的同源 SO
        // （同一库的不同构建）首尾完全一样，不带 ws 会互相命中，B 的反汇编显示成 A 的。
        runCatching {
            "rzc|" + workspaceId + "|" + editSessionId + "|" +
                quickHash(dataFor(workspaceId, editSessionId)) + "|" + command
        }.getOrDefault("")
    }
    if (key.isNotEmpty()) {
        val cached = RzCmdCache.get(key)
        if (cached != null) {
            val hit = runCatching { JSONObject(cached) }.getOrNull()
            if (hit != null) return@guarded hit
        }
    }
    val res = rzCommandCore(workspaceId, editSessionId, command, unsafe)
    if (mutating) {
        RzCmdCache.clear()
        // aa/af/aac 这类命令会改变分析结果（函数边界、交叉引用），原来按旧分析缓存的函数列表/CFG 必须一起作废
        RzQueryCache.clear()
    }
    else if (key.isNotEmpty() && res.optBoolean("ok", true) && !res.has("error")) {
        runCatching { RzCmdCache.put(key, res.toString()) }
    }
    res
}

/**
 * 只读命令批处理：一次 native 调用跑完 [commands]，按段返回 `{"results":[{"command","text"}]}`。
 *
 * 适用场景是「预热分析 + 查询」必须落在**同一个**分析状态上（`aaa`+`avj`、`aac`+`agC`）。
 * 拆成两次 [rzCommand] 时，中间只要有一次字节变化或内存回收把共享 RzCore 丢掉，预热就白跑，
 * 查询静默返回空 —— 表现成「点了分析，结果还是空的」。拼成一条 `;` 命令串又分不清哪段失败。
 */
internal fun EngineRuntime.rzCommandBatch(
    workspaceId: String,
    editSessionId: String = "",
    commands: List<String>,
): JSONObject = guarded {
    if (commands.isEmpty()) return@guarded ok(JSONObject().put("results", JSONArray()))
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    // 批里只要有一段会改变分析结果，按旧分析缓存下来的函数列表 / CFG 就得整体作废
    if (commands.any { classifyRzCommand(it) == RzCmdKind.MUTATING }) {
        RzCmdCache.clear()
        RzQueryCache.clear()
    }
    val raw = NativeEngine.active().commandBatch(bytes, elf.architecture, commands.toTypedArray())
    val payload = runCatching { JSONObject(raw) }.getOrNull()
        ?: return@guarded err("RIZIN_COMMAND_FAILED", "Batch payload could not be parsed", "payload", raw)
    if (payload.has("error")) {
        return@guarded err(
            "RIZIN_COMMAND_FAILED",
            payload.optString("error", "Rizin batch failed"),
            "payload", payload,
            "commands" to JSONArray(commands),
        )
    }
    ok(payload.put("workspaceId", workspaceId).put("architecture", elf.architecture))
}

/** 批处理结果里第 [index] 段的文本；越界或结构不符返回空串。 */
internal fun JSONObject.batchText(index: Int): String =
    optJSONArray("results")?.optJSONObject(index)?.optString("text").orEmpty()

/**
 * 内存紧张时丢掉共享 RzCore（它常驻着一整份 SO 的解析结果，随时可重建）。
 * 第一次调用 rzCommand 时注册；重复注册幂等。
 */
private object RizinReclaimer {
    init {
        MemoryPressure.registerReclaimer("rizin-shared") { releaseRizinSharedAnalysis() }
    }

    fun ensure() = Unit
}

private fun EngineRuntime.rzCommandCore(workspaceId: String, editSessionId: String = "", command: String, unsafe: Boolean = false): JSONObject = guarded {
    RizinReclaimer.ensure()
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    if (!NativeEngine.active().available()) return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI")
    if (command.isBlank()) return@guarded err("INVALID_ARGUMENT", "command must not be blank", "command", command)
    // Rizin 的注解代码打印器（pdg/pdgo/pdgd/pdgx，issue #37）会解引用本网关不持有的
    // console context，native 侧已用 ConsoleContextScope 兜住但这里仍不该让它进来：
    // 拒绝比崩溃好，而且能告诉调用方改用什么。逐段检查是因为 rz_core_cmd_str 会按
    // ';' 与换行切段执行，只看整串开头会漏掉 `s 0x10; pdg`。
    annotatedPrintSegment(command)?.let { segment -> return@guarded decompilerPrintBlocked(command, segment) }
    // Align low-level axt/axtj with high-level analyze_xrefs / rizin_api xrefs enrichment.
    parseAxtCommand(command)?.let { (va, asJson) ->
        val enriched = rzXrefs(workspaceId, editSessionId, hex(va), "to")
        if (enriched.optBoolean("ok", false) || enriched.has("xrefs") || enriched.optJSONObject("data") != null) {
            val data = enriched.optJSONObject("data") ?: enriched
            val xrefs = data.optJSONArray("xrefs") ?: JSONArray()
            val text = if (asJson) {
                xrefs.toString()
            } else {
                buildString {
                    for (i in 0 until xrefs.length()) {
                        val x = xrefs.getJSONObject(i)
                        append(hex(x.optLong("from")))
                        append(' ')
                        append(x.optString("sourceType", x.optString("type", "ref")))
                        append(" -> ")
                        append(hex(x.optLong("to")))
                        val ev = x.optString("evidence")
                        if (ev.isNotBlank()) {
                            append("  ; ")
                            append(ev)
                        }
                        append('\n')
                    }
                    if (isEmpty()) append("[]\n")
                }
            }
            return@guarded ok(
                JSONObject()
                    .put("command", command)
                    .put("text", text)
                    .put("xrefs", xrefs)
                    .put("xrefCount", xrefs.length())
                    .put("atVa", hex(va))
                    .put("sourceTypeCounts", data.optJSONObject("sourceTypeCounts") ?: JSONObject())
                    .put("alignedWith", "rizin_api.xrefs / analyze_xrefs")
                    .put("workspaceId", workspaceId)
                    .put("editSessionId", editSessionId)
                    .put("architecture", elf.architecture)
                    .put("unsafe", unsafe)
                    .put("mode", "axt_enriched"),
            )
        }
    }
    val result = NativeEngine.active().command(bytes, elf.architecture, command, unsafe)
    val payload = JSONObject(result).put("workspaceId", workspaceId).put("editSessionId", editSessionId).put("architecture", elf.architecture).put("unsafe", unsafe).put("mode", if (unsafe) "rizin_raw_full" else "rizin_raw_readonly")
    if (payload.has("error")) return@guarded err("RIZIN_COMMAND_FAILED", payload.optString("error", "Rizin command failed"), "command", command, "payload" to payload)
    if (unsafe && payload.optBoolean("mutated", false)) {
        val patched = bytes.copyOf()
        val patches = payload.optJSONArray("patches") ?: JSONArray()
        for (i in 0 until patches.length()) {
            val patch = patches.getJSONObject(i)
            val offset = patch.getInt("offset")
            val patchBytes = hexToBytes(patch.getString("hex")) ?: return@guarded err("RIZIN_COMMAND_FAILED", "Native Rizin returned invalid patch bytes")
            if (offset < 0 || offset + patchBytes.size > patched.size) return@guarded err("RIZIN_COMMAND_FAILED", "Native Rizin patch range exceeds workspace bytes")
            System.arraycopy(patchBytes, 0, patched, offset, patchBytes.size)
        }
        val sessionId = "rizin-${UUID.randomUUID()}"
        workspace(workspaceId).edits[sessionId] = EditSession(sessionId, patched)
        payload.put("editSessionId", sessionId).put("sha256Before", sha256(bytes)).put("sha256After", sha256(patched)).put("patchCount", patches.length())
    }
    ok(payload)
}

/** Parse `axtj @ 0xVA`, `axt @VA`, `s 0xVA; axtj` style commands. */
private fun EngineRuntime.parseAxtCommand(command: String): Pair<Long, Boolean>? {
    val cmd = command.trim()
    val asJson = cmd.contains("axtj", ignoreCase = true)
    if (!cmd.contains("axt", ignoreCase = true)) return null
    // axtj @ 0x1c6f0  /  axt @1c6f0
    Regex("""(?i)axtj?\s*@\s*(0x[0-9a-fA-F]+|[0-9a-fA-F]+)""").find(cmd)?.groupValues?.getOrNull(1)?.let { LocatorParser.hex(it) }?.let {
        return it to asJson
    }
    // s 0x1c6f0; axtj  or  s 0x1c6f0\naxt
    Regex("""(?i)s\s+(0x[0-9a-fA-F]+|[0-9a-fA-F]+)\s*[;\n\r]+\s*axtj?""").find(cmd)?.groupValues?.getOrNull(1)?.let { LocatorParser.hex(it) }?.let {
        return it to asJson
    }
    return null
}

internal fun EngineRuntime.rzDecompile(workspaceId: String, editSessionId: String = "", locator: String = "", strict: Boolean = true): JSONObject = guarded {
    val bytes = dataFor(workspaceId, editSessionId)
    val elf = elfFor(workspaceId, editSessionId)
    val target = locator.ifBlank { hex(elf.entry) }
    val name = LocatorParser.target(target, "so_function")
    val va = resolveCodeAddress(bytes, elf, target) ?: return@guarded err("INVALID_ARGUMENT", "locator must resolve to a function or hex VA. 支持 so_function:xxx / 符号名 / 0xVA", "locator", locator)

    // 方案 B：当 Rizin/Ghidra 原生后端不可用时，降级为纯 Java(Arm64Disasm) 反汇编兜底，
    // 而不是直接报 RIZIN_UNAVAILABLE。这样在引擎缺失场景也能给出可读结果。
    if (!NativeEngine.active().available()) {
        val fallback = standaloneJavaPseudoDecompile(bytes, elf, va, name)
        if (fallback.optBoolean("ok", false)) return@guarded fallback
        // 兜底本身也失败（非 arm64 等），再转成标准错误。
        return@guarded err("RIZIN_UNAVAILABLE", "Rizin native backend not loaded for this ABI 且纯 Java 兜底不可用(${errMessage(fallback)})", "backend", "rizin-ghidra", "payload" to fallback)
    }

    val payload = JSONObject(NativeEngine.active().decompile(bytes, elf.architecture, va))
        .put("workspaceId", workspaceId)
        .put("addr", hex(va))
        .put("requestedBackend", "rizin-ghidra")
        .put("usesBuiltinPseudo", false)
    // native 侧拒绝把 NULL console context 交给注解打印器（issue #37），并在自己的字段里
    // 说明；没有拿到可用文本时，调用方需要知道是 console 而不是函数本身的问题。
    val printBlocked = payload.optJSONObject("printBlocked")
    if (printBlocked != null &&
        printBlocked.optBoolean("needsConsoleContext", false) &&
        payload.optString("pseudocode").isBlank()
    ) {
        val reason = printBlocked.optString("reason").ifBlank { "console context was unavailable" }
        // 塔菲的既有策略是「尽量给输出」：纯 Java 伪 C 不走 rizin，console 坏了也能用。
        if (strict) {
            val fallback = standaloneJavaPseudoDecompile(bytes, elf, va, name)
            if (fallback.optBoolean("ok", false)) return@guarded fallback
        }
        return@guarded decompilerPrintBlocked(
            "pdg @ ${hex(va)}",
            reason,
            "The decompiler console context was unavailable, so function ${hex(va)} was not rendered ($reason). " +
                "The engine is fine and other calls work; retry, or use disassembly instead.",
        ).also { result ->
            result.getJSONObject("error").getJSONObject("diagnostics")
                .put("addr", hex(va))
                .put("payload", payload)
        }
    }
    val decompErr = payload.optString("error")
    if ((decompErr == "DECOMPILER_UNAVAILABLE" || decompErr == "DECOMPILER_FAILED") && strict) {
        // Ghidra 反编译失败且 strict=true 时，同样降级为纯 Java 兜底（若可用），保证有输出。
        val fallback = standaloneJavaPseudoDecompile(bytes, elf, va, name)
        if (fallback.optBoolean("ok", false)) return@guarded fallback
        return@guarded err(decompErr, payload.optString("message"), "backend", "rizin-ghidra", "payload" to payload)
    }
    if (payload.has("error")) return@guarded ok(payload)
    ok(enrichDecompilePayload(payload, bytes, elf, va, name, target))
}

// 从 err JSONObject 提取错误消息（供 rzDecompile 兜底提示用）
private fun EngineRuntime.errMessage(fallback: JSONObject): String {
    val e = fallback.optJSONObject("error") ?: return "unknown"
    return e.optString("message").ifBlank { e.optString("code") }
}

private fun EngineRuntime.rizinFunctionKind(elf: ElfFile, item: JSONObject): String {
    val name = item.optString("name")
    val addr = item.optLong("addr", -1L)
    val section = if (addr >= 0) sectionFor(elf, addr) else null
    return when {
        section?.name == ".plt" || name.startsWith("sym.imp.") -> "plt_stub"
        item.optLong("size", 0L) in 1..4 && elf.architecture == "arm64" -> "export_thunk"
        else -> "real_function"
    }
}


private fun EngineRuntime.fallbackByteSearch(bytes: ByteArray, elf: ElfFile, pattern: String, fromVa: Long, toVa: Long): JSONArray {
    val parsed = parseHexPattern(pattern) ?: return JSONArray()
    val start = if (fromVa > 0) vaToOffset(elf, fromVa)?.toInt() ?: fromVa.toInt().coerceIn(0, bytes.size) else 0
    val end = if (toVa > 0) vaToOffset(elf, toVa)?.toInt() ?: toVa.toInt().coerceIn(0, bytes.size) else bytes.size
    val boundedStart = start.coerceIn(0, bytes.size)
    val boundedEnd = end.coerceIn(boundedStart, bytes.size)
    val hits = JSONArray()
    val maxHits = 5000
    // Rust 路径：pin 整份字节做掩码匹配（首字节预筛），返回命中偏移；不可用/异常时走下面的 Kotlin 循环
    val rustHits = RustCore.byteSearch(bytes, parsed.values, parsed.masks, boundedStart, boundedEnd, maxHits)
    if (rustHits != null) {
        for (pos in rustHits) {
            val va = offsetToVa(elf, pos.toLong())
            hits.put(JSONObject().put("fileOffset", hex(pos.toLong())).put("va", va?.let(::hex) ?: JSONObject.NULL).put("section", sectionForOffset(elf, pos.toLong())?.name ?: "").put("length", parsed.size))
        }
        return hits
    }
    var pos = boundedStart
    while (pos <= boundedEnd - parsed.size && hits.length() < maxHits) {
        if (parsed.matchesAt(bytes, pos)) {
            val va = offsetToVa(elf, pos.toLong())
            hits.put(JSONObject().put("fileOffset", hex(pos.toLong())).put("va", va?.let(::hex) ?: JSONObject.NULL).put("section", sectionForOffset(elf, pos.toLong())?.name ?: "").put("length", parsed.size))
            pos += parsed.size.coerceAtLeast(1)
        } else {
            pos++
        }
    }
    return hits
}
private class ParsedBytePattern(val values: ByteArray, val masks: ByteArray) {
    val size: Int get() = values.size

    fun matchesAt(bytes: ByteArray, pos: Int): Boolean {
        for (i in values.indices) {
            if ((bytes[pos + i].toInt() xor values[i].toInt()) and (masks[i].toInt() and 0xFF) != 0) {
                return false
            }
        }
        return true
    }
}

private fun parsePatternNibble(c: Char): Int? = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> null
}

/**
 * Kotlin-side fallback parser for `search_bytes` patterns. Mirrors the native
 * normalization in `rizin_core.cpp` (`normalizeBytePattern`: drop whitespace /
 * commas, `?` -> `.`) and then implements the full documented grammar
 * (README "pattern 语法"): compact/spaced hex, per-nibble `.` wildcards, and
 * the `bytes:mask` form. The native path hands the same normalized string to
 * rizin, so both paths now accept exactly the same syntax.
 */
private fun EngineRuntime.parseHexPattern(pattern: String): ParsedBytePattern? {
    val normalized = buildString(pattern.length) {
        for (c in pattern) {
            when {
                c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ',' -> {}
                c == '?' -> append('.')
                else -> append(c)
            }
        }
    }
    if (normalized.isEmpty()) return null
    val sep = normalized.indexOf(':')
    val hexPart = if (sep >= 0) normalized.substring(0, sep) else normalized
    val maskPart = if (sep >= 0) normalized.substring(sep + 1) else null
    if (hexPart.isEmpty()) return null
    if (hexPart.length % 2 != 0) return null
    if (maskPart != null && (maskPart.isEmpty() || maskPart.length != hexPart.length)) return null
    val count = hexPart.length / 2
    val values = ByteArray(count)
    val masks = ByteArray(count)
    for (i in 0 until count) {
        var value = 0
        var mask = 0
        for (j in 0..1) {
            val c = hexPart[i * 2 + j]
            val digit = if (c == '.') 0 else parsePatternNibble(c) ?: return null
            val nibbleMask = if (c == '.') 0 else 0xF
            value = (value shl 4) or digit
            mask = (mask shl 4) or nibbleMask
        }
        if (maskPart != null) {
            var userMask = 0
            for (j in 0..1) {
                val digit = parsePatternNibble(maskPart[i * 2 + j]) ?: return null
                userMask = (userMask shl 4) or digit
            }
            mask = mask and userMask
            value = value and userMask
        }
        values[i] = value.toByte()
        masks[i] = mask.toByte()
    }
    return ParsedBytePattern(values, masks)
}

private fun EngineRuntime.enrichRizinSearchHits(elf: ElfFile, hits: JSONArray) {
    for (i in 0 until hits.length()) {
        val hit = hits.optJSONObject(i) ?: continue
        val addr = hit.optLong("addr", -1L)
        if (addr < 0) continue
        hit.put("hexAddr", hex(addr))
        val fileOffset = vaToOffset(elf, addr)
        if (fileOffset != null) {
            hit.put("fileOffset", hex(fileOffset))
            sectionForOffset(elf, fileOffset)?.let { section ->
                hit.put("section", section.name)
                hit.put("sectionOffset", hex(fileOffset - section.offset))
            }
        }
    }
}
private fun EngineRuntime.normalizeCfgPayload(payload: JSONObject, elf: ElfFile) {
    val blocks = payload.optJSONArray("basicBlocks") ?: payload.optJSONArray("blocks") ?: return
    for (i in 0 until blocks.length()) {
        val block = blocks.optJSONObject(i) ?: continue
        normalizeCfgAddressField(block, "jump", elf)
        normalizeCfgAddressField(block, "fail", elf)
        normalizeCfgAddressField(block, "addr", elf)
        normalizeCfgAddressField(block, "startAddr", elf)
        normalizeCfgAddressField(block, "endAddr", elf)
    }
    val edges = payload.optJSONArray("edges") ?: return
    for (i in 0 until edges.length()) {
        val edge = edges.optJSONObject(i) ?: continue
        normalizeCfgAddressField(edge, "from", elf)
        normalizeCfgAddressField(edge, "to", elf)
    }
    val signalNames = signalImports(elf)
    if (signalNames.isNotEmpty()) {
        payload.put("signalHandling", JSONObject()
            .put("importedSignals", JSONArray(signalNames))
            .put("staticCfgLimitation", "Signal handlers and asynchronous signal delivery are semantic/runtime edges; Rizin basic-block CFG does not automatically add those edges without concrete handler recovery."))
    }
}

private fun EngineRuntime.normalizeCfgAddressField(obj: JSONObject, field: String, elf: ElfFile) {
    if (!obj.has(field) || obj.isNull(field)) return
    val value = obj.opt(field)
    val longValue = when (value) {
        null -> null
        is Number -> value.toLong()
        is String -> LocatorParser.hex(value) ?: value.toLongOrNull()
        else -> null
    }
    if (longValue == null || longValue < 0 || vaToOffset(elf, longValue) == null) {
        obj.put(field, JSONObject.NULL)
        obj.put("${field}Valid", false)
    } else {
        obj.put(field, hex(longValue))
        obj.put("${field}Valid", true)
    }
}
private fun EngineRuntime.enrichDecompilePayload(payload: JSONObject, bytes: ByteArray, elf: ElfFile, va: Long, name: String, locator: String): JSONObject {
    // Keep pseudocode exactly as emitted by the decompiler. Boundary repair happens in native analysis before pdg.
    // Post-pass only DETECTS real content crossing; never hard-clips text.
    val rawPseudo = payload.optString("pseudocode")
    val analyzedSize = payload.optLong("functionSize", 0L).takeIf { it > 0 }
        ?: rizinFunctionSize(bytes, elf, va)?.toLong()
        ?: (elf.symbols + elf.dynSymbols).firstOrNull { it.name == name || (it.value and -2L) == va }?.size?.takeIf { it > 0 }
        ?: 0L
    val end = payload.optLong("functionEnd", 0L).takeIf { it > va }
        ?: if (analyzedSize > 0) va + analyzedSize else 0L
    val nextBoundary = payload.optLong("nextBoundary", 0L).takeIf { it > va }
        ?: (elf.symbols + elf.dynSymbols)
            .asSequence()
            .filter { it.type == "FUNC" && !it.imported }
            .map { (it.value and -2L) to it.name }
            .filter { it.first > va }
            .minByOrNull { it.first }
            ?.first
        ?: 0L
    val nextName = (elf.symbols + elf.dynSymbols)
        .firstOrNull { it.type == "FUNC" && !it.imported && (it.value and -2L) == nextBoundary }
        ?.name
    val resized = payload.optBoolean("resizedToBoundary", false)
    val returnInference = inferReturnType(bytes, elf, va, if (analyzedSize > 0) analyzedSize.toInt() else 0)
    val contentAudit = auditPseudocodeBoundary(rawPseudo, elf, va, end, nextBoundary, name, nextName)
    val contentCrossing = contentAudit.optBoolean("contentCrossing", false)
    val boundaryCrossing = contentCrossing
    val warnings = ArrayList<String>()
    if (resized && nextBoundary > 0) {
        warnings += if (!nextName.isNullOrBlank()) {
            "Analysis function object was resized to next boundary $nextName @ ${hex(nextBoundary)} before decompilation; pseudocode is uncut decompiler output"
        } else {
            "Analysis function object was resized to next boundary @ ${hex(nextBoundary)} before decompilation; pseudocode is uncut decompiler output"
        }
    }
    contentAudit.optJSONArray("warnings")?.let { arr ->
        for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(warnings::add)
    }
    return payload
        .put("locator", locator)
        .put("requestedFunction", name)
        .put("pseudocode", rawPseudo)
        .put("functionBounds", JSONObject()
            .put("startAddr", hex(va))
            .put("endAddr", if (end > 0) hex(end) else JSONObject.NULL)
            .put("size", payload.optLong("functionSize", analyzedSize))
            .put("rawSize", payload.optLong("rawFunctionSize", analyzedSize))
            .put("nextBoundary", if (nextBoundary > 0) hex(nextBoundary) else JSONObject.NULL)
            .put("resizedToBoundary", resized)
            .put("anchorCount", payload.optLong("anchorCount", 0L))
            .put("seededNeighbors", payload.optLong("seededNeighbors", 0L))
            .put("source", payload.optString("boundaryStrategy", if (payload.optLong("functionSize", 0L) > 0) "rizin" else "symbol-or-heuristic")))
        .put("boundaryCrossing", boundaryCrossing)
        .put("boundaryCrossingReasons", contentAudit.optJSONArray("reasons") ?: JSONArray())
        .put("pseudocodeCoverage", contentAudit.optJSONObject("coverage") ?: JSONObject()
            .put("declaredStart", hex(va))
            .put("declaredEnd", if (end > 0) hex(end) else JSONObject.NULL)
            .put("contentMinAddr", JSONObject.NULL)
            .put("contentMaxAddr", JSONObject.NULL)
            .put("outOfBoundsAddrs", JSONArray()))
        .put("boundaryWarning", when {
            warnings.isEmpty() -> JSONObject.NULL
            warnings.size == 1 -> warnings[0]
            else -> warnings.joinToString(" | ")
        })
        .put("typeInference", returnInference)
        .put("typeConfidenceNote", "Type fields are inferred heuristics, not proven ABI facts")
        .put("pseudocodePolicy", "never-hard-clip; root-cause analysis-boundary repair + post content-crossing detection only")
}

/**
 * Detect whether decompiler text references code after the declared function end.
 * Never rewrites/clips [pseudocode]. Function-pointer assignments to neighbor names
 * (e.g. `pcStack_x = n0g1a2`) are noted separately from true address overreach.
 */
private fun EngineRuntime.auditPseudocodeBoundary(
    pseudocode: String,
    elf: ElfFile,
    startVa: Long,
    endVa: Long,
    nextBoundary: Long,
    functionName: String,
    nextName: String?,
): JSONObject {
    if (pseudocode.isBlank()) {
        return JSONObject()
            .put("contentCrossing", false)
            .put("reasons", JSONArray())
            .put("warnings", JSONArray())
            .put("coverage", JSONObject()
                .put("declaredStart", hex(startVa))
                .put("declaredEnd", if (endVa > 0) hex(endVa) else JSONObject.NULL)
                .put("contentMinAddr", JSONObject.NULL)
                .put("contentMaxAddr", JSONObject.NULL)
                .put("outOfBoundsAddrs", JSONArray()))
    }
    val hardEnd = when {
        nextBoundary > startVa -> nextBoundary
        endVa > startVa -> endVa
        else -> 0L
    }
    val codeSites = LinkedHashSet<Long>()
    Regex("""(?i)\bcode_r0x([0-9a-f]{3,})\b""").findAll(pseudocode).forEach { m ->
        m.groupValues[1].toLongOrNull(16)?.let(codeSites::add)
    }
    Regex("""(?i)\bgoto\s+(?:code_r)?0x([0-9a-f]{3,})\b""").findAll(pseudocode).forEach { m ->
        m.groupValues[1].toLongOrNull(16)?.let(codeSites::add)
    }
    Regex("""(?i)WARNING:.*?at\s+0x([0-9a-f]+)""").findAll(pseudocode).forEach { m ->
        m.groupValues[1].toLongOrNull(16)?.let(codeSites::add)
    }
    val allExplicitAddrs = LinkedHashSet<Long>()
    Regex("""(?i)0x([0-9a-f]{3,})""").findAll(pseudocode).forEach { m ->
        m.groupValues[1].toLongOrNull(16)?.let(allExplicitAddrs::add)
    }
    val inRange = ArrayList<Long>()
    val outOfBounds = ArrayList<Long>()
    for (addr in codeSites) {
        // Ignore tiny immediates / stack slots misparsed as bare hex.
        if (addr < 0x1000) continue
        // Keep only addresses that land in executable image space.
        val inImage = sectionFor(elf, addr) != null || elf.programHeaders.any { it.type == 1L && addr >= it.vaddr && addr < it.vaddr + maxOf(it.memsz, it.filesz) }
        if (!inImage) continue
        if (hardEnd > startVa && addr >= hardEnd) {
            outOfBounds += addr
        } else if (endVa > startVa && addr >= endVa && (nextBoundary == 0L || addr < nextBoundary)) {
            outOfBounds += addr
        } else if (addr >= startVa && (hardEnd == 0L || addr < hardEnd)) {
            inRange += addr
        } else if (addr < startVa && sectionFor(elf, addr)?.let { it.flags and 0x4L != 0L } == true) {
            // references to earlier code (helpers/PLT) are normal; track coverage only for later/overrun.
        }
    }
    val reasons = JSONArray()
    val warnings = JSONArray()
    var contentCrossing = false
    if (outOfBounds.isNotEmpty()) {
        contentCrossing = true
        reasons.put("pseudocode_refs_after_boundary")
        warnings.put(
            "Pseudocode references ${outOfBounds.size} address(es) at/after declared boundary " +
                "(first=${hex(outOfBounds.first())}" +
                (if (hardEnd > 0) ", boundary=${hex(hardEnd)}" else "") +
                "); output was NOT clipped",
        )
    }
    val picOutside = codeSites.filter { hardEnd > startVa && it >= hardEnd }
    if (picOutside.isNotEmpty()) {
        contentCrossing = true
        reasons.put("pic_or_warning_after_boundary")
        warnings.put("Decompiler PIC/WARNING sites after boundary: ${picOutside.take(4).joinToString { hex(it) }}")
    }
    val externalCodeRefs = allExplicitAddrs.filter { addr ->
        addr !in codeSites && addr >= 0x1000 &&
            (sectionFor(elf, addr)?.let { it.flags and 0x4L != 0L } == true) &&
            (addr < startVa || (hardEnd > startVa && addr >= hardEnd))
    }.distinct().sorted()
    val allCoverage = (inRange + outOfBounds)
    val coverage = JSONObject()
        .put("declaredStart", hex(startVa))
        .put("declaredEnd", if (endVa > 0) hex(endVa) else JSONObject.NULL)
        .put("hardBoundary", if (hardEnd > 0) hex(hardEnd) else JSONObject.NULL)
        .put("contentMinAddr", allCoverage.minOrNull()?.let(::hex) ?: JSONObject.NULL)
        .put("contentMaxAddr", allCoverage.maxOrNull()?.let(::hex) ?: JSONObject.NULL)
        .put("inBoundsAddrCount", inRange.size)
        .put("outOfBoundsAddrs", JSONArray(outOfBounds.distinct().sorted().take(32).map(::hex)))
        .put("externalCodeRefs", JSONArray(externalCodeRefs.take(64).map(::hex)))
    return JSONObject()
        .put("contentCrossing", contentCrossing)
        .put("reasons", reasons)
        .put("warnings", warnings)
        .put("coverage", coverage)
}
internal fun EngineRuntime.resolveRizinFunctionAddress(bytes: ByteArray, elf: ElfFile, name: String): Long? = rizinFunctions(bytes, elf)
        .firstOrNull { it.optString("name") == name }
        ?.optLong("addr", -1L)
        ?.takeIf { it >= 0 }
        ?.and(-2L)

internal fun EngineRuntime.rizinFunctionSize(bytes: ByteArray, elf: ElfFile, start: Long): Int? = rizinFunctions(bytes, elf)
        .firstOrNull { (it.optLong("addr", -1L) and -2L) == start }
        ?.optLong("size", 0L)
        ?.toInt()
        ?.takeIf { it > 0 }

internal fun EngineRuntime.rizinFunctions(bytes: ByteArray, elf: ElfFile): List<JSONObject> {
        if (!NativeEngine.active().available()) return emptyList()
        val arr = runCatching { JSONArray(nativeFunctionsRaw(bytes, elf.architecture)) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
internal fun EngineRuntime.decompileWithContext(workspaceId: String, editSessionId: String, elf: ElfFile, va: Long, lines: List<String> = emptyList()): JSONObject {
        val thunk = thunkInfoFromLines(lines, va)
        val payload = rzDecompile(workspaceId, editSessionId, hex(va), false)
        val decompileVa = payload.optString("addr", hex(va))
        return payload
            .put("entryVa", hex(va))
            .put("decompiledVa", decompileVa)
            .put("sameAsEntry", decompileVa == hex(va))
            .put("thunk", thunk)
            .put("sourceSection", sectionFor(elf, va)?.name ?: JSONObject.NULL)
    }

internal fun EngineRuntime.rizinImportStubHints(workspaceId: String, editSessionId: String, elf: ElfFile): Map<Long, String> {
        if (!NativeEngine.active().available()) return emptyMap()
        val bytes = runCatching { dataFor(workspaceId, editSessionId) }.getOrNull() ?: return emptyMap()
        val functions = runCatching { JSONArray(nativeFunctionsRaw(bytes, elf.architecture)) }.getOrNull() ?: return emptyMap()
        val hints = linkedMapOf<Long, String>()
        for (i in 0 until functions.length()) {
            val function = functions.optJSONObject(i) ?: continue
            val name = function.optString("name")
            if (!name.startsWith("sym.imp.")) continue
            val address = function.optLong("addr", -1L)
            if (address >= 0) hints[address] = name.removePrefix("sym.imp.")
        }
        return hints
    }

/**
 * 会走到 Rizin 注解代码打印器的那一段命令，没有则返回 null。
 *
 * `pdg`/`pdgo` 最后一步是 rz_core_annotated_code_print()，它无条件读进程级 console
 * context（issue #37）；`pdgj` 与 `pdg*` 用不碰该上下文的打印器，`pdgs*` 根本不打印代码，
 * 所以它们仍可从命令通道走。rizin 会按 ';' 与换行切段执行，整串前缀检查不够。
 */
internal fun annotatedPrintSegment(command: String): String? {
    var start = 0
    while (start <= command.length) {
        val end = command.indexOfFirstFrom(start) { it == ';' || it == '\n' || it == '\r' }
        val segment = command.substring(start, end).trimStart(' ', '\t', '\r')
        val word = segment.takeWhile { it !in WORD_BREAK }
        if (word.startsAnnotatedPrint()) return segment
        if (end >= command.length) break
        start = end + 1
    }
    return null
}

/** 渲染注解代码的 rizin 命令：ghidra 组减去 JSON(pdgj)/注释(pdg*)/sleigh 清单(pdgs*)。 */
private fun String.startsAnnotatedPrint(): Boolean =
    startsWith("pdg") && this != "pdgj" && this != "pdg*" && !startsWith("pdgs")

/** 结束命令单词；`~` 过滤、`?` 帮助、`$` 求值都不会走到打印器。 */
private val WORD_BREAK = setOf(' ', '\t', '~', '?', '$')

private fun String.indexOfFirstFrom(from: Int, predicate: (Char) -> Boolean): Int {
    for (i in from until length) {
        if (predicate(this[i])) return i
    }
    return length
}

private const val UNSAFE_DECOMPILER_PRINT = "UNSAFE_DECOMPILER_PRINT"

/**
 * 打印机被拒的唯一错误出口：命令通道与反编译通道共用一份文案，避免同一个原因两种说法。
 * `nativeMessage` 非空时用 native 给的更精确原因（例如 "console context was NULL"）。
 */
private fun decompilerPrintBlocked(command: String, segment: String, nativeMessage: String? = null): JSONObject = err(
    UNSAFE_DECOMPILER_PRINT,
    nativeMessage ?: (
        "`$segment` renders through Rizin's annotated-code printer, which reads a console context this " +
            "gateway does not own (issue #37), so it was not run. For decompiled code use " +
            "rizin_api(action=decompile); for the same source here send pdgj (JSON) or pdg* (comment commands)."
        ),
    "command",
    command,
    "blockedSegment" to segment,
)
