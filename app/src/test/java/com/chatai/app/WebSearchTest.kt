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
    fun parseBaiduExtractsTitleUrlAndSnippet() {
        val html = """
            <div  class="c-result result" srcid='www_index' data-log='{"order":1,"mu":"https://example.com/news?id=1&amp;from=baidu"}'>
              <h3 class="cosc-title"><span><!--s-text--><em>iPhone</em> 18 Pro 配置曝光<!--/s-text--></span></h3>
              <div data-sanssr-cmpt="card/www-summary"><!--s-data:{"summaryData":{"generalLines":[{"data":[{"text":"1.<em>芯片为A20</em> Pro，采用2纳米工艺。"}]}]}}--></div>
            </div>
            <div  class="c-result result" srcid='34689' data-log='{"order":2,"mu":"http://34689.recommend_list.baidu.com"}'>
              <h3>推荐内容</h3>
            </div>
            <div  class="c-result result" srcid='www_index' data-log='{"order":4,"mu":"https://shopping.baidu.com/spu/params?x=1"}'>
              <h3>商品参数页</h3>
            </div>
            <div  class="c-result result" srcid='www_index' data-log='{"order":3,"mu":"https://zhihu.com/question/123"}'>
              <h3 class="cosc-title"><span>iPhone 18 Pro 曝光汇总 - 知乎</span></h3>
              <div data-sanssr-cmpt="card/www-summary"><!--s-data:{"summaryData":{"generalLines":[{"data":[{"text":"与搜索词无关"}]},{"data":[{"text":"屏下Face ID 与 2nm 芯片。"}]}]}}--></div>
            </div>
        """.trimIndent()
        val results = WebSearch.parseBaidu(html, 5)
        assertEquals(2, results.size)
        assertEquals("iPhone 18 Pro 配置曝光", results[0].title)
        assertEquals("https://example.com/news?id=1&from=baidu", results[0].url)
        assertTrue(results[0].snippet.contains("芯片为A20 Pro"))
        assertEquals("https://zhihu.com/question/123", results[1].url)
        assertTrue(results[1].snippet.contains("屏下Face ID"))
        // 过滤掉“与搜索词无关”的摘要
        assertFalse(results[1].snippet.contains("与搜索词无关"))
    }

    @Test
    fun htmlToTextPrefersMainContent() {
        val html = "<html><body><header>顶部导航 首页 产品 购买</header><main><h1>标题</h1><p>正文段落一，介绍产品的主要特点。</p><p>正文段落二，补充更多细节信息。</p></main><footer>页脚版权</footer></body></html>"
        val text = WebSearch.htmlToText(html)
        assertTrue(text.contains("正文段落一"))
        assertTrue(text.contains("正文段落二"))
        assertFalse(text.contains("顶部导航"))
        assertFalse(text.contains("页脚版权"))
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
        // 明确告诉模型这是系统已完成的联网资料，禁止自称没有搜索工具
        assertTrue(ctx.contains("不要声称自己没有搜索工具"))
        assertTrue(ctx.contains("不是用户输入"))
    }

    @Test
    fun formatNoResultExplainsSituation() {
        val text = WebSearch.formatNoResult(listOf("2026 开源大模型"), "搜索超时")
        assertTrue(text.contains("没有获取到任何有效网页结果"))
        assertTrue(text.contains("2026 开源大模型"))
        assertTrue(text.contains("搜索超时"))
        assertTrue(text.contains("不要提及或抱怨自己没有搜索工具"))
    }
}
