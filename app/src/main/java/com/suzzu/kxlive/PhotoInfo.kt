package com.suzzu.kxlive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

data class PhotoDetail(val label: String, val value: String)

/**
 * 撮影した JPEG の EXIF 情報と画像から、写真の詳細 (日付・露出・明るさなど) をまとめる。
 * カメラが EXIF を書いていない場合でも、解像度・サイズ・保存先は表示できる。
 */
object PhotoInfo {
    fun extract(
        bytes: ByteArray,
        bitmap: Bitmap,
        savedName: String?,
        byteCount: Int,
        capturedAtMs: Long,
    ): List<PhotoDetail> {
        val exif = runCatching { ExifInterface(ByteArrayInputStream(bytes)) }.getOrNull()
        val rows = mutableListOf<PhotoDetail>()
        fun add(label: String, value: String?) {
            if (!value.isNullOrBlank()) rows.add(PhotoDetail(label, value))
        }
        fun double(tag: String): Double? =
            exif?.let { e -> runCatching { e.getAttributeDouble(tag, Double.NaN) }.getOrNull() }
                ?.takeIf { it.isFinite() }
        fun int(tag: String): Int? =
            exif?.let { e -> runCatching { e.getAttributeInt(tag, Int.MIN_VALUE) }.getOrNull() }
                ?.takeIf { it != Int.MIN_VALUE }
        fun text(vararg tags: String): String? {
            val e = exif ?: return null
            for (t in tags) {
                val v = runCatching { e.getAttribute(t) }.getOrNull()?.trim()
                if (!v.isNullOrEmpty() && !v.startsWith("0000")) return v
            }
            return null
        }

        // 日付
        val dateText = text(
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_DATETIME,
        )?.let { formatExifDate(it) }
            ?: SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault()).format(Date(capturedAtMs))
        add("日付", dateText)

        // 明るさ
        averageBrightnessPercent(bitmap)?.let { add("明るさ", "$it%（平均）") }
        double(ExifInterface.TAG_BRIGHTNESS_VALUE)?.let { add("明るさ (EV)", "%.2f EV".format(it)) }

        // 露出
        val exposure = double(ExifInterface.TAG_EXPOSURE_TIME)
            ?: double(ExifInterface.TAG_SHUTTER_SPEED_VALUE)?.let { 2.0.pow(-it) }
        if (exposure != null && exposure > 0) add("シャッター", formatShutter(exposure))
        val fNumber = double(ExifInterface.TAG_F_NUMBER)
            ?: double(ExifInterface.TAG_APERTURE_VALUE)?.let { 2.0.pow(it / 2.0) }
        if (fNumber != null && fNumber > 0) add("絞り", formatAperture(fNumber))
        text("PhotographicSensitivity", "ISOSpeedRatings")?.let { iso ->
            val n = iso.substringBefore(' ').toIntOrNull() ?: iso.trim().toIntOrNull()
            if (n != null && n > 0) add("ISO", "ISO $n")
        }
        double(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)?.let { add("露出補正", formatEv(it)) }

        // レンズ・カメラ
        val focal = double(ExifInterface.TAG_FOCAL_LENGTH)
        if (focal != null && focal > 0) {
            val equiv = int(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)?.takeIf { it in 1..2000 }
            val base = if (abs(focal - focal.roundToInt()) < 0.05) {
                "${focal.roundToInt()} mm"
            } else {
                "%.1f mm".format(focal)
            }
            add("焦点距離", if (equiv != null) "$base（35mm換算 $equiv mm）" else base)
        }
        text(ExifInterface.TAG_WHITE_BALANCE)?.let { wb ->
            when (wb.toIntOrNull()) {
                0 -> add("ホワイトバランス", "自動")
                1 -> add("ホワイトバランス", "手動")
            }
        }
        text(ExifInterface.TAG_FLASH)?.let { f ->
            val v = f.toIntOrNull()
            if (v != null) add("フラッシュ", if ((v and 1) == 1) "発光" else "非発光")
        }
        val make = text(ExifInterface.TAG_MAKE)
        val model = text(ExifInterface.TAG_MODEL)
        val camera = listOfNotNull(make, model).joinToString(" ").trim()
        if (camera.isNotEmpty()) add("カメラ", camera)
        text("LensModel")?.let { add("レンズ", it) }

