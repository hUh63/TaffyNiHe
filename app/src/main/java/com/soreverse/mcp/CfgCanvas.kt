// 塔菲逆核: 分析页 CFG 图形化画布（纯 Compose Canvas 自绘；默认 Sugiyama 简化版自研布局，另提供可选 Dagre 引擎）。
//
// 布局（Sugiyama 简化版，v1.3.18 精致化升级）：
//   1. 解析 rizin rzCfg 的 JSON（basicBlocks/blocks + jump/fail + edges，地址为 hex 字符串）。
//   2. BFS 最短距离分层；孤立/不可达块在主图下方单独成行。
//   3. 跨层长边拆分为虚拟节点（dummy node），使每条边只连接相邻层 —— 消除「边斜穿节点」。
//   4. 层内定序：DFS 前序初值 → median 启发式（相邻层邻居位置的中位数），4~8 轮上下交替迭代，
//      稳定排序（java.util.Collections.sort）保证同输入结果可重复。
//   5. 端口分配：下出边按目标 x 排序均分到节点底边，上入边按源 x 排序均分到顶边，
//      回边走右侧端口并按目标 y 分散 —— 多条边不再重叠在同一像素点。
//   6. 坐标细化：层分配（y）与 x 坐标分离；x 用相邻层已定位节点的中位数迭代收敛 + 重叠消除。
//   7. 节点宽度按内容自适应（Paint.measureText 量地址与摘要），摘要支持 1~2 行。
//   8. 大图保护：块数 > 400 时自动关闭虚拟节点、迭代降到 2 轮；另有「简化视图」只画块骨架。
//
// 渲染：
//   - 边为**圆角正交折线**（拐角圆角 9dp，三次贝塞尔过渡；cap/join 亦为 Round）；实心箭头且随线宽缩放；
//     jump=主题色实线 / fail=橙色虚线 / 回边=粉色加粗醒目（明显区分）。
//   - 节点按角色分层描边 + 左侧色条：入口块(无前驱=绿) / 返回块(无后继=青) / 循环头(有回边指向=紫)
//     / 普通块(描边色)；选中态高亮 + 加粗描边。
//   - 背景细点阵网格（随缩放淡出）；缩放很小时隐藏块内文字只留色块。
//   - 悬浮控件完全对齐 Exbin CfgCanvasView：右下角 5 个 48dp 工具按钮（+ / − / ⟳ 适应 / 边样式 / ⬇ 导出 PNG），
//     左下角 140×100dp 小地图；点击块在画布内弹出块详情（地址范围 + 后继列表，对标 drawBlockPopup）。
//     布局引擎 / 块内容 / 背景 / 边路由 / 拖动节点 / 小地图开关由 CfgDisplayState 提供（宿主持有，从分析页 ⋮ 菜单切换）。
package com.soreverse.mcp

import android.graphics.Paint
import com.soreverse.mcp.engine.ExbinDagre
import com.soreverse.mcp.engine.ExbinElk
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val NODE_W_MIN_DP = 98f
private const val NODE_W_MAX_DP = 300f
private const val NODE_H_MIN_DP = 40f
private const val LAYER_GAP_DP = 74f
private const val LANE_GAP_DP = 30f
private const val BACK_CHANNEL_DP = 24f
private const val PAD_X_DP = 8f
private const val PAD_Y_DP = 7f
private const val ADDR_LINE_DP = 15f
private const val SUM_LINE_DP = 13f
private const val DUMMY_W_DP = 8f
private const val MAX_SUMMARY_CHARS = 140
private const val DUMMY_NODE_LIMIT = 400
private const val LAYOUT_ITERATIONS_SMALL = 8
private const val LAYOUT_ITERATIONS_LARGE = 2
private const val TEXT_HIDE_SCALE = 0.42f
private const val ASM_BLOCK_MAX_LINES = 6

/**
 * ELK（layered + 正交路由）的耗时随图规模**超线性**增长（实测：120 节点/200 边 ≈ 0.5s，
 * 120/1500 ≈ 19s，300/800 ≈ 5s，800/2000 ≈ 86s），而它原先跑在 composition（UI 线程）上 ——
 * 一旦超过阈值，整页会僵死（手势/按钮全部无响应，即「图控制不了」）。
 * 因此超过闸门时直接回退自研线性分层布局（BFS 分层 + 轨道分配，O(n+e) 级）。
 */
private const val ELK_MAX_NODES = 150
private const val ELK_MAX_EDGES = 400

/** 异步布局未就绪时的空占位（保证下游 `layout.xxx` 访问安全）。 */
private val EMPTY_CFG_LAYOUT = CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())

/**
 * 解析 / 布局结果缓存（LRU，UI 线程读 + 后台线程写，故全部访问加锁）。
 *
 * 调用图在「热点 ↔ 完整」之间来回切时，同一份 JSON 会反复出现：没有缓存时每次切换都要
 * 重新解析 JSON（几 MB）+ 重跑布局（1500 节点可达数秒），而旧布局任务又无法及时退出、
 * 一直占着 Dispatchers.Default —— 表现为「第一次切完整不卡、第二次切就卡住」。
 * 有了缓存，第二次切完整模式直接命中：0 解析、0 布局。
 */
private const val CFG_CACHE_MAX = 6
private val cfgParseCache = LinkedHashMap<String, CfgGraph>(4, 0.75f, true)
private val cfgLayoutCache = object : LinkedHashMap<String, CfgLayoutResult>(4, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CfgLayoutResult>?): Boolean =
        size > CFG_CACHE_MAX
}

private fun cfgParseCached(json: String): CfgGraph {
    synchronized(cfgParseCache) { cfgParseCache[json]?.let { return it } }
    val g = runCatching { parseCfgGraph(json) }.getOrElse { CfgGraph("", "", emptyList(), emptyList()) }
    synchronized(cfgParseCache) { cfgParseCache[json] = g }
    return g
}

private fun cfgLayoutCacheGet(key: String): CfgLayoutResult? = synchronized(cfgLayoutCache) { cfgLayoutCache[key] }

private fun cfgLayoutCachePut(key: String, v: CfgLayoutResult) {
    synchronized(cfgLayoutCache) { cfgLayoutCache[key] = v }
}

/** 画布缩放下限：整幅大图也必须能一次看全（对齐 XRefDagView 的做法）。 */
private const val CFG_MIN_SCALE = 0.02f
private const val CFG_MAX_SCALE = 6f

/** 把 TB 布局整体转置成 LR（x/y 互换、宽高互换、路点互换）—— 自研分层布局只产出 TB。 */
private fun transposeToLr(r: CfgLayoutResult): CfgLayoutResult = CfgLayoutResult(
    boxes = r.boxes.map { b -> CfgNodeBox(b.index, b.cy, b.cx, b.h, b.w, b.addrText, b.lines) },
    routes = r.routes.map { rt ->
        CfgRoute(rt.from, rt.to, rt.kind, rt.isBack, rt.isSelf, rt.points.map { p -> Offset(p.y, p.x) })
    },
    width = r.height,
    height = r.width,
    entryIndex = r.entryIndex,
    loopHeadIndices = r.loopHeadIndices,
    returnIndices = r.returnIndices,
)

/** 自研线性分层布局（O(n+e)，恒为 TB），按 rankDir 决定是否转置 —— 大图闸门与 layoutMode 兜底共用。 */
private fun fastCfgLayout(
    graph: CfgGraph,
    density: Float,
    maxLines: Int,
    rankDir: String,
    cancelled: () -> Boolean = { false },
): CfgLayoutResult {
    val r = layoutCfgGraph(graph, density, maxLines, cancelled)
    return if (rankDir.equals("LR", true)) transposeToLr(r) else r
}

// ───────────────────────── 数据模型 ─────────────────────────

/** 单个基本块（地址 / 范围 / 首行指令摘要）。 */
internal data class CfgBlock(
    val index: Int,
    val addrText: String,
    val addrValue: Long,
    val endText: String,
    val summary: String,
)

/** 一条控制流边。kind: jump | fail | edge。 */
internal data class CfgEdge(val from: Int, val to: Int, val kind: String)

/** 解析后的 CFG 图。 */
internal data class CfgGraph(
    val functionName: String,
    val functionVa: String,
    val blocks: List<CfgBlock>,
    val edges: List<CfgEdge>,
)

/**
 * 布局后的节点矩形（世界坐标，单位 px；原点 = 图中心）。
 * index < 0 表示虚拟节点（dummy node，仅参与分层排序与边路由，不绘制、不可点选）。
 */
internal class CfgNodeBox(
    val index: Int,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    val addrText: String = "",
    val lines: List<String> = emptyList(),
) {
    val isDummy: Boolean get() = index < 0
    val left: Float get() = cx - w / 2f
    val right: Float get() = cx + w / 2f
    val top: Float get() = cy - h / 2f
    val bottom: Float get() = cy + h / 2f

    fun contains(x: Float, y: Float): Boolean = !isDummy && x in left..right && y in top..bottom
}

/** 一条已经算好端口的边路由（世界坐标折线）。 */
internal class CfgRoute(
    val from: Int,
    val to: Int,
    val kind: String,
    val isBack: Boolean,
    val isSelf: Boolean,
    val points: List<Offset>,
)

/** 布局结果：节点盒（含虚拟节点）+ 边路由 + 尺寸 + 角色集合。 */
internal class CfgLayoutResult(
    val boxes: List<CfgNodeBox>,
    val routes: List<CfgRoute>,
    val width: Float,
    val height: Float,
    val entryIndex: Int,
    val loopHeadIndices: Set<Int>,
    val returnIndices: Set<Int>,
) {
    /** 边路径缓存（世界坐标，键 = routing + density）：大图每帧重建上千条 Path 会让手势直接失灵。 */
    internal val edgePathCache = java.util.concurrent.ConcurrentHashMap<String, Triple<Path, Path, Path>>()

    /**
     * 小地图节点几何缓存（键 = 小地图像素尺寸）。
     *
     * 小地图每帧对每个块 drawRect 一次 —— 上千块的图就是在主画布之外再画一遍全部节点，
     * 而且这部分几何只跟「布局 + 小地图尺寸」有关（缩放/平移只影响视口框），完全可以缓存。
     */
    internal val minimapCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Path, Path>>()
}

/** 布局过程中的可变节点。 */
private class LNode(val index: Int, var key: Int) {
    var layer = 0
    var x = 0f
    var y = 0f
    var w = 0f
    var h = 0f
    val out = ArrayList<LNode>()
    val inc = ArrayList<LNode>()
}

private val LNode.left: Float get() = x - w / 2f
private val LNode.right: Float get() = x + w / 2f
private val LNode.top: Float get() = y - h / 2f
private val LNode.bottom: Float get() = y + h / 2f

/** 一条待路由的边（真实端点 + 可选虚拟节点链）。 */
private class RouteSeed(
    val from: Int,
    val to: Int,
    val kind: String,
    val isBack: Boolean,
    val isSelf: Boolean,
    val chain: List<LNode>,
)

// ───────────────────────── JSON 解析 ─────────────────────────

/** 读取可能为 null 的字符串字段（rizin 用 JSON null 表示「无后继」）。 */
private fun optNullableText(o: JSONObject, key: String): String? {
    val raw = o.opt(key) ?: return null
    if (raw == JSONObject.NULL) return null
    val s = raw.toString().trim()
    if (s.isEmpty() || s == "null") return null
    return s
}

private fun firstNonBlankText(o: JSONObject, vararg keys: String): String {
    for (k in keys) {
        val v = optNullableText(o, k) ?: continue
        if (v.isNotBlank()) return v
    }
    return ""
}

/** 解析 "0x1234" / "1234" 形式的地址；失败返回 -1。 */
internal fun parseCfgAddr(text: String): Long {
    val t = text.trim()
    if (t.isEmpty()) return -1L
    val neg = t.startsWith("-")
    var body = if (neg) t.substring(1) else t
    if (body.startsWith("0x") || body.startsWith("0X")) body = body.substring(2)
    if (body.isEmpty()) return -1L
    val hasHexLetter = body.any { it in 'a'..'f' || it in 'A'..'F' }
    val v = if (hasHexLetter) body.toLongOrNull(16) else (body.toLongOrNull(10) ?: body.toLongOrNull(16))
    val r = v ?: return -1L
    return if (neg) -r else r
}

