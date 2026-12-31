package com.chatai.app.data

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chatai.app.util.tr
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

data class ChatTurn(
    val role: String,
    val content: String,
    val images: List<String> = emptyList()
)

interface StreamHandle {
    fun cancel()
}

object ChatApi {
    private val main = Handler(Looper.getMainLooper())

    private fun chatUrl(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return if (b.endsWith("/chat/completions")) b else "$b/chat/completions"
    }

    private fun modelsUrl(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions").trimEnd('/')
        return "$b/models"
    }

    private fun friendly(e: Throwable): String = when (e) {
        is UnknownHostException -> tr("api.error.unknown_host")
        is ConnectException -> tr("api.error.connect")
        is SocketTimeoutException -> tr("api.error.timeout")
        is SSLException -> tr("api.error.ssl", e.message ?: tr("api.error.cert"))
        is ApiException -> e.message ?: tr("api.error.api")
        else -> tr("api.error.request_failed", e.message ?: e.javaClass.simpleName)
    }

    private fun buildBody(profile: ModelProfile, turns: List<ChatTurn>, stream: Boolean): JSONObject {
        val arr = JSONArray()
        turns.forEach { t ->
            val m = JSONObject()
            m.put("role", t.role)
            if (t.role == "user" && t.images.isNotEmpty()) {
                val parts = JSONArray()
                if (t.content.isNotBlank()) {
                    parts.put(JSONObject().apply {
                        put("type", "text")
                        put("text", t.content)
                    })
                }
                t.images.forEach { url ->
                    parts.put(JSONObject().apply {
                        put("type", "image_url")
                        put("image_url", JSONObject().put("url", url))
                    })
                }
                m.put("content", parts)
            } else {
                m.put("content", t.content)
            }
            arr.put(m)
        }
        return JSONObject().apply {
            put("model", profile.modelId)
            put("messages", arr)
            put("stream", stream)
            put("temperature", profile.temperature.toDouble())
            if (profile.maxTokens > 0) put("max_tokens", profile.maxTokens)
            if (profile.thinkingEnabled) put("enable_thinking", true)
        }
    }

    private fun openConnection(profile: ModelProfile, url: String, accept: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20_000
        conn.readTimeout = 180_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", accept)
        if (profile.apiKey.isNotBlank()) {
            conn.setRequestProperty("Authorization", "Bearer ${profile.apiKey.trim()}")
        }
        return conn
    }

