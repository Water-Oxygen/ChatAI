package com.chatai.app.util

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.Charset

/** 使用必应网页搜索，不需要任何额外密钥 */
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

    suspend fun search(query: String, limit: Int = 5): List<Result> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val url = "https://www.bing.com/search?q=" + URLEncoder.encode(q, "UTF-8") +
            "&mkt=zh-CN&setlang=zh-Hans&count=10"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("必应返回 $code")
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(html, limit)
        } catch (e: Throwable) {
            val msg = when (e) {
                is UnknownHostException -> "无法连接必应，请检查网络"
                is SocketTimeoutException -> "搜索超时，请稍后重试"
                else -> e.message ?: "搜索失败"
            }
            throw IllegalStateException(msg)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    internal fun parse(html: String, limit: Int = 5): List<Result> {
        val out = mutableListOf<Result>()
        val seen = mutableSetOf<String>()
        val blocks = Regex("<li[^>]*class=\"b_algo\"[\\s\\S]*?</li>", RegexOption.IGNORE_CASE)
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
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            }
            val code = conn.responseCode
            if (code !in 200..299) return@withContext null
            val contentType = conn.contentType.orEmpty()
            if (contentType.isNotBlank() && !contentType.contains("html", true) && !contentType.contains("text/plain", true)) {
                return@withContext null
            }
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val tmp = ByteArray(8192)
                var total = 0
                while (total < 300_000) {
                    val r = input.read(tmp)
                    if (r < 0) break
                    total += r
                    out.write(tmp, 0, r)
                }
                out.toByteArray()
            }
            val html = String(bytes, detectCharset(contentType, bytes))
            val text = htmlToText(html)
            if (text.length < 60) null else text.take(maxChars)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            null
        } finally {
            runCatching { conn?.disconnect() }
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
        var s = html.replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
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
        append("以下是刚刚通过必应搜索")
        val words = queries.map { it.trim().take(60) }.filter { it.isNotBlank() }
        if (words.isNotEmpty()) append(words.joinToString("、") { "「$it」" })
        append("得到的网页结果，可能不完整或已过时，请结合问题判断后作答；")
        append("引用网页信息时可在句末标注编号或来源链接，不要编造结果中没有出现的信息：\n")
        results.forEachIndexed { i, r ->
            append("[").append(i + 1).append("] ").append(r.title).append("\n")
            append("链接：").append(r.url).append("\n")
            if (r.snippet.isNotBlank()) append("摘要：").append(r.snippet).append("\n")
            if (r.content.isNotBlank()) append("正文节选：").append(r.content.take(1600)).append("\n")
            append("\n")
        }
    }
}
