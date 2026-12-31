package com.chatai.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)

    // ---------------- 模型 ----------------
    fun loadModels(): List<ModelProfile> {
        val raw = prefs.getString("models", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ModelProfile(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    baseUrl = o.optString("baseUrl"),
                    apiKey = o.optString("apiKey"),
                    modelId = o.optString("modelId"),
                    temperature = o.optDouble("temperature", 0.7).toFloat(),
                    maxTokens = o.optInt("maxTokens", 0),
                    systemPrompt = o.optString("systemPrompt"),
                    contextWindow = o.optInt("contextWindow", 0),
                    thinkingEnabled = o.optBoolean("thinkingEnabled", false),
                    searchEnabled = o.optBoolean("searchEnabled", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveModels(list: List<ModelProfile>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("baseUrl", m.baseUrl)
                put("apiKey", m.apiKey)
                put("modelId", m.modelId)
                put("temperature", m.temperature.toDouble())
                put("maxTokens", m.maxTokens)
                put("systemPrompt", m.systemPrompt)
                put("contextWindow", m.contextWindow)
                put("thinkingEnabled", m.thinkingEnabled)
                put("searchEnabled", m.searchEnabled)
            })
        }
        prefs.edit().putString("models", arr.toString()).apply()
    }

    fun loadCurrentModelId(): String = prefs.getString("current_model", "") ?: ""

    fun saveCurrentModelId(id: String) {
        prefs.edit().putString("current_model", id).apply()
    }

    // ---------------- 对话 ----------------
    fun loadConversations(): List<Conversation> {
        val raw = prefs.getString("conversations", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val msgs = mutableListOf<ChatMessage>()
                val ma = o.optJSONArray("messages") ?: JSONArray()
                for (j in 0 until ma.length()) {
                    val m = ma.getJSONObject(j)
                    val imgs = mutableListOf<String>()
                    val ia = m.optJSONArray("images") ?: JSONArray()
                    for (k in 0 until ia.length()) imgs.add(ia.getString(k))
                    val history = mutableListOf<MessageVersion>()
                    val ha = m.optJSONArray("history")
                    if (ha != null) {
                        for (h in 0 until ha.length()) {
                            val ho = ha.getJSONObject(h)
                            history.add(
                                MessageVersion(
                                    id = ho.optString("id"),
                                    content = ho.optString("content"),
                                    reasoning = ho.optString("reasoning"),
                                    modelName = ho.optString("modelName"),
                                    createdAt = ho.optLong("createdAt"),
                                    durationMs = ho.optLong("durationMs"),
                                    error = if (ho.has("error") && !ho.isNull("error")) ho.optString("error") else null
                                )
                            )
                        }
                    }
                    val search = m.optJSONObject("search")?.let { so ->
                        val queries = mutableListOf<String>()
                        val qa = so.optJSONArray("queries") ?: JSONArray()
                        for (k in 0 until qa.length()) queries.add(qa.optString(k))
                        val hits = mutableListOf<SearchHit>()
                        val ha = so.optJSONArray("hits") ?: JSONArray()
                        for (k in 0 until ha.length()) {
                            val ho = ha.optJSONObject(k) ?: continue
                            hits.add(
                                SearchHit(
                                    title = ho.optString("title"),
                                    url = ho.optString("url"),
                                    snippet = ho.optString("snippet"),
                                    opened = ho.optBoolean("opened", false)
                                )
                            )
                        }
                        SearchTrace(
                            queries = queries,
                            hits = hits,
                            openedPages = so.optInt("openedPages", 0),
                            elapsedMs = so.optLong("elapsedMs", 0),
                            note = so.optString("note", "")
                        )
                    }
                    msgs.add(
                        ChatMessage(
                            id = m.optString("id"),
                            role = m.optString("role"),
                            content = m.optString("content"),
                            reasoning = m.optString("reasoning"),
                            images = imgs,
                            modelName = m.optString("modelName"),
                            createdAt = m.optLong("createdAt"),
                            durationMs = m.optLong("durationMs"),
                            error = if (m.has("error") && !m.isNull("error")) m.optString("error") else null,
                            history = history,
                            search = search
                        )
                    )
                }
                Conversation(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    messages = msgs,
                    createdAt = o.optLong("createdAt"),
                    updatedAt = o.optLong("updatedAt"),
                    pinned = o.optBoolean("pinned", false),
                    summary = o.optString("summary", ""),
                    summaryCount = o.optInt("summaryCount", 0),
                    persona = o.optString("persona", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveConversations(list: List<Conversation>) {
        val arr = JSONArray()
        list.forEach { c ->
            val ma = JSONArray()
            c.messages.forEach { m ->
                val mo = JSONObject().apply {
                    put("id", m.id)
                    put("role", m.role)
                    put("content", m.content)
                    put("reasoning", m.reasoning)
                    put("modelName", m.modelName)
                    put("createdAt", m.createdAt)
                    put("durationMs", m.durationMs)
                    if (m.error != null) put("error", m.error)
                    val sc = m.search
                    if (sc != null) put("search", JSONObject().apply {
                        put("queries", JSONArray().apply { sc.queries.forEach { put(it) } })
                        put("hits", JSONArray().apply {
                            sc.hits.forEach { h ->
                                put(JSONObject().apply {
                                    put("title", h.title)
                                    put("url", h.url)
                                    put("snippet", h.snippet)
                                    put("opened", h.opened)
                                })
                            }
                        })
                        put("openedPages", sc.openedPages)
                        put("elapsedMs", sc.elapsedMs)
                        put("note", sc.note)
                    })
                    put("images", JSONArray().apply { m.images.forEach { put(it) } })
                    put("history", JSONArray().apply {
                        m.history.forEach { v ->
                            put(JSONObject().apply {
                                put("id", v.id)
                                put("content", v.content)
                                put("reasoning", v.reasoning)
                                put("modelName", v.modelName)
                                put("createdAt", v.createdAt)
                                put("durationMs", v.durationMs)
                                if (v.error != null) put("error", v.error)
                            })
                        }
                    })
                }
                ma.put(mo)
            }
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("title", c.title)
                put("createdAt", c.createdAt)
                put("updatedAt", c.updatedAt)
                put("pinned", c.pinned)
                put("summary", c.summary)
                put("summaryCount", c.summaryCount)
                put("persona", c.persona)
                put("messages", ma)
            })
        }
        prefs.edit().putString("conversations", arr.toString()).apply()
    }

    fun loadActiveConversationId(): String = prefs.getString("active_conversation", "") ?: ""

    fun saveActiveConversationId(id: String?) {
        prefs.edit().putString("active_conversation", id ?: "").apply()
    }

    // ---------------- 记忆 ----------------
    fun loadMemories(): List<MemoryItem> {
        val raw = prefs.getString("memories", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                MemoryItem(
                    id = o.optString("id"),
                    content = o.optString("content"),
                    source = o.optString("source", "手动"),
                    createdAt = o.optLong("createdAt")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveMemories(list: List<MemoryItem>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("content", m.content)
                put("source", m.source)
                put("createdAt", m.createdAt)
            })
        }
        prefs.edit().putString("memories", arr.toString()).apply()
    }

    // ---------------- 设置 ----------------
    fun loadSettings(): AppSettings {
        val s = AppSettings()
        val raw = prefs.getString("settings", null) ?: return s
        return runCatching {
            val o = JSONObject(raw)
            AppSettings(
                themeMode = o.optString("themeMode", s.themeMode),
                themeColor = o.optLong("themeColor", s.themeColor),
                dynamicColor = o.optBoolean("dynamicColor", s.dynamicColor),
                fontScale = o.optDouble("fontScale", 1.0).toFloat(),
                bgMode = o.optString("bgMode", "plain"),
                bgImage = o.optString("bgImage", ""),
                autoMemory = o.optBoolean("autoMemory", true),
                autoCompress = o.optBoolean("autoCompress", true),
                generationAnim = o.optString("generationAnim", s.generationAnim),
                generationAnimSpeed = o.optDouble("generationAnimSpeed", 1.0).toFloat(),
                textAnims = o.optJSONArray("textAnims")?.let { arr ->
                    (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet()
                } ?: s.textAnims,
                textAnimAmplitude = o.optDouble("textAnimAmplitude", 1.0).toFloat(),
                textAnimSpeed = o.optDouble("textAnimSpeed", 1.0).toFloat(),
                showSearchInfo = o.optBoolean("showSearchInfo", s.showSearchInfo),
                showSearchProgress = o.optBoolean("showSearchProgress", s.showSearchProgress),
                language = o.optString("language", s.language),
                devLogging = o.optBoolean("devLogging", s.devLogging)
            )
        }.getOrDefault(s)
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit().putString("settings", JSONObject().apply {
            put("themeMode", s.themeMode)
            put("themeColor", s.themeColor)
            put("dynamicColor", s.dynamicColor)
            put("fontScale", s.fontScale.toDouble())
            put("bgMode", s.bgMode)
            put("bgImage", s.bgImage)
            put("autoMemory", s.autoMemory)
            put("autoCompress", s.autoCompress)
            put("generationAnim", s.generationAnim)
            put("generationAnimSpeed", s.generationAnimSpeed.toDouble())
            put("textAnims", JSONArray().apply { s.textAnims.forEach { put(it) } })
            put("textAnimAmplitude", s.textAnimAmplitude.toDouble())
            put("textAnimSpeed", s.textAnimSpeed.toDouble())
            put("showSearchInfo", s.showSearchInfo)
            put("showSearchProgress", s.showSearchProgress)
            put("language", s.language)
            put("devLogging", s.devLogging)
        }.toString()).apply()
    }

    // ---------------- 各接口缓存的模型列表 ----------------
    fun loadProviderModels(): Map<String, List<String>> {
        val raw = prefs.getString("provider_models", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            val map = mutableMapOf<String, List<String>>()
            o.keys().forEach { key ->
                val arr = o.optJSONArray(key) ?: return@forEach
                val list = (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                if (list.isNotEmpty()) map[key] = list
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveProviderModels(map: Map<String, List<String>>) {
        val o = JSONObject()
        map.forEach { (key, list) ->
            if (list.isNotEmpty()) o.put(key, JSONArray().apply { list.forEach { put(it) } })
        }
        prefs.edit().putString("provider_models", o.toString()).apply()
    }

    fun clearAllData() {
        prefs.edit().clear().apply()
    }
}
