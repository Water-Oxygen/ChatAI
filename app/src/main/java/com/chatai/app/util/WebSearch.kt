package com.chatai.app.util

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.Charset

/** 使用必应 + 百度网页搜索，不需要任何额外密钥 */
object WebSearch {
    data class Result(val title: String, val url: String, val snippet: String, val content: String = "")

    /** 模型对「是否需要搜索、用什么词搜、是否需要打开网页看正文」的判断结果 */
    data class Decision(
        val needSearch: Boolean,
        val queries: List<String>,
        val openPages: Boolean = true
    )

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    /** 必应桌面版页面结构稳定（b_algo），用桌面 UA 抓取，避免移动版改版导致解析不到结果 */
    private const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private data class SourceOutcome(
        val name: String,
        val results: List<Result>,
        val rawCount: Int,
        val dropped: Int,
        val error: Throwable?
    )

    /**
     * 同时查询搜狗、百度、必应，过滤掉官网首页/导航页等无效结果后交替合并去重；
     * 中文查询优先搜狗、百度，英文查询优先必应。
     */
    suspend fun search(query: String, limit: Int = 5, onDiagnostic: ((String) -> Unit)? = null): List<Result> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val rawLimit = 20
        suspend fun runSource(name: String, block: () -> List<Result>): SourceOutcome {
            return try {
                val raw = block()
                val useful = raw.filter { isUsefulResult(it.url) && !isOffTopicNoise(q, it) }
                val relevant = useful.filter { isRelevant(q, it) }
                // 严格过滤后为空时退回「至少沾边」的结果，避免整个来源一条都不剩；
                // 但关键词里的产品/型号名必须真的出现，不能拿别的型号凑数
                val kept = rankResults(
                    if (relevant.isNotEmpty()) relevant
                    else useful.filter {
                        relevanceScore(q, it) > 0 && matchesRequired(q, it.title + " " + it.snippet)
                    },
                    q
                )
                SourceOutcome(name, kept, raw.size, raw.size - kept.size, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SourceOutcome(name, emptyList(), 0, 0, e)
            }
        }
        coroutineScope {
            val bingDeferred = async { runSource("必应") { searchBing(q, rawLimit) } }
            val baiduDeferred = async { runSource("百度") { searchBaidu(q, rawLimit) } }
            val sogouDeferred = async { runSource("搜狗") { searchSogou(q, rawLimit) } }
            val soNewsDeferred = async { runSource("360资讯") { searchSoNews(q, rawLimit) } }
            val bing = bingDeferred.await()
            val baidu = baiduDeferred.await()
            val sogou = sogouDeferred.await()
            val soNews = soNewsDeferred.await()
            val outcomes = listOf(bing, baidu, sogou, soNews)
            onDiagnostic?.invoke(
                outcomes.joinToString("；") { o ->
                    if (o.error != null) {
                        "${o.name} 失败（${o.error.message ?: o.error.javaClass.simpleName}）"
                    } else {
                        "${o.name} 原始 ${o.rawCount} 条/有效 ${o.results.size} 条" +
                            if (o.dropped > 0) "（过滤 ${o.dropped} 条无关或导航页）" else ""
                    }
                }
            )
            if (outcomes.all { it.error != null }) {
                throw IllegalStateException(describeError(outcomes.firstOrNull()?.error))
            }
            val chinese = q.any { it.code in 0x4E00..0x9FFF }
            val ordered = if (chinese) {
                listOf(baidu.results, soNews.results, sogou.results, bing.results)
            } else {
                listOf(bing.results, soNews.results, baidu.results, sogou.results)
            }
            // 先把各来源的结果交替合并成候选池，再统一按与查询词的相关度排序，取最相关的 limit 条
            val pool = mergeSources(ordered, limit * 4)
            pool.sortedByDescending { relevanceScore(q, it) }.take(limit)
        }
    }

