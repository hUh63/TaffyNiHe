package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * AppLog 行级别解析：日志页的「按级别过滤」全靠这个函数。
 *
 * 历史上踩过两次坑，都固化成断言：
 * ①按 `split(" ")[2]` 取到的是 tag 首字符，勾「I」会隐藏所有 tag 以 I 开头的日志；
 * ②用 `" E " in line` 判定，正文里出现「 E 」的行会被误判成错误级。
 */
class AppLogLineTest {

    @Test
    fun levelIsSecondTokenForTaggedLine() {
        val line = "12:00:00.123 W SOMCP: 慢调用 1200ms"
        assertEquals('W', appLogLevelChar(line))
    }

    @Test
    fun levelIsSecondTokenForUntaggedLine() {
        val line = "12:00:00.123 I 引擎已就绪"
        assertEquals('I', appLogLevelChar(line))
    }

    @Test
    fun messageBodyContainingSpacedEIsNotMistakenForError() {
        val line = "12:00:00.123 I SOMCP: 结果 A E 两种分支都走了"
        assertEquals('I', appLogLevelChar(line))
    }

    @Test
    fun messageBodyContainingSpacedIIsNotMistakenForInfo() {
        val line = "12:00:00.123 E SOMCP: 变量 I 未定义"
        assertEquals('E', appLogLevelChar(line))
    }

    @Test
    fun blankAndSingleTokenLinesAreSafe() {
        assertEquals(' ', appLogLevelChar(""))
        assertEquals(' ', appLogLevelChar("   "))
        // 只有一个 token（没有级别位）时返回空格，调用方按「不参与级别过滤」处理
        assertEquals(' ', appLogLevelChar("E"))
    }

    @Test
    fun tagStartingWithIKeepsItsOwnLevel() {
        // tag 以 I 开头时旧实现会把它当成 I 级
        val line = "12:00:00.123 D IntegrityGuard: 校验完成"
        assertEquals('D', appLogLevelChar(line))
    }
}
