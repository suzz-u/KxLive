package com.suzzu.kxlive

import android.content.Context
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 露出設定 (露出モード・シャッタースピード・絞り・ISO・ホワイトバランス・ドライブモード) の
 * 組み合わせを端末に保存しておき、あとから選んでまとめてカメラに反映するためのプリセット。
 */
data class ExposurePreset(
    val id: Long,
    val name: String = "",
    val exposureMode: Int = -1,
    val shutter: Rational? = null,
    val aperture: Rational? = null,
    val iso: Int = 0,
    val whiteBalanceMode: Int = -1,
    val whiteBalanceAdjustMg: Int = -1,
    val whiteBalanceAdjustBa: Int = -1,
    val driveMode: Int = -1,
) {
    /** チップに出す名前。名前が付いていなければ設定内容の短い説明。 */
    val displayName: String
        get() = name.trim().ifEmpty { summary }

    /** チップに出す短い説明。 */
    val summary: String
        get() {
            val parts = mutableListOf<String>()
            ExposureSettings.exposureModes.firstOrNull { it.gui == exposureMode }?.let { parts.add(it.label) }
            shutter?.takeIf { it.nom > 0 && it.denom > 0 }?.let { parts.add(it.formatShutter()) }
            aperture?.takeIf { it.nom > 0 && it.denom > 0 }?.let { parts.add(it.formatAperture()) }
            if (iso > 0) parts.add("ISO $iso")
            ExposureSettings.whiteBalanceModes.firstOrNull { it.mode == whiteBalanceMode }?.let {
                if (it.mode != 0) parts.add(it.label)
            }
            ExposureSettings.driveModes.firstOrNull { it.value == driveMode }?.let {
                if (it.value != 0) parts.add(it.label)
            }
            return parts.joinToString(" ").ifEmpty { "プリセット" }
        }

    fun hasSettings(): Boolean =
        exposureMode >= 0 ||
            (shutter != null && shutter.nom > 0 && shutter.denom > 0) ||
            (aperture != null && aperture.nom > 0 && aperture.denom > 0) ||
            iso > 0 ||
            whiteBalanceMode >= 0 ||
            whiteBalanceAdjustMg in 0..14 ||
            whiteBalanceAdjustBa in 0..14 ||
            driveMode >= 0

    fun sameSettings(other: ExposurePreset): Boolean =
        exposureMode == other.exposureMode &&
            shutter == other.shutter &&
            aperture == other.aperture &&
            iso == other.iso &&
            whiteBalanceMode == other.whiteBalanceMode &&
            whiteBalanceAdjustMg == other.whiteBalanceAdjustMg &&
            whiteBalanceAdjustBa == other.whiteBalanceAdjustBa &&
            driveMode == other.driveMode

    fun matches(info: CameraInfo): Boolean {
        val s = info.shutter
        val a = info.aperture
        val shutterSame = if (shutter == null || s == null) shutter == null && s == null else shutter.approxEquals(s)
        val apertureSame = if (aperture == null || a == null) aperture == null && a == null else aperture.approxEquals(a)
        val hasAdjust = whiteBalanceAdjustMg in 0..14 || whiteBalanceAdjustBa in 0..14
        val adjustSame = !hasAdjust ||
            (whiteBalanceAdjustMg == info.whiteBalanceAdjustMg && whiteBalanceAdjustBa == info.whiteBalanceAdjustBa)
        return exposureMode == info.exposureMode &&
            shutterSame &&
            apertureSame &&
            iso == info.isoValue &&
            whiteBalanceMode == info.whiteBalanceMode &&
            adjustSame &&
            driveMode == info.driveMode
    }
}

/** 露出プリセットを端末に保存する。 */
object ExposurePresetStore {
    private const val PREFS_NAME = "kx_exposure_presets"
    private const val KEY_PRESETS = "presets"

    fun load(context: Context): List<ExposurePreset> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PRESETS, null) ?: return emptyList()
        return raw.split('\n').mapNotNull { line ->
            runCatching {
                val f = line.split(',')
                if (f.size < 9) return@runCatching null
                val name = if (f.size >= 10) {
                    runCatching { URLDecoder.decode(f[9], "UTF-8") }.getOrDefault("")
                } else {
                    ""
                }
                ExposurePreset(
                    id = f[0].toLong(),
                    name = name,
                    exposureMode = f[1].toInt(),
                    shutter = f[2].toInt().takeIf { it > 0 }?.let { nom ->
                        f[3].toInt().takeIf { it > 0 }?.let { denom -> Rational(nom, denom) }
                    },
                    aperture = f[4].toInt().takeIf { it > 0 }?.let { nom ->
                        f[5].toInt().takeIf { it > 0 }?.let { denom -> Rational(nom, denom) }
                    },
                    iso = f[6].toInt(),
                    whiteBalanceMode = f[7].toInt(),
                    whiteBalanceAdjustMg = if (f.size >= 11) f[10].toInt() else -1,
                    whiteBalanceAdjustBa = if (f.size >= 12) f[11].toInt() else -1,
                    driveMode = f[8].toInt(),
                )
            }.getOrNull()
        }.filter { it.hasSettings() }
    }

    fun save(context: Context, presets: List<ExposurePreset>) {
        val raw = presets.joinToString("\n") { p ->
            listOf(
                p.id.toString(),
                p.exposureMode.toString(),
                (p.shutter?.nom ?: 0).toString(),
                (p.shutter?.denom ?: 0).toString(),
                (p.aperture?.nom ?: 0).toString(),
                (p.aperture?.denom ?: 0).toString(),
                p.iso.toString(),
                p.whiteBalanceMode.toString(),
                p.driveMode.toString(),
                URLEncoder.encode(p.name, "UTF-8"),
                p.whiteBalanceAdjustMg.toString(),
                p.whiteBalanceAdjustBa.toString(),
            ).joinToString(",")
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESETS, raw)
            .apply()
    }
}