/** 解析 rzCfg 返回的 JSON（容错：字段缺失/为空/结构异常都不抛异常）。 */
internal fun parseCfgGraph(json: String): CfgGraph {
    if (json.isBlank()) return CfgGraph("", "", emptyList(), emptyList())
    return try {
        val root = JSONObject(json)
        val name = firstNonBlankText(root, "functionName", "name", "function")
        val va = firstNonBlankText(root, "functionVa", "functionAddress", "addr")
        val arr = root.optJSONArray("basicBlocks") ?: root.optJSONArray("blocks") ?: JSONArray()
        val count = arr.length()
        val blocks = ArrayList<CfgBlock>(count)
        val byText = HashMap<String, Int>()
        val byValue = HashMap<Long, Int>()
        for (i in 0 until count) {
            val o = arr.optJSONObject(i) ?: JSONObject()
            val addrText = firstNonBlankText(o, "addr", "startAddr", "start", "address", "va")
            val endText = firstNonBlankText(o, "endAddr", "end")
            val rawSummary = firstNonBlankText(
                o, "summary", "firstLine", "firstInsn", "insn", "opcode", "disasm", "asm", "text", "label",
            ).lineSequence().firstOrNull().orEmpty().trim()
            val summary = if (rawSummary.length > MAX_SUMMARY_CHARS) rawSummary.take(MAX_SUMMARY_CHARS) + "…" else rawSummary
            val label = addrText.ifBlank { if (count == 1) "entry" else "block#$i" }
            val value = if (addrText.isBlank()) -1L else parseCfgAddr(addrText)
            blocks += CfgBlock(i, label, value, endText, summary)
            byText[label.trim().lowercase()] = i
            if (addrText.isNotBlank()) byText[addrText.trim().lowercase()] = i
            if (value >= 0L) byValue[value] = i
        }
        fun resolve(text: String?): Int {
            if (text.isNullOrBlank()) return -1
            val t = text.trim()
            byText[t.lowercase()]?.let { return it }
            val v = parseCfgAddr(t)
            if (v >= 0L) byValue[v]?.let { return it }
            return -1
        }
        val edges = ArrayList<CfgEdge>()
        val seen = HashSet<String>()
        fun addEdge(from: Int, to: Int, kind: String) {
            if (from < 0 || to < 0 || from >= count || to >= count) return
            if (seen.add("$from|$to|$kind")) edges += CfgEdge(from, to, kind)
        }
        for (i in 0 until count) {
            val o = arr.optJSONObject(i) ?: continue
            val jumpText = optNullableText(o, "jump")
            val jumpValid = if (o.has("jumpValid")) o.optBoolean("jumpValid") else jumpText != null
            if (jumpValid && jumpText != null) {
                val t = resolve(jumpText)
                if (t >= 0) addEdge(i, t, "jump")
            }
            val failText = optNullableText(o, "fail")
            val failValid = if (o.has("failValid")) o.optBoolean("failValid") else failText != null
            if (failValid && failText != null) {
                val t = resolve(failText)
                if (t >= 0) addEdge(i, t, "fail")
            }
        }
        val explicit = root.optJSONArray("edges")
        if (explicit != null) {
            for (i in 0 until explicit.length()) {
                val e = explicit.optJSONObject(i) ?: continue
                val f = resolve(optNullableText(e, "from") ?: e.optString("src"))
                val t = resolve(optNullableText(e, "to") ?: e.optString("dst"))
                if (f >= 0 && t >= 0) addEdge(f, t, "edge")
            }
        }
        CfgGraph(name, va, blocks, edges)
    } catch (_: Exception) {
        CfgGraph("", "", emptyList(), emptyList())
    }
}

// ───────────────────────── 文本度量 ─────────────────────────

/** 贪心按像素宽度把摘要折成 1..maxLines 行；最后一行超宽时截断并加省略号。 */
private fun wrapSummary(text: String, paint: Paint, avail: Float, maxLines: Int): List<String> {
    val src = text.trim()
    if (src.isEmpty() || avail <= 8f || maxLines <= 0) return emptyList()
    val lines = ArrayList<String>(maxLines)
    var rest = src
    while (rest.isNotEmpty() && lines.size < maxLines) {
        if (paint.measureText(rest) <= avail || lines.size == maxLines - 1) {
            var s: String = rest
            if (paint.measureText(s) > avail) {
                var end = s.length
                while (end > 1 && paint.measureText(s.substring(0, end) + "…") > avail) end--
                s = s.substring(0, end).trimEnd() + "…"
            }
            lines.add(s)
            rest = ""
        } else {
            var end = 1
            while (end < rest.length && paint.measureText(rest.substring(0, end + 1)) <= avail) end++
            var cut = end
            for (j in end downTo max(1, end - 12)) {
                val c = rest[j - 1]
                if (c == ' ' || c == ',' || c == ';' || c == ')' || c == ']' || c == '>') {
                    cut = j
                    break
                }
            }
            lines.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trimStart()
        }
    }
    return lines
}

// ───────────────────────── 分层布局（Sugiyama 简化版） ─────────────────────────

/**
 * 分层 → 层内定序（median+barycenter 多轮迭代）→ 端口分配 → x 坐标收敛 → 边路由。
 * 空图 / 非法输入返回空布局；块数超过阈值自动关闭虚拟节点并降低迭代轮数。
 */
internal fun layoutCfgGraph(
    graph: CfgGraph,
    density: Float,
    maxLines: Int = 2,
    cancelled: () -> Boolean = { false },
): CfgLayoutResult {
    val n = graph.blocks.size
    if (n == 0 || density <= 0f) {
        return CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())
    }
    val useDummies = n <= DUMMY_NODE_LIMIT
    val iterations = if (useDummies) LAYOUT_ITERATIONS_SMALL else LAYOUT_ITERATIONS_LARGE

    val padX = PAD_X_DP * density
    val padY = PAD_Y_DP * density
    val addrLine = ADDR_LINE_DP * density
    val sumLine = SUM_LINE_DP * density
    val minW = NODE_W_MIN_DP * density
    val maxW = NODE_W_MAX_DP * density
    val minH = NODE_H_MIN_DP * density
    val laneGap = LANE_GAP_DP * density
    val layerGap = LAYER_GAP_DP * density

    val paintAddr = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 10.5f * density }
    val paintSum = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 9f * density }

    // ── 1. 真实节点尺寸：按内容自适应 ──
    val widths = FloatArray(n)
    val heights = FloatArray(n)
    val summaries = arrayOfNulls<List<String>>(n)
    for (i in 0 until n) {
        if (i and 63 == 0 && cancelled()) throw CancellationException("cfg layout cancelled")
        val b = graph.blocks[i]
        val addrW = paintAddr.measureText(b.addrText)
        val sumW = paintSum.measureText(b.summary)
        val desired = max(addrW, min(sumW, maxW - padX * 2f)) + padX * 2f
        var w = desired.coerceIn(minW, maxW)
        var lines = wrapSummary(b.summary, paintSum, w - padX * 2f, maxLines)
        var maxLineW = addrW
        lines.forEach { maxLineW = max(maxLineW, paintSum.measureText(it)) }
        w = (maxLineW + padX * 2f).coerceIn(minW, maxW)
        lines = wrapSummary(b.summary, paintSum, w - padX * 2f, maxLines)
        widths[i] = w
        heights[i] = max(padY * 2f + addrLine + lines.size * sumLine, minH)
        summaries[i] = lines
    }

    // ── 2. 真实节点邻接 + BFS 分层 ──
    val succ = Array(n) { ArrayList<Int>() }
    val pred = Array(n) { ArrayList<Int>() }
    graph.edges.forEach { e ->
        if (e.from == e.to) return@forEach
        if (e.from !in 0 until n || e.to !in 0 until n) return@forEach
        if (!succ[e.from].contains(e.to)) succ[e.from].add(e.to)
        if (!pred[e.to].contains(e.from)) pred[e.to].add(e.from)
    }
    val layer = IntArray(n) { -1 }
    val roots = (0 until n).filter { pred[it].isEmpty() }
    val starts = if (roots.isNotEmpty()) roots else listOf(0)
    val queue = ArrayDeque<Int>()
    starts.forEach {
        layer[it] = 0
        queue.addLast(it)
    }
    while (queue.isNotEmpty()) {
        val cur = queue.removeFirst()
        succ[cur].forEach { nx ->
            if (layer[nx] < 0) {
                layer[nx] = layer[cur] + 1
                queue.addLast(nx)
            }
        }
    }
    var maxLayer = layer.filter { it >= 0 }.maxOrNull() ?: 0
    var orphan = 0
    for (i in 0 until n) {
        if (layer[i] < 0) {
            layer[i] = maxLayer + 1 + orphan / 4
            orphan++
        }
    }
    maxLayer = layer.maxOrNull() ?: maxLayer
    if (maxLayer < 0) maxLayer = 0

    // ── 3. DFS 前序作为层内初始顺序（环用 visited 短路）──
    val order = IntArray(n)
    var ordCount = 0
    run {
        val visited = BooleanArray(n)
        val stack = ArrayDeque<Int>()
        val seeds = ArrayList<Int>(2 * n)
        seeds += starts
        for (i in 0 until n) seeds += i
        seeds.forEach { s ->
            if (visited[s]) return@forEach
            stack.addLast(s)
            while (stack.isNotEmpty()) {
                val c = stack.removeLast()
                if (visited[c]) continue
                visited[c] = true
                order[c] = ordCount++
                val next = succ[c].filter { !visited[it] }
                for (k in next.indices.reversed()) stack.addLast(next[k])
            }
        }
    }

    // ── 4. 建立节点表（真实 + 跨层长边拆出的虚拟节点）──
    val nodes = ArrayList<LNode>(n)
    for (i in 0 until n) {
        val ln = LNode(i, order[i])
        ln.layer = layer[i].coerceIn(0, maxLayer)
        ln.w = widths[i]
        ln.h = heights[i]
        nodes.add(ln)
    }
    val realNodes: List<LNode> = nodes.toList()
    var ordSeq = n
    val seeds = ArrayList<RouteSeed>(graph.edges.size)
    graph.edges.forEach { e ->
        if (e.from !in 0 until n || e.to !in 0 until n) return@forEach
        if (e.from == e.to) {
            seeds += RouteSeed(e.from, e.to, e.kind, false, true, emptyList())
            return@forEach
        }
        val a = realNodes[e.from]
        val b = realNodes[e.to]
        val isBack = b.layer <= a.layer
        if (useDummies && b.layer > a.layer + 1) {
            val chain = ArrayList<LNode>(b.layer - a.layer - 1)
            var prev = a
            for (li in a.layer + 1 until b.layer) {
                val d = LNode(-1, ordSeq++)
                d.layer = li
                d.w = DUMMY_W_DP * density
                d.h = 0f
                nodes.add(d)
                chain.add(d)
                prev.out.add(d)
                d.inc.add(prev)
                prev = d
            }
            prev.out.add(b)
            b.inc.add(prev)
            seeds += RouteSeed(e.from, e.to, e.kind, false, false, chain)
        } else {
            a.out.add(b)
            b.inc.add(a)
            seeds += RouteSeed(e.from, e.to, e.kind, isBack, false, emptyList())
        }
    }

    val maxL = nodes.maxOf { it.layer }
    val layers = ArrayList<MutableList<LNode>>(maxL + 1)
    for (l in 0..maxL) layers.add(ArrayList())
    nodes.forEach { layers[it.layer.coerceIn(0, maxL)].add(it) }
    layers.forEach { l -> l.sortBy { it.key } }

    // ── 5. 层内定序：median 启发式 + 多轮上下交替迭代（稳定排序）──
    fun positionsOf(l: List<LNode>): HashMap<LNode, Int> {
        val m = HashMap<LNode, Int>(l.size * 2)
        l.forEachIndexed { i, nd -> m[nd] = i }
        return m
    }

    fun orderLayer(l: MutableList<LNode>, ref: Map<LNode, Int>, useIn: Boolean) {
        if (l.size <= 1) return
        val scored = ArrayList<Triple<LNode, Float, Int>>(l.size)
        l.forEach { nd ->
            val nb = (if (useIn) nd.inc else nd.out).mapNotNull { ref[it] }.sorted()
            val med = when {
                nb.isEmpty() -> -1f
                nb.size % 2 == 1 -> nb[nb.size / 2].toFloat()
                else -> (nb[nb.size / 2 - 1] + nb[nb.size / 2]) / 2f
            }
            scored.add(Triple(nd, med, nd.key))
        }
        scored.sortWith(Comparator { x, y ->
            val mx = if (x.second < 0f) Float.MAX_VALUE else x.second
            val my = if (y.second < 0f) Float.MAX_VALUE else y.second
            val c = mx.compareTo(my)
            if (c != 0) c else x.third.compareTo(y.third)
        })
        l.clear()
        scored.forEach { l.add(it.first) }
    }

    repeat(iterations) {
        if (cancelled()) throw CancellationException("cfg layout cancelled")
        for (li in 1 until layers.size) orderLayer(layers[li], positionsOf(layers[li - 1]), true)
        for (li in layers.size - 2 downTo 0) orderLayer(layers[li], positionsOf(layers[li + 1]), false)
    }

    // ── 6. x 坐标：中位数迭代收敛 + 重叠消除（层分配与 x 分离）──
    layers.forEach { l ->
        var cursor = 0f
        l.forEach { nd ->
            nd.x = cursor + nd.w / 2f
            cursor += nd.w + laneGap
        }
    }

    fun placeLayer(l: List<LNode>, desired: HashMap<LNode, Float>) {
        var prevRight: Float? = null
        l.forEach { nd ->
            val want = desired[nd] ?: nd.x
            val minCenter = prevRight?.let { it + laneGap + nd.w / 2f }
            nd.x = if (minCenter == null) want else max(want, minCenter)
            prevRight = nd.x + nd.w / 2f
        }
    }

    fun medianNeighborX(nd: LNode, useIn: Boolean): Float? {
        val xs = (if (useIn) nd.inc else nd.out).map { it.x }.sorted()
        if (xs.isEmpty()) return null
        return if (xs.size % 2 == 1) xs[xs.size / 2] else (xs[xs.size / 2 - 1] + xs[xs.size / 2]) / 2f
    }

    repeat(4) {
        for (li in 1 until layers.size) {
            val desired = HashMap<LNode, Float>()
            layers[li].forEach { nd -> medianNeighborX(nd, true)?.let { desired[nd] = it } }
            placeLayer(layers[li], desired)
        }
        for (li in layers.size - 2 downTo 0) {
            val desired = HashMap<LNode, Float>()
            layers[li].forEach { nd -> medianNeighborX(nd, false)?.let { desired[nd] = it } }
            placeLayer(layers[li], desired)
        }
    }

    // ── 7. y 坐标：按层高累计 ──
    val layerH = FloatArray(layers.size) { 0f }
    layers.forEachIndexed { li, l -> layerH[li] = l.maxOfOrNull { it.h } ?: 0f }
    val layerTop = FloatArray(layers.size)
    var acc = 0f
    for (li in layers.indices) {
        layerTop[li] = acc
        acc += layerH[li] + layerGap
    }
    nodes.forEach { it.y = layerTop[it.layer] + layerH[it.layer] / 2f }

    // ── 8. 整图居中（世界坐标原点 = 图中心）──
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    nodes.forEach { nd ->
        minX = min(minX, nd.left)
        maxX = max(maxX, nd.right)
        minY = min(minY, nd.y - nd.h / 2f)
        maxY = max(maxY, nd.y + nd.h / 2f)
    }
    if (minX > maxX || minY > maxY) {
        return CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())
    }
    val offX = (minX + maxX) / 2f
    val offY = (minY + maxY) / 2f
    nodes.forEach {
        it.x -= offX
        it.y -= offY
    }

    // ── 9. 端口分配：下出/上入均分，回边走右侧端口 ──
    val bottomOut = HashMap<LNode, ArrayList<RouteSeed>>()
    val topIn = HashMap<LNode, ArrayList<RouteSeed>>()
    val rightOut = HashMap<LNode, ArrayList<RouteSeed>>()
    val rightIn = HashMap<LNode, ArrayList<RouteSeed>>()
    seeds.forEach { sd ->
        if (sd.isSelf) return@forEach
        val a = realNodes[sd.from]
        val b = realNodes[sd.to]
        if (sd.isBack) {
            rightOut.getOrPut(a) { ArrayList() }.add(sd)
            rightIn.getOrPut(b) { ArrayList() }.add(sd)
        } else {
            bottomOut.getOrPut(a) { ArrayList() }.add(sd)
            topIn.getOrPut(b) { ArrayList() }.add(sd)
        }
    }
    fun firstTargetX(sd: RouteSeed): Float = sd.chain.firstOrNull()?.x ?: realNodes[sd.to].x
    bottomOut.forEach { (_, list) -> list.sortBy { firstTargetX(it) } }
    topIn.forEach { (_, list) -> list.sortBy { realNodes[it.from].x } }
    rightOut.forEach { (_, list) -> list.sortBy { realNodes[it.to].y } }
    rightIn.forEach { (_, list) -> list.sortBy { realNodes[it.from].y } }

    fun bottomPortX(nd: LNode, sd: RouteSeed): Float {
        val list = bottomOut[nd] ?: return nd.x
        val k = list.size
        val i = list.indexOfFirst { it === sd }
        val usable = (nd.w - padX * 2f).coerceAtLeast(6f)
        return nd.left + padX + usable * (i + 1) / (k + 1)
    }

    fun topPortX(nd: LNode, sd: RouteSeed): Float {
        val list = topIn[nd] ?: return nd.x
        val k = list.size
        val i = list.indexOfFirst { it === sd }
        val usable = (nd.w - padX * 2f).coerceAtLeast(6f)
        return nd.left + padX + usable * (i + 1) / (k + 1)
    }

    fun sidePortY(nd: LNode, sd: RouteSeed, outgoing: Boolean): Float {
        val list = (if (outgoing) rightOut[nd] else rightIn[nd]) ?: return nd.y
        val k = list.size
        val i = list.indexOfFirst { it === sd }
        val usable = (nd.h - padY * 2f).coerceAtLeast(6f)
        return nd.top + padY + usable * (i + 1) / (k + 1)
    }

    // ── 10. 生成正交折线路由 ──
    val maxRight = nodes.maxOf { it.right }
    // 预扫描：按「层间隙」为水平段分配唯一 y 轨道。
    // 旧实现让同一间隙的所有水平段都落在 (src.bottom+dst.top)/2 上（再用 si%3 微扰），
    // 于是多条线共线、其竖直段彼此穿插 → 视觉上到处交叉。这里让每个间隙内的水平段各占一条轨道。
    val gapSegs = HashMap<Int, ArrayList<Triple<Int, Int, Float>>>()
    val gapTop = HashMap<Int, Float>()
    val gapBot = HashMap<Int, Float>()
    seeds.forEachIndexed { si, sd ->
        if (sd.isSelf || sd.isBack) return@forEachIndexed
        var prevNode = realNodes[sd.from]
        var step = 0
        sd.chain.forEach { d ->
            val g = prevNode.layer
            gapSegs.getOrPut(g) { ArrayList() }.add(Triple(si, step, prevNode.x))
            gapTop[g] = max(gapTop[g] ?: -Float.MAX_VALUE, prevNode.bottom)
            gapBot[g] = min(gapBot[g] ?: Float.MAX_VALUE, d.top)
            step++
            prevNode = d
        }
        val g = prevNode.layer
        gapSegs.getOrPut(g) { ArrayList() }.add(Triple(si, step, prevNode.x))
        gapTop[g] = max(gapTop[g] ?: -Float.MAX_VALUE, prevNode.bottom)
        gapBot[g] = min(gapBot[g] ?: Float.MAX_VALUE, realNodes[sd.to].top)
    }
    val lane = HashMap<Long, Float>()
    gapSegs.forEach { (g, list) ->
        list.sortBy { it.third }
        val top = gapTop[g] ?: 0f
        val bot = gapBot[g] ?: top
        val k = list.size
        list.forEachIndexed { i, t ->
            val y = if (bot - top > 6f * density) top + (bot - top) * (i + 1) / (k + 1) else (top + bot) / 2f
            lane[t.first * 1000L + t.second] = y
        }
    }
    var backIdx = 0
    val routes = ArrayList<CfgRoute>(seeds.size)
    seeds.forEachIndexed { si, sd ->
        val a = realNodes[sd.from]
        val b = realNodes[sd.to]
        val pts: MutableList<Offset> = ArrayList(8)
        when {
            sd.isSelf -> {
                val lift = 15f * density
                val ex = a.x + a.w * 0.30f
                val en = a.x - a.w * 0.30f
                pts.add(Offset(ex, a.top))
                pts.add(Offset(ex, a.top - lift))
                pts.add(Offset(en, a.top - lift))
                pts.add(Offset(en, a.top))
            }
            sd.isBack -> {
                backIdx++
                val channel = maxRight + BACK_CHANNEL_DP * density * backIdx
                val exitY = sidePortY(a, sd, true)
                val entryY = sidePortY(b, sd, false)
                pts.add(Offset(a.right, exitY))
                pts.add(Offset(channel, exitY))
                pts.add(Offset(channel, entryY))
                pts.add(Offset(b.right + 2f, entryY))
            }
            else -> {
                val exitX = bottomPortX(a, sd)
                val entryX = topPortX(b, sd)
                pts.add(Offset(exitX, a.bottom))
                // 每段水平线取自预扫描分配的唯一轨道（同一间隙内不共线，避免重叠与交叉）。
                var prevX = exitX
                var step = 0
                sd.chain.forEach { d ->
                    val my = lane[si * 1000L + step] ?: ((a.bottom + d.y) / 2f)
                    pts.add(Offset(prevX, my))
                    pts.add(Offset(d.x, my))
                    prevX = d.x
                    step++
                }
                val my = lane[si * 1000L + step] ?: ((a.bottom + b.top) / 2f)
                pts.add(Offset(prevX, my))
                pts.add(Offset(entryX, my))
                pts.add(Offset(entryX, b.top))
            }
        }
        routes.add(CfgRoute(sd.from, sd.to, sd.kind, sd.isBack, sd.isSelf, pts))
    }

    // ── 11. 角色集合 + 节点盒 ──
    val entryIndex = (0 until n).filter { pred[it].isEmpty() }.minByOrNull { layer[it] } ?: -1
    val loopHeads = LinkedHashSet<Int>()
    val returns = LinkedHashSet<Int>()
    graph.edges.forEach { e ->
        if (e.from == e.to || e.from !in 0 until n || e.to !in 0 until n) return@forEach
        if (layer[e.to] <= layer[e.from]) loopHeads.add(e.to)
    }
    for (i in 0 until n) if (succ[i].isEmpty()) returns.add(i)

    val boxes = nodes.map { nd ->
        val real = nd.index
        CfgNodeBox(
            real,
            nd.x,
            nd.y,
            nd.w,
            nd.h,
            addrText = if (real >= 0) graph.blocks[real].addrText else "",
            lines = if (real >= 0) (summaries[real] ?: emptyList()) else emptyList(),
        )
    }
    return CfgLayoutResult(boxes, routes, maxX - minX, maxY - minY, entryIndex, loopHeads, returns)
}

