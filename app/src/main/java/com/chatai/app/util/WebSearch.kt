package com.chatai.app.util

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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

    /** 同时查询必应和百度，交替合并去重后返回；中文查询优先百度，英文查询优先必应 */
    suspend fun search(query: String, limit: Int = 5): List<Result> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        var bingError: Throwable? = null
        var baiduError: Throwable? = null
        var bingOk = false
        var baiduOk = false
        val bingDeferred = async {
            try {
                val r = searchBing(q, limit * 2)
                bingOk = true
                r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                bingError = e
                emptyList()
            }
        }
        val baiduDeferred = async {
            try {
                val r = searchBaidu(q, limit * 2)
                baiduOk = true
                r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                baiduError = e
                emptyList()
            }
        }
        val bing = bingDeferred.await()
        val baidu = baiduDeferred.await()
        if (!bingOk && !baiduOk) {
            throw IllegalStateException(describeError(bingError ?: baiduError))
        }
        val chinese = q.any { it.code in 0x4E00..0x9FFF }
        if (chinese) mergeSources(baidu, bing, limit) else mergeSources(bing, baidu, limit)
    }

    /** 必应搜索：国内网络访问 www.bing.com 会 302 到 cn.bing.com，优先直连 cn，失败或无结果再试 www */
    private fun searchBing(q: String, limit: Int): List<Result> {
        val path = "/search?q=" + URLEncoder.encode(q, "UTF-8") +
            "&mkt=zh-CN&setlang=zh-Hans&count=10"
        var lastError: Throwable? = null
        var gotResponse = false
        for (host in listOf("https://cn.bing.com", "https://www.bing.com")) {
            try {
                val html = httpGet(host + path, connectTimeout = 12_000, readTimeout = 15_000, maxBytes = 800_000).text
                gotResponse = true
                val results = parse(html, limit)
                if (results.isNotEmpty()) return results
            } catch (e: Throwable) {
                lastError = e
            }
        }
        if (gotResponse) return emptyList()
        throw lastError ?: IllegalStateException("搜索失败")
    }

    /** 百度搜索：结果更贴近中文资讯与讨论，用来补充必应结果 */
    private fun searchBaidu(q: String, limit: Int): List<Result> {
        val url = "https://www.baidu.com/s?wd=" + URLEncoder.encode(q, "UTF-8") + "&rn=10&ie=utf-8"
        val page = httpGet(url, connectTimeout = 12_000, readTimeout = 15_000, maxBytes = 3_000_000)
        return parseBaidu(page.text, limit)
    }

    /** 交替合并两个来源的结果并去重，保证来源多样 */
    private fun mergeSources(primary: List<Result>, secondary: List<Result>, limit: Int): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        fun add(r: Result) {
            if (out.size >= limit) return
            val key = r.url.trim().trimEnd('/')
            if (key.startsWith("http") && seen.add(key)) out.add(r)
        }
        val a = primary.iterator()
        val b = secondary.iterator()
        var turn = 0
        while (out.size < limit && (a.hasNext() || b.hasNext())) {
            if (turn % 2 == 0) {
                if (a.hasNext()) add(a.next()) else if (b.hasNext()) add(b.next())
            } else {
                if (b.hasNext()) add(b.next()) else if (a.hasNext()) add(a.next())
            }
            turn++
        }
        return out
    }

    private fun describeError(e: Throwable?): String = when (e) {
        is UnknownHostException -> "无法连接搜索服务，请检查网络"
        is SocketTimeoutException -> "搜索超时，请稍后重试"
        is java.net.ConnectException -> "无法连接搜索服务，请检查网络"
        else -> e?.message ?: "搜索失败"
    }

    private data class HttpPage(val text: String, val contentType: String)

    /** GET 请求页面，手动跟随重定向并保留 cookie（部分站点会 302 跳转并下发 cookie） */
    private fun httpGet(url: String, connectTimeout: Int, readTimeout: Int, maxBytes: Int): HttpPage {
        var current = url
        var cookie = ""
        for (hop in 0..3) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                this.connectTimeout = connectTimeout
                this.readTimeout = readTimeout
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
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
                    if (location.isBlank()) throw IllegalStateException("搜索服务返回 $code")
                    current = URL(URL(current), location).toString()
                    continue
                }
                if (code !in 200..299) throw IllegalStateException("搜索服务返回 $code")
                val bytes = conn.inputStream.use { input ->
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
                val contentType = conn.contentType.orEmpty()
                return HttpPage(String(bytes, detectCharset(contentType, bytes)), contentType)
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        throw IllegalStateException("重定向次数过多")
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

        fun addKeyword(q: String) {
            if (q.isEmpty() || q.contains('。') || q.length > 60) return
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
