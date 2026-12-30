package com.chatai.app.util

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 文本文件读取与附件解析：识别二进制、兼容常见编码，并从消息内容里拆出文件块 */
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
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 -> true // PNG
            at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> true // JPEG
            at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x38 -> true // GIF
            bytes.size >= 12 && at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
                at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50 -> true // WebP
            at(0) == 0x42 && at(1) == 0x4D -> true // BMP
            else -> false
        }
    }

    /** 将文件字节解码为文本；二进制文件（PDF、Office、压缩包等）返回 null */
    fun decode(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return ""
        if (hasBinaryMagic(bytes)) return null

        // BOM 编码直接处理，UTF-16 文本本身含 \u0000，不能走下面的控制字符检查
        val bom = detectBom(bytes)
        if (bom != null) {
            val text = String(bytes, bom.second, bytes.size - bom.second, bom.first)
            return validateText(text)
        }

        // 原始字节里出现 NUL 或大量控制字符，基本可以判定为二进制
        var rawBad = 0
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v == 0 || v == 0x7F || (v in 1..8) || (v in 0x0E..0x1F)) rawBad++
        }
        if (rawBad > 2 && rawBad > bytes.size / 100) return null

        // 先严格按 UTF-8 解码，失败再尝试 GB18030（兼容 GBK/GB2312 的中文文本）
        val text = decodeStrict(bytes, Charsets.UTF_8)
            ?: decodeStrict(bytes, Charset.forName("GB18030"))
            ?: return null
        return validateText(text)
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

    private fun hasBinaryMagic(bytes: ByteArray): Boolean {
        fun at(i: Int): Int = bytes[i].toInt() and 0xFF
        fun starts(vararg sig: Int): Boolean {
            if (bytes.size < sig.size) return false
            for (i in sig.indices) if (at(i) != sig[i]) return false
            return true
        }
        return when {
            starts(0x25, 0x50, 0x44, 0x46) -> true // %PDF
            starts(0x50, 0x4B, 0x03, 0x04) -> true // ZIP / docx / xlsx / pptx
            starts(0x50, 0x4B, 0x05, 0x06) -> true
            starts(0x50, 0x4B, 0x07, 0x08) -> true
            starts(0x1F, 0x8B) -> true // gzip
            starts(0x52, 0x61, 0x72, 0x21) -> true // RAR
            starts(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> true // 7z
            starts(0xD0, 0xCF, 0x11, 0xE0) -> true // 旧版 Office (doc/xls/ppt)
            starts(0x42, 0x5A, 0x68) -> true // bzip2
            starts(0x28, 0xB5, 0x2F, 0xFD) -> true // zstd
            starts(0x7F, 0x45, 0x4C, 0x46) -> true // ELF
            starts(0x49, 0x44, 0x33) -> true // MP3 (ID3)
            starts(0x4F, 0x67, 0x67, 0x53) -> true // Ogg
            starts(0x66, 0x4C, 0x61, 0x43) -> true // FLAC
            starts(0x52, 0x49, 0x46, 0x46) -> true // RIFF (wav/avi/webp)
            bytes.size >= 12 && at(4) == 0x66 && at(5) == 0x74 && at(6) == 0x79 && at(7) == 0x70 -> true // mp4/mov
            bytes.size >= 16 && at(0) == 0x53 && at(1) == 0x51 && at(2) == 0x4C && at(3) == 0x69 -> true // SQLite
            else -> false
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

    private fun validateText(text: String): String? {
        if (text.isEmpty()) return ""
        var bad = 0
        for (c in text) {
            if (c == '\u0000' || c == '\uFFFD') bad++
            else if (c < ' ' && c != '\n' && c != '\r' && c != '\t') bad++
        }
        if (bad > 2 && bad > text.length / 100) return null
        return text.replace("\r\n", "\n").replace('\r', '\n')
    }
}
