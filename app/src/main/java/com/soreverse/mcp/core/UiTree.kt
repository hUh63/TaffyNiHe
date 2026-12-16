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
        /** 设备侧 dump 的 clickable 属性（可点控件给 AI/界面多一个判断依据）。 */
        val clickable: Boolean = false,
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
            .put("clickable", clickable)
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

    /**
     * 把一屏节点拼成给 AI 看的「当前画面」纯文本（纯函数可单测）。
     * 每行「序号. 名字  (x,y)  [可点]」，最多取 [max] 条。
     */
    fun screenPrompt(pkg: String, displayId: Int, nodes: List<Node>, shotPath: String = "", max: Int = 40): String {
        val sb = StringBuilder()
        sb.append("【虚拟屏当前画面】\n")
        sb.append("应用：").append(pkg.ifBlank { "(未指定)" }).append('\n')
        if (displayId >= 0) sb.append("显示器：#").append(displayId).append('\n')
        if (nodes.isEmpty()) {
            sb.append("（没有读到界面节点）\n")
        } else {
            sb.append("屏幕节点（名字 / 中心坐标 / 是否可点）：\n")
            for ((i, n) in nodes.take(max).withIndex()) {
                sb.append(i + 1).append(". ").append(n.label.ifBlank { "(无文字节点)" }.take(60))
                    .append("  (").append(n.cx).append(',').append(n.cy).append(')')
                if (n.clickable) sb.append("  [可点]")
                sb.append('\n')
            }
        }
        if (shotPath.isNotBlank()) sb.append("最近截图：").append(shotPath).append('\n')
        sb.append("请根据以上界面，告诉我下一步该怎么操作（给出 taptext/tap 或可执行脚本步骤）；信息不够请先说明。")
        return sb.toString()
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
            out.add(Node(p[0], p[1], p[2], b, c.first, c.second, clickable = p.getOrNull(4) == "1"))
        }
        return out
    }
}
