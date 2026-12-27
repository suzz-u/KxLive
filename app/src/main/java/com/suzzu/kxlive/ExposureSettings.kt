package com.suzzu.kxlive

import kotlin.math.roundToInt

data class ExposureModeOption(val label: String, val gui: Int, val pslr: Int)

data class WhiteBalanceOption(val label: String, val mode: Int)

data class DriveModeOption(val label: String, val value: Int)

/**
 * アプリから変更できる露出設定の選択肢と、PENTAX のモード値の変換。
 * 値は pkTriggerCord (pslr.h / pslr_enum.h / pslr.c) に合わせている。
 */
object ExposureSettings {
    val exposureModes = listOf(
        ExposureModeOption("AUTO", 0, 1), // GREEN
        ExposureModeOption("P", 1, 0),
        ExposureModeOption("Sv", 2, 15),
        ExposureModeOption("Tv", 3, 4),
        ExposureModeOption("Av", 4, 5),
        ExposureModeOption("TAv", 5, 13),
        ExposureModeOption("M", 6, 8),
        ExposureModeOption("B", 7, 9),
        ExposureModeOption("X", 8, 16),
    )

    val whiteBalanceModes = listOf(
        WhiteBalanceOption("オート", 0),
        WhiteBalanceOption("昼光", 1),
        WhiteBalanceOption("日陰", 2),
        WhiteBalanceOption("曇天", 3),
        WhiteBalanceOption("蛍光灯D", 4),
        WhiteBalanceOption("蛍光灯N", 5),
        WhiteBalanceOption("蛍光灯W", 6),
        WhiteBalanceOption("蛍光灯L", 15),
        WhiteBalanceOption("白熱灯", 7),
        WhiteBalanceOption("フラッシュ", 8),
        WhiteBalanceOption("マニュアル", 9),
    )

    // pkTriggerCord の pslr_drive_mode_t (X18_DRIVE_MODE に渡す値)
    val driveModes = listOf(
        DriveModeOption("単写", 0),
        DriveModeOption("連写ハイ", 1),
        DriveModeOption("連写ロー", 6),
        DriveModeOption("セルフタイマー12秒", 2),
        DriveModeOption("セルフタイマー2秒", 3),
        DriveModeOption("リモート", 4),
        DriveModeOption("リモート3秒", 5),
    )

    // ホワイトバランスの色味の微調整 (0: M7/B7, 7: 0, 14: G7/A7)。
    // スライダーは左がグリーン / ブルー、右がマゼンタ / アンバーになる順に並べる。
    val whiteBalanceAdjustMgLabels: List<String> = (14 downTo 0).map { mgAdjustLabel(it) }
    val whiteBalanceAdjustBaLabels: List<String> = (0..14).map { baAdjustLabel(it) }

    fun mgAdjustLabel(value: Int): String = when {
        value < 7 -> "M${7 - value}"
        value > 7 -> "G${value - 7}"
        else -> "0"
    }

    fun baAdjustLabel(value: Int): String = when {
        value < 7 -> "B${7 - value}"
        value > 7 -> "A${value - 7}"
        else -> "0"
    }

    val isoValues = listOf(
        100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200,
        4000, 5000, 6400, 8000, 10000, 12800,
    )

    private val fastShutterDenoms = listOf(
        8000, 6400, 6000, 5000, 4000, 3200, 2500, 2000, 1600, 1250, 1000, 800, 640, 500, 400,
        320, 250, 200, 160, 125, 100, 80, 60, 50, 40, 30, 25, 20, 15, 13, 10, 8, 6, 5, 4,
    )

    // pkTriggerCord の shutter_tbl_1_3 の 1/4 秒〜30 秒 (速い順に並べ直したもの)
    private val slowShutters = listOf(
        Rational(3, 10), Rational(2, 5), Rational(1, 2), Rational(3, 5), Rational(4, 5),
        Rational(1, 1), Rational(13, 10), Rational(8, 5), Rational(2, 1), Rational(5, 2),
        Rational(3, 1), Rational(4, 1), Rational(5, 1), Rational(6, 1), Rational(8, 1),
        Rational(10, 1), Rational(13, 1), Rational(15, 1), Rational(20, 1), Rational(25, 1),
        Rational(30, 1),
    )

    // pkTriggerCord の aperture_tbl (分母は 10)。カメラが受け付ける 1/3 段の F 値。
    private val apertureNumerators = listOf(
        10, 11, 12, 14, 16, 17, 18, 20, 22, 24, 25, 28, 32, 35, 40, 45, 50, 56, 63, 67, 71,
        80, 90, 95, 100, 110, 130, 140, 160, 180, 190, 200, 220, 250, 280, 320, 360, 400, 450,
        510, 570,
    )

    /** 露出モードの GUI 値 (PENTAX のステータス表記) から送信用の pslr モード値へ。 */
    fun guiToPslr(gui: Int): Int? = exposureModes.firstOrNull { it.gui == gui }?.pslr

    /** pslr モード値から GUI 値へ (変換されない機種用)。 */
    fun pslrToGui(pslr: Int): Int = when (pslr) {
        1 -> 0
        0 -> 1
        15 -> 2
        4 -> 3
        5, 10 -> 4
        13 -> 5
        8, 11 -> 6
        9, 12 -> 7
        16 -> 8
        else -> -1
    }

    fun exposureModeLabel(gui: Int): String =
        exposureModes.firstOrNull { it.gui == gui }?.label ?: "—"

    fun whiteBalanceLabel(mode: Int): String? =
        whiteBalanceModes.firstOrNull { it.mode == mode }?.label

    /** カメラの最速シャッター (例: 1/6000) に合わせたシャッタースピードの候補。速い順。 */
    fun shutterSpeeds(maxShutter: Rational?): List<Rational> {
        val maxDenom = maxShutter?.let {
            if (it.nom > 0 && it.denom > 0) (it.denom.toDouble() / it.nom).roundToInt() else 0
        } ?: 0
        val cap = if (maxDenom in 100..100_000) maxDenom else 6000
        val fast = fastShutterDenoms.filter { it <= cap }.map { Rational(1, it) }
        return fast + slowShutters
    }

    /** レンズの開放 F 値〜最小絞りに収まる絞りの候補。レンズ情報が無ければ汎用の範囲。 */
    fun apertureValues(lensMin: Rational?, lensMax: Rational?): List<Rational> {
        val minF = lensMin?.takeIf { it.nom > 0 && it.denom > 0 }?.let { it.nom.toDouble() / it.denom }
        val maxF = lensMax?.takeIf { it.nom > 0 && it.denom > 0 }?.let { it.nom.toDouble() / it.denom }
        val lo = minF?.takeIf { it in 1.0..57.0 } ?: 1.4
        val hi = maxF?.takeIf { it in lo..57.0 } ?: 22.0
        val list = apertureNumerators.filter { it / 10.0 >= lo - 0.05 && it / 10.0 <= hi + 0.05 }
        val chosen = list.ifEmpty { listOf((lo * 10).toInt(), (hi * 10).toInt()) }
        return chosen.map { Rational(it, 10) }
    }
}
