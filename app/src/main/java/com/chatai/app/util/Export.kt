package com.chatai.app.util

import com.chatai.app.data.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 对话导出：生成 Markdown 或纯文本内容 */
object Export {
    fun build(title: String, messages: List<ChatMessage>, markdown: Boolean): String {
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        val dateFmt = SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA)
        val now = Date()
        return if (markdown) buildMarkdown(title, messages, timeFmt, dateFmt, now)
        else buildPlain(title, messages, timeFmt, dateFmt, now)
    }

    private fun buildMarkdown(
        title: String,
        messages: List<ChatMessage>,
        timeFmt: SimpleDateFormat,
        dateFmt: SimpleDateFormat,
        now: Date
    ): String = buildString {
        append("# ").append(title.ifBlank { "未命名对话" }).append("\n\n")
        append("> 导出时间：").append(dateFmt.format(now)).append("  \n")
        append("> 消息数：").append(messages.size).append("\n\n---\n\n")
        messages.forEachIndexed { index, m ->
            val who = if (m.role == "assistant") "助手" else "用户"
            append("### ").append(who)
            if (m.role == "assistant" && m.modelName.isNotBlank()) {
                append(" · ").append(m.modelName)
            }
            append("\n\n")
            append("_").append(timeFmt.format(Date(m.createdAt))).append("_\n\n")
            if (m.images.isNotEmpty()) {
                append("_[图片 ×").append(m.images.size).append("]_\n\n")
            }
            if (m.content.isNotBlank()) {
                append(m.content.trim()).append("\n\n")
            } else if (m.images.isEmpty()) {
                append("（空消息）\n\n")
            }
            if (m.error != null) {
                append("> 错误：").append(m.error).append("\n\n")
            }
            if (index != messages.lastIndex) append("---\n\n")
        }
        return toString().trimEnd() + "\n"
    }

    private fun buildPlain(
        title: String,
        messages: List<ChatMessage>,
        timeFmt: SimpleDateFormat,
        dateFmt: SimpleDateFormat,
        now: Date
    ): String = buildString {
        append("【").append(title.ifBlank { "未命名对话" }).append("】\n")
        append("导出时间：").append(dateFmt.format(now)).append("\n")
        append("消息数：").append(messages.size).append("\n")
        append("=".repeat(28)).append("\n\n")
        messages.forEachIndexed { index, m ->
            val who = if (m.role == "assistant") {
                "助手" + if (m.modelName.isNotBlank()) "（${m.modelName}）" else ""
            } else "用户"
            append(who).append("  ").append(timeFmt.format(Date(m.createdAt))).append("\n")
            if (m.images.isNotEmpty()) append("[图片 ×").append(m.images.size).append("]\n")
            if (m.content.isNotBlank()) append(m.content.trim()).append("\n")
            if (m.error != null) append("错误：").append(m.error).append("\n")
            if (index != messages.lastIndex) append("\n").append("-".repeat(28)).append("\n\n")
        }
        return toString().trimEnd() + "\n"
    }

    fun fileName(title: String, markdown: Boolean): String {
        val safe = title.trim().ifBlank { "对话" }
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), " ")
            .replace(Regex("\\s+"), " ")
            .take(40)
            .trim()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date())
        return "${safe.ifBlank { "对话" }}-$stamp.${if (markdown) "md" else "txt"}"
    }
}