    /** 必应搜索：优先使用 RSS 输出拿到干净的结构化结果，失败再解析普通网页；
     * 使用桌面 UA 与 mkt=zh-CN 获取与浏览器一致的中文结果；国内会 302 到 cn.bing.com，优先直连 */
    private fun searchBing(q: String, limit: Int): List<Result> {
        val query = "q=" + URLEncoder.encode(q, "UTF-8") + "&mkt=zh-CN&setlang=zh-Hans"
        var lastError: Throwable? = null
        var gotResponse = false
        for (host in listOf("https://cn.bing.com", "https://www.bing.com")) {
            try {
                val rss = httpGet(
                    "$host/search?$query&format=rss&count=20",
                    connectTimeout = 8_000, readTimeout = 12_000, maxBytes = 1_500_000, ua = UA_DESKTOP
                ).text
                gotResponse = true
                val results = parseBingRss(rss, limit)
                if (results.isNotEmpty()) return results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
            try {
                val html = httpGet(
                    "$host/search?$query&count=20",
                    connectTimeout = 8_000, readTimeout = 12_000, maxBytes = 1_500_000, ua = UA_DESKTOP
                ).text
                gotResponse = true
                val results = parse(html, limit)
                if (results.isNotEmpty()) return results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        if (gotResponse) return emptyList()
        throw lastError ?: IllegalStateException(tr("search.error.failed"))
    }

    /** 百度搜索：桌面版页面结构完整、结果更贴近资讯与讨论；被反爬拦截时退回移动页面 */
    private fun searchBaidu(q: String, limit: Int): List<Result> {
        val enc = URLEncoder.encode(q, "UTF-8")
        val desktopUrl = "https://www.baidu.com/s?wd=$enc&rn=20&ie=utf-8"
        val mobileUrl = "https://m.baidu.com/s?wd=$enc&rn=20&ie=utf-8"
        val attempts = listOf(
            Triple(desktopUrl, UA_DESKTOP, true),
            Triple(desktopUrl, UA, false),
            Triple(mobileUrl, UA, false)
        )
        var lastError: Throwable? = null
        for ((url, ua, desktop) in attempts) {
            try {
                val page = httpGet(url, connectTimeout = 8_000, readTimeout = 12_000, maxBytes = 3_500_000, ua = ua)
                if (isBaiduCaptcha(page.text)) {
                    lastError = IllegalStateException("百度安全验证")
                    continue
                }
                val merged = LinkedHashMap<String, Result>()
                if (desktop) parseBaiduDesktop(page.text, limit).forEach { merged[it.url] = it }
                parseBaidu(page.text, limit).forEach { merged.putIfAbsent(it.url, it) }
                if (merged.isNotEmpty()) return merged.values.take(limit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        if (lastError != null) throw lastError
        return emptyList()
    }

    /** 百度安全验证 / 验证码拦截页，说明本次请求没拿到搜索结果 */
    private fun isBaiduCaptcha(html: String): Boolean {
        val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1).orEmpty()
        return title.contains("安全验证") || title.contains("验证码") ||
            html.contains("wappass.baidu.com") || html.contains("百度安全验证")
    }

    /** 搜狗搜索：对中文长尾词效果较好，作为第三来源；触发验证码时直接返回空结果 */
    private fun searchSogou(q: String, limit: Int): List<Result> {
        val url = "https://www.sogou.com/web?query=" + URLEncoder.encode(q, "UTF-8")
        val page = httpGet(url, connectTimeout = 8_000, readTimeout = 12_000, maxBytes = 1_200_000)
        val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
            .find(page.text)?.groupValues?.getOrNull(1).orEmpty()
        if (title.contains("验证码") || title.contains("captcha", true) || page.text.contains("antispider")) {
            return emptyList()
        }
        return parseSogou(page.text, limit)
    }

    /** 360 资讯搜索：网页搜索容易触发反爬，资讯搜索页结构清晰、时效性强，作为额外来源补充中文结果 */
    private fun searchSoNews(q: String, limit: Int): List<Result> {
        val url = "https://news.so.com/ns?q=" + URLEncoder.encode(q, "UTF-8")
        val page = httpGet(url, connectTimeout = 8_000, readTimeout = 12_000, maxBytes = 1_500_000, ua = UA_DESKTOP)
        return parseSoNews(page.text, limit)
    }

    /** 解析 360 资讯搜索结果：li.res-list 上带真实链接 data-url，标题在 a 的 title 属性，摘要在 p.summary */
    internal fun parseSoNews(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val blocks = Regex("<li[^>]*class=\"[^\"]*res-list[^\"]*\"[^>]*>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE)
            .findAll(html)
        for (m in blocks) {
            if (out.size >= limit) break
            val whole = m.value
            val head = whole.substring(0, whole.indexOf('>') + 1)
            val url = decodeEntities(Regex("data-url=\"([^\"]+)\"").find(head)?.groupValues?.getOrNull(1).orEmpty()).trim()
            if (!url.startsWith("http")) continue
            val titleAttr = decodeEntities(Regex("<a[^>]*\\btitle=\"([^\"]+)\"").find(whole)?.groupValues?.getOrNull(1).orEmpty())
            val h3 = Regex("<h3[^>]*>([\\s\\S]*?)</h3>", RegexOption.IGNORE_CASE).find(whole)
            val title = clean(titleAttr.ifBlank { h3?.groupValues?.getOrNull(1).orEmpty() })
            if (title.length < 4) continue
            if (!seen.add(url.trimEnd('/'))) continue
            val summary = Regex("<p[^>]*class=\"[^\"]*summary[^\"]*\"[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE).find(whole)
            val snippet = clean(summary?.groupValues?.getOrNull(1).orEmpty()).take(320)
            out.add(Result(title.take(160), url, snippet))
        }
        return out
    }

    /** 官网首页、商城、搜索列表、账户、客服中心等没有具体内容的导航页 */
    private val NAV_SEGMENTS = setOf(
        "about", "aboutus", "company", "contact", "contactus", "privacy", "terms", "legal",
        "shop", "store", "mall", "buy", "cart", "checkout", "search", "category", "categories",
        "login", "signin", "signup", "register", "account", "accounts", "passport",
        "member", "members", "profile", "download", "downloads", "compare", "aptitude",
        "help", "faq", "service", "services",
        "channel", "channels", "product-list", "productlist",
        "campus", "recruit", "recruitment", "jobs", "careers", "zhaopin",
        "tag", "tags", "pages"
    )
    private val RECRUIT_HOSTS = listOf("zhaopin", "51job", "liepin", "zhipin", "lagou", "recruit", "campus")
    private val SUPPORT_DOC_SEGMENTS = setOf("kb", "article", "articles", "guide", "doc", "docs", "hc")
    private val INDEX_FILE = Regex("(index|default|home)\\.(html?|php|aspx|jsp)$")
    private val ACCOUNT_SUFFIX = Regex(".+-(account|accounts|login|signin)$")
    private val DOC_ID = Regex("[a-z]{1,3}\\d{3,}")

    /** 产品/系列频道页常见的路径段（如 apple.com/iphone、xxx.com/smartphones），这类入口页没有具体内容 */
    private val PRODUCT_HUB_SEGMENTS = setOf(
        "iphone", "ipad", "mac", "macbook", "imac", "watch", "airpods", "vision", "pencil",
        "phone", "phones", "smartphone", "smartphones", "mobile", "mobiles",
        "laptop", "laptops", "tablet", "tablets", "computer", "computers",
        "audio", "wearable", "wearables", "product", "products", "electronics"
    )
    private val BRAND_HUB_HOSTS = listOf(
        "apple.com", "apple.com.cn", "mi.com", "xiaomi.com", "huawei.com", "honor.com",
        "oppo.com", "vivo.com", "oneplus.com", "samsung.com", "realme.com"
    )
    private val LANG_PREFIX = Regex("^(zh|cn|en|jp|ja|kr|ko|de|fr|es|ru|pt|tw|hk)([-_][a-z0-9]{2,5})?$")

    /** 品牌官网的产品/系列导览页（如 apple.com/iphone/、apple.com/zh-cn/iphone/），没有具体配置或评测内容 */
    private fun isProductHub(host: String, segs: List<String>): Boolean {
        if (segs.size == 1 && segs[0] in PRODUCT_HUB_SEGMENTS) return true
        if (segs.size == 2 && LANG_PREFIX.matches(segs[0]) && segs[1] in PRODUCT_HUB_SEGMENTS) return true
        val brand = BRAND_HUB_HOSTS.any { host == it || host.endsWith(".$it") }
        if (brand && segs.size == 1) return true
        return brand && segs.size <= 2 && segs.last() in PRODUCT_HUB_SEGMENTS
    }

    /** 判断搜索结果是否是具体内容页，过滤掉品牌官网首页、商城/分类/搜索列表、账户、客服中心等导航页 */
    internal fun isUsefulResult(url: String): Boolean {
        val u = runCatching { URL(url) }.getOrNull() ?: return false
        val host = u.host?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        val path = u.path.orEmpty().trimEnd('/').lowercase()
        if (path.isEmpty()) return false
        val segs = path.split('/').filter { it.isNotEmpty() }
        if (segs.isEmpty()) return false
        if (INDEX_FILE.containsMatchIn(segs.last())) return false
        for (s in segs) {
            if (s in NAV_SEGMENTS || ACCOUNT_SUFFIX.matches(s)) return false
        }
        if (isProductHub(host, segs)) return false
        if (host.startsWith("account.") || host.startsWith("passport.") || host.startsWith("login.") ||
            host.startsWith("store.") || host.startsWith("hr.") || host.startsWith("jobs.") ||
            host.startsWith("job.") || host.startsWith("careers.") || host.startsWith("campus.") ||
            RECRUIT_HOSTS.any { host.contains(it) } ||
            host == "music.apple.com" || host == "apps.microsoft.com"
        ) return false
        if (host == "support.apple.com" || host == "support.microsoft.com" || host == "fuwu.mi.com") {
            val isDoc = segs.first() in SUPPORT_DOC_SEGMENTS || DOC_ID.matches(segs.last())
            if (segs.size <= 2 && !isDoc) return false
        }
        return true
    }

    /** 只有一级路径且没有查询参数的页面多为产品/栏目首页，内容通常不具体，排序时放到最后 */
    private fun isShallowHub(url: String): Boolean {
        val u = runCatching { URL(url) }.getOrNull() ?: return false
        val segs = u.path.orEmpty().split('/').filter { it.isNotEmpty() }
        return segs.size <= 1 && u.query.isNullOrBlank()
    }

    private fun rankResults(results: List<Result>, query: String): List<Result> =
        results.sortedWith(
            compareByDescending<Result> { relevanceScore(query, it) }
                .thenBy { if (isShallowHub(it.url)) 1 else 0 }
        )

    private val TOKEN_SPLIT = Regex("[\\s,，、;；:：/|()（）\\[\\]【】\"“”'‘’]+")
    private val CJK_RUN = Regex("[\\u4e00-\\u9fff]+")
    private val ALNUM_RUN = Regex("[a-z0-9]+")
    private val QUERY_STOPWORDS = setOf(
        "什么", "怎么", "怎样", "如何", "哪个", "哪些", "哪里", "多少", "为什么",
        "推荐", "一下", "有没有", "可以", "帮我", "请问", "告诉", "最好", "比较",
        "这个", "那个", "这些", "那些", "以及", "或者", "还是", "我们", "你们",
        "关于", "目前", "现在", "最新", "值得", "购买", "值得买"
    )
    private val QUERY_UNITS = setOf("元", "块")

    /** 查询里的常见限定/属性词，不当作必须出现的型号名 */
    private val LATIN_GENERIC = setOf(
        "coding", "code", "benchmark", "benchmarks", "bench", "specs", "spec", "specification",
        "specifications", "review", "reviews", "test", "tests", "testing", "price", "prices",
        "release", "released", "news", "api", "model", "models", "comparison", "compare", "vs",
        "versus", "performance", "score", "scores", "rating", "ratings", "docs", "doc", "learn",
        "guide", "tutorial", "how", "what", "best", "top", "latest", "update", "updates", "usage",
        "using", "with", "for", "and", "or", "of", "in", "on", "to", "the", "is", "are"
    )

    /** 评价/对比类意图词：这类查询要的是能力与数据，不能被企业「率先接入」之类的新闻稿占位 */
    private val EVAL_INTENT = listOf(
        "能力", "评测", "实测", "性能", "跑分", "对比", "比较", "参数", "代码", "编程", "体验",
        "benchmark", "coding", "performance", "review", "compare", "specs"
    )
    private val PR_NOISE = listOf(
        "率先接入", "正式接入", "成功接入", "携手", "合作", "签约", "中标", "揭牌",
        "荣获", "获评", "入选"
    )

    /** 标题像企业接入/合作新闻稿，却出现在问能力/评测的查询里：属于占位噪声 */
    internal fun isOffTopicNoise(query: String, result: Result): Boolean {
        val q = query.lowercase()
        if (EVAL_INTENT.none { q.contains(it) }) return false
        val title = result.title.lowercase()
        return PR_NOISE.any { title.contains(it) }
    }

    /**
     * 查询里必须真实出现的产品/型号名（英文或含数字的型号，如 gpt、luna、deepseek、v4、flash）。
     * coding、benchmark 这类属性词不算型号，避免不同的型号（GPT-6 Luna 与 GPT-6.3 Astra）互相顶替。
     */
    internal fun requiredLatin(query: String): List<String> {
        val out = LinkedHashSet<String>()
        for (token in query.lowercase().split(TOKEN_SPLIT)) {
            ALNUM_RUN.findAll(token).forEach { m ->
                val run = m.value
                if (run.length < 2) return@forEach
                if (run.all { it.isDigit() }) return@forEach
                if (run in LATIN_GENERIC) return@forEach
                out.add(run)
            }
        }
        return out.toList()
    }

    private fun matchesRequired(query: String, text: String): Boolean =
        requiredLatin(query).all { text.contains(it) }

    /** 查询按空格/标点拆出的一个词项组：anchors 是可匹配的中文词/切片与英文词，numeric 是纯数字 */
    internal data class QueryTermGroup(val anchors: List<String>, val numeric: List<String>)

    internal fun queryGroups(query: String): List<QueryTermGroup> {
        val groups = mutableListOf<QueryTermGroup>()
        val seen = mutableSetOf<String>()
        fun addGroup(anchors: Collection<String>, numeric: Collection<String>) {
            if (anchors.isEmpty() && numeric.isEmpty()) return
            val key = anchors.joinToString("|") + "#" + numeric.joinToString("|")
            if (seen.add(key)) groups.add(QueryTermGroup(anchors.toList(), numeric.toList()))
        }
        for (token in query.lowercase().split(TOKEN_SPLIT)) {
            if (token.isBlank()) continue
            CJK_RUN.findAll(token).forEach { m ->
                // 中文按停用词切开后，长词拆成 2 字切片分组，让「小米3000元游戏手机」这类连写词也能按覆盖度判断相关性
                var cleaned = m.value
                for (w in QUERY_STOPWORDS) cleaned = cleaned.replace(w, " ")
                for (seg in cleaned.split(' ').filter { it.isNotBlank() }) {
                    when {
                        seg.length == 1 -> if (seg in QUERY_UNITS) addGroup(listOf(seg), emptyList())
                        seg.length == 2 -> addGroup(listOf(seg), emptyList())
                        else -> for (i in 0 until seg.length - 1) {
                            addGroup(listOf(seg.substring(i, i + 2)), emptyList())
                        }
                    }
                }
            }
            ALNUM_RUN.findAll(token).forEach { m ->
                val run = m.value
                when {
                    run.all { it.isDigit() } -> if (run.length >= 2) addGroup(emptyList(), listOf(run))
                    run.length in 2..8 -> addGroup(listOf(run), emptyList())
                    // 过长的拉丁连写（手动删空格造成如 redmiturbo）无法可靠匹配，避免整条查询判为不相关
                    else -> Unit
                }
            }
        }
        return groups
    }

    private fun isCjkText(s: String): Boolean = s.any { it.code in 0x4E00..0x9FFF }

    private fun compactDigits(text: String): String = text.replace(",", "").replace("，", "")

    private fun groupHit(group: QueryTermGroup, text: String, compact: String): Boolean {
        if (group.anchors.any { text.contains(it) }) return true
        return group.numeric.any { compact.contains(it) }
    }

    /** 单个结果与查询词的相关度评分：标题命中权重高于摘要，完整词/英文词高于中文切片 */
    internal fun relevanceScore(query: String, result: Result): Int {
        val groups = queryGroups(query)
        if (groups.isEmpty()) return 0
        val title = result.title.lowercase()
        val snippet = result.snippet.lowercase()
        val compactTitle = compactDigits(title)
        val compactSnippet = compactDigits(snippet)
        var score = 0
        for (g in groups) {
            for (t in g.anchors) {
                val w = if (isCjkText(t) && t.length <= 2) 2 else 4
                if (title.contains(t)) score += w
                if (snippet.contains(t)) score += maxOf(1, w / 2)
            }
            for (n in g.numeric) {
                // 机型/代际数字（如 17、18）是区分结果的关键，权重高于普通切片
                if (compactTitle.contains(n)) score += 3
                if (compactSnippet.contains(n)) score += 1
            }
        }
        return score
    }

    /** 结果是否与查询词相关：至少命中半数词项组，且命中真正的词（不能只靠数字或单字） */
    internal fun isRelevant(query: String, result: Result): Boolean {
        val groups = queryGroups(query)
        if (groups.isEmpty()) return true
        val text = (result.title + " " + result.snippet).lowercase()
        if (!matchesRequired(query, text)) return false
        val compact = compactDigits(text)
        var matched = 0
        var strong = false
        for (g in groups) {
            val strongHit = g.anchors.any { it.length >= 2 && text.contains(it) }
            if (strongHit || groupHit(g, text, compact)) matched++
            if (strongHit) strong = true
        }
        val hasStrongAnchor = groups.any { g -> g.anchors.any { it.length >= 2 } }
        if (hasStrongAnchor && !strong) return false
        return matched >= groups.size / 2 + 1
    }

    /** 判断网页正文是否和查询词有关，避免把无关正文（汇率、招聘、公司简介等）当作资料发给模型 */
    internal fun isRelevantContent(queries: List<String>, content: String): Boolean {
        val groups = queries.flatMap { queryGroups(it) }
        if (groups.isEmpty()) return true
        val text = content.lowercase()
        // 正文至少要完整包含某一组查询里的产品/型号名，别的型号的评测不能拿来当资料
        if (queries.any { requiredLatin(it).isNotEmpty() } && queries.none { matchesRequired(it, text) }) {
            return false
        }
        val compact = compactDigits(text)
        val hasStrongAnchor = groups.any { g -> g.anchors.any { it.length >= 2 } }
        if (hasStrongAnchor) {
            // 必须真的出现查询词里的某个词，只命中数字（如 localhost:3000、3,000 美元）不算
            return groups.any { g -> g.anchors.any { it.length >= 2 && text.contains(it) } }
        }
        return groups.any { g -> groupHit(g, text, compact) }
    }

    /** 多个来源按名次交替合并并去重，保证来源多样 */
    private fun mergeSources(sources: List<List<Result>>, limit: Int): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        fun add(r: Result) {
            if (out.size >= limit) return
            val key = r.url.trim().trimEnd('/')
            if (key.startsWith("http") && seen.add(key)) out.add(r)
        }
        val max = sources.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) {
            for (s in sources) {
                if (i < s.size) add(s[i])
                if (out.size >= limit) break
            }
            if (out.size >= limit) break
        }
        return out
    }

    private fun describeError(e: Throwable?): String = when (e) {
        is UnknownHostException -> tr("search.error.connect")
        is SocketTimeoutException -> tr("search.error.timeout")
        is java.net.ConnectException -> tr("search.error.connect")
        else -> e?.message ?: tr("search.error.failed")
    }

    private data class HttpPage(val text: String, val contentType: String)

    /** GET 请求页面，手动跟随重定向并保留 cookie（部分站点会 302 跳转并下发 cookie） */
    private fun httpGet(url: String, connectTimeout: Int, readTimeout: Int, maxBytes: Int, ua: String = UA): HttpPage {
        var current = url
        var cookie = ""
        for (hop in 0..4) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                this.connectTimeout = connectTimeout
                this.readTimeout = readTimeout
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                // 不让服务器压缩，避免不同实现解压不一致导致解析不到结果
                setRequestProperty("Accept-Encoding", "identity")
                if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location").orEmpty()
                    val setCookies = conn.headerFields.entries
                        .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                        .flatMap { it.value.orEmpty() }
                    if (setCookies.isNotEmpty()) cookie = mergeCookies(cookie, setCookies)
                    if (location.isBlank()) throw IllegalStateException(tr("search.error.server_code", code))
                    current = URL(URL(current), location).toString()
                    continue
                }
                if (code !in 200..299) throw IllegalStateException(tr("search.error.server_code", code))
                val rawBytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val tmp = ByteArray(8192)
                    var total = 0
                    while (total < maxBytes) {
                        val r = input.read(tmp)
                        if (r < 0) break
                        total += r
                        out.write(tmp, 0, r)
                    }
                    out.toByteArray()
                }
                // 部分移动网络代理会无视 identity 强制 gzip 压缩，这里检测魔数并解压，避免解析不到结果
                val bytes = if (rawBytes.size > 2 && rawBytes[0] == 0x1f.toByte() && rawBytes[1] == 0x8b.toByte()) {
                    runCatching {
                        java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(rawBytes)).use { it.readBytes() }
                    }.getOrDefault(rawBytes)
                } else rawBytes
                val contentType = conn.contentType.orEmpty()
                return HttpPage(String(bytes, detectCharset(contentType, bytes)), contentType)
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        throw IllegalStateException(tr("search.error.too_many_redirects"))
    }

    private fun mergeCookies(old: String, setCookies: List<String>): String {
        val map = linkedMapOf<String, String>()
        fun put(pair: String) {
            val idx = pair.indexOf('=')
            if (idx > 0) map[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
        }
        old.split(';').map { it.trim() }.filter { it.contains('=') }.forEach { put(it) }
        setCookies.forEach { line -> put(line.substringBefore(';')) }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    internal fun parse(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val blocks = Regex("<li[^>]*class=\"b_algo(?: [^\"]*)?\"[\\s\\S]*?</li>", RegexOption.IGNORE_CASE)
            .findAll(html)
        for (m in blocks) {
            val block = m.value
            val h2 = Regex("<h2[^>]*>([\\s\\S]*?)</h2>", RegexOption.IGNORE_CASE).find(block)
            val title = clean(h2?.groupValues?.getOrNull(1).orEmpty())
            if (title.isEmpty()) continue
            val href = Regex("<a[^>]*href=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
                .find(h2?.value.orEmpty())?.groupValues?.getOrNull(1)
                ?: Regex("<a[^>]*href=\"(https?://[^\"]+)\"", RegexOption.IGNORE_CASE)
                    .find(block)?.groupValues?.getOrNull(1)
                ?: continue
            val url = decodeBingUrl(href)
            if (!url.startsWith("http") || url.contains("bing.com")) continue
            if (!seen.add(url)) continue
            val p = Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE).find(block)
                ?: Regex("<div[^>]*class=\"b_caption\"[^>]*>([\\s\\S]*?)</div>", RegexOption.IGNORE_CASE).find(block)
            val snippet = clean(p?.groupValues?.getOrNull(1).orEmpty())
            out.add(Result(title.take(160), url, snippet.take(320)))
            if (out.size >= limit) break
        }
        return out
    }

    private fun readRssTag(item: String, name: String): String {
        val m = Regex("<$name>([\\s\\S]*?)</$name>").find(item) ?: return ""
        return m.groupValues[1].trim().removePrefix("<![CDATA[").removeSuffix("]]>").trim()
    }

    private fun plainText(raw: String): String =
        decodeEntities(raw)
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** 解析必应 RSS 结果：<item> 里是干净的 title / link / description */
    internal fun parseBingRss(xml: String, limit: Int = 10): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        for (m in Regex("<item>([\\s\\S]*?)</item>").findAll(xml)) {
            val item = m.groupValues[1]
            val title = plainText(readRssTag(item, "title"))
            val rawLink = decodeEntities(readRssTag(item, "link")).trim()
            val absLink = if (rawLink.startsWith("/")) "https://cn.bing.com$rawLink" else rawLink
            val link = decodeBingUrl(absLink)
            if (title.isEmpty() || !link.startsWith("http")) continue
            if (link.contains("bing.com") || link.contains("microsoft.com")) continue
            if (!seen.add(link.trimEnd('/'))) continue
            val desc = plainText(readRssTag(item, "description"))
            out.add(Result(title.take(160), link, desc.take(320)))
            if (out.size >= limit) break
        }
        return out
    }

    /** 解析搜狗搜索结果页：标题在 h3 中，外层链接的 url 参数是编码后的真实地址，摘要在正文 div 里 */
    internal fun parseSogou(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val h3s = Regex("<h3[^>]*>([\\s\\S]*?)</h3>", RegexOption.IGNORE_CASE).findAll(html).toList()
        for (m in h3s) {
            if (out.size >= limit) break
            val title = clean(m.groupValues[1])
            if (title.length < 4 || title == "大家还在搜" || title == "相关搜索") continue
            val before = html.substring(maxOf(0, m.range.first - 4000), m.range.first)
            val aStart = before.lastIndexOf("<a ")
            if (aStart < 0) continue
            val anchor = before.substring(aStart)
            val href = Regex("href=\"([^\"]+)\"").find(anchor)?.groupValues?.getOrNull(1)
                ?.replace("&amp;", "&") ?: continue
            val encoded = Regex("[?&;]url=([^&\"]+)").find(href)?.groupValues?.getOrNull(1) ?: continue
            val url = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: continue
            if (!url.startsWith("http")) continue
            if (url.contains("sogou.com") || url.contains("sogoucdn.com")) continue
            if (!seen.add(url.trimEnd('/'))) continue
            val after = html.substring(m.range.last + 1, minOf(html.length, m.range.last + 1 + 4000))
            val textDiv = Regex(
                "<div[^>]*class=\"[^\"]*(?:text__saText|sa-text-r-|c-abstract)[^\"]*\"[^>]*>([\\s\\S]*?)</div>",
                RegexOption.IGNORE_CASE
            ).find(after)
            val snippet = clean(textDiv?.groupValues?.getOrNull(1).orEmpty()).take(320)
            out.add(Result(title.take(160), url, snippet))
        }
        return out
    }

    /** 解析百度结果页：结果容器为 div.c-result.result，data-log 里带真实链接，标题在 h3，摘要内嵌在 s-data JSON 的 text 字段 */
    internal fun parseBaidu(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val marks = Regex("<div[^>]*class=\"c-result result[^\"]*\"[^>]*>").findAll(html).toList()
        for ((i, m) in marks.withIndex()) {
            if (out.size >= limit) break
            val start = m.range.first
            val nextStart = if (i + 1 < marks.size) marks[i + 1].range.first else html.length
            val block = html.substring(start, minOf(nextStart, start + 40_000))
            val headEnd = block.indexOf('>')
            if (headEnd < 0) continue
            val head = block.substring(0, headEnd + 1)
            val rawMu = Regex("\"mu\":\"([^\"]+)\"").find(head)?.groupValues?.getOrNull(1) ?: continue
            val url = decodeEntities(rawMu).trim()
            if (!url.startsWith("http")) continue
            if (url.contains("recommend_list.baidu.com") || url.contains("m.baidu.com/sf/") ||
                url.contains("baidu.com/link") || url.contains("shopping.baidu.com")
            ) continue
            if (!seen.add(url.trimEnd('/'))) continue
            val h3 = Regex("<h3[^>]*>([\\s\\S]*?)</h3>").find(block) ?: continue
            val title = clean(h3.groupValues[1])
            if (title.length < 4) continue
            val texts = mutableListOf<String>()
            for (tm in Regex("\"text\":\"((?:\\\\.|[^\"\\\\])*)\"").findAll(block)) {
                val t = clean(unescapeJsonString(tm.groupValues[1]))
                if (t.length > 4 && t != "与搜索词无关" && texts.none { it == t }) texts.add(t)
                if (texts.size >= 2) break
            }
            val snippet = if (texts.isNotEmpty()) {
                texts.joinToString(" ").take(320)
            } else {
                val abs = Regex("<div[^>]*class=\"[^\"]*c-abstract[^\"]*\"[^>]*>([\\s\\S]*?)</div>").find(block)
                clean(abs?.groupValues?.getOrNull(1).orEmpty()).take(320)
            }
            out.add(Result(title.take(160), url, snippet))
        }
        return out
    }

    /** 解析百度桌面版结果页：每条结果容器为 div.result.c-container，div 上的 mu 属性是真实链接，标题在 h3，摘要在内嵌 JSON 的 text 字段 */
    internal fun parseBaiduDesktop(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val marks = Regex("<div[^>]*class=\"result c-container[^\"]*\"[^>]*>").findAll(html).toList()
        for ((i, m) in marks.withIndex()) {
            if (out.size >= limit) break
            val start = m.range.first
            val nextStart = if (i + 1 < marks.size) marks[i + 1].range.first else html.length
            val block = html.substring(start, minOf(nextStart, start + 60_000))
            val headEnd = block.indexOf('>')
            if (headEnd < 0) continue
            val head = block.substring(0, headEnd + 1)
            val rawMu = Regex("(?:^|\\s)mu=\"([^\"]+)\"").find(head)?.groupValues?.getOrNull(1) ?: continue
            val url = decodeEntities(rawMu).trim()
            if (!url.startsWith("http")) continue
            if (url.contains("baidu.com/link") || url.contains("shopping.baidu.com") ||
                url.contains("recommend_list.baidu.com") || url.contains("m.baidu.com/sf/")
            ) continue
            if (!seen.add(url.trimEnd('/'))) continue
            val h3 = Regex("<h3[^>]*>([\\s\\S]*?)</h3>").find(block) ?: continue
            val title = clean(h3.groupValues[1])
            if (title.length < 4) continue
            val texts = mutableListOf<String>()
            for (tm in Regex("\"text\":\"((?:\\\\.|[^\"\\\\])*)\"").findAll(block)) {
                val t = clean(unescapeJsonString(tm.groupValues[1]))
                if (t.length > 8 && t != "与搜索词无关" && texts.none { it == t }) texts.add(t)
                if (texts.size >= 2) break
            }
            val snippet = if (texts.isNotEmpty()) {
                texts.joinToString(" ").take(320)
            } else {
                val abs = Regex("<div[^>]*class=\"[^\"]*c-abstract[^\"]*\"[^>]*>([\\s\\S]*?)</div>").find(block)
                clean(abs?.groupValues?.getOrNull(1).orEmpty()).take(320)
            }
            out.add(Result(title.take(160), url, snippet))
        }
        return out
    }

    private fun unescapeJsonString(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val n = raw[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) { sb.append(code.toChar()); i += 6 } else { sb.append(n); i += 2 }
                        } else { sb.append(n); i += 2 }
                    }
                    else -> { sb.append(n); i += 2 }
                }
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    /** 部分结果链接是必应跳转地址（/ck/a?...&u=a1...），还原为真实链接 */
    private fun decodeBingUrl(raw: String): String {
        val href = raw.replace("&amp;", "&").trim()
        if (!href.contains("bing.com/ck/a")) return href
        val u = Regex("[?&]u=([^&]+)").find(href)?.groupValues?.getOrNull(1) ?: return href
        return runCatching {
            val data = if (u.startsWith("a1")) u.substring(2) else u
            val bytes = Base64.decode(data, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            String(bytes, Charsets.UTF_8)
        }.getOrDefault(href)
    }

    private fun clean(raw: String): String {
        var s = raw.replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            // 搜索高亮标签直接去掉，避免标题里的词被拆出空格（如「苹果 iPhone18 Pro参数配置」）
            .replace(Regex("</?em[^>]*>"), "")
            .replace(Regex("<[^>]+>"), " ")
        s = decodeEntities(s)
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun decodeEntities(input: String): String {
        var s = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        s = Regex("&#x([0-9a-fA-F]+);").replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 0x20..0x10FFFF) String(Character.toChars(code)) else ""
        }
        s = Regex("&#(\\d+);").replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 0x20..0x10FFFF) String(Character.toChars(code)) else ""
        }
        return s
    }

    private val KEYWORD_LINE = Regex("^(?:搜索)?(?:关键词|搜索词|查询词|搜索建议)\\s*[:：]\\s*(.+)$")
    private val SEARCH_LINE = Regex("^(?:是否)?(?:需要)?(?:联网)?搜索(?:网页|联网)?\\s*[:：]\\s*(.+)$")
    private val OPEN_LINE = Regex("^(?:是否)?(?:需要)?(?:打开|查看|抓取|浏览)(?:搜索结果|结果)?(?:网页|页面|正文|链接)?\\s*[:：]\\s*(.+)$")
    private val NEGATIVE_SEARCH = Regex("(?:不需要|无需|不用|不必)(?:联网|网页)?(?:搜索|联网)")
    private val NEGATIVE_OPEN = Regex("(?:不需要|无需|不用|不必|不)(?:打开|查看|抓取|浏览)(?:网页|页面|正文|链接)")
    private val IGNORE_LINES = setOf(
        "需要", "需要搜索", "需要联网", "需要联网搜索", "搜索", "搜索关键词", "YES", "yes", "Yes", "是"
    )

    private fun isNegative(value: String): Boolean {
        val s = value.trim().lowercase()
        return s.startsWith("不") || s.startsWith("无") || s.startsWith("否") || s.startsWith("跳") ||
            s.startsWith("no") || s.startsWith("false") || s == "0"
    }

    /**
     * 解析模型给出的联网计划：
     * 搜索：需要/不需要
     * 关键词：第一组
     * 打开网页：需要/不需要
     * 兼容旧格式（只输出关键词，或输出 NO_SEARCH）。
     */
    fun parseDecision(raw: String, fallback: String): Decision {
        val text = raw.replace(Regex("```[\\s\\S]*?```"), "").trim()
        if (Regex("(?i)NO[_\\s-]*SEARCH").containsMatchIn(text)) return Decision(false, emptyList(), false)

        var searchExplicit: Boolean? = null
        var openPages: Boolean? = null
        val keywords = mutableListOf<String>()
        val rest = mutableListOf<String>()

        fun cleanQuery(s: String): String = s.trim()
            .replace(Regex("^(?:[-*•·]|\\d+[.、)）])\\s*"), "")
            .replace(Regex("^[「『\"“'《\\[]+|[」』\"”'》\\]]+$"), "")
            .trim()

        fun addKeyword(raw: String) {
            var q = raw.trim()
            if (q.isEmpty() || q.contains('。')) return
            // 中文关键词堆砌多个并列词时，搜索引擎会当作品牌词只返回官网首页，这里收敛为前几个核心词
            if (q.any { it.code in 0x4E00..0x9FFF }) {
                val tokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (tokens.size > 4) q = tokens.take(4).joinToString(" ")
            }
            if (q.length > 40) return
            if (keywords.none { it.equals(q, ignoreCase = true) } && keywords.size < 3) keywords.add(q)
        }

        for (line in text.split('\n', '\r')) {
            val s = line.trim()
            if (s.isEmpty()) continue
            val open = OPEN_LINE.find(s)
            val kw = KEYWORD_LINE.find(s)
            val sd = if (open == null && kw == null) SEARCH_LINE.find(s) else null
            when {
                open != null -> openPages = !isNegative(open.groupValues[1])
                kw != null -> addKeyword(cleanQuery(kw.groupValues[1]))
                sd != null -> searchExplicit = !isNegative(sd.groupValues[1])
                NEGATIVE_OPEN.containsMatchIn(s) -> openPages = false
                NEGATIVE_SEARCH.containsMatchIn(s) -> searchExplicit = false
                else -> rest.add(s)
            }
        }

        if (searchExplicit == false) return Decision(false, emptyList(), false)

        if (keywords.isEmpty()) {
            for (line in rest) {
                if (line in IGNORE_LINES) continue
                addKeyword(cleanQuery(line))
            }
        }
        val queries = keywords.take(3).ifEmpty {
            val fb = fallback.trim().take(60)
            if (fb.isBlank()) emptyList() else listOf(fb)
        }
        if (queries.isEmpty()) return Decision(false, emptyList(), false)
        return Decision(true, queries, openPages ?: true)
    }

    /** 抓取网页正文，去掉脚本、样式与标签后返回可读文字；失败或不是网页时返回 null */
    suspend fun fetchPage(url: String, maxChars: Int = 1500): String? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return@withContext null
        try {
            val page = httpGet(url, connectTimeout = 6_000, readTimeout = 8_000, maxBytes = 500_000)
            val ct = page.contentType
            if (ct.isNotBlank() && !ct.contains("html", true) && !ct.contains("text/plain", true)) {
                return@withContext null
            }
            val text = htmlToText(page.text)
            if (text.length < 60) null else text.take(maxChars)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun detectCharset(contentType: String, bytes: ByteArray): Charset {
        val fromHeader = Regex("charset=([\\w\\-]+)", RegexOption.IGNORE_CASE)
            .find(contentType)?.groupValues?.getOrNull(1)
        if (!fromHeader.isNullOrBlank()) runCatching { return Charset.forName(fromHeader) }
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val fromMeta = Regex("charset=[\"']?([\\w\\-]+)", RegexOption.IGNORE_CASE)
            .find(head)?.groupValues?.getOrNull(1)
        if (!fromMeta.isNullOrBlank()) runCatching { return Charset.forName(fromMeta) }
        return Charsets.UTF_8
    }

    /** 把网页 HTML 转成纯文字，用于给模型提供正文参考 */
    internal fun htmlToText(html: String): String {
        // 优先提取网页主体区域，避免顶部导航、页脚等无关文字占满正文
        val main = Regex("(?is)<main[^>]*>([\\s\\S]*?)</main>").find(html)?.groupValues?.getOrNull(1)
            ?: Regex("(?is)<article[^>]*>([\\s\\S]*?)</article>").find(html)?.groupValues?.getOrNull(1)
        var s = (main ?: html).replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("(?is)<noscript[^>]*>.*?</noscript>"), " ")
            .replace(Regex("(?is)<(?:nav|header|footer|aside|svg|form)[^>]*>.*?</(?:nav|header|footer|aside|svg|form)>"), " ")
        s = s.replace(Regex("(?i)</(p|div|li|h[1-6]|tr|section|article|blockquote|pre)>"), "\n")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
        s = decodeEntities(s)
        return s.replace(Regex("[ \\t\\u00A0]+"), " ")
            .replace(Regex("\\n\\s*\\n+"), "\n")
            .lines().map { it.trim() }
            .filter { it.length >= 2 }
            .joinToString("\n")
            .trim()
    }

    /** 解析模型生成的搜索关键词：每行一组，最多 3 组；解析不到时回退到用户原话 */
    fun parseQueries(raw: String, fallback: String): List<String> {
        val text = raw.replace(Regex("```[\\s\\S]*?```"), "").trim()
        val out = mutableListOf<String>()
        for (line in text.split('\n', '\r')) {
            var s = line.trim()
            if (s.isEmpty()) continue
            s = s.replace(Regex("^(?:[-*•·]|\\d+[.、)）])\\s*"), "")
                .replace(Regex("^(?:搜索)?(?:关键词|搜索词|查询词|搜索建议)\\s*[:：]\\s*"), "")
                .replace(Regex("^[「『\"“'《\\[]+|[」』\"”'》\\]]+$"), "")
                .trim()
            if (s.isEmpty()) continue
            // 跳过模型偶尔输出的解释性句子（含句号或过长）
            if (s.contains('。') || s.length > 60) continue
            if (out.none { it.equals(s, ignoreCase = true) }) out.add(s)
            if (out.size >= 3) break
        }
        if (out.isNotEmpty()) return out
        val fb = fallback.trim().take(60)
        return if (fb.isBlank()) emptyList() else listOf(fb)
    }

    fun formatContext(query: String, results: List<Result>): String =
        formatContext(listOf(query), results)

    fun formatContext(queries: List<String>, results: List<Result>): String = buildString {
        if (results.isEmpty()) return@buildString
        append("【系统已自动完成联网搜索，以下是检索到的网页资料，不是用户输入】\n")
        append("请直接依据这些资料回答用户刚才的问题，引用具体信息时标注编号或链接；这些是刚刚检索到的真实结果，但可能不完整。")
        append("不要声称自己没有搜索工具、无法联网或没有收到搜索结果；若资料未提及某方面，可说明“检索到的资料未提及”，再结合已有知识补充，不要编造资料中没有的信息。\n")
        val words = queries.map { it.trim().take(60) }.filter { it.isNotBlank() }
        if (words.isNotEmpty()) append("搜索词：").append(words.joinToString("、") { "「$it」" }).append("\n")
        append("\n")
        results.forEachIndexed { i, r ->
            append("[").append(i + 1).append("] ").append(r.title).append("\n")
            append("链接：").append(r.url).append("\n")
            if (r.snippet.isNotBlank()) append("摘要：").append(r.snippet).append("\n")
            if (r.content.isNotBlank()) append("正文节选：").append(r.content.take(3000)).append("\n")
            append("\n")
        }
        append("（联网搜索资料结束）")
    }

    /** 搜索失败或没有结果时给模型的说明，避免模型抱怨没有搜索工具 */
    fun formatNoResult(queries: List<String>, reason: String?): String = buildString {
        append("【系统已自动尝试联网搜索，但没有获取到任何有效网页结果】\n")
        val words = queries.map { it.trim().take(60) }.filter { it.isNotBlank() }
        if (words.isNotEmpty()) append("搜索词：").append(words.joinToString("、") { "「$it」" }).append("\n")
        if (!reason.isNullOrBlank()) append("情况说明：").append(reason.take(80)).append("\n")
        append("请直接根据你已有的知识正常回答用户刚才的问题，不要提及或抱怨自己没有搜索工具、无法联网；涉及最新信息时如实说明未能检索到最新资料、内容可能不是最新，不要编造引用。")
    }
}
