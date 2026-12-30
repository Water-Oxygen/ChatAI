package com.chatai.app

import com.chatai.app.util.TextFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class TextFilesTest {

    @Test
    fun decodesUtf8AndGbkText() {
        val utf8 = "你好，ChatAI！\n第二行".toByteArray(Charsets.UTF_8)
        assertEquals("你好，ChatAI！\n第二行", TextFiles.decode(utf8))

        val gbk = "这是 GBK 编码的中文文本".toByteArray(Charset.forName("GBK"))
        assertEquals("这是 GBK 编码的中文文本", TextFiles.decode(gbk))
    }

    @Test
    fun rejectsBinaryFiles() {
        // PDF
        assertNull(TextFiles.decode("%PDF-1.7\n%âãÏÓ\n1 0 obj\n<< /Type /Catalog >>".toByteArray(Charsets.ISO_8859_1)))
        // docx / zip
        assertNull(TextFiles.decode(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)))
        // 随机二进制
        val random = ByteArray(512) { i -> ((i * 37 + 11) % 256).toByte() }
        assertNull(TextFiles.decode(random))
        // 只有控制字符
        assertNull(TextFiles.decode(ByteArray(64) { 0x01 }))
    }

    @Test
    fun detectsImages() {
        assertTrue(TextFiles.looksLikeImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertTrue(TextFiles.looksLikeImage(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertFalse(TextFiles.looksLikeImage("普通文本内容".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun splitsAttachmentsFromMessage() {
        val content = "帮我看看这个文件\n\n【文件：笔记.txt】\n```\n第一行\n第二行\n```"
        val split = TextFiles.splitAttachments(content)
        assertEquals("帮我看看这个文件", split.text)
        assertEquals(1, split.files.size)
        assertEquals("笔记.txt", split.files[0].name)
        assertEquals("第一行\n第二行", split.files[0].content)

        // 没有附件时原样返回
        val plain = TextFiles.splitAttachments("普通消息")
        assertEquals("普通消息", plain.text)
        assertTrue(plain.files.isEmpty())

        // 只发文件、没有文字
        val onlyFile = TextFiles.splitAttachments("【文件：a.csv】\n```\nk,v\n1,2\n```")
        assertEquals("", onlyFile.text)
        assertEquals("a.csv", onlyFile.files[0].name)
        assertNotNull(onlyFile.files[0].content)
    }
}