/**
 * 外部布局引擎入口（Dagre / ELK），与自研 [layoutCfgGraph] 平行。
 *
 * - backend = "dagre"：Exbin DagreLayout（dagre.js 1:1 Java 移植）
 * - backend = "elk"：Eclipse ELK Layered（官方 Java 库，正交边路由）
 *
 * 两者共享本文件的节点尺寸自适应逻辑，长边由各自引擎内部拆虚节点处理。
 * 布局失败自动回退自研分层布局，绝不产出空图。
 */
internal fun layoutCfgGraphDagre(
    graph: CfgGraph,
    density: Float,
    maxLines: Int = 2,
    backend: String = "dagre",
    rankDir: String = "TB",
    cancelled: () -> Boolean = { false },
): CfgLayoutResult {
    val n = graph.blocks.size
    if (n == 0 || density <= 0f) {
        return CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())
    }
    // ── 规模闸门：大图 / 稠密图不让 ELK 上（它会把 UI 线程卡死几十秒），直接走自研分层布局 ──
    if (backend == "elk" && (n > ELK_MAX_NODES || graph.edges.size > ELK_MAX_EDGES)) {
        return fastCfgLayout(graph, density, maxLines, rankDir, cancelled)
    }

    val padX = PAD_X_DP * density
    val padY = PAD_Y_DP * density
    val addrLine = ADDR_LINE_DP * density
    val sumLine = SUM_LINE_DP * density
    val minW = NODE_W_MIN_DP * density
    val maxW = NODE_W_MAX_DP * density
    val minH = NODE_H_MIN_DP * density
    val nodesep = LANE_GAP_DP * density
    val ranksep = LAYER_GAP_DP * density

    val paintAddr = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 10.5f * density }
    val paintSum = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 9f * density }

    // ── 1. 节点尺寸（与自研布局一致的内容自适应）──
    val widths = FloatArray(n)
    val heights = FloatArray(n)
    val summaries = arrayOfNulls<List<String>>(n)
    for (i in 0 until n) {
        if (i and 63 == 0 && cancelled()) throw CancellationException("cfg layout cancelled")
        val b = graph.blocks[i]
        val addrW = paintAddr.measureText(b.addrText)
        val sumW = paintSum.measureText(b.summary)
        val desired = max(addrW, min(sumW, maxW - padX * 2f)) + padX * 2f
        var w = desired.coerceIn(minW, maxW)
        var lines = wrapSummary(b.summary, paintSum, w - padX * 2f, maxLines)
        var maxLineW = addrW
        lines.forEach { maxLineW = max(maxLineW, paintSum.measureText(it)) }
        w = (maxLineW + padX * 2f).coerceIn(minW, maxW)
        lines = wrapSummary(b.summary, paintSum, w - padX * 2f, maxLines)
        widths[i] = w
        heights[i] = max(padY * 2f + addrLine + lines.size * sumLine, minH)
        summaries[i] = lines
    }

    // ── 2. 交给 dagre ──
    val ids = ArrayList<String>(n)
    val sizes = HashMap<String, Pair<Float, Float>>(n * 2)
    for (i in 0 until n) {
        val id = i.toString()
        ids.add(id)
        sizes[id] = widths[i] to heights[i]
    }
    val edges = ArrayList<Pair<String, String>>(graph.edges.size)
    for (e in graph.edges) {
        if (e.from == e.to) continue
        if (e.from !in 0 until n || e.to !in 0 until n) continue
        edges.add(e.from.toString() to e.to.toString())
    }

    val laid = if (backend == "elk") {
        ExbinElk.layout(
            ids, sizes, edges, nodesep.toDouble(), ranksep.toDouble(), "orthogonal",
            if (rankDir.equals("LR", true)) "RIGHT" else "DOWN",
        )
    } else {
        ExbinDagre.layout(ids, sizes, edges, nodesep.toDouble(), ranksep.toDouble(), rankDir)
    } ?: return fastCfgLayout(graph, density, maxLines, rankDir, cancelled)
    val nodesMap = laid.first
    val routesMap = laid.second

    // ── 3. 求包围盒，平移到「图中心为原点」坐标系 ──
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (i in 0 until n) {
        val nd = nodesMap[i.toString()] ?: continue
        minX = min(minX, nd.x - widths[i] / 2f)
        maxX = max(maxX, nd.x + widths[i] / 2f)
        minY = min(minY, nd.y - heights[i] / 2f)
        maxY = max(maxY, nd.y + heights[i] / 2f)
    }
    if (minX > maxX) return fastCfgLayout(graph, density, maxLines, rankDir, cancelled)
    val cx0 = (minX + maxX) / 2f
    val cy0 = (minY + maxY) / 2f

    val boxes = ArrayList<CfgNodeBox>(n)
    for (i in 0 until n) {
        val nd = nodesMap[i.toString()] ?: continue
        boxes.add(
            CfgNodeBox(
                i, nd.x - cx0, nd.y - cy0, widths[i], heights[i],
                graph.blocks[i].addrText, summaries[i] ?: emptyList(),
            ),
        )
    }

    // ── 4. 邻接 / 层号 / 边路由 ──
    val succ = Array(n) { ArrayList<Int>() }
    val pred = Array(n) { ArrayList<Int>() }
    graph.edges.forEach { e ->
        if (e.from == e.to) return@forEach
        if (e.from !in 0 until n || e.to !in 0 until n) return@forEach
        if (!succ[e.from].contains(e.to)) succ[e.from].add(e.to)
        if (!pred[e.to].contains(e.from)) pred[e.to].add(e.from)
    }
    val rankOf = IntArray(n) { nodesMap[it.toString()]?.rank ?: 0 }
    val backChannel = BACK_CHANNEL_DP * density

    val routes = ArrayList<CfgRoute>(graph.edges.size)
    for (e in graph.edges) {
        if (e.from !in 0 until n || e.to !in 0 until n) continue
        val a = boxes.getOrNull(e.from) ?: continue
        val b = boxes.getOrNull(e.to) ?: continue
        val self = e.from == e.to
        val isBack = !self && rankOf[e.to] <= rankOf[e.from]
        val pts: List<Offset> = when {
            self -> listOf(
                Offset(a.right, a.top + a.h * 0.25f),
                Offset(a.right + backChannel, a.top + a.h * 0.25f),
                Offset(a.right + backChannel, a.top - a.h * 0.15f),
                Offset(a.cx, a.top - a.h * 0.15f),
                Offset(a.cx, a.top),
            )
            else -> {
                val raw = routesMap[e.from.toString() + "|" + e.to.toString()]
                if (raw != null && raw.size >= 2) {
                    raw.map { Offset(it.first - cx0, it.second - cy0) }
                } else if (isBack) {
                    val chanX = max(a.right, b.right) + backChannel
                    listOf(
                        Offset(a.right, a.cy), Offset(chanX, a.cy),
                        Offset(chanX, b.cy), Offset(b.right, b.cy),
                    )
                } else {
                    listOf(Offset(a.cx, a.bottom), Offset(b.cx, b.top))
                }
            }
        }
        routes.add(CfgRoute(e.from, e.to, e.kind, isBack, self, pts))
    }

    val entryIndex = (0 until n).filter { pred[it].isEmpty() }.minByOrNull { rankOf[it] } ?: -1
    val loopHeads = HashSet<Int>()
    val returns = HashSet<Int>()
    for (i in 0 until n) {
        if (succ[i].isEmpty()) returns.add(i)
    }
    graph.edges.forEach { e ->
        if (e.from in 0 until n && e.to in 0 until n && e.from != e.to && rankOf[e.to] <= rankOf[e.from]) {
            loopHeads.add(e.to)
        }
    }

    return CfgLayoutResult(boxes, routes, maxX - minX, maxY - minY, entryIndex, loopHeads, returns)
}

