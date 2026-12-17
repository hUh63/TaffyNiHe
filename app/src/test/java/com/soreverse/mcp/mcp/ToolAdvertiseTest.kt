package com.soreverse.mcp.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 广告范围判定的回归测试。
 *
 * 这条规则此前在四个地方各写一遍，任何一处漏改都会让「界面说 N 个、客户端只收到 M 个」，
 * 而这种错在真机上极难发现（要抓 tools/list 数条数）。这里把不变量钉住：
 * META 恒广告、名字白名单优先于分类、禁用优先于一切、档位与目录不脱节。
 */
class ToolAdvertiseTest {

    private class Fake(
        name: String,
        category: String = "analyze",
        cls: ToolClass = ToolClass.EXTRA,
        generic: Boolean = false,
    ) : ToolHandler {
        override val meta = ToolMeta(name, "zh-$name", "en-$name", category, cls, generic = generic)
        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject = JSONObject()
    }

    private val noCats = emptySet<String>()
    private val noNames = emptySet<String>()
    private val noDisabled = emptySet<String>()

    @Test
    fun metaIsAlwaysAdvertised() {
        val meta = Fake("taffy_tool_find", category = "meta", cls = ToolClass.META)
        // 收窄到完全不含 meta 的分类，检索入口也不能消失（否则被隐藏的工具再也找不到）
        assertTrue(ToolAdvertise.isAdvertised(meta, setOf("apk"), noNames, lean = true, disabled = noDisabled))
        // 白名单模式下同理
        assertTrue(ToolAdvertise.isAdvertised(meta, noCats, setOf("taffy_so_open"), lean = true, disabled = noDisabled))
    }

    @Test
    fun namesWhitelistBeatsCategories() {
        val soOpen = Fake("taffy_so_open", category = "analyze")
        val other = Fake("taffy_read_disasm", category = "read")
        val names = setOf("taffy_so_open")
        assertTrue(ToolAdvertise.isAdvertised(soOpen, noCats, names, lean = false, disabled = noDisabled))
        // 分类为空但白名单不含它 → 不广告
        assertFalse(ToolAdvertise.isAdvertised(other, noCats, names, lean = false, disabled = noDisabled))
        // 分类包含它也不能覆盖白名单（白名单优先）
        assertFalse(ToolAdvertise.isAdvertised(other, setOf("read"), names, lean = false, disabled = noDisabled))
    }

    @Test
    fun disabledBeatsEverything() {
        val h = Fake("taffy_so_open")
        assertFalse(
            ToolAdvertise.isAdvertised(
                h, setOf("analyze"), setOf("taffy_so_open"), lean = false,
                disabled = setOf("taffy_so_open"),
            ),
        )
    }

    @Test
    fun whitelistBeatsLean() {
        // 用户在白名单里精确点名的工具，即使 generic 也不该被 lean 折叠
        val util = Fake("taffy_text_convert", category = "device", generic = true)
        assertTrue(ToolAdvertise.isAdvertised(util, noCats, setOf("taffy_text_convert"), lean = true, disabled = noDisabled))
        // 未点名的 generic 仍折叠
        assertFalse(ToolAdvertise.isAdvertised(util, noCats, setOf("taffy_so_open"), lean = true, disabled = noDisabled))
    }

    @Test
    fun leanHidesGenericOnly() {
        val util = Fake("taffy_device_info", category = "device", generic = true)
        val re = Fake("taffy_so_open")
        assertFalse(ToolAdvertise.isAdvertised(util, noCats, noNames, lean = true, disabled = noDisabled))
        assertTrue(ToolAdvertise.isAdvertised(util, noCats, noNames, lean = false, disabled = noDisabled))
        assertTrue(ToolAdvertise.isAdvertised(re, noCats, noNames, lean = true, disabled = noDisabled))
    }

    @Test
    fun bridgeAllowedOnlyForBroadScope() {
        assertTrue(ToolAdvertise.bridgeAllowed(noCats, noNames))
        assertTrue(ToolAdvertise.bridgeAllowed(setOf("apk"), noNames))
        assertFalse(ToolAdvertise.bridgeAllowed(setOf("analyze"), noNames))
        // 精确点名时不广告桥接工具（用户已经点名，多出来的就是噪音）
        assertFalse(ToolAdvertise.bridgeAllowed(noCats, setOf("taffy_so_open")))
    }

