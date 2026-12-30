package com.chatai.app.data

import java.util.UUID

/** 归一化接口地址：去掉末尾斜杠与 /chat/completions，便于按接口归组 */
fun normalizeBaseUrl(url: String): String =
    url.trim().trimEnd('/').removeSuffix("/chat/completions").trimEnd('/')

data class ModelProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelId: String = "",
    val temperature: Float = 0.7f,
    val maxTokens: Int = 0,
    val systemPrompt: String = "",
    val contextWindow: Int = 0, // 上下文长度（Token），0 表示默认 32K，用于长对话自动压缩判断
    val thinkingEnabled: Boolean = false, // 是否请求模型开启深度思考（enable_thinking）
    val searchEnabled: Boolean = false // 是否在发送前使用必应联网搜索
)

/** 一条助手回复的历史版本 */
data class MessageVersion(
    val id: String = UUID.randomUUID().toString(),
    val content: String = "",
    val reasoning: String = "",
    val modelName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val error: String? = null
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // user / assistant
    val content: String = "",
    val reasoning: String = "",
    val images: List<String> = emptyList(), // data:image/jpeg;base64,...
    val modelName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val error: String? = null,
    val history: List<MessageVersion> = emptyList() // 重新生成前的历史版本（不含当前版本）
)

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    val summary: String = "", // 较早对话的压缩摘要
    val summaryCount: Int = 0, // 摘要已覆盖的前若干条消息数量
    val persona: String = "" // 本次对话的人设（角色设定）
)

/** 待发送的文本文件附件 */
data class PendingFile(
    val name: String,
    val content: String
)

data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val content: String = "",
    val source: String = "手动", // 手动 / 自动
    val createdAt: Long = System.currentTimeMillis()
)

data class AppSettings(
    val themeMode: String = "system", // system / light / dark
    val themeColor: Long = 0xFF5B5BD6,
    val dynamicColor: Boolean = false,
    val fontScale: Float = 1.0f,
    val bgMode: String = "plain", // plain / custom
    val bgImage: String = "",
    val autoMemory: Boolean = true,
    val autoCompress: Boolean = true,
    val generationAnim: String = "dots", // 生成中动画样式
    val generationAnimSpeed: Float = 1.0f // 生成中动画速度倍率
)