// ───────────────────────── Canvas 绘制 ─────────────────────────

/** 圆角正交折线：拐角用三次贝塞尔近似二次圆角（避免 quadraticTo/quadraticBezierTo 的版本差异）。 */
private fun roundedOrthoPath(pts: List<Offset>, radius: Float): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 1) return path
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    for (i in 1 until pts.size - 1) {
        val p = pts[i - 1]
        val c = pts[i]
        val n = pts[i + 1]
        val inLen = sqrt((c.x - p.x) * (c.x - p.x) + (c.y - p.y) * (c.y - p.y))
        val outLen = sqrt((n.x - c.x) * (n.x - c.x) + (n.y - c.y) * (n.y - c.y))
        if (inLen < 0.5f || outLen < 0.5f) {
            path.lineTo(c.x, c.y)
            continue
        }
        val r = min(radius, min(inLen / 2f, outLen / 2f))
        if (r < 0.5f) {
            path.lineTo(c.x, c.y)
            continue
        }
        val ax = c.x - (c.x - p.x) / inLen * r
        val ay = c.y - (c.y - p.y) / inLen * r
        val bx = c.x + (n.x - c.x) / outLen * r
        val by = c.y + (n.y - c.y) / outLen * r
        path.lineTo(ax, ay)
        // a -> c -> b 的二次圆角，用三次贝塞尔等价近似
        path.cubicTo(
            ax + (c.x - ax) * 2f / 3f, ay + (c.y - ay) * 2f / 3f,
            bx + (c.x - bx) * 2f / 3f, by + (c.y - by) * 2f / 3f,
            bx, by,
        )
    }
    val last = pts[pts.size - 1]
    path.lineTo(last.x, last.y)
    return path
}

private fun DrawScope.arrowHead(tip: Offset, from: Offset, color: Color, sizePx: Float) {
    var dx = tip.x - from.x
    var dy = tip.y - from.y
    var len = sqrt(dx * dx + dy * dy)
    if (len < 0.001f) {
        dx = 0f
        dy = 1f
        len = 1f
    }
    val ux = dx / len
    val uy = dy / len
    val px = -uy
    val py = ux
    val baseX = tip.x - ux * sizePx
    val baseY = tip.y - uy * sizePx
    val path = Path()
    path.moveTo(tip.x, tip.y)
    path.lineTo(baseX + px * sizePx * 0.5f, baseY + py * sizePx * 0.5f)
    path.lineTo(baseX - px * sizePx * 0.5f, baseY - py * sizePx * 0.5f)
    path.close()
    drawPath(path, color)
}

private fun fitText(paint: Paint, text: String, maxWidth: Float): String {
    if (text.isEmpty() || maxWidth <= 0f) return ""
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1) {
        val candidate = text.take(end) + "…"
        if (paint.measureText(candidate) <= maxWidth) return candidate
        end--
    }
    return ""
}

// ───────────────────────── 背景 / 边路径 / 拖动 / 小地图 ─────────────────────────

/** 解析 rizin pdfj（函数反汇编 JSON）→ 块入口地址 → 指令行列表。 */
internal fun parsePdfjInsns(jsonText: String): Map<Long, List<String>> {
    if (jsonText.isBlank()) return emptyMap()
    return try {
        val o = JSONObject(jsonText)
        val blocks = o.optJSONArray("blocks") ?: return emptyMap()
        val m = HashMap<Long, List<String>>()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            val addr = parseCfgAddr(b.opt("addr")?.toString() ?: "")
            if (addr < 0L) continue
            val ops = b.optJSONArray("ops") ?: continue
            val lines = ArrayList<String>(ops.length())
            for (j in 0 until ops.length()) {
                val op = ops.optJSONObject(j) ?: continue
                val t = firstNonBlankText(op, "disasm", "opcode", "text", "code")
                if (t.isNotBlank()) lines.add(t.lineSequence().firstOrNull().orEmpty().trim())
            }
            if (lines.isNotEmpty()) m[addr] = lines
        }
        m
    } catch (_: Exception) {
        emptyMap()
    }
}

/**
 * 解析 `agf json`（块级控制流图）：`{"nodes":[{"title":"0x1234","body":"<多行反汇编>","offset":1234}]}`。
 *
 * ⚠ rizin 的 `agf` 是「格式参数」型命令（`agf json`），**没有** `agfj` 后缀写法；
 * 而 `pdfj` 的顶层是**线性指令数组**（`[{"offset":..,"disasm":..}]`，没有 `blocks` 字段）——
 * 旧解析按 `{blocks:[…]}` 取值恒为空，这就是控制流节点列表「N 条指令」恒为 0 的根因。
 */
/**
 * 剥离 rizin 输出的 ANSI 颜色码（`\u001b[31m` 等）。
 * rizin 的 disasm 默认带色，Compose 不认控制符 —— 截图里就出现了 `[31m[37m` 这样的泄漏。
 * 只认「ESC + [ + 数字/分号 + 字母」形式，避免误伤 `mov [x0], x1` 这类合法括号。
 */
internal fun stripAnsi(s: String): String {
    // rizin 的 disasm 输出带 ANSI 颜色码（0x1B + '[' + 数字 + 终止字母），Compose 不认控制符，
    // 于是界面里就直接漏出 '[31m' 这种残渣（用户截图可见）。这里做字符级剥离。
    if (s.indexOf(27.toChar()) < 0) return s
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == 27.toChar() && i + 1 < s.length && s[i + 1] == '[') {
            i += 2
            while (i < s.length && s[i] !in 'A'..'Z' && s[i] !in 'a'..'z') i++
            if (i < s.length) i++
        } else {
            sb.append(ch)
            i++
        }
    }
    return sb.toString()
}

internal fun parseGraphInsns(jsonText: String): Map<Long, List<String>> {
    if (jsonText.isBlank()) return emptyMap()
    return try {
        val root = JSONObject(jsonText)
        val nodes = root.optJSONArray("nodes") ?: return emptyMap()
        val m = HashMap<Long, List<String>>()
        for (i in 0 until nodes.length()) {
            val nd = nodes.optJSONObject(i) ?: continue
            val addr = parseCfgAddr((nd.opt("offset") ?: "").toString()).takeIf { it >= 0L }
                ?: parseCfgAddr(nd.optString("title"))
            if (addr < 0L) continue
            val body = nd.optString("body")
            if (body.isBlank()) continue
            val lines = stripAnsi(body).split('\n').mapNotNull { cleanCfgInsnLine(it) }.filter { it.isNotBlank() }
            if (lines.isNotEmpty()) m[addr] = lines
        }
        m
    } catch (_: Exception) {
        emptyMap()
    }
}

/** 去掉图节点 body 里的地址前缀（"0x1234  mov x0, x1" → "mov x0, x1"）。 */
private fun cleanCfgInsnLine(raw: String): String? {
    val t = raw.trim().trimEnd()
    if (t.isEmpty()) return null
    val m = Regex("^0x[0-9a-fA-F]+:?\\s+(.*)$").find(t)
    val body = (m?.groupValues?.get(1) ?: t).trim()
    // rizin 把注释（"; sym.xxx(...)"）也当作 body 的一行，会污染「N 条指令」计数与首行摘要。
    if (body.startsWith(";") || body.startsWith("//")) return null
    return body
}

/**
 * 一条线性指令：off=指令地址，text=反汇编文本，ptr=该指令引用的地址（无则 -1）。
 * pdfj 的每项形如 `{"offset":n,"disasm":"..","ptr":n?}`，其中 ptr 就是「数据/字符串引用」的来源。
 */
internal data class CfgOp(val off: Long, val text: String, val ptr: Long)

