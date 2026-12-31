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
    fun parseBaiduDesktopExtractsTitleUrlAndSnippet() {
        val html = """
            <div class="result c-container xpath-log new-pmd"
                 mu="http://product.pconline.com.cn/mobile/apple/2787792_detail.html">
              <div class="title-box"><h3 class="cosc-title"><a href="http://www.baidu.com/link?url=abc"><span><em>苹果</em><em>iPhone18</em> <em>Pro</em>参数_太平洋产品报价</span></a></h3></div>
              <div class="cos-row"><!--s-data:{"summaryData":{"generalLines":[{"data":[{"text":"<em>iPhone 18 Pro</em> 首发 A20 Pro 芯片，主摄支持可变光圈。"}]}]}}--></div>
            </div>
            <div class="result c-container xpath-log new-pmd" mu="https://www.apple.com.cn/shop/buy-iphone/iphone-18-pro">
              <h3>购买 iPhone 18 Pro</h3>
            </div>
            <div class="result c-container xpath-log new-pmd" mu="https://www.ithome.com/0/535/123.htm">
              <h3><em>iPhone 18 Pro</em> 系列发布：A20 Pro 芯片、可变光圈</h3>
              <div class="cos-row"><!--s-data:{"summaryData":{"generalLines":[{"data":[{"text":"iPhone 18 Pro 系列首发 2 纳米制程工艺 A20 Pro 芯片。"}]}]}}--></div>
            </div>
        """.trimIndent()
        val results = WebSearch.parseBaiduDesktop(html, 5)
        assertEquals(3, results.size)
        // 高亮标签不会把标题拆出多余空格
        assertEquals("苹果iPhone18 Pro参数_太平洋产品报价", results[0].title)
        assertEquals("http://product.pconline.com.cn/mobile/apple/2787792_detail.html", results[0].url)
        assertTrue(results[0].snippet.contains("A20 Pro 芯片"))
        assertFalse(results[0].snippet.contains("<em>"))
        // 购买页由 isUsefulResult 过滤，解析阶段保留原始链接
        assertFalse(WebSearch.isUsefulResult(results[1].url))
        assertEquals("https://www.ithome.com/0/535/123.htm", results[2].url)
        assertTrue(results[2].snippet.contains("A20 Pro 芯片"))
    }

    @Test
    fun parseSoNewsExtractsResults() {
        val html = """
            <ul class="result" id="news">
              <li class="full-txt res-list pure-txt" data-from="news" data-url="https://www.163.com/dy/article/LA2EC10O0544KU02.html">
                <a href="https://www.163.com/dy/article/LA2EC10O0544KU02.html" title="2026年iPhone 18 Pro系列怎么选？全系价格与配置深度解析">
                  <h3 class="g-title"><div class="g-txt-inner">2026年<em>iPhone</em> 18 Pro 系列怎么选</div></h3>
                  <p class="summary g-ellipsis3">今年苹果带来的 <em>iPhone 18</em> 系列配置升级幅度很大。</p>
                </a>
              </li>
              <li class="full-txt res-list pure-txt" data-url="https://news.example.com/other">
                <a href="https://news.example.com/other"><h3>小米 17 Pro Max 评测</h3></a>
              </li>
            </ul>
        """.trimIndent()
        val results = WebSearch.parseSoNews(html, 5)
        assertEquals(2, results.size)
        assertEquals("2026年iPhone 18 Pro系列怎么选？全系价格与配置深度解析", results[0].title)
        assertEquals("https://www.163.com/dy/article/LA2EC10O0544KU02.html", results[0].url)
        assertTrue(results[0].snippet.contains("配置升级幅度很大"))
        assertFalse(results[0].snippet.contains("<em>"))
        // 没有 title 属性时使用 h3 文本
        assertEquals("小米 17 Pro Max 评测", results[1].title)
        assertEquals("https://news.example.com/other", results[1].url)
    }

    @Test
    fun brandProductHubPagesAreFilteredOut() {
        // 苹果、小米等官网的 iPhone/手机产品频道页只是入口，不能当作正文资料
        val hubs = listOf(
            "https://www.apple.com.cn/iphone/",
            "https://www.apple.com/iphone/",
            "https://www.apple.com.cn/zh-cn/iphone/",
            "https://www.mi.com/xiaomi-17-pro/"
        )
        hubs.forEach { assertFalse("产品频道页应被过滤：$it", WebSearch.isUsefulResult(it)) }
        // 品牌官网的新闻稿与媒体文章应保留
        assertTrue(WebSearch.isUsefulResult("https://www.apple.com.cn/newsroom/2026/09/apple-debuts-iphone-18-pro-and-iphone-18-pro-max/"))
        assertTrue(WebSearch.isUsefulResult("https://www.ithome.com/0/535/123.htm"))
        assertTrue(WebSearch.isUsefulResult("https://www.163.com/dy/article/LA2EC10O0544KU02.html"))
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
    fun irrelevantResultsAreFilteredAndRanked() {
        // 搜「3000元 游戏手机」时，汇率页、localhost:3000 只是靠数字 3000 命中，不应算相关
        val query = "3000元 游戏手机"
        val wise = WebSearch.Result(
            "3,000 美元 兑人民币汇率 - Wise",
            "https://wise.com/zh-cn/currency-converter/usd-cny",
            "使用 Wise 汇率换算器查看汇率并将 3,000 USD 兑换为 CNY"
        )
        val localhost = WebSearch.Result(
            "如何成功访问 http://localhost:3000? - CSDN博客",
            "https://blog.csdn.net/m0_67616881/article/details/1",
            "物理路径选择哪一个，才能访问 http://localhost:3000?"
        )
        val phone = WebSearch.Result(
            "3000元游戏手机推荐（2026） - 知乎",
            "https://zhuanlan.zhihu.com/p/123",
            "3000元价位适合打游戏的手机推荐：小米、iQOO、红米等"
        )
        assertFalse("汇率页不应算相关", WebSearch.isRelevant(query, wise))
        assertFalse("localhost:3000 页面不应算相关", WebSearch.isRelevant(query, localhost))
        assertTrue("游戏手机推荐文章应算相关", WebSearch.isRelevant(query, phone))
        assertTrue(
            "相关结果得分应高于无关结果",
            WebSearch.relevanceScore(query, phone) > WebSearch.relevanceScore(query, wise)
        )

        // 连写关键词（去掉空格）也能按词覆盖率排除公司简介、招聘页
        val joined = "小米3000元游戏手机"
        val company = WebSearch.Result(
            "小米科技有限责任公司",
            "https://baike.baidu.com/item/%E5%B0%8F%E7%B1%B3",
            "2011年7月12日，小米创始团队正式亮相，宣布进军手机市场，小米手机1正式发布"
        )
        val game = WebSearch.Result(
            "什么手机适合打游戏？（2026年游戏手机推荐） - 知乎",
            "https://zhuanlan.zhihu.com/p/364771233",
            "本文整理2026年适合打游戏的手机，价位涵盖1000元、2000元、3000元，品牌有小米等"
        )
        assertFalse("公司简介不应算相关", WebSearch.isRelevant(joined, company))
        assertTrue("游戏手机推荐文章应算相关", WebSearch.isRelevant(joined, game))
    }

    @Test
    fun channelRecruitAndTagPagesAreFilteredOut() {
        val junk = listOf(
            "https://m.mi.com/channel/28",
            "https://www.mi.com/global/product-list/redmi/",
            "https://hr.xiaomi.com/website/campus.html",
            "https://t.bilibili.com/pages/nav/index",
            "https://t.bilibili.com/tag/123"
        )
        junk.forEach { assertFalse("频道/产品列表/招聘/标签页应过滤：$it", WebSearch.isUsefulResult(it)) }
    }

    @Test
    fun irrelevantPageContentIsRejected() {
        val queries = listOf("3000元 游戏手机", "小米手机 游戏性能 价格")
        val wiseBody = "使用 Wise 汇率换算器查看汇率并将 3,000 美元兑换为人民币，分析历史汇率图表获取实时汇率。"
        assertFalse("汇率正文不应被当作资料", WebSearch.isRelevantContent(queries, wiseBody))
        val localhostBody = "物理路径选择哪一个，才能访问 http://localhost:3000? 物理路径是指网站文件所在的文件夹。"
        assertFalse("localhost 教程正文不应被当作资料", WebSearch.isRelevantContent(listOf("3000元 游戏手机"), localhostBody))
        val goodBody = "2026年3000元游戏手机推荐：小米、红米等机型，主打游戏性能与续航，价格在3000元价位。"
        assertTrue("游戏手机正文应被采用", WebSearch.isRelevantContent(queries, goodBody))
    }

    @Test
    fun differentModelVariantsDoNotStandInForEachOther() {
        val query = "GPT-6 Luna coding benchmark"
        val astra = WebSearch.Result(
            "GPT-6.3 Astra | ChatGPT Learn",
            "https://learn.chatgpt.com/docs/whats-new/gpt-6-3-astra",
            "GPT-6.3 Astra brings stronger coding and design skills to ChatGPT, Codex, and the API. It can now analyze audio and video directly."
        )
        assertFalse("问 Luna 时不能把 Astra 当相关结果", WebSearch.isRelevant(query, astra))
        assertFalse(
            "Astra 的正文不能当作 Luna 的资料",
            WebSearch.isRelevantContent(listOf(query), astra.snippet + " 更多 coding benchmark 内容")
        )
        val luna = WebSearch.Result(
            "GPT-6 Luna coding benchmark 成绩出炉",
            "https://example.com/luna-benchmark",
            "GPT-6 Luna 的 coding benchmark 成绩与 DeepSeek V4.1 Flash 对比"
        )
        assertTrue("真正讲 Luna 的结果应保留", WebSearch.isRelevant(query, luna))
        assertTrue(
            "真正讲 Luna 的正文应采用",
            WebSearch.isRelevantContent(listOf(query), "GPT-6 Luna 在 coding benchmark 中表现如下：……")
        )
        // 问 DeepSeek V4.1 Flash 时，只有 DeepSeek 名字、型号不对的结果也不能混进来
        val oldFlash = WebSearch.Result("DeepSeek V3 Flash 代码能力评测", "https://example.com/v3", "DeepSeek V3 Flash 代码能力")
        assertFalse(WebSearch.isRelevant("DeepSeek V4.1 Flash 代码能力", oldFlash))
    }

    @Test
    fun promotionalAccessNewsIsDroppedForCapabilityQueries() {
        val query = "DeepSeek V4.1 Flash 代码能力"
        val pr = WebSearch.Result(
            "每日互动个知·智能工作站率先接入DeepSeek V4.1 Flash-1017,能力看板升级",
            "https://finance.sina.com.cn/stock/enterprise/cn/2026-01-01/doc.shtml",
            "每日互动宣布旗下个知·智能工作站率先接入 DeepSeek V4.1 Flash"
        )
        assertTrue("企业接入新闻稿不应占位能力类查询", WebSearch.isOffTopicNoise(query, pr))
        val release = WebSearch.Result(
            "DeepSeek V4.1 Flash正式发布",
            "https://www.360kuai.com/pc/9e331b8e95573a0",
            "能力提升方面，我们选取科学知识与推理（GPQA Diamond、HLE）、代码生成（Codeforces、DeepSWE v1.1、NL2Repo-Bench）与智能体任务……"
        )
        assertFalse("发布与技术内容不算噪声", WebSearch.isOffTopicNoise(query, release))
        val normal = WebSearch.Result("每日互动与 DeepSeek 达成合作", "https://example.com/pr", "合作")
        assertTrue(WebSearch.isOffTopicNoise(query, normal))
        // 不是能力/评测类查询时，不按标题关键词误杀
        assertFalse(WebSearch.isOffTopicNoise("DeepSeek V4.1 Flash API 接入教程", pr))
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
