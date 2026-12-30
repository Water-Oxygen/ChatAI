package com.chatai.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object Images {

    fun dataUrlToImageBitmap(dataUrl: String): ImageBitmap? = runCatching {
        val b64 = dataUrl.substringAfter("base64,", dataUrl)
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    /** 读取相册图片并压缩为 base64 Data URL（最长边 1280，JPEG 80） */
    suspend fun toDataUrl(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bmp = decodeScaled(context, uri, 1280) ?: return@withContext null
        val out = ByteArrayOutputStream()
        val ok = bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        bmp.recycle()
        if (!ok) return@withContext null
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        "data:image/jpeg;base64,$b64"
    }

    /** 保存自定义背景图到应用私有目录 */
    suspend fun saveBackground(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bmp = decodeScaled(context, uri, 1800) ?: return@withContext null
        val file = File(context.filesDir, "custom_bg.jpg")
        val ok = runCatching {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
        }.isSuccess
        bmp.recycle()
        if (ok) file.absolutePath else null
    }

    private fun decodeScaled(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val maxDim = maxOf(w, h)
                    if (maxDim > maxEdge) {
                        val scale = maxEdge.toFloat() / maxDim
                        decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    }
                }
            } else {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                var sample = 1
                while (maxOf(opts.outWidth, opts.outHeight) / sample > maxEdge * 2) sample *= 2
                val opts2 = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts2)
                } ?: return null
                val maxDim = maxOf(decoded.width, decoded.height)
                if (maxDim > maxEdge) {
                    val scale = maxEdge.toFloat() / maxDim
                    val scaled = Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== decoded) decoded.recycle()
                    scaled
                } else decoded
            }
        }.getOrNull()
    }
}