        // 画像の情報
        val pxW = int(ExifInterface.TAG_PIXEL_X_DIMENSION)?.takeIf { it > 0 } ?: bitmap.width
        val pxH = int(ExifInterface.TAG_PIXEL_Y_DIMENSION)?.takeIf { it > 0 } ?: bitmap.height
        add("解像度", "$pxW × $pxH")
        add(
            "ファイルサイズ",
            if (byteCount >= 1024 * 1024) "%.2f MB".format(byteCount / (1024.0 * 1024.0))
            else "%.0f KB".format(byteCount / 1024.0)
        )
        if (!savedName.isNullOrBlank()) add("保存先", "Pictures/KxLive/$savedName")
        return rows
    }

    /**
     * 端末に保存済みの写真ファイル (URI) から詳細を読み取る (撮影履歴の全画面表示用)。
     * EXIF から読み取れない項目も「—」として並べる。
     */
    fun extractFromUri(
        context: Context,
        uri: Uri,
        savedName: String?,
        sizeBytes: Long,
    ): List<PhotoDetail> {
        val exif = runCatching {
            openStream(context, uri)?.use { ExifInterface(it) }
        }.getOrNull()
        var width = 0
        var height = 0
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            width = bounds.outWidth
            height = bounds.outHeight
        }
        return extractFileDetails(exif, width, height, savedName, sizeBytes)
    }

    private fun openStream(context: Context, uri: Uri): InputStream? = runCatching {
        if (uri.scheme == "file") {
            val path = uri.path ?: return@runCatching null
            File(path).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }.getOrNull()

    private fun extractFileDetails(
        exif: ExifInterface?,
        fallbackWidth: Int,
        fallbackHeight: Int,
        savedName: String?,
        byteCount: Long,
    ): List<PhotoDetail> {
        fun double(tag: String): Double? =
            exif?.let { e -> runCatching { e.getAttributeDouble(tag, Double.NaN) }.getOrNull() }
                ?.takeIf { it.isFinite() }
        fun int(tag: String): Int? =
            exif?.let { e -> runCatching { e.getAttributeInt(tag, Int.MIN_VALUE) }.getOrNull() }
                ?.takeIf { it != Int.MIN_VALUE }
        fun text(vararg tags: String): String? {
            val e = exif ?: return null
            for (t in tags) {
                val v = runCatching { e.getAttribute(t) }.getOrNull()?.trim()
                if (!v.isNullOrEmpty() && !v.startsWith("0000")) return v
            }
            return null
        }

        val rows = mutableListOf<PhotoDetail>()

        val date = text(
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_DATETIME,
        )?.let { formatExifDate(it) }
        rows.add(PhotoDetail("撮影日時", date ?: "—"))

        val exposure = double(ExifInterface.TAG_EXPOSURE_TIME)
            ?: double(ExifInterface.TAG_SHUTTER_SPEED_VALUE)?.let { 2.0.pow(-it) }
        rows.add(
            PhotoDetail(
                "シャッタースピード",
                if (exposure != null && exposure > 0) formatShutter(exposure) else "—",
            )
        )

        val fNumber = double(ExifInterface.TAG_F_NUMBER)
            ?: double(ExifInterface.TAG_APERTURE_VALUE)?.let { 2.0.pow(it / 2.0) }
        rows.add(
            PhotoDetail(
                "絞り",
                if (fNumber != null && fNumber > 0) formatAperture(fNumber) else "—",
            )
        )

        val iso = text("PhotographicSensitivity", "ISOSpeedRatings")?.let { raw ->
            raw.substringBefore(' ').toIntOrNull() ?: raw.trim().toIntOrNull()
        }?.takeIf { it > 0 }
        rows.add(PhotoDetail("ISO", iso?.let { "ISO $it" } ?: "—"))

        val ev = double(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)
        rows.add(PhotoDetail("露出補正", if (ev != null) formatEv(ev) else "—"))

        val focalText = double(ExifInterface.TAG_FOCAL_LENGTH)?.takeIf { it > 0 }?.let { focal ->
            val equiv = int(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)?.takeIf { it in 1..2000 }
            val base = if (abs(focal - focal.roundToInt()) < 0.05) {
                "${focal.roundToInt()} mm"
            } else {
                "%.1f mm".format(focal)
            }
            if (equiv != null) "$base（35mm換算 $equiv mm）" else base
        }
        rows.add(PhotoDetail("焦点距離", focalText ?: "—"))

        val make = text(ExifInterface.TAG_MAKE)
        val model = text(ExifInterface.TAG_MODEL)
        val camera = when {
            make != null && model != null ->
                if (model.contains(make, ignoreCase = true)) model else "$make $model"
            make != null -> make
            model != null -> model
            else -> null
        }
        rows.add(PhotoDetail("カメラ", camera ?: "—"))
        rows.add(PhotoDetail("レンズ", text("LensModel") ?: "—"))

        val pxW = int(ExifInterface.TAG_PIXEL_X_DIMENSION)?.takeIf { it > 0 }
            ?: fallbackWidth.takeIf { it > 0 }
        val pxH = int(ExifInterface.TAG_PIXEL_Y_DIMENSION)?.takeIf { it > 0 }
            ?: fallbackHeight.takeIf { it > 0 }
        rows.add(PhotoDetail("解像度", if (pxW != null && pxH != null) "$pxW × $pxH" else "—"))

        rows.add(
            PhotoDetail(
                "ファイルサイズ",
                when {
                    byteCount >= 1024 * 1024 -> "%.2f MB".format(byteCount / (1024.0 * 1024.0))
                    byteCount > 0 -> "%.0f KB".format(byteCount / 1024.0)
                    else -> "—"
                }
            )
        )
        rows.add(
            PhotoDetail(
                "保存先",
                if (!savedName.isNullOrBlank()) "Pictures/KxLive/$savedName" else "—",
            )
        )
        return rows
    }

    private fun averageBrightnessPercent(bitmap: Bitmap): Int? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val stepX = maxOf(1, w / 48)
            val stepY = maxOf(1, h / 48)
            var sum = 0.0
            var count = 0
            var y = stepY / 2
            while (y < h) {
                var x = stepX / 2
                while (x < w) {
                    val p = bitmap.getPixel(x, y)
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    sum += 0.299 * r + 0.587 * g + 0.114 * b
                    count++
                    x += stepX
                }
                y += stepY
            }
            if (count == 0) null else ((sum / count) / 255.0 * 100.0).roundToInt().coerceIn(0, 100)
        } catch (e: Exception) {
            null
        }
    }

    private fun formatExifDate(raw: String): String {
        return runCatching {
            val parser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
            val date = parser.parse(raw) ?: return@runCatching raw
            SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault()).format(date)
        }.getOrDefault(raw)
    }

    private fun formatShutter(sec: Double): String {
        if (!sec.isFinite() || sec <= 0) return "—"
        if (sec >= 0.5) {
            return if (abs(sec - sec.roundToInt()) < 0.05) {
                "${sec.roundToInt()} 秒"
            } else {
                "%.1f 秒".format(sec)
            }
        }
        val denom = (1.0 / sec).roundToInt().coerceAtLeast(1)
        return "1/$denom 秒"
    }

    private fun formatAperture(f: Double): String =
        if (abs(f - f.roundToInt()) < 0.05) "F${f.roundToInt()}" else "F%.1f".format(f)

    private fun formatEv(v: Double): String =
        if (abs(v) < 0.05) "±0.0 EV" else "%+.1f EV".format(v)
}
