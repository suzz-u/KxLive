package com.suzzu.kxlive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

/** GitHub Releases (tag: latest) から新しいビルドの APK を取得する。 */
object Updater {
    private const val API_URL = "https://api.github.com/repos/suzz-u/KxLive/releases/tags/latest"
    private const val USER_AGENT = "KxLive-Android"

    // APK のアップロードはビルド完了の少し後になるので、その分は「新しいビルド」と見なさない
    private const val SELF_BUILD_MARGIN_MS = 180_000L

    fun apkFile(context: Context): File = File(File(context.cacheDir, "updates"), "KxLive-update.apk")

    fun formatTimestamp(ms: Long): String =
        SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(ms))

    fun fetchLatest(): UpdateInfo {
        val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val status = conn.responseCode
            if (status != 200) throw IOException("GitHub API HTTP $status")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val obj = JSONObject(text)
            val assets = obj.optJSONArray("assets") ?: JSONArray()
            var apk: JSONObject? = null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").lowercase(Locale.US).endsWith(".apk")) {
                    apk = a
                    break
                }
            }
            if (apk == null) throw IOException("APK が見つかりません")
            val url = apk.optString("browser_download_url")
            if (url.isEmpty()) throw IOException("ダウンロード URL がありません")
            val updatedAt = apk.optString("updated_at")
            val ms = runCatching { Instant.parse(updatedAt).toEpochMilli() }.getOrDefault(0L)
            return UpdateInfo(
                updatedAtMs = ms,
                sizeBytes = apk.optLong("size"),
                downloadUrl = url,
                htmlUrl = obj.optString("html_url"),
            )
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(info: UpdateInfo, buildTimeMs: Long): Boolean =
        info.updatedAtMs > buildTimeMs + SELF_BUILD_MARGIN_MS

    fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val tmp = File(dir, "KxLive-update.apk.part")
        val out = apkFile(context)
        val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val status = conn.responseCode
            if (status != 200) throw IOException("HTTP $status")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        downloaded += n
                        if (total > 0) onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (tmp.length() < 1024) throw IOException("ダウンロードしたファイルが不正です")
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            onProgress(1f)
            return out
        } finally {
            conn.disconnect()
        }
    }
}
