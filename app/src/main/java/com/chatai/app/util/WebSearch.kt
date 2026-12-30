package com.chatai.app.util

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/** 使用必应网页搜索，不需要任何额外密钥 */
object WebSearch {
    data class Result(val title: String, val url: String, val snippet: String)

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

    fun formatContext(query: String, results: List<Result>): String = buildString {
        if (results.isEmpty()) return@buildString
        append("以下是刚刚通过必应搜索「").append(query.take(120)).append("」得到的网页结果，可能不完整或已过时，请结合问题判断后作答；")
        append("引用网页信息时可在句末标注编号或来源链接，不要编造结果中没有出现的信息：\n")
        results.forEachIndexed { i, r ->
            append("[").append(i + 1).append("] ").append(r.title).append("\n")
            append("链接：").append(r.url).append("\n")
            if (r.snippet.isNotBlank()) append("摘要：").append(r.snippet).append("\n")
            append("\n")
        }
    }
}
