package com.suzzu.kxlive

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedImage(val name: String, val uri: Uri, val inGallery: Boolean)

object ImageStore {
    /** 撮影した JPEG を端末に保存する。Android 10+ は Pictures/KxLive、それ以前はアプリ領域。 */
    fun saveJpeg(context: Context, bytes: ByteArray): SavedImage {
        val name = "KxLive_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KxLive")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("MediaStore に登録できませんでした")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IOException("保存先を開けませんでした")
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return SavedImage(name, uri, true)
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: File(context.filesDir, "Pictures")
            val dir = File(base, "KxLive").apply { mkdirs() }
            val file = File(dir, name)
            file.writeBytes(bytes)
            return SavedImage(name, Uri.fromFile(file), false)
        }
    }
}
