package com.chatai.app

import com.chatai.app.util.tr
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chatai.app.data.ApiException
import com.chatai.app.data.AppSettings
import com.chatai.app.data.ChatApi
import com.chatai.app.data.ChatMessage
import com.chatai.app.data.ChatTurn
import com.chatai.app.data.Conversation
import com.chatai.app.data.MemoryItem
import com.chatai.app.data.MessageVersion
import com.chatai.app.data.ModelProfile
import com.chatai.app.data.PendingFile
import com.chatai.app.data.SearchHit
import com.chatai.app.data.SearchTrace
import com.chatai.app.data.Store
import com.chatai.app.data.StreamHandle
import com.chatai.app.data.normalizeBaseUrl
import com.chatai.app.util.DiagLog
import com.chatai.app.util.Export
import com.chatai.app.util.I18n
import com.chatai.app.util.Images
import com.chatai.app.util.TextFiles
import com.chatai.app.util.WebSearch
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppState(context: Context) {
    private val appContext = context.applicationContext
    private val store = Store(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---------- 可持久化状态 ----------
    var models by mutableStateOf(store.loadModels())
        private set
    var currentModelId by mutableStateOf(store.loadCurrentModelId())
        private set
    var conversations by mutableStateOf(store.loadConversations())
        private set
    var activeConversationId by mutableStateOf<String?>(null)
        private set
    var memories by mutableStateOf(store.loadMemories())
        private set
    var settings by mutableStateOf(store.loadSettings())
        private set
    var providerModels by mutableStateOf(store.loadProviderModels())
        private set

    // ---------- 临时状态 ----------
    var tempMode by mutableStateOf(false)
        private set
    var tempMessages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    var pendingImages by mutableStateOf<List<String>>(emptyList())
        private set
    var pendingFiles by mutableStateOf<List<PendingFile>>(emptyList())
        private set
    var pendingPersona by mutableStateOf("")
        private set
    var tempPersona by mutableStateOf("")
        private set
    var streaming by mutableStateOf(false)
        private set
    var streamingMessageId by mutableStateOf<String?>(null)
        private set
    var compressing by mutableStateOf(false)
        private set
    var searching by mutableStateOf(false)
        private set
    var searchingQuery by mutableStateOf("")
        private set
    /** 模型决定打开网页后，正在抓取网页正文 */
    var openingPages by mutableStateOf(false)
        private set

    // 轻提示
    var toastMessage by mutableStateOf<String?>(null)
        private set
    var toastSeq by mutableStateOf(0)
        private set

    private var streamHandle: StreamHandle? = null
    private var streamTarget: Target? = null
    private var extractingMemory = false
    private var prepareJob: Job? = null
    private var prepareSeq = 0
    private var searchJob: Job? = null
    private var searchSeq = 0

    /** 实际执行网页搜索的函数，默认走搜狗、百度、必应三个来源；测试时可替换 */
    internal var searchExecutor: suspend (String, Int) -> List<WebSearch.Result> =
        { query, limit ->
            WebSearch.search(query, limit) { info -> logDiag("搜索来源", "$query => $info") }
        }

    /** 抓取网页正文的函数，默认走必应结果的网页；测试时可替换 */
    internal var pageFetcher: suspend (String, Int) -> String? =
        { url, maxChars -> WebSearch.fetchPage(url, maxChars) }

    private companion object {
        const val KEEP_RECENT_MESSAGES = 6
        const val DEFAULT_CONTEXT_WINDOW = 32_000
        const val COMPRESS_RATIO = 0.6f
        const val MAX_SEARCH_PAGES = 3
    }

    private data class Target(val temp: Boolean, val convId: String?, val msgId: String)

    init {
        I18n.setLanguage(settings.language)
        if (models.isNotEmpty() && models.none { it.id == currentModelId }) {
            currentModelId = models.first().id
            store.saveCurrentModelId(currentModelId)
        }
        val savedActive = store.loadActiveConversationId()
        activeConversationId = if (conversations.any { it.id == savedActive }) savedActive else null
        if (settings.bgMode == "custom") {
            val f = File(settings.bgImage)
            if (settings.bgImage.isBlank() || !f.exists()) {
                settings = settings.copy(bgMode = "plain", bgImage = "")
                store.saveSettings(settings)
            }
        }
    }

    // ---------- 派生状态 ----------
    val currentModel: ModelProfile?
        get() = models.firstOrNull { it.id == currentModelId } ?: models.firstOrNull()

    val activeConversation: Conversation?
        get() = conversations.firstOrNull { it.id == activeConversationId }

    val messages: List<ChatMessage>
        get() = if (tempMode) tempMessages else activeConversation?.messages.orEmpty()

    /** 当前对话生效的人设 */
    val currentPersona: String
        get() = if (tempMode) tempPersona else activeConversation?.persona ?: pendingPersona

    fun setPersona(text: String) {
        val t = text.trim()
        if (tempMode) {
            tempPersona = t
        } else if (activeConversationId != null) {
            updateConv(activeConversationId!!) { it.copy(persona = t) }
            store.saveConversations(conversations)
        } else {
            pendingPersona = t
        }
    }

    fun toast(msg: String) {
        toastMessage = msg
        toastSeq++
    }

    fun consumeToast() {
        toastMessage = null
    }

    // ---------- 模型管理 ----------
    fun saveModel(profile: ModelProfile) {
        val exists = models.any { it.id == profile.id }
        models = if (exists) models.map { if (it.id == profile.id) profile else it } else models + profile
        // 新建的模型自动设为当前模型，编辑已有模型不改变当前选择
        if (!exists || currentModelId.isBlank() || models.none { it.id == currentModelId }) {
            currentModelId = profile.id
            store.saveCurrentModelId(currentModelId)
        }
        store.saveModels(models)
    }

    fun deleteModel(id: String) {
        models = models.filterNot { it.id == id }
        if (currentModelId == id || models.none { it.id == currentModelId }) {
            currentModelId = models.firstOrNull()?.id.orEmpty()
            store.saveCurrentModelId(currentModelId)
        }
        store.saveModels(models)
    }

    fun setCurrentModel(id: String) {
        if (models.none { it.id == id }) return
        currentModelId = id
        store.saveCurrentModelId(id)
    }

    fun setThinkingEnabled(id: String, on: Boolean) {
        var changed = false
        models = models.map {
            if (it.id == id) { changed = true; it.copy(thinkingEnabled = on) } else it
        }
        if (changed) store.saveModels(models)
    }

    fun setSearchEnabled(id: String, on: Boolean) {
        var changed = false
        models = models.map {
            if (it.id == id) { changed = true; it.copy(searchEnabled = on) } else it
        }
        if (changed) store.saveModels(models)
    }

    // ---------- 接口地址下的模型列表 ----------
    fun cachedModelsFor(baseUrl: String): List<String> =
        providerModels[normalizeBaseUrl(baseUrl)].orEmpty()

    fun cacheModelsFor(baseUrl: String, ids: List<String>) {
        val key = normalizeBaseUrl(baseUrl)
        if (key.isBlank()) return
        val cleaned = ids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) return
        providerModels = providerModels + (key to cleaned)
        store.saveProviderModels(providerModels)
    }

    /** 直接切换某个接口地址下的任意模型；尚未单独保存过的模型会自动以该接口的配置创建并选中 */
    fun activateAddressModel(base: ModelProfile, modelId: String) {
        val mid = modelId.trim()
        if (mid.isBlank()) return
        val key = normalizeBaseUrl(base.baseUrl)
        val existing = models.firstOrNull {
            normalizeBaseUrl(it.baseUrl) == key && it.modelId == mid
        }
        if (existing != null) {
            setCurrentModel(existing.id)
            toast(tr("toast.switched_to", existing.name.ifBlank { existing.modelId }))
        } else {
            val created = base.copy(
                id = UUID.randomUUID().toString(),
                name = mid,
                baseUrl = base.baseUrl.trim(),
                apiKey = base.apiKey.trim(),
                modelId = mid
            )
            saveModel(created)
            toast(tr("toast.added_switched", mid))
        }
    }

    // ---------- 对话管理 ----------
    private fun titleOf(content: String, hasImage: Boolean): String {
        val t = content.replace(Regex("\\s+"), " ").trim()
        return when {
            t.isNotBlank() -> t.take(24)
            hasImage -> tr("chat.title_image")
            else -> tr("drawer.new_chat")
        }
    }

    /** 根据第一句话让模型自拟一个简短标题，失败时保留按首句截取的临时标题 */
    private fun generateAutoTitle(model: ModelProfile, convId: String, placeholder: String, firstMessage: String) {
        scope.launch {
            try {
                val prompt = buildString {
                    append("请根据用户的第一句话，为这段对话拟一个简短、自然的标题，概括话题或意图。\n")
                    append("要求：\n")
                    append("1. 不超过 12 个汉字或 8 个英文单词；\n")
                    append("2. 使用与用户消息相同的语言；\n")
                    append("3. 如果只是问候或寒暄，就拟一个类似“简单问候”的标题；\n")
                    append("4. 只输出标题本身，不要引号、标点、序号或任何解释。\n\n")
                    append("用户的第一句话：\n")
                    append(firstMessage.take(600))
                }
                val raw = ChatApi.complete(
                    model.copy(thinkingEnabled = false),
                    listOf(
                        ChatTurn("system", "你是对话标题生成助手，只输出标题本身。"),
                        ChatTurn("user", prompt)
                    ),
                    maxTokens = 80
                )
                val title = sanitizeGeneratedTitle(raw)
                if (title.isBlank()) return@launch
                val conv = conversations.firstOrNull { it.id == convId } ?: return@launch
                if (conv.title == placeholder || conv.title.isBlank()) {
                    updateConv(convId) { it.copy(title = title) }
                    store.saveConversations(conversations)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 自动标题失败不影响正常对话，保留临时标题
            }
        }
    }

    private fun updateConv(id: String, transform: (Conversation) -> Conversation) {
        conversations = conversations.map { if (it.id == id) transform(it) else it }
    }

    private fun appendTo(targetTemp: Boolean, convId: String?, msg: ChatMessage) {
        if (targetTemp) {
            tempMessages = tempMessages + msg
        } else {
            val cid = convId ?: return
            updateConv(cid) { it.copy(messages = it.messages + msg, updatedAt = System.currentTimeMillis()) }
        }
    }

    private fun updateMessage(target: Target, transform: (ChatMessage) -> ChatMessage) {
        if (target.temp) {
            tempMessages = tempMessages.map { if (it.id == target.msgId) transform(it) else it }
        } else {
            val cid = target.convId ?: return
            updateConv(cid) { conv ->
                conv.copy(
                    messages = conv.messages.map { if (it.id == target.msgId) transform(it) else it },
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    private fun removeMessage(target: Target): Boolean {
        if (target.temp) {
            tempMessages = tempMessages.filterNot { it.id == target.msgId }
            return true
        }
        val cid = target.convId ?: return false
        var emptied = false
        val list = conversations.mapNotNull { conv ->
            if (conv.id != cid) return@mapNotNull conv
            val left = conv.messages.filterNot { it.id == target.msgId }
            if (left.isEmpty()) {
                emptied = true
                null
            } else {
                conv.copy(messages = left, updatedAt = System.currentTimeMillis())
            }
        }
        conversations = list
        if (emptied) {
            if (activeConversationId == cid) {
                activeConversationId = null
                store.saveActiveConversationId(null)
            }
        }
        store.saveConversations(conversations)
        return true
    }

    fun newChat() {
        stopStreaming()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        tempPersona = ""
        if (tempMode) {
            // 临时对话在切换到新对话时销毁
            tempMessages = emptyList()
            tempMode = false
        }
        activeConversationId = null
        store.saveActiveConversationId(null)
    }

    fun newTempChat() {
        stopStreaming()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        tempPersona = ""
        tempMode = true
        tempMessages = emptyList()
        activeConversationId = null
        store.saveActiveConversationId(null)
    }

    fun openConversation(id: String) {
        if (id == activeConversationId && !tempMode) return
        stopStreaming()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        if (tempMode) {
            tempMessages = emptyList()
            tempPersona = ""
            tempMode = false
        }
        activeConversationId = id
        store.saveActiveConversationId(id)
    }

    fun deleteConversation(id: String) {
        if (activeConversationId == id) stopStreaming()
        conversations = conversations.filterNot { it.id == id }
        if (activeConversationId == id) {
            activeConversationId = null
            store.saveActiveConversationId(null)
        }
        store.saveConversations(conversations)
    }

    fun renameConversation(id: String, title: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        updateConv(id) { it.copy(title = t) }
        store.saveConversations(conversations)
    }

    fun togglePin(id: String) {
        updateConv(id) { it.copy(pinned = !it.pinned) }
        store.saveConversations(conversations)
    }

    fun clearAllConversations() {
        stopStreaming()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        tempPersona = ""
        if (tempMode) {
            tempMessages = emptyList()
            tempMode = false
        }
        conversations = emptyList()
        activeConversationId = null
        store.saveActiveConversationId(null)
        store.saveConversations(conversations)
    }

    fun clearCurrentConversation() {
        stopStreaming()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        tempPersona = ""
        if (tempMode) {
            tempMessages = emptyList()
        } else {
            val id = activeConversationId ?: return
            conversations = conversations.filterNot { it.id == id }
            activeConversationId = null
            store.saveActiveConversationId(null)
            store.saveConversations(conversations)
        }
    }

    // ---------- 图片 ----------
    fun addPendingImage(dataUrl: String) {
        if (pendingImages.size >= 4) {
            toast(tr("toast.max_images"))
            return
        }
        pendingImages = pendingImages + dataUrl
    }

    fun removePendingImage(index: Int) {
        pendingImages = pendingImages.filterIndexed { i, _ -> i != index }
    }

    fun clearPendingImages() {
        pendingImages = emptyList()
    }

    suspend fun attachImage(uri: Uri) {
        val dataUrl = withContext(Dispatchers.IO) { Images.toDataUrl(appContext, uri) }
        if (dataUrl == null) toast(tr("toast.image_read_failed")) else addPendingImage(dataUrl)
    }

    // ---------- 文件附件 ----------
    fun addPendingFile(name: String, content: String) {
        if (pendingFiles.size >= 3) {
            toast(tr("toast.max_files"))
            return
        }
        val body = content.trim()
        if (body.isEmpty()) {
            toast(tr("toast.file_empty"))
            return
        }
        val limited = if (body.length > 20_000) body.take(20_000) + tr("file.truncated_suffix") else body
        pendingFiles = pendingFiles + PendingFile(name.ifBlank { tr("file.unnamed") }, limited)
    }

    fun removePendingFile(index: Int) {
        pendingFiles = pendingFiles.filterIndexed { i, _ -> i != index }
    }

    fun clearPendingFiles() {
        pendingFiles = emptyList()
    }

    suspend fun attachFile(uri: Uri) {
        val resolver = appContext.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        val read = withContext(Dispatchers.IO) {
            runCatching {
                var name = tr("file.unnamed")
                runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val n = c.getString(0)
                            if (!n.isNullOrBlank()) name = n
                        }
                    }
                }
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val tmp = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(tmp)
                        if (n < 0) break
                        total += n
                        if (total > 700_000) break
                        buf.write(tmp, 0, n)
                    }
                    buf.toByteArray()
                } ?: return@runCatching null
                name to bytes
            }.getOrNull()
        }
        if (read == null) {
            toast(tr("toast.file_read_failed"))
            return
        }
        val (name, bytes) = read
        if (mime.startsWith("image/") || TextFiles.looksLikeImage(bytes)) {
            attachImage(uri)
            return
        }
        val text = TextFiles.decode(bytes)
        addPendingFile(name, text)
    }

    // ---------- 发送与生成 ----------
    fun sendMessage(text: String) {
        if (streaming || compressing || searching) return
        val content = text.trim()
        val imgs = pendingImages
        val files = pendingFiles
        if (content.isEmpty() && imgs.isEmpty() && files.isEmpty()) return
        val model = currentModel
        if (model == null) {
            toast(tr("toast.add_select_model"))
            return
        }
        val fullContent = buildString {
            append(content)
            files.forEach { f ->
                if (isNotEmpty()) append("\n\n")
                append("【文件：").append(f.name).append("】\n```\n").append(f.content).append("\n```")
            }
        }.trim()
        val userMsg = ChatMessage(role = "user", content = fullContent, images = imgs)
        pendingImages = emptyList()
        pendingFiles = emptyList()
        val hasMedia = imgs.isNotEmpty() || files.isNotEmpty()

        val temp = tempMode
        val convId: String?
        var autoTitleConvId: String? = null
        var autoTitlePlaceholder: String? = null
        val titleSource = content.ifBlank { files.firstOrNull()?.name.orEmpty() }
        if (temp) {
            tempMessages = tempMessages + userMsg
            convId = null
        } else {
            val active = activeConversation
            if (active == null) {
                val placeholder = titleOf(titleSource, hasMedia)
                val conv = Conversation(
                    title = placeholder,
                    messages = listOf(userMsg),
                    persona = pendingPersona
                )
                conversations = listOf(conv) + conversations
                activeConversationId = conv.id
                pendingPersona = ""
                store.saveActiveConversationId(conv.id)
                store.saveConversations(conversations)
                convId = conv.id
                autoTitleConvId = conv.id
                autoTitlePlaceholder = placeholder
            } else {
                val firstMessage = active.messages.isEmpty() ||
                    active.title.isBlank() ||
                    active.title == "新对话" || active.title == "New chat"
                val placeholder = if (firstMessage) titleOf(titleSource, hasMedia) else active.title
                updateConv(active.id) {
                    it.copy(
                        messages = it.messages + userMsg,
                        updatedAt = System.currentTimeMillis(),
                        title = placeholder
                    )
                }
                convId = active.id
                if (firstMessage) {
                    autoTitleConvId = active.id
                    autoTitlePlaceholder = placeholder
                }
                store.saveConversations(conversations)
            }
        }
        if (!temp && autoTitleConvId != null && autoTitlePlaceholder != null && titleSource.isNotBlank()) {
            generateAutoTitle(model, autoTitleConvId, autoTitlePlaceholder, titleSource)
        }
        requestGeneration(model, temp, convId)
    }

    private fun buildSystemPrompt(
        profile: ModelProfile,
        summary: String = "",
        persona: String = ""
    ): String = buildString {
        if (profile.systemPrompt.isNotBlank()) {
            append(profile.systemPrompt.trim()).append("\n\n")
        }
        if (persona.isNotBlank()) {
            append("以下是本次对话的角色设定，请始终以该身份、性格和口吻回复，不要跳脱角色：\n")
            append(persona.trim()).append("\n\n")
        }
        if (memories.isNotEmpty()) {
            append("以下是你之前记住的关于用户的长期信息，请在合适的时候自然运用，不要主动逐条复述：\n")
            memories.forEach { append("- ").append(it.content).append("\n") }
            append("\n")
        }
        if (summary.isNotBlank()) {
            append("以下是本次对话较早内容的摘要，请结合它继续回答：\n")
            append(summary.trim()).append("\n\n")
        }
        append("当前日期：").append(SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date()))
    }

    private fun buildTurns(
        profile: ModelProfile,
        history: List<ChatMessage>,
        excludeId: String,
        summary: String = "",
        summaryCount: Int = 0,
        persona: String = "",
        searchContext: String = ""
    ): List<ChatTurn> {
        val turns = mutableListOf<ChatTurn>()
        turns.add(ChatTurn("system", buildSystemPrompt(profile, summary, persona)))
        history.forEachIndexed { idx, m ->
            if (idx < summaryCount) return@forEachIndexed
            if (m.id == excludeId) return@forEachIndexed
            if (m.role == "assistant") {
                if (m.content.isBlank()) return@forEachIndexed
                turns.add(ChatTurn("assistant", m.content))
            } else {
                if (m.content.isBlank() && m.images.isEmpty()) return@forEachIndexed
                turns.add(ChatTurn("user", m.content, m.images))
            }
        }
        if (searchContext.isNotBlank()) {
            // 联网资料作为最后一条 user 消息紧贴当前问题注入，避免被模型或接口中转忽略
            turns.add(ChatTurn("user", searchContext.trim()))
        }
        return turns
    }

    private fun estimateTokens(text: String): Int {
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code >= 0x2E80) cjk++ else other++
        }
        return cjk + other / 4
    }

    private fun messageTokens(m: ChatMessage): Int {
        val img = if (m.images.isEmpty()) 0 else m.images.size * 320
        return estimateTokens(m.content) + img
    }

    /** 让模型判断是否需要联网搜索、生成 1~3 组搜索关键词，并决定是否打开网页查看正文 */
    private suspend fun generateSearchPlan(
        model: ModelProfile,
        history: List<ChatMessage>,
        summary: String,
        persona: String,
        question: String
    ): WebSearch.Decision {
        val context = buildString {
            if (persona.isNotBlank()) append("对话人设：").append(persona.trim().take(200)).append("\n")
            if (summary.isNotBlank()) append("较早对话摘要：").append(summary.trim().take(600)).append("\n")
            val recent = history
                .filter { (it.role == "user" || it.role == "assistant") && it.content.isNotBlank() }
                .takeLast(8)
            if (recent.isNotEmpty()) {
                append("最近的对话：\n")
                recent.forEach { m ->
                    val who = if (m.role == "assistant") "助手" else "用户"
                    val body = m.content.substringBefore("【文件：").trim().take(400)
                    if (body.isNotBlank()) append(who).append("：").append(body).append("\n")
                }
                append("\n")
            }
            append("用户当前问题：").append(question.take(500))
        }
        val system = "你是联网搜索助手。请判断：要准确回答用户当前问题，是否需要联网搜索最新信息或你自己不确定的信息。" +
            "需要搜索时，根据问题与对话上下文提炼 1 到 3 组搜索关键词，追问时补全指代对象，不要照抄原句。" +
            "关键词必须像真人在搜索框里输入的简短查询，一般 2 到 5 个词、不超过 20 个字，只保留「核心对象 + 一两个限定词」，例如「iPhone 15 参数」「iPhone 15 评测 续航」「小米 17 Pro Max 参数」；" +
            "绝对不要把多个并列名词堆成很长一串（反例：「Apple iPhone 15 技术规格 屏幕 芯片 摄像头 电池」，这种堆砌会被搜索引擎当作品牌词，只返回官网首页），也不要加「官方」「官网」这类词；" +
            "若涉及国外产品、人物或事件也可以用简短英文关键词（如「iPhone 15 specs」），但关键词语言要与用户提问一致：用户用中文提问时就用中文关键词（型号/品牌保留原文，如「GPT-6 Luna 代码能力」「iPhone 17 Pro 续航 评测」），不要整组改写成英文；只有用户用英文提问时才用英文关键词；" +
            "只使用用户问题或对话上下文中真实出现的产品型号与名称，不要自行猜测、改写或补全型号后缀/代号；" +
            "并判断是否需要打开搜索结果中的网页阅读正文：问题涉及新闻、具体数据、教程步骤、原文细节、对比评测或需要准确引用时填「需要」，" +
            "只需简单事实、常识或看搜索摘要就能回答时填「不需要」。" +
            "严格按以下格式输出，不要编号、引号、解释或输出其他内容：\n" +
            "搜索：需要 或 不需要\n" +
            "关键词：第一组\n" +
            "关键词：第二组\n" +
            "打开网页：需要 或 不需要\n" +
            "如果不需要搜索，只输出一行：搜索：不需要"
        // 决策不需要思考模式，避免返回大段推理内容
        val queryModel = model.copy(thinkingEnabled = false, searchEnabled = false)
        val raw = try {
            ChatApi.complete(
                queryModel,
                listOf(ChatTurn("system", system), ChatTurn("user", context)),
                maxTokens = 160
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logDiag("搜索规划", "接口调用失败（模型=${model.modelId}）：${e.message ?: e.javaClass.simpleName}")
            throw e
        }
        val decision = WebSearch.parseDecision(raw, question)
        logDiag(
            "搜索规划",
            "模型=${model.modelId} 原始输出=${raw.replace("\n", " / ").take(400)} => 需要搜索=${decision.needSearch} " +
                "关键词=${decision.queries.joinToString(" | ")} 打开网页=${decision.openPages}"
        )
        return decision
    }

    /** 联网流程：由模型决定是否搜索、用什么词搜；需要时打开网页读取正文，结果注入系统提示词后开始生成 */
    private fun prepareSearchThenStart(
        model: ModelProfile,
        temp: Boolean,
        convId: String?,
        searchContext: String = "",
        reuseId: String? = null
    ) {
        val seq = ++searchSeq
        searchJob?.cancel()
        if (!model.searchEnabled) {
            searching = false
            searchingQuery = ""
            openingPages = false
            startGeneration(model, temp, convId, "", reuseId)
            return
        }
        val conv = if (temp) null else conversations.firstOrNull { it.id == convId }
        val history = if (temp) tempMessages else conv?.messages.orEmpty()
        val rawQuery = history.lastOrNull { it.role == "user" && it.content.isNotBlank() }?.content.orEmpty()
        val question = rawQuery.substringBefore("【文件：").trim()
        if (question.isBlank()) {
            searching = false
            searchingQuery = ""
            openingPages = false
            startGeneration(model, temp, convId, "", reuseId)
            return
        }
        val summary = conv?.summary.orEmpty()
        val persona = if (temp) tempPersona else conv?.persona.orEmpty()
        searching = true
        searchingQuery = ""
        openingPages = false
        searchJob = scope.launch {
            var ctx = ""
            var trace: SearchTrace? = null
            val startedAt = System.currentTimeMillis()
            try {
                // 1. 由模型决定是否搜索、用什么词搜、要不要打开网页看正文；失败时回退到用原话搜索
                val plan = try {
                    generateSearchPlan(model, history, summary, persona, question)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    WebSearch.parseDecision("", question)
                }
                if (seq != searchSeq) return@launch
                if (!plan.needSearch || plan.queries.isEmpty()) {
                    logDiag("搜索", "AI 判断无需联网搜索，直接回答（耗时 ${System.currentTimeMillis() - startedAt}ms）")
                    return@launch
                }
                searchingQuery = plan.queries.firstOrNull().orEmpty().take(24)
                logDiag("搜索", "关键词=${plan.queries.joinToString(" | ")} 打开网页=${plan.openPages}")

                // 2. 并行用生成的搜索词搜索（必应 + 百度），合并去重
                val all = mutableListOf<WebSearch.Result>()
                val seen = mutableSetOf<String>()
                var lastError: String? = null
                val outcomes = coroutineScope {
                    plan.queries.map { q ->
                        async {
                            try {
                                val results = searchExecutor(q, 5)
                                Triple(q, results, null as String?)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Triple(q, emptyList<WebSearch.Result>(), e.message ?: "请检查网络")
                            }
                        }
                    }.awaitAll()
                }
                if (seq != searchSeq) return@launch
                for ((q, results, err) in outcomes) {
                    if (err != null) {
                        lastError = err
                        logDiag("搜索", "「$q」失败：$err")
                    } else {
                        logDiag(
                            "搜索",
                            "「$q」返回 ${results.size} 条：" + results.joinToString("；") {
                                "${it.title} | ${it.url}" + if (it.snippet.isNotBlank()) " | ${it.snippet.take(80)}" else ""
                            }
                        )
                        // 与搜索词明显无关的结果（别的型号、只靠数字命中的汇率页、端口页、招聘页等）不发给模型
                        val kept = results.filter { WebSearch.isRelevant(q, it) }
                        if (kept.isEmpty() && results.isNotEmpty()) {
                            logDiag("搜索", "「$q」的 ${results.size} 条结果都不相关，已丢弃")
                        }
                        kept.forEach { r -> if (seen.add(r.url)) all.add(r) }
                    }
                }
                // 跨关键词统一按与搜索词的相关度排序，最贴近关键词的结果排在最前，打开正文时优先选中
                all.sortByDescending { r -> plan.queries.maxOf { q -> WebSearch.relevanceScore(q, r) } }
                if (all.isEmpty()) {
                    if (seq == searchSeq) {
                        if (lastError != null) toast(tr("toast.search_failed", lastError))
                        else toast(tr("toast.search_no_result"))
                        // 明确告诉模型这次没有检索到结果，避免模型反过来抱怨没有搜索工具
                        ctx = WebSearch.formatNoResult(plan.queries, lastError)
                        trace = SearchTrace(
                            queries = plan.queries,
                            openedPages = 0,
                            elapsedMs = System.currentTimeMillis() - startedAt,
                            note = if (lastError != null) tr("search.note_failed", lastError) else tr("search.note_no_result")
                        )
                        logDiag("搜索", "全部关键词均无结果，失败=$lastError")
                    }
                    return@launch
                }

                // 3. 模型认为需要打开网页时，抓取相关度靠前的网页正文；
                // 正文必须真的和搜索词有关才采用，无关的（汇率、招聘、公司简介等）直接跳过
                var results: List<WebSearch.Result> = all
                var openedCount = 0
                if (plan.openPages) {
                    val candidates = all.take(minOf(all.size, MAX_SEARCH_PAGES + 2))
                    openingPages = true
                    val contents = coroutineScope {
                        candidates.map { r ->
                            async {
                                try {
                                    withTimeoutOrNull(8000) { pageFetcher(r.url, 3000) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    null
                                }
                            }
                        }.awaitAll()
                    }
                    if (seq != searchSeq) return@launch
                    openingPages = false
                    val openedByUrl = mutableMapOf<String, WebSearch.Result>()
                    candidates.forEachIndexed { i, r ->
                        val body = contents[i]
                        when {
                            openedByUrl.size >= MAX_SEARCH_PAGES -> Unit
                            body.isNullOrBlank() ->
                                logDiag("网页", "打开失败或内容过短：${r.title} | ${r.url}")
                            !WebSearch.isRelevantContent(plan.queries, body) ->
                                logDiag("网页", "正文与搜索词无关，已跳过：${r.title} | ${r.url}")
                            else -> {
                                openedCount++
                                logDiag("网页", "已打开：${r.title} | ${r.url} | 正文 ${body.length} 字")
                                openedByUrl[r.url] = r.copy(content = body)
                            }
                        }
                    }
                    results = all.map { openedByUrl[it.url] ?: it }
                }
                val picked = results.take(10)
                ctx = WebSearch.formatContext(plan.queries, picked)
                val elapsed = System.currentTimeMillis() - startedAt
                trace = SearchTrace(
                    queries = plan.queries,
                    hits = picked.map { r ->
                        SearchHit(
                            title = r.title.take(120),
                            url = r.url,
                            snippet = r.snippet.take(200),
                            opened = r.content.isNotBlank()
                        )
                    },
                    openedPages = openedCount,
                    elapsedMs = elapsed
                )
                logDiag(
                    "注入",
                    "结果 ${picked.size} 条，打开网页 $openedCount 个，上下文 ${ctx.length} 字，耗时 ${elapsed}ms"
                )
                if (seq == searchSeq) {
                    toast(
                        if (openedCount > 0) tr("toast.search_found_opened", picked.size, openedCount)
                        else tr("toast.search_found", picked.size)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (seq == searchSeq) {
                    val msg = e.message ?: "请检查网络"
                    toast(tr("toast.search_failed", msg))
                    logDiag("搜索", "流程异常：$msg")
                    if (ctx.isBlank()) {
                        ctx = WebSearch.formatNoResult(emptyList(), msg)
                        if (trace == null) {
                            trace = SearchTrace(
                                openedPages = 0,
                                elapsedMs = System.currentTimeMillis() - startedAt,
                                note = tr("search.note_failed", msg)
                            )
                        }
                    }
                }
            } finally {
                if (seq == searchSeq) {
                    searching = false
                    searchingQuery = ""
                    openingPages = false
                    searchJob = null
                    val exists = temp || conversations.any { it.id == convId }
                    if (!streaming && !compressing && exists) {
                        startGeneration(
                            model = model,
                            temp = temp,
                            convId = convId,
                            searchContext = ctx,
                            reuseId = reuseId,
                            searchTrace = trace
                        )
                    }
                }
            }
        }
    }

    /** 发送前检查上下文长度；超过模型窗口约 60% 时，先把较早的消息压缩成摘要 */
    private fun requestGeneration(model: ModelProfile, temp: Boolean, convId: String?, reuseId: String? = null) {
        if (temp || convId == null || !settings.autoCompress) {
            prepareSearchThenStart(model, temp, convId, reuseId = reuseId)
            return
        }
        val conv = conversations.firstOrNull { it.id == convId }
        if (conv == null) {
            prepareSearchThenStart(model, temp, convId, reuseId = reuseId)
            return
        }
        val window = if (model.contextWindow > 0) model.contextWindow else DEFAULT_CONTEXT_WINDOW
        val trigger = (window * COMPRESS_RATIO).toInt().coerceAtLeast(400)
        var tokens = estimateTokens(buildSystemPrompt(model, conv.summary, conv.persona))
        conv.messages.forEach { tokens += messageTokens(it) }
        val foldCount = conv.messages.size - KEEP_RECENT_MESSAGES
        if (tokens <= trigger || foldCount <= conv.summaryCount || foldCount < 2) {
            prepareSearchThenStart(model, temp, convId, reuseId = reuseId)
            return
        }

        val seq = ++prepareSeq
        prepareJob?.cancel()
        compressing = true
        val toFold = conv.messages.subList(conv.summaryCount, foldCount)
        val oldSummary = conv.summary
        val prompt = buildString {
            if (oldSummary.isNotBlank()) {
                append("此前已有的摘要：\n").append(oldSummary.trim()).append("\n\n")
            }
            append("需要合并进摘要的对话内容：\n")
            toFold.forEach { m ->
                val who = if (m.role == "assistant") "助手" else "用户"
                val body = m.content.trim().ifBlank { if (m.images.isNotEmpty()) "（发送了图片）" else "" }
                if (body.isNotBlank()) {
                    append(who).append("：").append(body.take(3000)).append("\n\n")
                }
            }
        }
        prepareJob = scope.launch {
            try {
                val sys = "你是对话压缩助手。请把较早的对话内容压缩成一段简洁、准确的中文摘要，保留关键事实、用户偏好与身份信息、已确认的决定、重要数字和尚未解决的问题，删除寒暄与重复内容。" +
                    "只输出摘要正文，不超过 400 字，不要输出标题或解释。"
                val res = ChatApi.complete(
                    model,
                    listOf(ChatTurn("system", sys), ChatTurn("user", prompt)),
                    maxTokens = 600
                )
                if (seq == prepareSeq) {
                    val summary = res.trim()
                    val stillExists = conversations.any { it.id == convId }
                    if (summary.isNotBlank() && stillExists) {
                        updateConv(convId) { it.copy(summary = summary, summaryCount = foldCount) }
                        store.saveConversations(conversations)
                        toast(tr("toast.auto_compressed", foldCount))
                    }
                }
            } catch (_: Throwable) {
                // 压缩失败不阻塞正常对话，继续按原文上下文发送
            } finally {
                if (seq == prepareSeq) {
                    compressing = false
                    prepareJob = null
                    if (!streaming && conversations.any { it.id == convId }) {
                        prepareSearchThenStart(model, temp, convId, reuseId = reuseId)
                    }
                }
            }
        }
    }

    private fun startGeneration(
        model: ModelProfile,
        temp: Boolean,
        convId: String?,
        searchContext: String = "",
        reuseId: String? = null,
        searchTrace: SearchTrace? = null
    ) {
        val modelName = model.name.ifBlank { model.modelId }
        val existing = if (reuseId != null) {
            (if (temp) tempMessages else conversations.firstOrNull { it.id == convId }?.messages.orEmpty())
                .firstOrNull { it.id == reuseId }
        } else null
        val target = if (existing != null) {
            val placeholder = existing.copy(
                content = "",
                reasoning = "",
                modelName = modelName,
                createdAt = System.currentTimeMillis(),
                durationMs = 0L,
                error = null,
                search = searchTrace
            )
            updateMessage(Target(temp, convId, existing.id)) { placeholder }
            Target(temp, convId, existing.id)
        } else {
            val placeholder = ChatMessage(
                role = "assistant",
                content = "",
                modelName = modelName,
                createdAt = System.currentTimeMillis(),
                search = searchTrace
            )
            appendTo(temp, convId, placeholder)
            Target(temp, convId, placeholder.id)
        }
        streamTarget = target
        streaming = true
        streamingMessageId = target.msgId

        val conv = if (temp) null else conversations.firstOrNull { it.id == convId }
        val history = if (temp) tempMessages else conv?.messages.orEmpty()
        val persona = if (temp) tempPersona else conv?.persona.orEmpty()
        val turns = buildTurns(
            model,
            history,
            target.msgId,
            summary = conv?.summary.orEmpty(),
            summaryCount = conv?.summaryCount ?: 0,
            persona = persona,
            searchContext = searchContext
        )

        streamHandle = ChatApi.streamChat(
            profile = model,
            turns = turns,
            onDelta = { content, reasoning ->
                if (streamTarget == target) {
                    updateMessage(target) {
                        it.copy(content = it.content + content, reasoning = it.reasoning + reasoning)
                    }
                }
            },
            onDone = { error -> finishGeneration(target, error, model) }
        )
    }

    private fun finishGeneration(target: Target, error: String?, model: ModelProfile) {
        if (streamTarget != target) return
        streaming = false
        streamingMessageId = null
        streamHandle = null
        streamTarget = null

        val now = System.currentTimeMillis()
        var finalContent = ""
        var userText = ""
        updateMessage(target) { m ->
            val cleaned = m.copy(
                durationMs = (now - m.createdAt).coerceAtLeast(0),
                error = when {
                    error != null -> error
                    m.content.isBlank() && m.reasoning.isBlank() -> tr("error.no_content")
                    m.content.isBlank() -> tr("error.reasoning_only")
                    else -> null
                }
            )
            finalContent = cleaned.content
            cleaned
        }
        if (!target.temp) store.saveConversations(conversations)
        if (error != null) logDiag("回答", "模型=${model.modelId} 生成失败：$error")

        if (error == null && finalContent.isNotBlank() && !target.temp) {
            // 找到本轮用户输入，用于自动记忆
            val list = if (target.temp) tempMessages else conversations.firstOrNull { it.id == target.convId }?.messages.orEmpty()
            val idx = list.indexOfFirst { it.id == target.msgId }
            if (idx > 0) {
                val user = list.subList(0, idx).lastOrNull { it.role == "user" }
                userText = user?.content.orEmpty()
            }
            if (userText.isNotBlank() && settings.autoMemory) {
                extractMemories(model, userText, finalContent)
            }
        }
    }

    fun stopStreaming() {
        prepareSeq++
        prepareJob?.cancel()
        prepareJob = null
        compressing = false
        searchSeq++
        searchJob?.cancel()
        searchJob = null
        searching = false
        searchingQuery = ""
        openingPages = false
        val target = streamTarget
        val handle = streamHandle
        streamTarget = null
        streamHandle = null
        if (target == null) {
            streaming = false
            streamingMessageId = null
            return
        }
        handle?.cancel()
        streaming = false
        streamingMessageId = null
        var blank = false
        updateMessage(target) { m ->
            blank = m.content.isBlank() && m.reasoning.isBlank()
            m.copy(durationMs = (System.currentTimeMillis() - m.createdAt).coerceAtLeast(0))
        }
        if (blank) {
            removeMessage(target)
        } else if (!target.temp) {
            store.saveConversations(conversations)
        }
    }

    fun deleteMessage(id: String) {
        if (streaming && streamingMessageId == id) return
        val temp = tempMode
        val cid = if (temp) null else activeConversationId
        removeMessage(Target(temp, cid, id))
    }

    fun regenerate() {
        if (streaming || compressing || searching) return
        val model = currentModel
        if (model == null) {
            toast(tr("toast.add_select_model"))
            return
        }
        val list = messages
        val last = list.lastOrNull()
        if (last == null || last.role != "assistant") return
        val temp = tempMode
        val convId = if (temp) null else activeConversationId
        // 把当前回复保存为历史版本，原消息保留 id 继续用于生成新版本
        val previous = MessageVersion(
            content = last.content,
            reasoning = last.reasoning,
            modelName = last.modelName,
            createdAt = last.createdAt,
            durationMs = last.durationMs,
            error = last.error
        )
        val history = (listOf(previous) + last.history).sortedByDescending { it.createdAt }
        updateMessage(Target(temp, convId, last.id)) { it.copy(history = history) }
        requestGeneration(model, temp, convId, reuseId = last.id)
    }

    /** 切换一条助手消息的历史版本（当前版本与所选历史版本互换） */
    fun switchMessageVersion(messageId: String, versionId: String) {
        if (streaming || compressing || searching) return
        val temp = tempMode
        val convId = if (temp) null else activeConversationId
        val msg = messages.firstOrNull { it.id == messageId && it.role == "assistant" } ?: return
        val chosen = msg.history.firstOrNull { it.id == versionId } ?: return
        val current = MessageVersion(
            content = msg.content,
            reasoning = msg.reasoning,
            modelName = msg.modelName,
            createdAt = msg.createdAt,
            durationMs = msg.durationMs,
            error = msg.error
        )
        val history = (listOf(current) + msg.history.filterNot { it.id == versionId })
            .sortedByDescending { it.createdAt }
        updateMessage(Target(temp, convId, messageId)) {
            it.copy(
                content = chosen.content,
                reasoning = chosen.reasoning,
                modelName = chosen.modelName,
                createdAt = chosen.createdAt,
                durationMs = chosen.durationMs,
                error = chosen.error,
                history = history
            )
        }
        if (!temp) store.saveConversations(conversations)
        toast(tr("toast.version_switched"))
    }

    /** 修改一条已发送的用户消息，截断它之后的回复并重新生成 */
    fun editAndResend(messageId: String, newText: String) {
        val content = newText.trim()
        if (content.isEmpty()) return
        val model = currentModel
        if (model == null) {
            toast(tr("toast.add_select_model"))
            return
        }
        if (streaming || compressing || searching) stopStreaming()
        val temp = tempMode
        val list = messages
        val idx = list.indexOfFirst { it.id == messageId && it.role == "user" }
        if (idx < 0) return
        val edited = list[idx].copy(content = content)
        if (temp) {
            tempMessages = list.take(idx) + edited
            requestGeneration(model, true, null)
            return
        }
        val cid = activeConversationId ?: return
        val now = System.currentTimeMillis()
        updateConv(cid) { conv ->
            val updated = conv.messages.take(idx) + edited
            conv.copy(
                messages = updated,
                updatedAt = now,
                title = if (idx == 0) titleOf(content, edited.images.isNotEmpty()) else conv.title,
                summary = if (conv.summaryCount > updated.size) "" else conv.summary,
                summaryCount = conv.summaryCount.coerceAtMost(updated.size)
            )
        }
        store.saveConversations(conversations)
        requestGeneration(model, false, cid)
    }

    /** 导出当前对话为 Markdown 或纯文本 */
    fun buildExportText(markdown: Boolean): String {
        val title = when {
            tempMode -> tr("export.temp_chat")
            else -> activeConversation?.title?.ifBlank { tr("export.untitled") } ?: tr("export.untitled")
        }
        return Export.build(title, messages, markdown)
    }

    // ---------- 提示词测试与模型列表 ----------
    suspend fun testConnection(profile: ModelProfile): Result<Long> = runCatching {
        val start = System.currentTimeMillis()
        ChatApi.complete(
            profile.copy(maxTokens = 16, temperature = 0f),
            listOf(
                ChatTurn("system", "只回复 OK"),
                ChatTurn("user", "ping")
            ),
            maxTokens = 16
        )
        System.currentTimeMillis() - start
    }

    suspend fun fetchModelIds(profile: ModelProfile): Result<List<String>> = runCatching {
        ChatApi.fetchModels(profile).also { list ->
            if (list.isNotEmpty()) cacheModelsFor(profile.baseUrl, list)
        }
    }

    // ---------- 记忆 ----------
    fun addMemory(content: String, source: String = "手动") {
        val t = content.trim()
        if (t.isEmpty()) return
        memories = memories + MemoryItem(content = t, source = source)
        store.saveMemories(memories)
    }

    fun updateMemory(id: String, content: String) {
        val t = content.trim()
        if (t.isEmpty()) return
        memories = memories.map { if (it.id == id) it.copy(content = t) else it }
        store.saveMemories(memories)
    }

    fun deleteMemory(id: String) {
        memories = memories.filterNot { it.id == id }
        store.saveMemories(memories)
    }

    fun clearMemories() {
        memories = emptyList()
        store.saveMemories(memories)
    }

    private fun normalizeMemory(s: String): String =
        s.lowercase().replace(Regex("[\\s，。,.!！?？、;；:：\"'“”‘’]"), "")

    private fun extractMemories(model: ModelProfile, userText: String, assistantText: String) {
        if (extractingMemory) return
        extractingMemory = true
        scope.launch {
            try {
                val existing = memories.takeLast(60).joinToString("\n") { "- ${it.content}" }.ifBlank { "（无）" }
                val sys = "你是记忆整理助手。请从对话中提取值得长期保存的用户个人信息（如所在城市、职业或身份、拥有的设备、常用工具、偏好、长期目标、重要约定等）。" +
                    "只输出需要新增的信息，每条一行，以“- ”开头；不要重复已有记忆；没有值得记录的内容就只输出：无。不要输出任何解释。"
                val prompt = "已有记忆：\n$existing\n\n本轮对话：\n用户：${userText.take(1500)}\n助手：${assistantText.take(1500)}\n\n请提取需要新增的记忆："
                val res = ChatApi.complete(
                    model,
                    listOf(ChatTurn("system", sys), ChatTurn("user", prompt)),
                    maxTokens = 240
                )
                val existingNorm = memories.map { normalizeMemory(it.content) }.toMutableList()
                val added = mutableListOf<MemoryItem>()
                res.lines().forEach { raw ->
                    var line = raw.trim()
                    line = line.removePrefix("-").removePrefix("•").removePrefix("*").removePrefix("·").trim()
                    line = line.replace(Regex("^\\d+[.、)]\\s*"), "").trim()
                    if (line.length !in 3..90) return@forEach
                    if (line in listOf("无", "没有", "暂无", "None", "none", "N/A")) return@forEach
                    val norm = normalizeMemory(line)
                    if (norm.isBlank()) return@forEach
                    if (existingNorm.any { it == norm || it.contains(norm) || norm.contains(it) }) return@forEach
                    existingNorm.add(norm)
                    added.add(MemoryItem(content = line, source = "自动"))
                    if (added.size >= 3) return@forEach
                }
                if (added.isNotEmpty() && memories.size < 150) {
                    memories = memories + added.take(3)
                    store.saveMemories(memories)
                }
            } catch (_: Throwable) {
                // 自动记忆失败时静默处理，不打扰对话
            } finally {
                extractingMemory = false
            }
        }
    }

    // ---------- 设置 ----------
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settings = transform(settings)
        store.saveSettings(settings)
        I18n.setLanguage(settings.language)
    }

    // ---------- 诊断日志（开发人员选项） ----------
    internal fun logDiag(tag: String, message: String) {
        if (!settings.devLogging) return
        DiagLog.append(appContext, tag, message)
    }

    fun readDiagLog(): String = DiagLog.read(appContext)

    fun clearDiagLog() {
        DiagLog.clear(appContext)
        toast(tr("toast.log_cleared"))
    }

    fun pickBackground(uri: Uri) {
        scope.launch {
            val path = Images.saveBackground(appContext, uri)
            if (path != null) {
                updateSettings { it.copy(bgMode = "custom", bgImage = path) }
                toast(tr("toast.bg_updated"))
            } else {
                toast(tr("toast.bg_failed"))
            }
        }
    }

    fun clearBackground() {
        updateSettings { it.copy(bgMode = "plain", bgImage = "") }
    }

    fun resetEverything() {
        stopStreaming()
        runCatching { File(appContext.filesDir, "custom_bg.jpg").delete() }
        DiagLog.clear(appContext)
        store.clearAllData()
        models = emptyList()
        currentModelId = ""
        conversations = emptyList()
        activeConversationId = null
        memories = emptyList()
        settings = AppSettings()
        providerModels = emptyMap()
        store.saveProviderModels(providerModels)
        tempMode = false
        tempMessages = emptyList()
        pendingImages = emptyList()
        pendingFiles = emptyList()
        pendingPersona = ""
        tempPersona = ""
        store.saveModels(models)
        store.saveSettings(settings)
    }

    fun resetSettingsOnly() {
        val keepAuto = settings.copy(
            themeMode = AppSettings().themeMode,
            themeColor = AppSettings().themeColor,
            dynamicColor = false,
            fontScale = 1f,
            bgMode = "plain",
            bgImage = "",
            generationAnim = AppSettings().generationAnim,
            generationAnimSpeed = AppSettings().generationAnimSpeed,
            textAnims = AppSettings().textAnims,
            textAnimAmplitude = AppSettings().textAnimAmplitude,
            textAnimSpeed = AppSettings().textAnimSpeed
        )
        settings = keepAuto
        store.saveSettings(settings)
    }
}

/** 清理模型生成的标题：去掉“标题：”前缀、引号、首尾标点，并限制长度 */
internal fun sanitizeGeneratedTitle(raw: String): String {
    val prefix = Regex("^(标题|title)\\s*[:：]\\s*", RegexOption.IGNORE_CASE)
    val quotes = charArrayOf('"', '“', '”', '「', '」', '《', '》', '`', '\'', '‘', '’', '*', '#', ' ')
    val punct = charArrayOf('。', '.', '!', '！', '?', '？', '：', ':', ';', '；', ',', '，')
    val line = raw.lineSequence()
        .map { it.trim().replace(prefix, "") }
        .map { rawLine ->
            var t = rawLine.trim()
            t = t.trimEnd(*punct).trim()
            t = t.trim(*quotes).trim()
            t = t.trimEnd(*punct).trim()
            t.replace(Regex("\\s+"), " ").trim()
        }
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
    return line.take(24)
}