/** 解析 `pdfj`（线性指令数组）：顶层就是数组，每项含 offset / disasm / 可选 ptr。 */
internal fun parsePdfjOps(jsonText: String): List<CfgOp> {
    if (jsonText.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(jsonText)
        val out = ArrayList<CfgOp>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val off = o.optLong("offset", -1L)
            val d = o.optString("disasm").ifBlank { o.optString("opcode") }
            if (off < 0L || d.isBlank()) continue
            val text = stripAnsi(d).lineSequence().firstOrNull().orEmpty().trim()
            if (text.isBlank()) continue
            val ptr = o.optLong("ptr", -1L)
            out.add(CfgOp(off, text, if (ptr > 0L) ptr else -1L))
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

/** 解析 `pdfj`（线性指令数组，顶层就是数组）：`[{"offset":n,"disasm":"mov x0, x1"}]`。 */
internal fun parsePdfjLinear(jsonText: String): List<Pair<Long, String>> {
    if (jsonText.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(jsonText)
        val out = ArrayList<Pair<Long, String>>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val off = o.optLong("offset", -1L)
            val d = o.optString("disasm").ifBlank { o.optString("opcode") }
            if (off >= 0L && d.isNotBlank()) {
                val clean = stripAnsi(d).lineSequence().firstOrNull().orEmpty().trim()
                if (clean.isNotBlank()) out.add(off to clean)
            }
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

/** 解析 java 引擎伪 C：按 `label_<hex>:` 切分 → 块入口地址 → 伪C 行列表。 */
internal fun parsePseudoBlocks(text: String): Map<Long, List<String>> {
    if (text.isBlank()) return emptyMap()
    val m = LinkedHashMap<Long, MutableList<String>>()
    val re = Regex("^label_([0-9a-fA-F]+):?$")
    var cur = -1L
    text.lineSequence().forEach { raw ->
        val t = raw.trim()
        if (t.isEmpty() || t.startsWith("//")) return@forEach
        val lm = re.find(t)
        if (lm != null) {
            val a = lm.groupValues[1].toLongOrNull(16)
            if (a != null) {
                cur = a
                m.getOrPut(a) { ArrayList() }
            }
        } else if (cur >= 0L) {
            m[cur]?.add(t)
        }
    }
    return m
}

internal fun nextBgStyle(cur: String): String = when (cur) {
    "grid" -> "cobweb"
    "cobweb" -> "honeycomb"
    "honeycomb" -> "radar"
    "radar" -> "none"
    else -> "grid"
}

internal fun nextRouting(cur: String): String = when (cur) {
    "ortho" -> "polyline"
    "polyline" -> "spline"
    else -> "ortho"
}

internal fun bgStyleLabel(zh: Boolean, s: String): String = when (s) {
    "none" -> if (zh) "背景:无" else "BG:None"
    "cobweb" -> if (zh) "背景:蛛网" else "BG:Web"
    "honeycomb" -> if (zh) "背景:蜂窝" else "BG:Honeycomb"
    "radar" -> if (zh) "背景:雷达" else "BG:Radar"
    else -> if (zh) "背景:网格" else "BG:Grid"
}

internal fun routeStyleLabel(zh: Boolean, s: String): String = when (s) {
    "polyline" -> if (zh) "边:折线" else "Edge:Poly"
    "spline" -> if (zh) "边:样条" else "Edge:Spline"
    else -> if (zh) "边:正交" else "Edge:Ortho"
}

/** 直线折线路径（第二种边路由风格）。 */
private fun polylineCfgPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
    return path
}

/** Catmull-Rom → 三次贝塞尔：平滑通过所有控制点（第三种边路由风格）。 */
private fun splineCfgPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 1) return path
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    for (i in 0 until pts.size - 1) {
        val p0 = if (i == 0) pts[0] else pts[i - 1]
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = if (i + 2 < pts.size) pts[i + 2] else pts[pts.size - 1]
        val c1x = p1.x + (p2.x - p0.x) / 6f
        val c1y = p1.y + (p2.y - p0.y) / 6f
        val c2x = p2.x - (p3.x - p1.x) / 6f
        val c2y = p2.y - (p3.y - p1.y) / 6f
        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
    return path
}

/** 应用手动拖动偏移生成有效布局（不改动原始布局；边端点随节点平移）。 */
internal fun applyCfgDrag(layout: CfgLayoutResult, offs: Map<Int, Offset>): CfgLayoutResult {
    if (offs.isEmpty()) return layout
    val boxes = ArrayList<CfgNodeBox>(layout.boxes.size)
    layout.boxes.forEach { b ->
        val o = if (b.isDummy) null else offs[b.index]
        boxes += if (o == null) b else CfgNodeBox(b.index, b.cx + o.x, b.cy + o.y, b.w, b.h, b.addrText, b.lines)
    }
    val routes = ArrayList<CfgRoute>(layout.routes.size)
    layout.routes.forEach { r ->
        val of = offs[r.from]
        val ot = offs[r.to]
        if (of == null && ot == null) {
            routes += r
        } else {
            val pts = r.points.toMutableList()
            if (pts.isNotEmpty()) {
                if (of != null) pts[0] = Offset(pts[0].x + of.x, pts[0].y + of.y)
                val li = pts.size - 1
                if (ot != null && li > 0) pts[li] = Offset(pts[li].x + ot.x, pts[li].y + ot.y)
            }
            routes += CfgRoute(r.from, r.to, r.kind, r.isBack, r.isSelf, pts)
        }
    }
    return CfgLayoutResult(
        boxes, routes, layout.width, layout.height,
        layout.entryIndex, layout.loopHeadIndices, layout.returnIndices,
    )
}

/** 背景图案绘制（网格 / 蛛网 / 蜂窝 / 雷达 / 无）。 */
private fun DrawScope.drawCfgBackground(
    bgStyle: String,
    colors: androidx.compose.material3.ColorScheme,
    density: Float,
    sc: Float,
    viewportSize: Size,
    originX: Float,
    originY: Float,
) {
    if (bgStyle == "none") return
    val soft = colors.outlineVariant.copy(alpha = 0.32f)
    when (bgStyle) {
        "cobweb" -> {
            val c = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
            val maxR = sqrt(c.x * c.x + c.y * c.y) + 40f
            val ring = 46f * density * sc
            if (ring >= 12f) {
                var r = ring
                var rg = 0
                while (r < maxR && rg < 200) {
                    drawCircle(soft, radius = r, center = c, style = Stroke(1f))
                    r += ring
                    rg++
                }
            }
            var a = 0f
            var ag = 0
            while (a < 360f && ag < 24) {
                val rad = a * PI.toFloat() / 180f
                drawLine(soft, c, Offset(c.x + cos(rad) * maxR, c.y + sin(rad) * maxR), strokeWidth = 1f)
                a += 30f
                ag++
            }
        }
        "honeycomb" -> {
            val rr = 30f * density * sc
            if (rr >= 10f) {
                val dx = 1.5f * rr
                val dy = sqrt(3f) * rr
                var col = 0
                var x = -dx
                var cg = 0
                while (x < viewportSize.width + dx && cg < 120) {
                    var y = if (col % 2 == 0) 0f else dy / 2f
                    var yg = 0
                    while (y < viewportSize.height + dy && yg < 160) {
                        drawCfgHexagon(Offset(x, y), rr, soft)
                        y += dy
                        yg++
                    }
                    x += dx
                    col++
                    cg++
                }
            }
        }
        "radar" -> {
            val c = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
            val maxR = sqrt(c.x * c.x + c.y * c.y) + 40f
            val ring = 54f * density * sc
            if (ring >= 14f) {
                var r = ring
                var rg = 0
                while (r < maxR && rg < 120) {
                    drawCircle(soft, radius = r, center = c, style = Stroke(1f))
                    r += ring
                    rg++
                }
            }
            drawLine(soft, Offset(0f, c.y), Offset(viewportSize.width, c.y), strokeWidth = 1f)
            drawLine(soft, Offset(c.x, 0f), Offset(c.x, viewportSize.height), strokeWidth = 1f)
        }
        else -> {
            // 屏幕空间最小间距 16px：否则中大图（scale 中等）会每帧画 1~2 万个圆点，
            // 手势直接被压死 —— 与「切完整模式后图控制不了」叠加。
            val step = 42f * density * sc
            if (step >= 20f && step <= max(viewportSize.width, viewportSize.height) * 2f) {
                val fadeIn = ((sc - 0.35f) / 1.65f).coerceIn(0f, 1f)
                val dotColor = colors.outlineVariant.copy(alpha = 0.10f + 0.28f * fadeIn)
                // 一次 drawPoints 画完整个点阵。原来每个点一次 drawCircle（= 一次 draw call），
                // 1080p 屏在 16px 间距下就是上万次调用 —— 拖动时手机发烫的主要来源之一。
                val x0 = ((originX % step) + step) % step
                val y0 = ((originY % step) + step) % step
                val cols = if (x0 < viewportSize.width) (((viewportSize.width - x0) / step).toInt() + 1) else 0
                val rows = if (y0 < viewportSize.height) (((viewportSize.height - y0) / step).toInt() + 1) else 0
                if (cols > 0 && rows > 0) {
                    // 一次 drawPoints 提交整个点阵（1 次 draw call）。原来是**每个点一次 drawCircle**，
                    // 1080p 屏 16px 间距下就是上万次 draw call —— 拖动时手机发烫的主要来源之一。
                    // 本 Compose 版本的 drawPoints 只有 List<Offset> 重载（无 FloatArray），
                    // 所以顺带把屏幕最小间距从 16px 提到 20px，点数再降 ~35%。
                    val pts = ArrayList<Offset>(cols * rows)
                    var gx = x0
                    for (i in 0 until cols) {
                        var gy = y0
                        for (j in 0 until rows) {
                            pts.add(Offset(gx, gy))
                            gy += step
                        }
                        gx += step
                    }
                    drawPoints(pts, PointMode.Points, dotColor, strokeWidth = 1.8f, cap = StrokeCap.Round)
                }
            }
        }
    }
}

private fun DrawScope.drawCfgHexagon(c: Offset, r: Float, color: Color) {
    val path = Path()
    for (i in 0 until 6) {
        val rad = (60f * i - 30f) * PI.toFloat() / 180f
        val x = c.x + cos(rad) * r
        val y = c.y + sin(rad) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color, style = Stroke(1f))
}

/** 右下角迷你导航图：全图缩略 + 当前视口框（对标 Exbin CfgMinimap）。 */
private fun DrawScope.drawCfgMinimap(
    layout: CfgLayoutResult,
    colors: androidx.compose.material3.ColorScheme,
    size: Size,
    viewport: IntSize,
    scale: Float,
    pan: Offset,
) {
    val gw = layout.width.coerceAtLeast(1f)
    val gh = layout.height.coerceAtLeast(1f)
    val s = min((size.width - 6f) / gw, (size.height - 6f) / gh)
    if (s <= 0f) return
    val cx = size.width / 2f
    val cy = size.height / 2f
    // 节点：入口块用暖黄（primary 与 #FFCA28 混合），其余 onSurfaceVariant（对标 Exbin CfgMinimap）
    val entryColor = lerp(colors.primary, Color(0xFF, 0xCA, 0x28), 0.4f)
    val nodeColor = colors.onSurfaceVariant
    // 节点几何只跟「布局 + 小地图尺寸」有关，缓存成两条 Path：每帧两次 drawPath 取代上千次 drawRect。
    val cacheKey = size.width.toInt().toString() + "x" + size.height.toInt().toString()
    val paths = layout.minimapCache.getOrPut(cacheKey) {
        val entryPath = Path()
        val nodePath = Path()
        layout.boxes.forEach { b ->
            if (b.isDummy) return@forEach
            val l = cx + b.left * s
            val t = cy + b.top * s
            val w = (b.w * s).coerceAtLeast(2f)
            val h = (b.h * s).coerceAtLeast(2f)
            val rr = RoundRect(l, t, l + w, t + h, CornerRadius(0f))
            if (b.index == layout.entryIndex) entryPath.addRoundRect(rr) else nodePath.addRoundRect(rr)
        }
        entryPath to nodePath
    }
    drawPath(paths.first, entryColor)
    drawPath(paths.second, nodeColor)
    if (viewport.width > 0 && viewport.height > 0 && scale > 0f) {
        val x0 = (0f - (viewport.width / 2f + pan.x)) / scale
        val y0 = (0f - (viewport.height / 2f + pan.y)) / scale
        val x1 = (viewport.width - (viewport.width / 2f + pan.x)) / scale
        val y1 = (viewport.height - (viewport.height / 2f + pan.y)) / scale
        val l = cx + min(x0, x1) * s
        val t = cy + min(y0, y1) * s
        val r = cx + max(x0, x1) * s
        val b = cy + max(y0, y1) * s
        // 视口已覆盖整幅图（内容比视口还小）时不必画导航框，否则小地图会变成一整块主色矩形
        val coversAll = (r - l) >= size.width - 8f && (b - t) >= size.height - 8f
        if (!coversAll) {
            // 对标 Exbin：视口 = primary 20% 填充 + primary 描边 1.5dp
            val vp = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f))
            drawRect(colors.primary.copy(alpha = 0.20f), topLeft = Offset(l, t), size = vp)
            drawRect(colors.primary, topLeft = Offset(l, t), size = vp, style = Stroke(1.5f))
        }
    }
}

// ───────────────────────── 组合视图 ─────────────────────────

/**
 * CFG 画布的显示参数。对标 Exbin 把「布局引擎 / 块内容 / 背景形状 / 边样式 / 拖动 / 小地图」
 * 放进设置项的做法：塔菲把这些收进分析页 ⋮ 菜单（画布本身只保留右下角工具条 + 左下角小地图）。
 */
internal class CfgDisplayState {
    /** 布局引擎：layered / dagre / elk / grid / force */
    var layoutMode by mutableStateOf("elk")
    /** 块内容：summary / asm / pseudo */
    var contentMode by mutableStateOf("summary")
    /** 背景样式：grid / cobweb / honeycomb / radar / none */
    var bgStyle by mutableStateOf("grid")
    /** 边路由：ortho / polyline / spline */
    var routing by mutableStateOf("ortho")
    /** 单指拖动节点（对标 Exbin KEY_FLOWCHART_DRAG） */
    var dragNode by mutableStateOf(false)
    /** 左下角小地图（对标 Exbin isFlowchartMiniMapEnabled） */
    var minimap by mutableStateOf(true)
    /** 布局方向 TB / LR（对标 Exbin GlobalCfg 画布右上角的 btnRankDir） */
    var rankDir by mutableStateOf("TB")
    /** 反汇编分析：引用字符串（对标 Exbin SettingsPrefs.KEY_ENABLE_STRING_REF） */
    var stringRef by mutableStateOf(true)
    /** 反汇编分析：解析函数名 bl 目标（对标 Exbin KEY_ENABLE_FUNC_NAME） */
    var funcName by mutableStateOf(true)
    /** 首页卡片闪动（对标 Exbin KEY_HOME_CARD_BLINK） */
    var homeBlink by mutableStateOf(true)
    /** 签名还原 IR 增强（对标 Exbin KEY_SIG_IR_ENHANCE） */
    var sigIrEnhance by mutableStateOf(true)
    /** 反编译引擎：r2dec+ / native / ghidra（对标 Exbin KEY_DECOMP_ENGINE） */
    var decompEngine by mutableStateOf("r2dec+")
}

/** 边样式按钮的图标（对标 Exbin CfgCanvasView.edgeStyleIcon）。 */
private fun edgeStyleIcon(routing: String): String = when (routing) {
    "polyline" -> "\u2571"   // ╱
    "spline" -> "\u2312"     // ⌒
    else -> "\u2514"          // └ 正交
}