    @Test
    fun presetsReferToRealCategoriesAndTools() {
        val realCats = ToolCatalog.ALL.mapTo(HashSet()) { it.meta.category }
        val realNames = ToolCatalog.ALL.mapTo(HashSet()) { it.meta.name }
        ToolAdvertisePresets.all.forEach { p ->
            if (p.names.isNotEmpty()) {
                val missing = p.names.filter { it !in realNames }
                assertTrue("preset ${p.key} 引用了不存在的工具: $missing", missing.isEmpty())
                assertTrue("preset ${p.key} 不应同时用分类与名字", p.categories.isEmpty())
            } else {
                val unknown = p.categories.filter { it !in realCats }
                assertTrue("preset ${p.key} 引用了不存在的分类: $unknown", unknown.isEmpty())
            }
        }
    }

    @Test
    fun corePresetStaysSmall() {
        val core = ToolAdvertisePresets.byKey("core")!!
        // 客户端有 10~20 个工具硬上限：核心档必须留出余量
        assertTrue("core 名单过长: ${core.names.size}", core.names.size <= 20)
        // 闭环必须齐：打开/关闭、读指令、读 hex、伪 C、交叉引用、改字节、读文件
        listOf(
            "taffy_so_open", "taffy_so_close", "taffy_read_disasm", "taffy_read_hexdump",
            "taffy_so_decompile", "taffy_analyze_xrefs", "taffy_edit_hex", "taffy_file",
        ).forEach { assertTrue("core 缺 $it", it in core.names) }
        // 档位反查必须能认出自己（UI 的「当前档位」高亮依赖它）
        assertEquals("core", ToolAdvertisePresets.match(ToolAdvertisePresets.toCategories("core"), ToolAdvertisePresets.toNames("core")))
    }

    @Test
    fun presetMatchRoundTrips() {
        ToolAdvertisePresets.all.forEach { p ->
            assertEquals(
                p.key,
                ToolAdvertisePresets.match(
                    ToolAdvertisePresets.toCategories(p.key),
                    ToolAdvertisePresets.toNames(p.key),
                ),
            )
        }
        // 自定义组合不应被误认成某个档位
        assertNull(ToolAdvertisePresets.match("analyze,diff", ""))
    }

    @Test
    fun unknownNamesReportedNotSilentlyDropped() {
        assertEquals(listOf("taffy_not_a_tool"), ToolAdvertise.unknownNames(setOf("taffy_not_a_tool")))
        assertTrue(ToolAdvertise.unknownNames(setOf("taffy_so_open")).isEmpty())
    }

    @Test
    fun virtualDisplaySwitchHidesToolWithoutMutatingUserDisabled() {
        val base = setOf("taffy_other_tool")
        val off = ToolAdvertise.effectiveDisabled(base, virtualDisplayEnabled = false)
        assertTrue("taffy_vdisplay" in off)
        assertTrue("taffy_other_tool" in off)
        // 原始禁用集合不被修改（重新打开开关后 taffy_vdisplay 要回来）
        assertEquals(setOf("taffy_other_tool"), base)
        assertEquals(base, ToolAdvertise.effectiveDisabled(base, virtualDisplayEnabled = true))
        // 用户已手动禁用时不会重复/丢失
        assertEquals(setOf("taffy_vdisplay"), ToolAdvertise.effectiveDisabled(setOf("taffy_vdisplay"), virtualDisplayEnabled = false))
    }

    @Test
    fun countMatchesPredicate() {
        val cats = setOf("analyze")
        val expected = ToolCatalog.ALL.count { ToolAdvertise.isAdvertised(it, cats, noNames, false, noDisabled) }
        assertEquals(expected, ToolAdvertise.count(cats, noNames, false, noDisabled))
        // 收窄后条数必须少于全量（否则收窄逻辑失效）
        assertTrue(ToolAdvertise.count(cats, noNames, false, noDisabled) < ToolCatalog.ALL.size)
        // 白名单模式下，名单内的工具一个不少（META 额外恒保留，所以只断言下界）
        val coreNames = ToolAdvertisePresets.byKey("core")!!.names.toSet()
        assertTrue(ToolAdvertise.count(noCats, coreNames, false, noDisabled) >= coreNames.size)
    }
}
