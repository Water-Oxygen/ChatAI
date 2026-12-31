package com.chatai.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chatai.app.data.ChatMessage
import com.chatai.app.data.ModelProfile
import com.chatai.app.util.Export
import com.chatai.app.util.WebSearch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ApiFlowTest {

    private fun pump(state: AppState, timeoutMs: Long = 8000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(30)
            if (!state.streaming) break
        }
        // 再给自动记忆留出时间
        val extra = System.currentTimeMillis() + 1500
        while (System.currentTimeMillis() < extra) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(30)
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        var b = input.read()
        if (b == -1) return null
        while (b != -1 && b != '\n'.code) {
            if (b != '\r'.code) sb.append(b.toChar())
            b = input.read()
        }
        return sb.toString()
    }

    private inner class MockServer(
        private val counter: AtomicInteger,
        private val plannerReply: ((String) -> String)? = null
    ) {
        private val socket = ServerSocket(0)
        private val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val port: Int get() = socket.localPort
        @Volatile var lastSystemPrompt: String = ""
        @Volatile var lastMessagesText: String = ""
        val requests = java.util.Collections.synchronizedList(mutableListOf<JSONObject>())

        init {
            thread(isDaemon = true) {
                while (running.get()) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    thread(isDaemon = true) { handle(client) }
                }
            }
        }

        private fun handle(client: Socket) {
            client.use { s ->
                val input = BufferedInputStream(s.getInputStream())
                val headers = mutableListOf<String>()
                var line = readLine(input)
                while (line != null && line.isNotEmpty()) {
                    headers.add(line)
                    line = readLine(input)
                }
                val contentLength = headers.firstOrNull { it.lowercase().startsWith("content-length:") }
                    ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                val bodyBytes = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val r = input.read(bodyBytes, read, contentLength - read)
                    if (r < 0) break
                    read += r
                }
                val out = s.getOutputStream()
                val requestLine = headers.firstOrNull().orEmpty()
                if (requestLine.contains("/models")) {
                    val resp = JSONObject().put(
                        "data", JSONArray().put(JSONObject().put("id", "mock-chat")).put(JSONObject().put("id", "qwen-plus"))
                    ).toString().toByteArray(Charsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${resp.size}\r\nConnection: close\r\n\r\n"
                    out.write(head.toByteArray())
                    out.write(resp)
                    out.flush()
                    return@use
                }
                val req = JSONObject(String(bodyBytes, Charsets.UTF_8))
                requests.add(req)
                val isStream = req.optBoolean("stream", false)
                val messages = req.getJSONArray("messages")
                val first = messages.getJSONObject(0).optString("content")
                if (isStream) {
                    lastSystemPrompt = first
                    lastMessagesText = messages.toString()
                }
                counter.incrementAndGet()
                val n = counter.get()
                if (isStream) {
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n").toByteArray())
                    out.flush()
                    fun emit(obj: JSONObject) {
                        out.write(("data: " + obj.toString() + "\n\n").toByteArray(Charsets.UTF_8))
                        out.flush()
                        Thread.sleep(15)
                    }
                    emit(JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("reasoning_content", "先想一想，用户在打招呼。")))))
                    listOf("你好！", "这是**流式输出**测试（第 $n 次）。\n\n", "- 第一条\n", "- 第二条").forEach { part ->
                        emit(JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("content", part)))))
                    }
                    out.write("data: [DONE]\n\n".toByteArray())
                    out.flush()
                } else {
                    val content = when {
                        first.contains("标题生成助手") -> "标题：\n「简单问候」"
                        first.contains("对话压缩助手") -> "用户住在杭州，使用一台安卓手机，喜欢简洁的回答。"
                        first.contains("联网搜索助手") || first.contains("搜索关键词助手") -> plannerReply?.invoke(
                            messages.optJSONObject(1)?.optString("content").orEmpty()
                        ) ?: "搜索：需要\n关键词：杭州 周末 好去处\n关键词：杭州 周末 天气\n打开网页：需要"
                        first.contains("记忆整理") -> "- 用户住在杭州\n- 用户使用一台安卓手机\n- 用户喜欢简洁的回答"
                        else -> "OK"
                    }
                    val resp = JSONObject().put(
                        "choices",
                        JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))
                    ).toString().toByteArray(Charsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${resp.size}\r\nConnection: close\r\n\r\n"
                    out.write(head.toByteArray())
                    out.write(resp)
                    out.flush()
                }
            }
        }

        fun stop() {
            running.set(false)
            runCatching { socket.close() }
        }
    }

    private fun startServer(
        counter: AtomicInteger,
        plannerReply: ((String) -> String)? = null
    ): MockServer = MockServer(counter, plannerReply)

    private fun waitIdle(state: AppState, timeoutMs: Long = 12000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(30)
            if (!state.searching && !state.streaming && !state.compressing && !state.openingPages) break
        }
        repeat(10) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
    }

    @Test
    fun streamMemoryAndTempChatFlow() {
        val counter = AtomicInteger(0)
        val server = startServer(counter)
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            val port = server.port
            state.saveModel(
                ModelProfile(
                    name = "模拟模型",
                    baseUrl = "http://127.0.0.1:$port/v1",
                    apiKey = "test-key",
                    modelId = "mock-chat"
                )
            )
            assertEquals(1, state.models.size)
            assertEquals(state.models[0].id, state.currentModelId)

            // 1. 普通流式对话
            state.sendMessage("你好，我住在杭州，用的是一台安卓手机")
            pump(state)
            assertFalse("流式应已结束", state.streaming)
            assertEquals(1, state.conversations.size)
            val conv = state.conversations[0]
            assertEquals(2, conv.messages.size)
            assertTrue(conv.messages[0].content.contains("杭州"))
            val reply = conv.messages[1]
            assertTrue("应收到流式内容: ${reply.content}", reply.content.contains("流式输出"))
            assertTrue("应收到深度思考: ${reply.reasoning}", reply.reasoning.contains("先想一想"))
            assertTrue(reply.durationMs > 0)
            assertEquals(null, reply.error)
            // 首句发送后由模型自拟标题（会清理“标题：”前缀与引号）
            val titled = state.conversations[0]
            assertEquals("简单问候", titled.title)

            // 2. 自动记忆提取
            val memories = state.memories
            assertTrue("应自动生成记忆，实际 ${memories.size} 条", memories.isNotEmpty())
            assertTrue(memories.any { it.content.contains("杭州") })
            assertTrue(memories.all { it.source == "自动" })

            // 3. 系统提示词中注入了记忆
            // 通过第二次请求验证（服务端不校验，这里只验证再次发送正常）
            state.sendMessage("继续")
            pump(state)
            assertEquals(4, state.conversations[0].messages.size)
            assertTrue("第二次请求的系统提示词应注入记忆", server.lastSystemPrompt.contains("杭州"))

            // 4. 临时对话：不写入历史，新对话后销毁
            val historyCount = state.conversations.size
            state.newTempChat()
            assertTrue(state.tempMode)
            state.sendMessage("这是临时问题")
            pump(state)
            assertTrue(state.tempMode)
            assertEquals(2, state.tempMessages.size)
            assertEquals("临时对话不应写入历史", historyCount, state.conversations.size)
            assertTrue(state.tempMessages.last().createdAt > 0)
            state.newChat()
            assertFalse(state.tempMode)
            assertTrue(state.tempMessages.isEmpty())
            assertEquals(historyCount, state.conversations.size)

            // 5. 禁用自动记忆后不再提取
            state.updateSettings { it.copy(autoMemory = false) }
            val before = state.memories.size
            state.newChat()
            state.sendMessage("我是一名设计师")
            pump(state)
            assertEquals("关闭自动记忆后不应新增", before, state.memories.size)

            // 6. 手动记忆增删改
            state.addMemory("手动记忆测试")
            val added = state.memories.last()
            assertEquals("手动", added.source)
            state.updateMemory(added.id, "手动记忆已修改")
            assertEquals("手动记忆已修改", state.memories.last().content)
            state.deleteMemory(added.id)
            assertTrue(state.memories.none { it.id == added.id })

            // 7. 删除模型后自动切换
            state.saveModel(ModelProfile(name = "第二个", baseUrl = "http://127.0.0.1:$port/v1", modelId = "m2"))
            assertEquals(2, state.models.size)
            assertEquals("第二个", state.currentModel?.name)
            state.deleteModel(state.models.first { it.name == "第二个" }.id)
            assertEquals(1, state.models.size)
            assertEquals("模拟模型", state.currentModel?.name)

            assertTrue("服务端应收到请求", counter.get() >= 3)
        } finally {
            server.stop()
        }
    }

    @Test
    fun testConnectionAndFetchModels() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            val profile = ModelProfile(
                name = "测试",
                baseUrl = "http://127.0.0.1:${server.port}/v1",
                apiKey = "k",
                modelId = "mock-chat"
            )
            kotlinx.coroutines.runBlocking {
                val r = state.testConnection(profile)
                assertTrue("测试连接应成功: ${r.exceptionOrNull()?.message}", r.isSuccess)
                val ids = state.fetchModelIds(profile)
                assertTrue("应获取模型列表: ${ids.exceptionOrNull()?.message}", ids.isSuccess)
                assertEquals(listOf("mock-chat", "qwen-plus"), ids.getOrThrow())
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun providerModelsAndAddressSwitch() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            val baseUrl = "http://127.0.0.1:${server.port}/v1"
            val profile = ModelProfile(name = "模拟接口", baseUrl = baseUrl, apiKey = "k", modelId = "mock-chat")
            state.saveModel(profile)

            val ids = kotlinx.coroutines.runBlocking { state.fetchModelIds(profile) }
            assertTrue("应获取模型列表: ${ids.exceptionOrNull()?.message}", ids.isSuccess)
            assertEquals(listOf("mock-chat", "qwen-plus"), state.cachedModelsFor(baseUrl))
            // 末尾带斜杠也归到同一个接口
            assertEquals(listOf("mock-chat", "qwen-plus"), state.cachedModelsFor("$baseUrl/"))
            assertTrue(state.cachedModelsFor("http://127.0.0.1:${server.port}/v2").isEmpty())

            // 直接切换该接口下尚未保存过的模型：自动创建配置并选中
            state.activateAddressModel(state.currentModel!!, "qwen-plus")
            assertEquals(2, state.models.size)
            assertEquals("qwen-plus", state.currentModel?.modelId)
            assertEquals("qwen-plus", state.currentModel?.name)
            assertEquals(baseUrl, state.currentModel?.baseUrl)
            assertEquals("k", state.currentModel?.apiKey)
            val qwenId = state.currentModelId

            // 切回已有的模型：复用，不重复创建
            val firstId = state.models.first { it.modelId == "mock-chat" }.id
            state.activateAddressModel(state.currentModel!!, "mock-chat")
            assertEquals(2, state.models.size)
            assertEquals(firstId, state.currentModelId)

            // 再次切到已创建过的 qwen-plus：依然复用
            state.activateAddressModel(state.currentModel!!, "qwen-plus")
            assertEquals(2, state.models.size)
            assertEquals(qwenId, state.currentModelId)
        } finally {
            server.stop()
        }
    }

    @Test
    fun sanitizeGeneratedTitleCleansOutput() {
        assertEquals("简单问候", sanitizeGeneratedTitle("标题：\n「简单问候」。"))
        assertEquals("Python 快速排序", sanitizeGeneratedTitle("Title: **Python 快速排序**"))
        assertEquals("", sanitizeGeneratedTitle("标题：\n"))
    }

    @Test
    fun editMessageAndResend() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "模拟模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat"
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            state.sendMessage("第一问")
            pump(state)
            val conv = state.conversations[0]
            assertEquals(2, conv.messages.size)
            val userMsgId = conv.messages[0].id

            state.editAndResend(userMsgId, "修改后的问题")
            pump(state)
            val updated = state.conversations[0]
            assertEquals("编辑后应截断旧回复并重新生成", 2, updated.messages.size)
            assertEquals("修改后的问题", updated.messages[0].content)
            assertEquals(userMsgId, updated.messages[0].id)
            assertTrue(updated.messages[1].content.contains("流式输出"))
            assertEquals("修改后的问题", updated.title)

            val streamRequests = synchronized(server.requests) {
                server.requests.filter { it.optBoolean("stream", false) }.map { it.toString() }
            }
            assertTrue(streamRequests.size >= 2)
            val lastMsgs = JSONObject(streamRequests.last()).getJSONArray("messages")
            val allContent = (0 until lastMsgs.length()).map { lastMsgs.getJSONObject(it).optString("content") }
            assertTrue("新请求应包含修改后的消息", allContent.any { it == "修改后的问题" })
            assertFalse("新请求不应包含被替换的旧消息", allContent.any { it.contains("第一问") })
        } finally {
            server.stop()
        }
    }

    private fun seedLongConversation(ctx: Context, port: Int, autoCompress: Boolean) {
        val prefs = ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val msgs = JSONArray()
        val longText = "这是一段用于触发自动压缩测试的较长对话内容，包含一些需要保留的细节信息与背景描述，确保累计长度超过阈值。"
        for (i in 1..10) {
            val role = if (i % 2 == 1) "user" else "assistant"
            msgs.put(JSONObject().apply {
                put("id", "old$i")
                put("role", role)
                put("content", "$longText 第 $i 条。")
                put("reasoning", "")
                put("images", JSONArray())
                put("modelName", if (role == "assistant") "模拟模型" else "")
                put("createdAt", System.currentTimeMillis() - (20 - i) * 1000L)
                put("durationMs", 100L)
            })
        }
        val conv = JSONObject().apply {
            put("id", "c1")
            put("title", "长对话")
            put("createdAt", System.currentTimeMillis() - 60000)
            put("updatedAt", System.currentTimeMillis() - 1000)
            put("pinned", false)
            put("summary", "")
            put("summaryCount", 0)
            put("messages", msgs)
        }
        val model = JSONObject().apply {
            put("id", "m1")
            put("name", "小窗口模型")
            put("baseUrl", "http://127.0.0.1:$port/v1")
            put("apiKey", "k")
            put("modelId", "mock-chat")
            put("temperature", 0.7)
            put("maxTokens", 0)
            put("systemPrompt", "")
            put("contextWindow", 600)
        }
        val settings = JSONObject().apply {
            put("themeMode", "light")
            put("themeColor", 0xFF5B5BD6.toLong())
            put("dynamicColor", false)
            put("fontScale", 1.0)
            put("bgMode", "plain")
            put("bgImage", "")
            put("autoMemory", false)
            put("autoCompress", autoCompress)
        }
        prefs.edit()
            .clear()
            .putString("models", JSONArray().put(model).toString())
            .putString("current_model", "m1")
            .putString("conversations", JSONArray().put(conv).toString())
            .putString("active_conversation", "c1")
            .putString("memories", "[]")
            .putString("settings", settings.toString())
            .commit()
    }

    @Test
    fun autoCompressLongConversation() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            seedLongConversation(ctx, server.port, autoCompress = true)
            val state = AppState(ctx)
            assertEquals(600, state.currentModel?.contextWindow)
            state.sendMessage("最新问题")
            pump(state, 8000)
            assertFalse(state.compressing)
            val conv = state.conversations[0]
            assertTrue("应生成压缩摘要: '${conv.summary}'", conv.summary.isNotBlank())
            assertEquals("应折叠最早的 5 条消息（保留最近 6 条 + 新提问）", 5, conv.summaryCount)
            assertEquals(12, conv.messages.size)
            assertTrue(conv.messages.last().content.contains("流式输出"))
            assertTrue("后续请求的系统提示词应包含摘要", server.lastSystemPrompt.contains("杭州"))
            val compressRequests = synchronized(server.requests) {
                server.requests.count { it.toString().contains("对话压缩助手") }
            }
            assertTrue("应真实调用模型生成摘要", compressRequests >= 1)

            // 关闭自动压缩后不再压缩
            seedLongConversation(ctx, server.port, autoCompress = false)
            val state2 = AppState(ctx)
            state2.sendMessage("最新问题")
            pump(state2, 8000)
            val conv2 = state2.conversations[0]
            assertEquals("", conv2.summary)
            assertEquals(0, conv2.summaryCount)
            assertEquals(12, conv2.messages.size)
        } finally {
            server.stop()
        }
    }

    @Test
    fun regenerateKeepsHistoryAndSwitches() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "模拟模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat"
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            state.sendMessage("版本测试")
            pump(state)
            val convId = state.activeConversationId
            val first = state.messages.last()
            assertEquals(2, state.messages.size)
            assertEquals(0, first.history.size)
            assertTrue(first.content.contains("流式输出"))

            // 重新生成：旧回复进入历史，消息 id 保持不变
            state.regenerate()
            pump(state)
            val second = state.messages.last()
            assertEquals(2, state.messages.size)
            assertEquals(first.id, second.id)
            assertEquals(1, second.history.size)
            assertEquals(first.content, second.history[0].content)
            assertTrue(second.content.contains("流式输出"))
            assertTrue(second.content != first.content)

            // 再生成一次：共 3 个版本
            state.regenerate()
            pump(state)
            val third = state.messages.last()
            assertEquals(2, third.history.size)
            assertEquals(2, state.messages.size)

            // 切换到较早的历史版本
            val oldVersion = third.history.minByOrNull { it.createdAt }!!
            state.switchMessageVersion(third.id, oldVersion.id)
            val switched = state.messages.last()
            assertEquals(oldVersion.content, switched.content)
            assertEquals(2, switched.history.size)

            // 持久化：重新加载后版本与当前内容仍然保留
            val reloaded = AppState(ctx)
            assertEquals(convId, reloaded.activeConversationId)
            val persisted = reloaded.messages.last()
            assertEquals(switched.content, persisted.content)
            assertEquals(2, persisted.history.size)

            // 再切回最新版本
            val newest = persisted.history.maxByOrNull { it.createdAt }!!
            reloaded.switchMessageVersion(persisted.id, newest.id)
            assertEquals(newest.content, reloaded.messages.last().content)
        } finally {
            server.stop()
        }
    }

    @Test
    fun searchUsesAiGeneratedQueries() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            val captured = mutableListOf<String>()
            state.searchExecutor = { q, _ ->
                captured.add(q)
                listOf(WebSearch.Result("标题：$q", "https://example.com/${captured.size}", "摘要：$q"))
            }
            val opened = mutableListOf<String>()
            state.pageFetcher = { url, _ ->
                opened.add(url)
                "西湖适合周末带孩子散步，这是抓取到的网页正文。"
            }
            state.sendMessage("周末带孩子去哪玩比较好？")
            waitIdle(state)
            assertFalse("搜索应已结束", state.searching)
            assertEquals("应使用模型生成的搜索词", setOf("杭州 周末 好去处", "杭州 周末 天气"), captured.toSet())
            assertEquals("应对每个关键词各搜索一次", 2, captured.size)
            assertFalse("不应直接拿用户原话去搜", captured.contains("周末带孩子去哪玩比较好？"))
            val queryRequests = synchronized(server.requests) {
                server.requests.count { it.toString().contains("联网搜索助手") }
            }
            assertTrue("应调用模型判断是否需要搜索: $queryRequests", queryRequests >= 1)
            assertTrue("搜索结果应发给模型", server.lastMessagesText.contains("杭州 周末 好去处"))
            assertTrue("搜索结果应发给模型", server.lastMessagesText.contains("example.com"))
            assertEquals("模型要求打开网页时应抓取搜索结果正文", 2, opened.size)
            assertTrue("网页正文应发给模型", server.lastMessagesText.contains("西湖适合周末带孩子散步"))
            assertTrue("搜索资料应紧贴问题作为最后一条消息", server.lastMessagesText.contains("不要声称自己没有搜索工具"))
            assertTrue(state.messages.last().content.contains("流式输出"))
            // 搜索记录随消息保存，用于在聊天中显示“AI 搜索了什么”
            val trace = state.messages.last().search
            assertTrue("应保存搜索记录", trace != null)
            assertEquals(setOf("杭州 周末 好去处", "杭州 周末 天气"), trace!!.queries.toSet())
            assertEquals(2, trace.hits.size)
            assertEquals(2, trace.openedPages)
            assertTrue(trace.hits.all { it.opened })
            // 重新加载后搜索记录仍然保留
            val reloaded = AppState(ctx)
            val persistedTrace = reloaded.messages.last().search
            assertTrue("搜索记录应随对话持久化", persistedTrace != null)
            assertEquals(2, persistedTrace!!.hits.size)
        } finally {
            server.stop()
        }
    }

    @Test
    fun searchSkippedWhenAiDecidesNoSearchNeeded() {
        val server = startServer(AtomicInteger(0)) { "搜索：不需要" }
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            var searched = 0
            var opened = 0
            state.searchExecutor = { _, _ ->
                searched++
                emptyList()
            }
            state.pageFetcher = { _, _ ->
                opened++
                null
            }
            state.sendMessage("你好，简单介绍一下你自己")
            waitIdle(state)
            assertEquals("模型判断无需搜索时不应调用必应", 0, searched)
            assertEquals("模型判断无需搜索时不应打开网页", 0, opened)
            assertFalse("不应注入搜索结果", server.lastSystemPrompt.contains("网页结果"))
            assertTrue(state.messages.last().content.contains("流式输出"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun pagesNotOpenedWhenAiSaysNoNeed() {
        val server = startServer(AtomicInteger(0)) {
            "搜索：需要\n关键词：水的沸点\n打开网页：不需要"
        }
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            val captured = mutableListOf<String>()
            var opened = 0
            state.searchExecutor = { q, _ ->
                captured.add(q)
                listOf(WebSearch.Result("水的沸点", "https://example.com/boil", "标准大气压下是 100℃"))
            }
            state.pageFetcher = { _, _ ->
                opened++
                "不应出现的网页正文"
            }
            state.sendMessage("标准大气压下水的沸点是多少？")
            waitIdle(state)
            assertEquals(listOf("水的沸点"), captured)
            assertEquals("模型说不需要打开网页时不应抓取正文", 0, opened)
            assertTrue("搜索摘要应发给模型", server.lastMessagesText.contains("标准大气压下是 100℃"))
            assertFalse("不应注入网页正文", server.lastMessagesText.contains("不应出现的网页正文"))
            assertTrue(state.messages.last().content.contains("流式输出"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun devLoggingRecordsSearchDetails() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            com.chatai.app.util.DiagLog.clear(ctx)
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "secret-key",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false, devLogging = true) }
            state.searchExecutor = { q, _ ->
                listOf(WebSearch.Result("标题：$q", "https://example.com/${q.hashCode()}", "摘要：$q"))
            }
            state.pageFetcher = { _, _ ->
                "杭州周末好去处推荐：西湖适合周末带孩子散步，这是抓取到的网页正文内容，用来验证日志是否记录了打开网页与注入结果。"
            }
            state.sendMessage("周末带孩子去哪玩比较好？")
            waitIdle(state)
            val log = state.readDiagLog()
            assertTrue("应记录了搜索规划: $log", log.contains("搜索规划"))
            assertTrue("应记录搜索关键词", log.contains("关键词="))
            assertTrue("应记录搜索返回结果", log.contains("返回 1 条"))
            assertTrue("应记录打开网页", log.contains("已打开"))
            assertTrue("应记录注入信息", log.contains("注入"))
            assertFalse("日志不应记录 API Key", log.contains("secret-key"))
            state.clearDiagLog()
            assertTrue("清空后日志应为空", state.readDiagLog().isBlank())
        } finally {
            server.stop()
        }
    }

    @Test
    fun emptySearchTellsModelAndUser() {
        val server = startServer(AtomicInteger(0))
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            state.searchExecutor = { _, _ -> emptyList() }
            state.pageFetcher = { _, _ -> null }
            state.sendMessage("2026最强开源大模型是什么？")
            waitIdle(state)
            assertTrue("应提示用户没有搜索到结果", state.toastMessage.orEmpty().contains("没有找到相关结果"))
            assertTrue(
                "应明确告诉模型没有检索到结果",
                server.lastMessagesText.contains("没有获取到任何有效网页结果")
            )
            assertTrue(state.messages.last().content.contains("流式输出"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun irrelevantSearchResultsAndPagesAreSkipped() {
        val server = startServer(AtomicInteger(0)) {
            "搜索：需要\n关键词：3000元 游戏手机\n打开网页：需要"
        }
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE).edit().clear().commit()
            val state = AppState(ctx)
            state.saveModel(
                ModelProfile(
                    name = "搜索模型",
                    baseUrl = "http://127.0.0.1:${server.port}/v1",
                    apiKey = "k",
                    modelId = "mock-chat",
                    searchEnabled = true
                )
            )
            state.updateSettings { it.copy(autoMemory = false) }
            state.searchExecutor = { _, _ ->
                listOf(
                    WebSearch.Result(
                        "3,000 美元 兑人民币汇率 - Wise",
                        "https://wise.com/zh-cn/currency-converter/usd-cny",
                        "使用 Wise 汇率换算器查看汇率并将 3,000 USD 兑换为 CNY"
                    ),
                    WebSearch.Result(
                        "如何成功访问 http://localhost:3000? - CSDN博客",
                        "https://blog.csdn.net/m0_67616881/article/details/1",
                        "物理路径选择哪一个，才能访问 http://localhost:3000?"
                    ),
                    WebSearch.Result(
                        "3000元游戏手机推荐（2026） - 知乎",
                        "https://zhuanlan.zhihu.com/p/123",
                        "3000元价位适合打游戏的手机推荐：小米、iQOO、红米等"
                    )
                )
            }
            state.pageFetcher = { url, _ ->
                when {
                    url.contains("wise.com") ->
                        "使用 Wise 汇率换算器查看汇率并将 3,000 美元兑换为人民币，分析历史汇率图表获取实时汇率。"
                    url.contains("csdn.net") ->
                        "物理路径选择哪一个，才能访问 http://localhost:3000? 物理路径是指网站文件所在的文件夹。"
                    else ->
                        "2026年3000元游戏手机推荐：小米、红米等机型，主打游戏性能与续航，游戏手机价格在3000元价位。"
                }
            }
            state.sendMessage("3000元左右打游戏的手机有什么推荐？")
            waitIdle(state)
            val sent = server.lastMessagesText
            assertFalse("不应把汇率页摘要发给模型", sent.contains("Wise"))
            assertFalse("不应把 localhost:3000 页面摘要发给模型", sent.contains("localhost:3000"))
            assertTrue("应保留与搜索词相关的结果", sent.contains("3000元游戏手机推荐"))
            assertTrue("应注入相关的网页正文", sent.contains("主打游戏性能与续航"))
            assertFalse("不应注入汇率的网页正文", sent.contains("汇率换算器"))
            assertFalse("不应注入 localhost 的网页正文", sent.contains("物理路径"))
            val trace = state.messages.last().search
            assertTrue("应保存搜索记录", trace != null)
            assertEquals(1, trace!!.hits.size)
            assertEquals(1, trace.openedPages)
            assertTrue(trace.hits[0].opened)
            assertTrue(trace.hits[0].title.contains("游戏手机推荐"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun exportFormatsCorrectly() {
        val msgs = listOf(
            ChatMessage(role = "user", content = "你好，帮我写个排序"),
            ChatMessage(role = "assistant", modelName = "测试模型", content = "```python\nprint(1)\n```", reasoning = "内部思考不应导出")
        )
        val md = Export.build("测试对话", msgs, true)
        assertTrue(md.startsWith("# 测试对话"))
        assertTrue(md.contains("### 用户"))
        assertTrue(md.contains("### 助手 · 测试模型"))
        assertTrue(md.contains("print(1)"))
        assertFalse(md.contains("内部思考不应导出"))

        val txt = Export.build("测试对话", msgs, false)
        assertTrue(txt.contains("【测试对话】"))
        assertTrue(txt.contains("助手（测试模型）"))
        assertTrue(txt.contains("你好，帮我写个排序"))

        val fileName = Export.fileName("a/b:c*测试", true)
        assertTrue(fileName.endsWith(".md"))
        assertFalse(fileName.contains("/"))
        assertFalse(fileName.contains(":"))
    }
}
