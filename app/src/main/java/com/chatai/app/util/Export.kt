package com.chatai.app.util

import com.chatai.app.data.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 对话导出：生成 Markdown 或纯文本内容 */
object Export {
    fun build(title: String, messages: List<ChatMessage>, markdown: Boolean): String {
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
        val dateFmt = SimpleDateFormat(
            if (I18n.language() == "zh") "yyyy年M月d日 HH:mm" else "MMM d, yyyy HH:mm",
            if (I18n.language() == "zh") Locale.CHINA else Locale.ENGLISH
        )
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
        append("# ").append(title.ifBlank { tr("export.untitled") }).append("\n\n")
        append(tr("export.export_time.markdown", dateFmt.format(now))).append("\n")
        append(tr("export.message_count.markdown", messages.size)).append("\n\n---\n\n")
        messages.forEachIndexed { index, m ->
            val who = if (m.role == "assistant") tr("export.assistant") else tr("export.user")
            append("### ").append(who)
            if (m.role == "assistant" && m.modelName.isNotBlank()) {
                append(" · ").append(m.modelName)
            }
            append("\n\n")
            append("_").append(timeFmt.format(Date(m.createdAt))).append("_\n\n")
            if (m.images.isNotEmpty()) {
                append(tr("export.image.markdown", m.images.size)).append("\n\n")
            }
            if (m.content.isNotBlank()) {
                append(m.content.trim()).append("\n\n")
            } else if (m.images.isEmpty()) {
                append(tr("export.empty_message")).append("\n\n")
            }
            if (m.error != null) {
                append(tr("export.error.markdown", m.error)).append("\n\n")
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
        append("【").append(title.ifBlank { tr("export.untitled") }).append("】\n")
        append(tr("export.export_time.plain", dateFmt.format(now))).append("\n")
        append(tr("export.message_count.plain", messages.size)).append("\n")
        append("=".repeat(28)).append("\n\n")
        messages.forEachIndexed { index, m ->
            val who = if (m.role == "assistant") {
                if (m.modelName.isNotBlank()) tr("export.assistant_with_model", m.modelName) else tr("export.assistant")
            } else tr("export.user")
            append(who).append("  ").append(timeFmt.format(Date(m.createdAt))).append("\n")
            if (m.images.isNotEmpty()) append(tr("export.image.plain", m.images.size)).append("\n")
            if (m.content.isNotBlank()) append(m.content.trim()).append("\n")
            if (m.error != null) append(tr("export.error.plain", m.error)).append("\n")
            if (index != messages.lastIndex) append("\n").append("-".repeat(28)).append("\n\n")
        }
        return toString().trimEnd() + "\n"
    }

    fun fileName(title: String, markdown: Boolean): String {
        val safe = title.trim().ifBlank { tr("export.chat_fallback") }
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), " ")
            .replace(Regex("\\s+"), " ")
            .take(40)
            .trim()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date())
        return "${safe.ifBlank { tr("export.chat_fallback") }}-$stamp.${if (markdown) "md" else "txt"}"
    }
}
