package com.chatai.app.util

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 文件内容读取：不限制文件类型，直接按文本解码后发送，剩余交给模型处理 */
object TextFiles {

    data class FilePart(val name: String, val content: String)
    data class Split(val text: String, val files: List<FilePart>)

    private val FILE_BLOCK = Regex("【文件：([^】\\n]+)】\\n```\\n([\\s\\S]*?)\\n```")
    private val BLANK_LINES = Regex("\\n{3,}")

    /** 把消息内容拆成「用户输入的文字」和「附带的文件」，方便气泡里只显示文字与文件卡片 */
    fun splitAttachments(content: String): Split {
        if (!content.contains("【文件：")) return Split(content, emptyList())
        val files = FILE_BLOCK.findAll(content).map {
            FilePart(it.groupValues[1], it.groupValues[2])
        }.toList()
        if (files.isEmpty()) return Split(content, emptyList())
        val text = FILE_BLOCK.replace(content, "").replace(BLANK_LINES, "\n\n").trim()
        return Split(text, files)
    }

    /** 根据文件头判断是不是图片（有些文件管理器会返回 application/octet-stream） */
    fun looksLikeImage(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        fun at(i: Int): Int = bytes[i].toInt() and 0xFF
        return when {
            bytes.size >= 8 && at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 &&
                at(4) == 0x0D && at(5) == 0x0A && at(6) == 0x1A && at(7) == 0x0A -> true // PNG
            at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> true // JPEG
            bytes.size >= 6 && at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x38 &&
                (at(4) == 0x37 || at(4) == 0x39) && at(5) == 0x61 -> true // GIF87a / GIF89a
            bytes.size >= 12 && at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
                at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50 -> true // WebP
            bytes.size >= 14 && at(0) == 0x42 && at(1) == 0x4D &&
                at(6) == 0 && at(7) == 0 && at(8) == 0 && at(9) == 0 -> true // BMP
            else -> false
        }
    }

    /** 把文件字节解码为文本；不拒绝任何文件，编码按常见顺序尝试，最后兜底按单字节字符解码 */
    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        val bom = detectBom(bytes)
        if (bom != null) {
            return String(bytes, bom.second, bytes.size - bom.second, bom.first)
        }
        decodeUtf16NoBom(bytes)?.let { return it }

        val text = decodeStrict(bytes, Charsets.UTF_8)
            ?: decodeStrict(bytes, Charset.forName("GB18030"))
            ?: decodeStrict(bytes, Charset.forName("Big5"))
            ?: decodeStrict(bytes, Charset.forName("windows-1252"))
            ?: String(bytes, Charsets.UTF_8)
        return text.replace("\r\n", "\n").replace('\r', '\n')
    }

    private fun detectBom(bytes: ByteArray): Pair<Charset, Int>? {
        if (bytes.size >= 3 && (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB && (bytes[2].toInt() and 0xFF) == 0xBF
        ) return Charsets.UTF_8 to 3
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return Charsets.UTF_16LE to 2
            if (b0 == 0xFE && b1 == 0xFF) return Charsets.UTF_16BE to 2
        }
        return null
    }

    private fun decodeUtf16NoBom(bytes: ByteArray): String? {
        if (bytes.size < 4 || bytes.size % 2 != 0) return null
        val n = minOf(bytes.size, 4096) / 2 * 2
        var evenZero = 0
        var oddZero = 0
        for (i in 0 until n) {
            if (bytes[i].toInt() == 0) {
                if (i % 2 == 0) evenZero++ else oddZero++
            }
        }
        val pairs = n / 2
        return when {
            oddZero > pairs * 8 / 10 && evenZero < pairs / 10 -> String(bytes, Charsets.UTF_16LE)
            evenZero > pairs * 8 / 10 && oddZero < pairs / 10 -> String(bytes, Charsets.UTF_16BE)
            else -> null
        }
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
        // 读取时可能会在多字节字符中间截断，最多回退 3 个字节再试
        var end = bytes.size
        var tries = 0
        while (end > 0 && tries <= 3) {
            val s = tryDecode(bytes, end, charset)
            if (s != null) return s
            end -= 1
            tries++
        }
        return if (end == 0) "" else null
    }

    private fun tryDecode(bytes: ByteArray, len: Int, charset: Charset): String? {
        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val buffer = ByteBuffer.wrap(bytes, 0, len)
            val out = CharBuffer.allocate((len * 2).coerceAtLeast(32))
            val result = decoder.decode(buffer, out, true)
            if (result.isError) {
                null
            } else {
                val flushed = decoder.flush(out)
                if (flushed.isError) {
                    null
                } else {
                    out.flip()
                    out.toString()
                }
            }
        } catch (e: Throwable) {
            null
        }
    }
}
