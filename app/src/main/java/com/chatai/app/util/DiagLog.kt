package com.chatai.app.util

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 诊断日志：把联网搜索、网页抓取与接口错误记录到应用私有文件，供用户在「开发人员选项」中导出排查 */
object DiagLog {
    private const val FILE_NAME = "chatai_diag.log"
    private const val MAX_BYTES = 300_000

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun append(context: Context, tag: String, message: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.CHINA).format(Date())
        val line = "$stamp [$tag] $message\n"
        synchronized(this) {
            runCatching {
                val f = file(context)
                f.appendText(line, Charsets.UTF_8)
                if (f.length() > MAX_BYTES) {
                    val kept = f.readText(Charsets.UTF_8).takeLast(MAX_BYTES / 2)
                    f.writeText(kept, Charsets.UTF_8)
                }
            }
        }
    }

    fun read(context: Context): String = synchronized(this) {
        runCatching {
            val f = file(context)
            if (f.exists()) f.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
    }

    fun clear(context: Context) {
        synchronized(this) { runCatching { file(context).delete() } }
    }
}
