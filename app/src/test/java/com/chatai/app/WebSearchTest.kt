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
    fun navigationalPagesAreFilteredOut() {
        // 品牌官网首页、商城、分类/搜索列表、账户、客服中心等导航页都不应作为搜索结果
        val junk = listOf(
            "https://www.apple.com.cn/",
            "https://www.apple.com/",
            "https://mi.cn/",
            "https://www.xiaomiev.com/",
            "https://www.mi.com/about/index.html",
            "https://www.mi.com/shop/aptitude/list?id=1",
            "https://m.buy.mi.com/search",
            "https://m.mi.com/category",
            "https://www.apple.com.cn/iphone/compare/",
            "https://support.apple.com/zh-cn",
            "https://support.apple.com/zh-cn/apple-account",
            "https://support.apple.com/zh-cn/iphone",
            "https://account.xiaomi.com/pass/serviceLogin?_locale=zh_CN",
            "https://i.mi.com/?_locale=zh_CN",
            "https://fuwu.mi.com/",
            "https://p.www.xiaomi.com/open/index.html",
            "https://music.apple.com/cn/new"
        )
        junk.forEach { assertFalse("导航页应被过滤：$it", WebSearch.isUsefulResult(it)) }

        // 具体的参数页、文章、评测等应保留
        val useful = listOf(
            "https://www.mi.com/prod/xiaomi-17-pro-max/specs",
            "https://support.apple.com/kb/SP807?locale=zh_CN",
            "https://baike.baidu.com/item/%E5%B0%8F%E7%B1%B317%20Pro%20Max/66763908",
            "https://detail.zol.com.cn/2143/2142375/param.shtml",
            "https://zhuanlan.zhihu.com/p/417034557",
            "https://news.qq.com/rain/a/20261104A02VO700",
            "https://baijiahao.baidu.com/s?id=1844114509866088740"
        )
        useful.forEach { assertTrue("内容页应保留：$it", WebSearch.isUsefulResult(it)) }
    }

    @Test
    fun parseBingRssExtractsStructuredResults() {
        val xml = """
            <rss><channel>
              <item>
                <title>Xiaomi 17 Pro Max</title>
                <link>https://www.mi.com/prod/xiaomi-17-pro-max/specs</link>
                <description>&lt;b&gt;小米&lt;/b&gt; 17 Pro Max 参数：屏幕 6.9 英寸，电池 7500mAh。</description>
              </item>
              <item>
                <title>小米 17 Pro Max 评测</title>
                <link>https://example.com/review?id=1&amp;from=bing</link>
                <description><![CDATA[实测续航与相机表现]]></description>
              </item>
            </channel></rss>
        """.trimIndent()
        val results = WebSearch.parseBingRss(xml, 5)
        assertEquals(2, results.size)
        assertEquals("Xiaomi 17 Pro Max", results[0].title)
        assertEquals("https://www.mi.com/prod/xiaomi-17-pro-max/specs", results[0].url)
        assertTrue(results[0].snippet.contains("电池 7500mAh"))
        assertFalse(results[0].snippet.contains("<b>"))
        assertEquals("https://example.com/review?id=1&from=bing", results[1].url)
        assertEquals("实测续航与相机表现", results[1].snippet)
    }

    @Test
    fun parseSogouExtractsRealUrlAndSnippet() {
        val html = """
            <div class="vrwrap">
              <a href="./id=1/keyword=x/tc?rcer=x&amp;title=x&amp;url=https%3A%2F%2Fwww.mi.com%2Fprod%2Fxiaomi-17-pro-max%2Fspecs&amp;vrid=1" class="link">
                <h3 class="title"><span><em>小米</em> 17 Pro Max 参数</span></h3>
              </a>
              <div class="card_normal_result__content"><a href="..."><div class="text__saText_545b sa-color"><div class="">小米 17 Pro Max 详细参数：屏幕 6.9 英寸，电池 7500mAh。</div></div></a></div>
            </div>
            <h3>大家还在搜</h3>
        """.trimIndent()
        val results = WebSearch.parseSogou(html, 5)
        assertEquals(1, results.size)
        assertEquals("小米 17 Pro Max 参数", results[0].title)
        assertEquals("https://www.mi.com/prod/xiaomi-17-pro-max/specs", results[0].url)
        assertTrue(results[0].snippet.contains("7500mAh"))
    }

    @Test
    fun parseDecisionShortensStuffedKeywords() {
        val d = WebSearch.parseDecision(
            "搜索：需要\n关键词：Apple iPhone 15 技术规格 屏幕 芯片 摄像头 电池\n关键词：iPhone 15 评测 续航\n打开网页：需要",
            "原话"
        )
        assertTrue(d.needSearch)
        assertEquals(listOf("Apple iPhone 15 技术规格", "iPhone 15 评测 续航"), d.queries)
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
