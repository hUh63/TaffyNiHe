package com.soreverse.mcp.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayReportTest {

    @Test
    fun shotNamesExtractsDedupedCapFiles() {
        val lines = listOf(
            JSONObject().put("action", "run").put("msg", "开始执行"),
            JSONObject().put("action", "shot").put("msg", "shot cap-111.png changed=true"),
            JSONObject().put("action", "tap").put("msg", "shot unrelated"),
            JSONObject().put("action", "shot").put("msg", "shot cap-222.png"),
            JSONObject().put("action", "shot").put("msg", "shot cap-111.png"),
        )
        assertEquals(listOf("cap-111.png", "cap-222.png"), VirtualDisplayReport.shotNames(lines))
    }

    @Test
    fun shotsInMarkdownOnlyReadsShotsSection() {
        val md = """
            # 报告

            | 1 | shot | ok | 12ms | shot cap-999.png |

            ## 截图

            - cap-111.png
            - cap-222.png
            - ../escape.png

            ## 其它

            - not-a-shot.png
        """.trimIndent()
        assertEquals(listOf("cap-111.png", "cap-222.png"), VirtualDisplayReport.shotsInMarkdown(md))
    }

    @Test
    fun markdownEscapesPipeAndNewlineInAction() {
        val run = JSONObject().put("runId", "r2").put("name", "demo").put("status", "done").put("total", 1)
        val md = VirtualDisplayReport.markdown(
            run,
            listOf(
                JSONObject().put("i", 0).put("action", "a|b\nc").put("ok", false).put("msg", "x|y"),
                JSONObject().put("i", 1).put("action", "tap").put("ok", true).put("msg", "ok"),
            ),
        )
        // action 里的竖线/换行也必须转义，否则该行多一列、后面整张表错列
        assertTrue(md.lines().any { it == "| 1 | a\\|b c | **失败** | 0ms | x\\|y |" }, md)
    }

    @Test
    fun markdownListsShotsAtBottom() {
        val run = JSONObject().put("runId", "r1").put("name", "demo").put("status", "done").put("total", 1)
        val md = VirtualDisplayReport.markdown(
            run,
            listOf(JSONObject().put("i", 0).put("action", "shot").put("ok", true).put("msg", "shot cap-a.png")),
        )
        assertTrue(md.contains("## 截图"))
        assertTrue(md.contains("- cap-a.png"))
        assertEquals(listOf("cap-a.png"), VirtualDisplayReport.shotsInMarkdown(md))
    }
}