    private fun errorText(conn: HttpURLConnection, fallback: String): String {
        val raw = runCatching {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull().orEmpty()
        if (raw.isBlank()) return fallback
        return runCatching {
            val j = JSONObject(raw)
            val err = j.opt("error")
            when (err) {
                is JSONObject -> err.optString("message").ifBlank { raw }
                is String -> err
                else -> raw
            }
        }.getOrDefault(raw).take(400)
    }

    private fun extractDelta(choice: JSONObject): Pair<String, String> {
        val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: return "" to ""
        val content = if (delta.has("content") && !delta.isNull("content")) {
            delta.optString("content", "")
        } else ""
        val reasoning = when {
            delta.has("reasoning_content") && !delta.isNull("reasoning_content") -> delta.optString("reasoning_content", "")
            delta.has("reasoning") && !delta.isNull("reasoning") -> delta.optString("reasoning", "")
            else -> ""
        }
        return content to reasoning
    }

    /** 流式对话，回调均在主线程 */
    fun streamChat(
        profile: ModelProfile,
        turns: List<ChatTurn>,
        onDelta: (content: String, reasoning: String) -> Unit,
        onDone: (error: String?) -> Unit
    ): StreamHandle {
        val cancelled = AtomicBoolean(false)
        val ref = AtomicReference<HttpURLConnection?>()
        val thread = Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = openConnection(profile, chatUrl(profile.baseUrl), "text/event-stream")
                ref.set(conn)
                val body = buildBody(profile, turns, true).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                if (code !in 200..299) {
                    throw ApiException(tr("api.error.http_code", code, errorText(conn, conn.responseMessage ?: tr("api.error.request_failed"))))
                }

                val contentType = conn.contentType.orEmpty()
                if (!contentType.contains("event-stream", ignoreCase = true)) {
                    // 兼容未按 SSE 返回的接口
                    val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    if (!cancelled.get()) {
                        val parsed = parseNonStream(text)
                        main.post {
                            if (!cancelled.get()) {
                                if (parsed.first.isNotEmpty() || parsed.second.isNotEmpty()) onDelta(parsed.first, parsed.second)
                                onDone(null)
                            }
                        }
                    }
                    return@Thread
                }

                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    while (!cancelled.get()) {
                        val rawLine = reader.readLine() ?: break
                        val l = rawLine.trim()
                        if (l.isEmpty() || l.startsWith(":") || !l.startsWith("data:")) continue
                        val payload = l.removePrefix("data:").trim()
                        if (payload == "[DONE]") break
                        if (payload.startsWith("{")) {
                            val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                            if (json.has("error") && !json.isNull("error")) {
                                val msg = json.opt("error").let { e ->
                                    if (e is JSONObject) e.optString("message") else e.toString()
                                }
                                throw ApiException(tr("api.error.http_message", msg))
                            }
                            val choices = json.optJSONArray("choices") ?: continue
                            if (choices.length() == 0) continue
                            val choice = choices.optJSONObject(0) ?: continue
                            val (c, r) = extractDelta(choice)
                            if (c.isNotEmpty() || r.isNotEmpty()) {
                                if (!cancelled.get()) main.post { if (!cancelled.get()) onDelta(c, r) }
                            }
                        }
                    }
                }
                if (!cancelled.get()) main.post { if (!cancelled.get()) onDone(null) }
            } catch (e: Throwable) {
                if (!cancelled.get()) main.post { if (!cancelled.get()) onDone(friendly(e)) }
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        thread.isDaemon = true
        thread.start()
        return object : StreamHandle {
            override fun cancel() {
                cancelled.set(true)
                runCatching { ref.get()?.disconnect() }
            }
        }
    }

    private fun parseNonStream(text: String): Pair<String, String> {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return "" to ""
        val choices = json.optJSONArray("choices") ?: return "" to ""
        val choice = choices.optJSONObject(0) ?: return "" to ""
        return extractDelta(choice)
    }

    /** 非流式完整请求，用于连接测试、模型列表、记忆提取 */
    suspend fun complete(profile: ModelProfile, turns: List<ChatTurn>, maxTokens: Int? = null): String =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = openConnection(profile, chatUrl(profile.baseUrl), "application/json")
                val body = buildBody(profile, turns, false)
                if (maxTokens != null && maxTokens > 0) body.put("max_tokens", maxTokens)
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw ApiException(tr("api.error.http_code", code, errorText(conn, conn.responseMessage ?: tr("api.error.request_failed"))))
                }
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(text)
                val choices = json.optJSONArray("choices")
                val choice = if (choices != null && choices.length() > 0) choices.optJSONObject(0) else null
                val msg = choice?.optJSONObject("message")
                val content = msg?.optString("content", "").orEmpty()
                val reasoning = msg?.optString("reasoning_content", "") ?: msg?.optString("reasoning", "") ?: ""
                content.ifBlank { reasoning }
            } catch (e: Throwable) {
                throw ApiException(friendly(e))
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

    /** 获取模型列表（部分服务商不支持，会抛出可读错误） */
    suspend fun fetchModels(profile: ModelProfile): List<String> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(modelsUrl(profile.baseUrl))
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                if (profile.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${profile.apiKey.trim()}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw ApiException(tr("api.error.http_code", code, errorText(conn, tr("api.error.model_list"))))
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(text)
            val data = json.optJSONArray("data") ?: json.optJSONArray("models") ?: JSONArray()
            val out = mutableListOf<String>()
            for (i in 0 until data.length()) {
                val o = data.optJSONObject(i) ?: continue
                val id = o.optString("id", o.optString("name", ""))
                if (id.isNotBlank()) out.add(id)
            }
            out.distinct().sorted()
        } catch (e: Throwable) {
            throw ApiException(friendly(e))
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}

class ApiException(message: String) : Exception(message)
