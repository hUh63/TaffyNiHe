package com.soreverse.mcp.core

import org.json.JSONObject

/**
 * 无障碍层级（uiautomator dump）的精简视图。
 *
 * 设备侧把几百 KB 的 XML 整理成 `NODE1=text|desc|id|bounds` 这样的键值行再回传（见
 * taffy-vd.sh 的 ui_nodes），这里只负责解析与「从哪个点下手」的纯逻辑。
 * 拆出来是为了能单测——bounds 的各种写法换 ROM 就可能变。
 */
internal object UiTree {

    data class Node(
        val text: String,
        val desc: String,
        val id: String,
        val bounds: String,
        val cx: Int,
        val cy: Int,
    ) {
        /** 一眼能认出来的名字：优先 text，其次 content-desc，最后 resource-id 的末段。 */
        val label: String
            get() = text.ifBlank { desc }.ifBlank { id.substringAfterLast('/', id) }

        fun toJson(): JSONObject = JSONObject()
            .put("text", text)
            .put("desc", desc)
            .put("id", id)
            .put("bounds", bounds)
            .put("x", cx)
            .put("y", cy)
            .put("label", label)
    }

    /**
     * 把 bounds 解析成中心点。
     *
     * 接受 `[x1,y1][x2,y2]`（dump 里的原文），也接受 `x1,y1,x2,y2`（脚本回的 BOUNDS）。
     * 解析不出来返回 null，而不是猜一个 (0,0) 点出去。
     */
    fun centerOf(bounds: String): Pair<Int, Int>? {
        val nums = bounds.split(',', '[', ']', ' ', ';').filter { it.isNotEmpty() }
        if (nums.size != 4) return null
        val v = IntArray(4)
        for (i in 0 until 4) v[i] = nums[i].toIntOrNull() ?: return null
        return ((v[0] + v[2]) / 2) to ((v[1] + v[3]) / 2)
    }

    /** 从 `NODE1=text|desc|id|bounds` 键值表还原节点（按编号顺序，跳过坏行）。 */
    fun parse(kv: Map<String, String>, limit: Int = 200): List<Node> {
        val out = ArrayList<Node>()
        for (i in 1..limit) {
            val raw = kv["NODE$i"] ?: continue
            val p = raw.split('|')
            if (p.size < 4) continue
            val b = p[3]
            val c = centerOf(b) ?: continue
            out.add(Node(p[0], p[1], p[2], b, c.first, c.second))
        }
        return out
    }
}