/** Exbin CfgCanvasView 右下角工具按钮：48dp 方块、圆角 12dp、1dp 12% onSurface 描边、3dp 阴影。 */
@Composable
private fun CfgToolButton(glyph: String, iconSp: Float, primaryMix: Float? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val bg = if (primaryMix != null) lerp(cs.surfaceVariant, cs.primary, primaryMix) else cs.surfaceVariant
    Box(
        modifier = Modifier
            .size(48.dp)
            .shadow(3.dp, shape)
            .clip(shape)
            .background(bg)
            .border(BorderStroke(1.dp, cs.onSurface.copy(alpha = 0.12f)), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = iconSp.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
    }
}

/**
 * 布局方向 TB/LR 按钮（对标 Exbin `fragment_global_cfg.xml` 的 `btnRankDir`：44x44dp、
 * 1dp outline 描边、图标 ic_swap_direction、边距 12dp）。
 * `atStart` 为 true 时贴左上角（画布太矮、右下角工具条会顶上来的避让位）。
 */
@Composable
private fun CfgRankDirToggle(ui: CfgDisplayState, zh: Boolean, modifier: Modifier = Modifier, atStart: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AppShape.sm)
    val context = LocalContext.current
    Box(
        modifier = modifier
            .padding(start = if (atStart) 12.dp else 0.dp, end = if (atStart) 0.dp else 12.dp, top = 12.dp)
            .size(44.dp)
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outline), shape)
            .clickable {
                ui.rankDir = if (ui.rankDir.equals("TB", true)) "LR" else "TB"
                Toast.makeText(
                    context,
                    (if (zh) "布局方向: " else "layout direction: ") + ui.rankDir,
                    Toast.LENGTH_SHORT,
                ).show()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.SwapHoriz,
            contentDescription = if (zh) "切换布局方向 (TB/LR)" else "toggle layout direction (TB/LR)",
            tint = cs.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * CFG 图形画布。json 为 rzCfg 原始 JSON；空/非法 JSON 时显示「无 CFG 数据」而不是崩溃。
 */
@Composable
internal fun CfgCanvas(
    json: String,
    zh: Boolean,
    modifier: Modifier = Modifier,
    ui: CfgDisplayState = remember { CfgDisplayState() },
    blockLines: Map<Long, List<String>> = emptyMap(),
    fnLabel: String = "",
    highlightTexts: Set<String> = emptySet(),
    focusText: String = "",
    focusToken: Int = 0,
    /**
     * 节点点击回调（index, addrText）。非空时改为「回调外部处理」（如调用图：点击函数节点弹出该函数的
     * 基本块级 CFG 弹窗），不再在画布内弹「块详情」小浮层。
     */
    onNodeClick: ((index: Int, addrText: String) -> Unit)? = null,
    /**
     * 是否在画布内显示「布局方向 TB/LR」按钮（Exbin `fragment_global_cfg.xml` 的 `btnRankDir`，
     * 只有全局调用图画布有）。放在画布内部是为了能与右下角工具条做**精确避让** —— 画布矮时
     * 工具条会顶上来，二者曾重叠。
     */
    showRankDir: Boolean = false,
    /**
     * 覆盖布局引擎。调用图的「完整模式」节点上千时，分层布局（ELK/自研）会把图拉成一条
     * 极长的链 —— fit 之后 scale 掉到 0.0x，整张图看起来就是「一条线」，既看不清也拖不动。
     * 这种规模下改用紧凑网格布局（layoutCfgGrid）才有意义：行列均衡、节点尺寸可读。
     */
    layoutOverride: String? = null,
) {
    val density = LocalDensity.current.density
    val layoutModeEff = layoutOverride ?: ui.layoutMode
    val baseGraph = remember(json) { cfgParseCached(json) }
    // 块内容模式：summary=首行摘要；asm=块内显示该块完整指令（对标 Exbin BLOCK_CONTENT_ASM）。
    val asmBlocks = ui.contentMode != "summary" && blockLines.isNotEmpty()
    val maxLines = if (asmBlocks) ASM_BLOCK_MAX_LINES else 2
    val graph = remember(baseGraph, asmBlocks, blockLines) {
        if (!asmBlocks) baseGraph else baseGraph.copy(
            blocks = baseGraph.blocks.map { b ->
                val ins = blockLines[b.addrValue]
                if (ins.isNullOrEmpty()) b else b.copy(summary = ins.joinToString("\n"))
            },
        )
    }
    // 布局在后台线程算（ELK 大图可达几十秒；原先在 composition 里同步跑会把 UI 线程卡死 → 手势全部失灵）。
    // 布局键：引擎 / 方向 / 块行数（随 asmBlocks 变）+ JSON 内容指纹。切回已算过的模式时它完全一致。
    val layoutKey = "$layoutModeEff|${ui.rankDir}|$maxLines|${json.length}:${json.hashCode()}"
    // 布局代次：只有最新一代的结果才允许写回状态（切换模式后旧任务完成时必须丢弃）。
    val layoutGen = remember { AtomicInteger(0) }
    // 切模式时状态**同步**重置为该模式的缓存值（命中则立即可用，不再闪一帧加载态、也不残留上一个模式的图）。
    val layoutCached = cfgLayoutCacheGet(layoutKey)
    var layout by remember(layoutKey, graph) { mutableStateOf(layoutCached ?: EMPTY_CFG_LAYOUT) }
    var layoutReady by remember(layoutKey, graph) { mutableStateOf(layoutCached != null) }
    LaunchedEffect(layoutKey, graph) {
        val cached = cfgLayoutCacheGet(layoutKey)
        if (cached != null) {
            layout = cached
            layoutReady = true
            return@LaunchedEffect
        }
        val gen = layoutGen.incrementAndGet()
        val g = graph
        val d = density
        val mode = layoutModeEff
        val rd = ui.rankDir
        val ml = maxLines
        layoutReady = false
        val res = try {
            withContext(Dispatchers.Default) {
                // 协作式取消：布局是纯计算（无挂起点），必须自己检查 Job 状态才会及时退出，
                // 否则切走后旧的大图布局仍占着线程跑完，堆积就是「第二次切卡住」的另一半原因。
                val job = kotlin.coroutines.coroutineContext[Job]
                val cancelled = { job != null && !job.isActive }
                when (mode) {
                    "grid" -> layoutCfgGrid(g, d, ml)
                    "force" -> layoutCfgForce(g, d, ml)
                    "dagre" -> layoutCfgGraphDagre(g, d, ml, "dagre", rd, cancelled)
                    "elk" -> layoutCfgGraphDagre(g, d, ml, "elk", rd, cancelled)
                    else -> fastCfgLayout(g, d, ml, rd, cancelled)
                }
            }
        } catch (e: CancellationException) {
            // 取消不是错误：绝不写回状态（旧实现用 runCatching 会吞掉取消，把 layout 置空 → 白屏）。
            throw e
        } catch (e: Throwable) {
            EMPTY_CFG_LAYOUT
        }
        if (gen == layoutGen.get()) {
            layout = res
            layoutReady = true
            cfgLayoutCachePut(layoutKey, res)
        }
    }
    // rzCfg 返回 err JSON 时给出结构化提示，而不是只显示「空图」。
    val errHint = remember(json) {
        runCatching {
            val o = JSONObject(json)
            o.optJSONObject("error")?.optString("message").orEmpty().ifBlank { o.optString("message") }
        }.getOrDefault("")
    }

    var scale by remember(graph) { mutableStateOf(1f) }
    var pan by remember(graph) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember(graph) { mutableStateOf(-1) }
    var fitted by remember(graph) { mutableStateOf(false) }
    // 手势进行中：临时降级绘制（不画文字/箭头），松手 180ms 后恢复 —— 大图上这是「能不能拖动」的分水岭。
    var interacting by remember { mutableStateOf(false) }
    // 手势时间戳用 AtomicLong 而不是 State：每次手势事件都写 State 会让整页每帧重组
    //（比不降级还慢）。这里只在「开始交互 / 结束交互」各写一次 interacting，中间只更新时间戳。
    val lastGestureAt = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(120)
            if (interacting && System.currentTimeMillis() - lastGestureAt.get() > 180L) {
                interacting = false
            }
        }
    }
    // 大图自动进入简化视图（只画块骨架）：块数 > 260 时只画骨架，保证大图流畅。
    val simpleView = graph.blocks.size > 260
    // 单指拖动节点后的位置偏移。
    var dragOffsets by remember(graph) { mutableStateOf<Map<Int, Offset>>(emptyMap()) }
    // 点击块后弹出的块详情锚点（画布坐标；null = 无弹层）。
    var popupAt by remember(graph) { mutableStateOf<Offset?>(null) }

    val ctx = LocalContext.current
    val densityObj = LocalDensity.current
    // 应用手动拖动后的有效布局（绘制 / 命中 / 导出共用）。
    val effective = remember(layout, dragOffsets) { applyCfgDrag(layout, dragOffsets) }
    val scaleS = rememberUpdatedState(scale)
    val panS = rememberUpdatedState(pan)
    val viewportS = rememberUpdatedState(viewport)
    val dragModeS = rememberUpdatedState(ui.dragNode)
    val effectiveS = rememberUpdatedState(effective)

    val colors = MaterialTheme.colorScheme

    fun applyFit() {
        if (viewport.width <= 0 || viewport.height <= 0) return
        if (layout.boxes.isEmpty()) {
            scale = 1f
            pan = Offset.Zero
            return
        }
        val w = layout.width.coerceAtLeast(1f) + 80f
        val h = layout.height.coerceAtLeast(1f) + 80f
        // 对标 Exbin CfgCanvasView.resetView()：fitAll + 40px 内边距、居中显示（画布无悬浮面板，无需预留安全区）。
        // 下限 0.05：完整模式要能一眼看到整张图。之前卡在 0.22 时 400 块只显示中间一小块、
        // 还偏在右下角，用户以为「视图卡住/控制不了」。缩到 0.05 时节点走 dotMode（屏幕固定半径
        // 的圆点）、连线宽度也不随缩放变细，所以「小但看得见」。
        scale = min(viewport.width / w, viewport.height / h).coerceIn(0.05f, 2.5f)
        pan = Offset.Zero
    }

    /** 以视口中心为锚点缩放（对标 Exbin CfgCanvasView.zoomAtCenter）。 */
    fun zoomCenter(factor: Float) {
        if (viewport.width <= 0 || viewport.height <= 0) return
        val ns = (scale * factor).coerceIn(CFG_MIN_SCALE, CFG_MAX_SCALE)
        if (ns == scale) return
        pan = pan * (ns / scale)
        scale = ns
    }

    LaunchedEffect(layout, layoutReady, viewport) {
        if (layoutReady && !fitted && viewport.width > 0 && viewport.height > 0 && layout.boxes.isNotEmpty()) {
            applyFit()
            fitted = true
        }
    }
    // 搜索命中聚焦（对齐 Explorer So GlobalCfgFragment.gotoMatch → focusNode）
    LaunchedEffect(focusToken) {
        if (focusToken <= 0 || focusText.isBlank()) return@LaunchedEffect
        val box = effective.boxes.firstOrNull { !it.isDummy && it.addrText == focusText } ?: return@LaunchedEffect
        selected = box.index
        pan = Offset(-box.cx * scale, -box.cy * scale)
    }

    val shape = RoundedCornerShape(AppShape.md)
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(shape)
                .background(colors.surfaceContainerLow)
                .border(BorderStroke(1.dp, colors.outlineVariant), shape)
                .onSizeChanged { viewport = it }
                .pointerInput(layout, ui.dragNode) {
                    if (!ui.dragNode) return@pointerInput
                    var curIdx = -1
                    detectDragGestures(
                        onDragStart = { pos ->
                            val sc = scaleS.value
                            if (sc > 0f) {
                                val originX = viewportS.value.width / 2f + panS.value.x
                                val originY = viewportS.value.height / 2f + panS.value.y
                                val wx = (pos.x - originX) / sc
                                val wy = (pos.y - originY) / sc
                                curIdx = effectiveS.value.boxes.lastOrNull { it.contains(wx, wy) }?.index ?: -1
                                if (curIdx >= 0) selected = curIdx
                            }
                        },
                        onDragEnd = { curIdx = -1 },
                        onDragCancel = { curIdx = -1 },
                        onDrag = { change, drag ->
                            val sc = scaleS.value
                            if (curIdx >= 0 && sc > 0f) {
                                val prev = dragOffsets[curIdx] ?: Offset.Zero
                                dragOffsets = dragOffsets + (curIdx to Offset(prev.x + drag.x / sc, prev.y + drag.y / sc))
                            }
                            change.consume()
                        },
                    )
                }
                .pointerInput(effective) {
                    detectTapGestures(
                        onDoubleTap = { applyFit() },
                    ) { pos ->
                        val originX = viewport.width / 2f + pan.x
                        val originY = viewport.height / 2f + pan.y
                        val wx = (pos.x - originX) / scale
                        val wy = (pos.y - originY) / scale
                        val hitBox = effective.boxes.lastOrNull { it.contains(wx, wy) }
                        val hit = hitBox?.index ?: -1
                        selected = hit
                        if (hit >= 0 && onNodeClick != null && hitBox != null) {
                            popupAt = null
                            onNodeClick.invoke(hit, hitBox.addrText)
                        } else {
                            popupAt = if (hit >= 0) Offset(pos.x, pos.y) else null
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, panChange, zoom, _ ->
                        lastGestureAt.set(System.currentTimeMillis())
                        if (!interacting) interacting = true
                        scale = (scale * zoom).coerceIn(CFG_MIN_SCALE, CFG_MAX_SCALE)
                        if (!dragModeS.value) pan += panChange
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCfgScene(
                    effective, colors, density, scale, pan, size,
                    simpleView || interacting, selected, ui.bgStyle, ui.routing, highlightTexts,
                    // 手势进行中不画箭头（每帧上千次 drawLine 会把拖动压死）；静止时画，
                    // 否则大图（>260 块进 simpleView）永远没有方向指示，看不出调用指向。
                    arrows = !interacting && effective.routes.size <= 1200,
                )
            }

            // 布局在后台线程计算中（ELK 大图尤其慢）：显示加载态，而不是先闪一屏「空图」
            if (!layoutReady && graph.blocks.isNotEmpty()) {
                Box(
                    Modifier.fillMaxSize().background(colors.surfaceContainerLow.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = colors.primary)
                        Text(
                            if (zh) "正在布局…" else "Laying out…",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            if (layoutReady && layout.boxes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            if (zh) "无 CFG 数据（空图）" else "No CFG data (empty graph)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        if (errHint.isNotBlank()) {
                            Text(
                                errHint,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // ── 点击块的浮层（对标 Exbin CfgCanvasView.drawBlockPopup：块详情画在画布内）──
            val selBlock = if (selected >= 0) graph.blocks.getOrNull(selected) else null
            val popupAnchor = popupAt
            if (selBlock != null && popupAnchor != null) {
                val popupW = 272.dp
                val popupWPx = with(densityObj) { popupW.toPx() }
                val px = (popupAnchor.x + 12f).coerceIn(8f, (viewport.width - popupWPx - 8f).coerceAtLeast(8f))
                val py = (popupAnchor.y + 12f).coerceIn(8f, (viewport.height - 170f).coerceAtLeast(8f))
                val succ = graph.edges.filter { it.from == selBlock.index }
                Surface(
                    shape = RoundedCornerShape(AppShape.sm),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    tonalElevation = 0.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier.offset { IntOffset(px.toInt(), py.toInt()) }.width(popupW),
                ) {
                    Column(
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                selBlock.addrText + (if (selBlock.endText.isNotBlank()) " \u2026 " + selBlock.endText else ""),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "\u2715",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AppShape.xs))
                                    .clickable { popupAt = null; selected = -1 }
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                        if (selBlock.summary.isNotBlank()) {
                            Text(
                                selBlock.summary,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = AppText.label,
                                color = colors.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            if (succ.isEmpty()) {
                                if (zh) "后继：无（汇聚/返回块）" else "successors: none"
                            } else {
                                (if (zh) "后继：" else "successors: ") + succ.joinToString("  ") { e ->
                                    val addr = graph.blocks.getOrNull(e.to)?.addrText ?: "#" + e.to
                                    when (e.kind) {
                                        "fail" -> "fail\u2192" + addr
                                        "edge" -> "\u2192" + addr
                                        else -> "jump\u2192" + addr
                                    }
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // ── 右下角工具条（对齐 Exbin CfgCanvasView.drawZoomButtons：5 个 48dp 按钮、间距 12dp、边距 16dp）──
            // 竖排 5 个的总高 = 5*48 + 4*12 + 16 = 304dp；画布不够高时它会顶到画布顶部、与「布局方向」按钮
            // 相撞（用户报告的 TB/LR 与缩放按钮重叠）。因此高度不足时自动降级为两列（总高 184dp），仍贴右下角。
            val exportPng: () -> Unit = {
                val w = (layout.width + 80f).coerceAtLeast(320f)
                val h = (layout.height + 80f).coerceAtLeast(240f)
                val p = exportDrawToPng(
                    context = ctx,
                    fileName = "cfg_" + System.currentTimeMillis() + ".png",
                    widthPx = w.toInt(),
                    heightPx = h.toInt(),
                    density = densityObj,
                ) {
                    drawCfgScene(effective, colors, density, 1f, Offset.Zero, Size(w, h), false, -1, ui.bgStyle, ui.routing, emptySet(), arrows = true)
                }
                Toast.makeText(
                    ctx,
                    if (p != null) (if (zh) "已导出：$p" else "saved: $p") else (if (zh) "导出失败" else "export failed"),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            val canvasHeightDp = with(densityObj) { viewport.height.toDp().value }
            if (canvasHeightDp < 304f) {
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CfgToolButton("+", 22f) { zoomCenter(1.25f) }
                        CfgToolButton("\u2212", 22f) { zoomCenter(0.80f) }
                        CfgToolButton("\u27F3", 22f) { applyFit(); fitted = true }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CfgToolButton(edgeStyleIcon(ui.routing), 15.4f, 0.12f) { ui.routing = nextRouting(ui.routing) }
                        CfgToolButton("\u2B07", 17.6f, 0.08f) { exportPng() }
                    }
                }
            } else {
                Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CfgToolButton("+", 22f) { zoomCenter(1.25f) }
                    CfgToolButton("\u2212", 22f) { zoomCenter(0.80f) }
                    CfgToolButton("\u27F3", 22f) { applyFit(); fitted = true }
                    CfgToolButton(edgeStyleIcon(ui.routing), 15.4f, 0.12f) { ui.routing = nextRouting(ui.routing) }
                    CfgToolButton("\u2B07", 17.6f, 0.08f) { exportPng() }
                }
            }

            // ── 布局方向 TB/LR（Exbin fragment_global_cfg.xml 的 btnRankDir：44x44dp、top|end 各 12dp）──
            // 与右下角工具条做精确避让：工具条实际高度（1 列 304dp / 2 列 184dp）+ 按钮 44dp + 24dp 间距
            // 超过画布高度时，按钮让位到左上角 —— 保证「TB/LR 与缩放按钮」永不重叠。
            if (showRankDir) {
                val toolbarH = if (canvasHeightDp < 304f) 184f else 304f
                val atStart = canvasHeightDp < toolbarH + 44f + 24f
                CfgRankDirToggle(
                    ui,
                    zh,
                    Modifier.align(if (atStart) Alignment.TopStart else Alignment.TopEnd),
                    atStart,
                )
            }

            // ── 左下角小地图（完全对齐 Exbin CfgMinimap：140x100dp、圆角 8dp、边距 12dp）──
            // 仅在「值得导航」时显示：≥2 个真实节点（单节点时只是一块色块 + 满图视口框）
            if (ui.minimap && effective.boxes.count { !it.isDummy } >= 2) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = lerp(colors.surface, colors.surfaceVariant, 0.3f).copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, colors.outline),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp, bottom = 16.dp)
                        .size(140.dp, 100.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(effective, scale, pan, viewport) {
                            detectTapGestures { pos ->
                                val sz = size
                                val gw = effectiveS.value.width.coerceAtLeast(1f)
                                val gh = effectiveS.value.height.coerceAtLeast(1f)
                                val s = min((sz.width - 4f) / gw, (sz.height - 4f) / gh)
                                if (s > 0f) {
                                    val wx = (pos.x - sz.width / 2f) / s
                                    val wy = (pos.y - sz.height / 2f) / s
                                    pan = Offset(-wx * scaleS.value, -wy * scaleS.value)
                                }
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCfgMinimap(effective, colors, size, viewport, scale, pan)
                    }
                }
            }
        }
    }
}

/** 把全部边按颜色合并成 3 条世界坐标 Path（缓存到布局对象上，routing + density 作键）。 */
private fun CfgLayoutResult.mergedEdgePaths(routing: String, density: Float): Triple<Path, Path, Path> {
    val key = routing + "|" + density
    edgePathCache[key]?.let { return it }
    val jump = Path()
    val fail = Path()
    val back = Path()
    val radius = 9f * density
    routes.forEach { r ->
        if (r.points.size < 2) return@forEach
        val target = when {
            r.isBack -> back
            r.kind == "fail" -> fail
            else -> jump
        }
        val one = when (routing) {
            "polyline" -> polylineCfgPath(r.points)
            "spline" -> splineCfgPath(r.points)
            else -> roundedOrthoPath(r.points, radius)
        }
        target.addPath(one)
    }
    val v = Triple(jump, fail, back)
    // 导出 PNG 在后台线程也会走这里（同一个 layout 对象），用 putIfAbsent 避免并发写坏缓存
    return edgePathCache.putIfAbsent(key, v) ?: v
}

/**
 * CFG 场景绘制（Composable 画布与 PNG 导出共用同一套绘制，保证导出与所见一致）。
 * viewportSize 为画布尺寸；导出时可传整图尺寸 + scale=1 + pan=Zero 得到全景。
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCfgScene(
    layout: CfgLayoutResult,
    colors: androidx.compose.material3.ColorScheme,
    density: Float,
    scale: Float,
    pan: Offset,
    viewportSize: Size,
    simpleView: Boolean,
    selected: Int,
    bgStyle: String = "grid",
    routing: String = "ortho",
    highlight: Set<String> = emptySet(),
    /** 是否绘制箭头。手势中置 false（成本高），静止时按边数上限决定。 */
    arrows: Boolean = true,
) {
    val jumpColor = colors.primary
    val failColor = AppPalette.orange
    val backColor = AppPalette.pink
    val entryColor = AppPalette.green
    val loopColor = AppPalette.purple
    val returnColor = AppPalette.teal
    val sc = scale
    val originX = viewportSize.width / 2f + pan.x
    val originY = viewportSize.height / 2f + pan.y
    fun px(v: Float) = v * sc + originX
    fun py(v: Float) = v * sc + originY

    // ── 背景图案（对标 Exbin BG_NONE/GRID/COBWEB/HONEYCOMB/RADAR）──
    // 简化视图（大图 / 手势进行中）不画背景图案：几千个网格点/六边形每帧重画纯属浪费，而且这个缩放下根本看不清
    if (!simpleView) drawCfgBackground(bgStyle, colors, density, sc, viewportSize, originX, originY)

    // 视觉线宽不随缩小而变细：原来下限 0.5 时缩放小的图线宽只有 ~0.7dp，
    // 在深色底上几乎看不见（用户反馈「CFG 的线条看不到」）。
    val scl = sc.coerceIn(1f, 2f)
    val strokeW = max(1.2f * density, 1.35f * density * scl)
    val arrowSize = max(4.5f, 7.5f * density * scl)
    val dash = PathEffect.dashPathEffect(floatArrayOf(9f * scl, 6f * scl), 0f)

    // ── 边（正交折线）──
    // 大图渲染降级：完整模式可能是几千节点 / 上万条边，每帧全量画路径 + 箭头会把主线程压到
    // 几十毫秒一帧 → 手势完全失灵（即「切到完整模式后图控制不了」）。边多时只画线不画箭头，
    // 再多则整段跳过（缩到 0.42 以下本来已降级为圆点，边也看不清）。
    val drawEdges = layout.routes.size <= 4000
    val drawEdgeArrows = arrows && layout.routes.size <= 1200
    if (drawEdges && layout.routes.isNotEmpty()) {
        // 旧实现每帧给每条边 new Path + new List<Offset>：完整模式（上千条边）下每帧几十到上百毫秒，
        // 拖动事件全被丢掉 —— 表现为「图卡住拖不动，但按钮还有反应」。
        // 现在把边按颜色合并成 3 条世界坐标 Path（缓存在布局对象上），绘制时用 canvas 变换一次到位。
        val merged = layout.mergedEdgePaths(routing, density)
        val invSc = if (sc > 0.0001f) 1f / sc else 1f
        withTransform({
            translate(originX, originY)
            scale(sc, sc, pivot = Offset.Zero)
        }) {
            drawPath(
                merged.third,
                backColor,
                style = Stroke(width = strokeW * 1.9f * invSc, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                merged.first,
                jumpColor,
                style = Stroke(width = strokeW * invSc, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                merged.second,
                failColor,
                style = Stroke(
                    width = strokeW * invSc,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f * density, 6f * density), 0f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            if (drawEdgeArrows) {
                layout.routes.forEach { r ->
                    if (r.isBack || r.points.size < 2) return@forEach
                    val tip = r.points[r.points.size - 1]
                    val prev = r.points[r.points.size - 2]
                    arrowHead(tip, prev, if (r.kind == "fail") failColor else jumpColor, arrowSize * invSc)
                }
            }
        }
    }

    // ── 节点（按角色分层：入口/返回/循环头/普通/选中）──
    // 大图（> 400 块）即使不算「简化视图」，也不画节点文字：每帧上千次 measureText + drawText
    // 是拖动手感的头号杀手；放大到能看清时（sc 大）文字会被 maxTextW 过滤自然消失。
    val showText = !simpleView && sc >= TEXT_HIDE_SCALE && layout.boxes.size <= 400
    val nodeStroke = max(1f, 1f * density * scl)
    val radius = CornerRadius(8f * density * scl)
    val barW = 3.5f * density * scl
    if (!showText) {
        // 全景视角（fit 到全图，sc 很小）用圆点：矩形在这个尺寸下只剩几条 1px 的线，
        // 混着连线看就是「一坨错乱的线」。圆点半径按屏幕像素固定（不随缩放消失），
        // 按角色色合并成几条 Path 一次画完。
        if (sc < TEXT_HIDE_SCALE) {
            val dotR = 2.6f * density
            val groups = LinkedHashMap<Color, Path>()
            layout.boxes.forEach { box ->
                if (box.isDummy) return@forEach
                val c = when {
                    box.index == selected -> colors.primary
                    box.index == layout.entryIndex -> entryColor
                    layout.returnIndices.contains(box.index) -> returnColor
                    layout.loopHeadIndices.contains(box.index) -> loopColor
                    else -> colors.onSurfaceVariant
                }
                groups.getOrPut(c) { Path() }.addOval(
                    Rect(center = Offset(px(box.cx), py(box.cy)), radius = dotR)
                )
            }
            groups.forEach { (c, path) -> drawPath(path, c) }
            return
        }
        // 大图 / 手势进行中 / 缩放过小：不画文字，并把节点矩形按角色色合并成 6~7 条 Path。
        // 逐节点 drawRoundRect 在千块级图上是每帧 2~3 千次 draw call（再加上小地图和网格点），
        // 拖动时 Frametime 直接爆掉 —— 这是「图能拖但手机发烫、拖动掉帧」的主因。
        drawCfgNodesBulk(layout, colors, density, sc, originX, originY, radius, nodeStroke, barW, selected, simpleView, highlight)
        return
    }
    val paintAddr = Paint().apply {
        isAntiAlias = true
        typeface = Typeface.MONOSPACE
        textSize = (10.5f * density * sc).coerceIn(7f, 30f)
    }
    val paintSum = Paint().apply {
        isAntiAlias = true
        typeface = Typeface.MONOSPACE
        textSize = (9f * density * sc).coerceIn(6f, 26f)
    }
    layout.boxes.forEach { box ->
        if (box.isDummy) return@forEach
        val isSel = box.index == selected
        val isHit = !simpleView && box.addrText in highlight
        val roleColor = when {
            isSel -> colors.primary
            isHit -> AppPalette.orange
            layout.loopHeadIndices.contains(box.index) -> loopColor
            box.index == layout.entryIndex -> entryColor
            layout.returnIndices.contains(box.index) -> returnColor
            else -> colors.outlineVariant
        }
        val hasRole = isSel || box.index == layout.entryIndex ||
            layout.returnIndices.contains(box.index) || layout.loopHeadIndices.contains(box.index)
        val topLeft = Offset(px(box.left), py(box.top))
        val rectSize = Size(box.w * sc, box.h * sc)
        val fill = when {
            isSel -> colors.primary.copy(alpha = 0.16f)
            !showText -> roleColor.copy(alpha = 0.16f)
            else -> colors.surfaceContainerHigh
        }
        drawRoundRect(color = fill, topLeft = topLeft, size = rectSize, cornerRadius = radius)
        if (hasRole) {
            val inset = 3f * density * sc
            val barH = (box.h * sc - inset * 4f).coerceAtLeast(2f)
            drawRoundRect(
                color = roleColor.copy(alpha = 0.95f),
                topLeft = Offset(topLeft.x + inset, topLeft.y + inset * 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
        drawRoundRect(
            color = roleColor,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = radius,
            style = Stroke(width = if (isSel || isHit) nodeStroke * 2f else nodeStroke),
        )
        if (!showText) return@forEach
        val maxTextW = box.w * sc - 12f * density
        if (maxTextW <= 10f) return@forEach
        paintAddr.color = if (isSel) colors.primary.toArgb() else colors.onSurface.toArgb()
        paintSum.color = colors.onSurfaceVariant.toArgb()
        val addrText = fitText(paintAddr, box.addrText, maxTextW)
        val lines = box.lines.map { fitText(paintSum, it, maxTextW) }
        val gapY = 2.5f * density * sc
        val sumH = paintSum.textSize
        val totalH = paintAddr.textSize + (if (lines.isEmpty()) 0f else gapY * lines.size + lines.size * sumH)
        val baseline = py(box.cy) - totalH / 2f + paintAddr.textSize
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.drawText(addrText, px(box.cx) - paintAddr.measureText(addrText) / 2f, baseline, paintAddr)
            var y = baseline
            lines.forEach { ln ->
                y += gapY + sumH
                nc.drawText(ln, px(box.cx) - paintSum.measureText(ln) / 2f, y, paintSum)
            }
        }
    }
}

/**
 * 批量节点绘制：只画矩形与角色色条，不画文字。
 *
 * 合并策略是按「角色色」把圆角矩形叙进同一条 Path —— 节点之间不重叠，所以一次
 * drawPath(fill) + 一次 drawPath(stroke) 与逐个 drawRoundRect 视觉等价。
 * 选中块与高亮块单独成组，保留它们原来的配色。
 */
private fun DrawScope.drawCfgNodesBulk(
    layout: CfgLayoutResult,
    colors: androidx.compose.material3.ColorScheme,
    density: Float,
    sc: Float,
    originX: Float,
    originY: Float,
    radius: CornerRadius,
    nodeStroke: Float,
    barW: Float,
    selected: Int,
    simpleView: Boolean,
    highlight: Set<String>,
) {
    fun px(v: Float) = v * sc + originX
    fun py(v: Float) = v * sc + originY
    val groups = LinkedHashMap<Color, Path>()
    layout.boxes.forEach { box ->
        if (box.isDummy) return@forEach
        val isSel = box.index == selected
        val isHit = !simpleView && box.addrText in highlight
        val roleColor = when {
            isSel -> colors.primary
            isHit -> AppPalette.orange
            layout.loopHeadIndices.contains(box.index) -> AppPalette.purple
            box.index == layout.entryIndex -> AppPalette.green
            layout.returnIndices.contains(box.index) -> AppPalette.teal
            else -> colors.outlineVariant
        }
        groups.getOrPut(roleColor) { Path() }.addRoundRect(
            RoundRect(px(box.left), py(box.top), px(box.right), py(box.bottom), radius),
        )
        if (isSel || box.index == layout.entryIndex ||
            layout.returnIndices.contains(box.index) || layout.loopHeadIndices.contains(box.index)
        ) {
            val inset = 3f * density * sc
            val barH = (box.h * sc - inset * 4f).coerceAtLeast(2f)
            drawRoundRect(
                color = roleColor.copy(alpha = 0.95f),
                topLeft = Offset(px(box.left) + inset, py(box.top) + inset * 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
    groups.forEach { (color, path) ->
        drawPath(path, color.copy(alpha = 0.16f))
        drawPath(path, color, style = Stroke(width = nodeStroke))
    }
}

/**
 * CFG 紧凑网格布局（第二套布局引擎，对标 Exbin 的多布局引擎可切换）。
 * 忽略分层，按块序排成近似方形网格，边用直连——大图快速浏览时比分层更快、更紧凑。
 */
internal fun layoutCfgGrid(graph: CfgGraph, density: Float, maxLines: Int = 2): CfgLayoutResult {
    val n = graph.blocks.size
    if (n == 0 || density <= 0f) {
        return CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())
    }
    val padX = PAD_X_DP * density
    val padY = PAD_Y_DP * density
    val minW = NODE_W_MIN_DP * density
    val maxW = NODE_W_MAX_DP * density
    val minH = NODE_H_MIN_DP * density
    val paintAddr = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 10.5f * density }

    val cols = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt().coerceIn(1, 12)
    val rows = (n + cols - 1) / cols
    val cellW = maxW * 1.12f + 24f * density
    val cellH = max(74f * density, (PAD_Y_DP * 2f + ADDR_LINE_DP + maxLines * SUM_LINE_DP) * density + 22f * density)

    val boxes = ArrayList<CfgNodeBox>(n)
    val centers = HashMap<Int, Offset>()
    for (i in 0 until n) {
        val b = graph.blocks[i]
        val r = i / cols
        val c = i % cols
        val cx = 40f * density + c * cellW + cellW / 2f
        val cy = 40f * density + r * cellH + cellH / 2f
        val w = max(minW, paintAddr.measureText(b.addrText) + padX * 2f)
        val h = max(minH, (PAD_Y_DP * 2f + ADDR_LINE_DP + maxLines * SUM_LINE_DP) * density)
        centers[i] = Offset(cx, cy)
        boxes.add(CfgNodeBox(i, cx, cy, w, h, b.addrText, listOf(b.summary).filter { it.isNotBlank() }))
    }

    val routes = ArrayList<CfgRoute>(graph.edges.size)
    graph.edges.forEach { e ->
        if (e.from == e.to) return@forEach
        val a = centers[e.from] ?: return@forEach
        val b = centers[e.to] ?: return@forEach
        val isBack = e.to < e.from
        routes.add(
            CfgRoute(
                e.from, e.to, e.kind, isBack, e.from == e.to,
                listOf(
                    Offset(a.x, a.y + cellH * 0.34f),
                    Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f),
                    Offset(b.x, b.y - cellH * 0.34f),
                ),
            ),
        )
    }

    val entry = 0
    return CfgLayoutResult(
        boxes = boxes,
        routes = routes,
        width = cols * cellW + 80f * density,
        height = rows * cellH + 80f * density,
        entryIndex = entry,
        loopHeadIndices = emptySet(),
        returnIndices = emptySet(),
    )
}

/**
 * CFG 力导向布局（第三套布局引擎，Fruchterman-Reingold 简化版）。
 * 把块视为带电荷的粒子：所有节点互相排斥、有边的节点互相吸引，逐轮降温收敛。
 * 适合观察「谁和谁抱团」；节点数过大（>200）时自动降级为网格布局以保证性能。
 */
internal fun layoutCfgForce(graph: CfgGraph, density: Float, maxLines: Int = 2): CfgLayoutResult {
    val n = graph.blocks.size
    if (n == 0 || density <= 0f) {
        return CfgLayoutResult(emptyList(), emptyList(), 0f, 0f, -1, emptySet(), emptySet())
    }
    if (n > 200) return layoutCfgGrid(graph, density)

    val padX = PAD_X_DP * density
    val minW = NODE_W_MIN_DP * density
    val minH = NODE_H_MIN_DP * density
    val paintAddr = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 10.5f * density }

    val w = FloatArray(n) { max(minW, paintAddr.measureText(graph.blocks[it].addrText) + padX * 2f) }
    val h = FloatArray(n) { max(minH, (PAD_Y_DP * 2f + ADDR_LINE_DP + maxLines * SUM_LINE_DP) * density) }

    // 理想边长
    val k = max(120f * density, kotlin.math.sqrt((n.toFloat()) * 9000f * density))
    // 初始：圆形均匀分布（比随机更稳定，迭代更快收敛）
    val rad = k * kotlin.math.sqrt(n.toFloat()) * 0.5f
    val px = FloatArray(n)
    val py = FloatArray(n)
    for (i in 0 until n) {
        val ang = 2.0 * Math.PI * i / n
        px[i] = (rad * kotlin.math.cos(ang)).toFloat()
        py[i] = (rad * kotlin.math.sin(ang)).toFloat()
    }

    val edges = graph.edges.filter { it.from != it.to && it.from in 0 until n && it.to in 0 until n }

    val iterations = if (n <= 60) 90 else 50
    for (it in 0 until iterations) {
        val dx = FloatArray(n)
        val dy = FloatArray(n)
        // 斥力
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                var ddx = px[i] - px[j]
                var ddy = py[i] - py[j]
                var d2 = ddx * ddx + ddy * ddy
                if (d2 < 0.01f) { ddx = 0.1f * (i - j); ddy = 0.1f; d2 = 0.02f }
                val d = kotlin.math.sqrt(d2)
                val f = k * k / d
                val ux = ddx / d
                val uy = ddy / d
                dx[i] += ux * f; dy[i] += uy * f
                dx[j] -= ux * f; dy[j] -= uy * f
            }
        }
        // 引力
        edges.forEach { e ->
            var ddx = px[e.from] - px[e.to]
            var ddy = py[e.from] - py[e.to]
            val d = kotlin.math.sqrt(ddx * ddx + ddy * ddy).coerceAtLeast(0.01f)
            val f = d * d / k
            val ux = ddx / d
            val uy = ddy / d
            dx[e.from] -= ux * f; dy[e.from] -= uy * f
            dx[e.to] += ux * f; dy[e.to] += uy * f
        }
        // 位移限制（温度）
        val temp = k * (1f - it / iterations.toFloat()) * 0.35f + 0.5f
        for (i in 0 until n) {
            val dl = kotlin.math.sqrt(dx[i] * dx[i] + dy[i] * dy[i]).coerceAtLeast(0.001f)
            val step = minOf(dl, temp) / dl
            px[i] += dx[i] * step
            py[i] += dy[i] * step
        }
    }

    // 归一化到正坐标
    val minX = (0 until n).minOf { px[it] - w[it] / 2f }
    val minY = (0 until n).minOf { py[it] - h[it] / 2f }
    val offX = 40f * density - minX
    val offY = 40f * density - minY

    val boxes = ArrayList<CfgNodeBox>(n)
    val centers = HashMap<Int, Offset>()
    for (i in 0 until n) {
        val cx = px[i] + offX
        val cy = py[i] + offY
        centers[i] = Offset(cx, cy)
        boxes.add(CfgNodeBox(i, cx, cy, w[i], h[i], graph.blocks[i].addrText, listOf(graph.blocks[i].summary).filter { it.isNotBlank() }))
    }

    val routes = ArrayList<CfgRoute>(edges.size)
    edges.forEach { e ->
        val a = centers[e.from] ?: return@forEach
        val b = centers[e.to] ?: return@forEach
        routes.add(
            CfgRoute(
                e.from, e.to, e.kind, e.to < e.from, false,
                listOf(
                    Offset(a.x, a.y),
                    Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f),
                    Offset(b.x, b.y),
                ),
            ),
        )
    }

    val maxX = boxes.maxOfOrNull { it.right } ?: 0f
    val maxY = boxes.maxOfOrNull { it.bottom } ?: 0f
    return CfgLayoutResult(
        boxes = boxes,
        routes = routes,
        width = maxX + 40f * density,
        height = maxY + 40f * density,
        entryIndex = 0,
        loopHeadIndices = emptySet(),
        returnIndices = emptySet(),
    )
}


