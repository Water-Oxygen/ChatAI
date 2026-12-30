package com.chatai.app

import com.chatai.app.util.WebSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchTest {

    @Test
    fun parseQueriesCleansModelOutput() {
        val raw = "搜索关键词：杭州 周末 好去处\n「杭州 周末 天气」\n这是解释。"
        assertEquals(
            listOf("杭州 周末 好去处", "杭州 周末 天气"),
            WebSearch.parseQueries(raw, "用户原话")
        )
        // 解析不到关键词时回退到用户原话
        assertEquals(listOf("用户原话"), WebSearch.parseQueries("", "用户原话"))
        // 最多保留 3 组，并去除重复
        val many = "a b\nc d\ne f\ng h\na b"
        assertEquals(listOf("a b", "c d", "e f"), WebSearch.parseQueries(many, "原话"))
    }

    @Test
    fun parseDecisionHandlesSearchAndOpenPages() {
        val need = WebSearch.parseDecision(
            "搜索：需要\n关键词：杭州 周末 好去处\n关键词：杭州 周末 天气\n打开网页：需要",
            "原话"
        )
        assertTrue(need.needSearch)
        assertTrue(need.openPages)
        assertEquals(listOf("杭州 周末 好去处", "杭州 周末 天气"), need.queries)

        // 模型判断无需搜索
        val noSearch = WebSearch.parseDecision("搜索：不需要", "今天天气怎么样")
        assertFalse(noSearch.needSearch)
        assertTrue(noSearch.queries.isEmpty())

        // 需要搜索，但只需摘要、不用打开网页
        val noPages = WebSearch.parseDecision(
            "搜索：需要\n关键词：水的沸点\n打开网页：不需要",
            "水的沸点是多少"
        )
        assertTrue(noPages.needSearch)
        assertFalse(noPages.openPages)
        assertEquals(listOf("水的沸点"), noPages.queries)

        // 兼容只输出关键词的旧格式
        val legacy = WebSearch.parseDecision("杭州 周末 好去处\n杭州 周末 天气", "原话")
        assertTrue(legacy.needSearch)
        assertTrue(legacy.openPages)
        assertEquals(listOf("杭州 周末 好去处", "杭州 周末 天气"), legacy.queries)
        assertFalse(WebSearch.parseDecision("NO_SEARCH", "原话").needSearch)
        // 没有给出关键词时回退到用户原话
        assertEquals(listOf("原话"), WebSearch.parseDecision("搜索：需要\n打开网页：需要", "原话").queries)
    }

    @Test
    fun formatContextUsesAllQueries() {
        val ctx = WebSearch.formatContext(
            listOf("杭州 周末 好去处", "杭州 周末 天气"),
            listOf(WebSearch.Result("周末去哪儿", "https://example.com", "西湖适合散步"))
        )
        assertTrue(ctx.contains("「杭州 周末 好去处」、「杭州 周末 天气」"))
        assertTrue(ctx.contains("[1] 周末去哪儿"))
        assertTrue(ctx.contains("https://example.com"))
    }
}
