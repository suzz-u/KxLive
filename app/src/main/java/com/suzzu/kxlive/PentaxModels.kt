package com.suzzu.kxlive

enum class PentaxParser { ISTDS, K10D, K20D, K200D, COMMON, KM, K3, KS1, K1, K70 }

data class PentaxModel(
    val id: Int,
    val name: String,
    val oldScsiCommand: Boolean,
    val needExposureModeConversion: Boolean,
    val bufmaskCommand: Boolean,
    val bufmaskSingle: Boolean,
    val littleEndian: Boolean,
    val statusBufferSize: Int,
    val maxJpegStars: Int,
    val jpegResolutions: IntArray,
    val parser: PentaxParser,
    val aaBattery: Boolean = false,
    val focusStatus: Boolean = true,
)

/**
 * PENTAX SCSI プロトコル対応機種テーブルとステータス解析。
 * pkTriggerCord (pslr_model.c) の camera_models と各 ipslr_status_parse_* を Kotlin に移植したもの。
 */
object PentaxModels {
    private val MODELS = listOf(
        PentaxModel(0x12aa2, "*ist DS", true, true, false, false, false, 264, 3, intArrayOf(6, 4, 2), PentaxParser.ISTDS, aaBattery = true, focusStatus = false),
        PentaxModel(0x12cd2, "K20D", false, true, false, false, false, 412, 4, intArrayOf(14, 10, 6, 2), PentaxParser.K20D),
        PentaxModel(0x12c1e, "K10D", false, true, false, false, false, 392, 3, intArrayOf(10, 6, 2), PentaxParser.K10D),
        PentaxModel(0x12c20, "GX10", false, true, false, false, false, 392, 3, intArrayOf(10, 6, 2), PentaxParser.K10D),
        PentaxModel(0x12cd4, "GX20", false, true, false, false, false, 412, 4, intArrayOf(14, 10, 6, 2), PentaxParser.K20D),
        PentaxModel(0x12dfe, "K-x", false, true, false, false, false, 436, 3, intArrayOf(12, 10, 6, 2), PentaxParser.COMMON, aaBattery = true),
        PentaxModel(0x12cfa, "K200D", false, true, false, false, false, 408, 3, intArrayOf(10, 6, 2), PentaxParser.K200D, aaBattery = true),
        PentaxModel(0x12db8, "K-7", false, true, false, false, false, 436, 4, intArrayOf(14, 10, 6, 2), PentaxParser.COMMON),
        PentaxModel(0x12e6c, "K-r", false, true, false, false, false, 440, 3, intArrayOf(12, 10, 6, 2), PentaxParser.COMMON, aaBattery = true),
        PentaxModel(0x12e76, "K-5", false, true, false, false, false, 444, 4, intArrayOf(16, 10, 6, 2), PentaxParser.COMMON),
        PentaxModel(0x12d72, "K-2000", false, true, false, false, false, 412, 3, intArrayOf(10, 6, 2), PentaxParser.KM, aaBattery = true),
        PentaxModel(0x12d73, "K-m", false, true, false, false, false, 412, 3, intArrayOf(10, 6, 2), PentaxParser.KM, aaBattery = true),
        PentaxModel(0x12f52, "K-30", false, false, false, false, false, 452, 3, intArrayOf(16, 12, 8, 5), PentaxParser.COMMON),
        PentaxModel(0x12ef8, "K-01", false, true, false, false, false, 452, 3, intArrayOf(16, 12, 8, 5), PentaxParser.COMMON),
        PentaxModel(0x12f70, "K-5II", false, true, false, false, false, 444, 4, intArrayOf(16, 10, 6, 2), PentaxParser.COMMON),
        PentaxModel(0x12f71, "K-5IIs", false, true, false, false, false, 444, 4, intArrayOf(16, 10, 6, 2), PentaxParser.COMMON),
        PentaxModel(0x12fb6, "K-50", false, true, false, false, false, 452, 4, intArrayOf(16, 12, 8, 5), PentaxParser.COMMON),
        PentaxModel(0x12fc0, "K-3", false, true, false, false, true, 452, 4, intArrayOf(24, 14, 6, 2), PentaxParser.K3),
        PentaxModel(0x1309c, "K-3II", false, true, true, false, true, 452, 4, intArrayOf(24, 14, 6, 2), PentaxParser.K3),
        PentaxModel(0x12fca, "K-500", false, true, false, false, false, 452, 3, intArrayOf(16, 12, 8, 5), PentaxParser.COMMON),
        PentaxModel(0x1301a, "K-S1", false, true, false, false, true, 452, 3, intArrayOf(20, 12, 6, 2), PentaxParser.KS1),
        PentaxModel(0x13024, "K-S2", false, true, false, false, true, 452, 3, intArrayOf(20, 12, 6, 2), PentaxParser.K3),
        PentaxModel(0x13092, "K-1", false, true, true, false, true, 456, 3, intArrayOf(36, 22, 12, 2), PentaxParser.K1),
        PentaxModel(0x13240, "K-1 II", false, true, true, false, true, 456, 3, intArrayOf(36, 22, 12, 2), PentaxParser.K1),
        PentaxModel(0x13222, "K-70", false, true, true, true, true, 456, 3, intArrayOf(24, 14, 6, 2), PentaxParser.K70),
        PentaxModel(0x1322c, "KP", false, true, true, false, true, 456, 3, intArrayOf(24, 14, 6, 2), PentaxParser.K70),
        PentaxModel(0x13254, "K-3III", false, true, true, false, true, 452, 4, intArrayOf(24, 14, 6, 2), PentaxParser.K3),
    )

    fun byId(id: Int): PentaxModel? = MODELS.firstOrNull { it.id == id }

    fun parse(model: PentaxModel, buf: ByteArray): PentaxStatus {
        val b = Builder()
        when (model.parser) {
            PentaxParser.ISTDS -> {
                b.bufmask = u16(buf, 0x12, false)
                b.setShutter = Rational(u32(buf, 0x80, false), u32(buf, 0x84, false))
                b.setAperture = Rational(u32(buf, 0x88, false), u32(buf, 0x8C, false))
                b.rawFormat = 0
            }
            PentaxParser.K10D -> {
                b.bufmask = u16(buf, 0x16, false)
                b.setShutter = Rational(u32(buf, 0x2C, false), u32(buf, 0x30, false))
                b.setAperture = Rational(u32(buf, 0x34, false), u32(buf, 0x38, false))
                b.fixedIso = u32(buf, 0x60, false)
                b.imageFormat = u32(buf, 0x78, false)
                b.jpegResolution = u32(buf, 0x7C, false)
                b.jpegQualityHw = u32(buf, 0x80, false)
                b.rawFormat = u32(buf, 0x84, false)
                b.exposureMode = u32(buf, 0xAC, false)
                b.currentShutter = Rational(u32(buf, 0xF4, false), u32(buf, 0xF8, false))
                b.currentAperture = Rational(u32(buf, 0xFC, false), u32(buf, 0x100, false))
                b.currentIso = u32(buf, 0x11C, false)
                b.lightMeterFlags = u32(buf, 0x124, false)
                b.focusedAfPoint = u32(buf, 0x150, false)
            }
            PentaxParser.K20D -> {
                b.bufmask = u16(buf, 0x16, false)
                b.setShutter = Rational(u32(buf, 0x2C, false), u32(buf, 0x30, false))
                b.setAperture = Rational(u32(buf, 0x34, false), u32(buf, 0x38, false))
                b.fixedIso = u32(buf, 0x60, false)
                b.imageFormat = u32(buf, 0x78, false)
                b.jpegResolution = u32(buf, 0x7C, false)
                b.jpegQualityHw = u32(buf, 0x80, false)
                b.rawFormat = u32(buf, 0x84, false)
                b.exposureMode = u32(buf, 0xAC, false)
                b.currentShutter = Rational(u32(buf, 0x108, false), u32(buf, 0x10C, false))
                b.currentAperture = Rational(u32(buf, 0x110, false), u32(buf, 0x114, false))
                b.currentIso = u32(buf, 0x130, false)
                b.lightMeterFlags = u32(buf, 0x138, false)
                b.focusedAfPoint = u32(buf, 0x160, false)
            }
            PentaxParser.K200D -> {
                b.bufmask = u16(buf, 0x16, false)
                b.setShutter = Rational(u32(buf, 0x2C, false), u32(buf, 0x30, false))
                b.setAperture = Rational(u32(buf, 0x34, false), u32(buf, 0x38, false))
                b.currentAperture = b.setAperture
                b.currentIso = u32(buf, 0x60, false)
                b.fixedIso = u32(buf, 0x60, false)
                b.imageFormat = u32(buf, 0x78, false)
                b.jpegResolution = u32(buf, 0x7C, false)
                b.jpegQualityHw = u32(buf, 0x80, false)
                b.rawFormat = u32(buf, 0x84, false)
                b.exposureMode = u32(buf, 0xAC, false)
                b.driveMode = u32(buf, 0xCC, false)
                b.currentShutter = Rational(u32(buf, 0x104, false), u32(buf, 0x108, false))
                b.lightMeterFlags = u32(buf, 0x124, false)
                b.focusedAfPoint = u32(buf, 0x150, false)
            }
            PentaxParser.COMMON -> b.applyCommon(buf, 0, model.littleEndian)
            PentaxParser.KM -> b.applyCommon(buf, -4, false)
            PentaxParser.K3 -> {
                b.applyCommon(buf, 0, true)
                b.bufmask = u16(buf, 0x1C, true)
            }
            PentaxParser.KS1 -> {
                b.applyCommon(buf, 0, true)
                b.bufmask = u16(buf, 0x0C, true)
            }
            PentaxParser.K1 -> {
                b.applyCommon(buf, 0, true)
                b.bufmask = u16(buf, 0x0C, true)
                b.currentShutter = Rational(u32(buf, 0x110, true), u32(buf, 0x114, true))
                b.currentAperture = Rational(u32(buf, 0x118, true), u32(buf, 0x11C, true))
                b.currentIso = u32(buf, 0x138, true)
                b.battery1 = u32(buf, 0x174, true)
                b.battery2 = u32(buf, 0x178, true)
                b.battery3 = 0
                b.battery4 = 0
                b.lightMeterFlags = u32(buf, 0x140, true)
                b.focusedAfPoint = u32(buf, 0x16C, true)
            }
            PentaxParser.K70 -> {
                b.applyCommon(buf, 0, true)
                b.bufmask = u16(buf, 0x0C, true)
                b.currentShutter = Rational(u32(buf, 0x110, true), u32(buf, 0x114, true))
                b.currentAperture = Rational(u32(buf, 0x118, true), u32(buf, 0x11C, true))
                b.currentIso = u32(buf, 0x138, true)
                b.battery1 = u32(buf, 0x174, true)
                b.battery2 = u32(buf, 0x178, true)
                b.battery3 = 0
                b.battery4 = 0
                b.lightMeterFlags = u32(buf, 0x140, true)
                b.focusedAfPoint = u32(buf, 0x16C, true)
            }
        }
        val stars = (model.maxJpegStars - b.jpegQualityHw).coerceIn(0, model.maxJpegStars)
        return PentaxStatus(
            bufmask = b.bufmask,
            exposureMode = b.exposureMode,
            currentIso = b.currentIso,
            fixedIso = b.fixedIso,
            setShutter = b.setShutter,
            currentShutter = b.currentShutter,
            setAperture = b.setAperture,
            currentAperture = b.currentAperture,
            jpegQualityHw = b.jpegQualityHw,
            jpegStars = stars,
            jpegResolution = b.jpegResolution,
            imageFormat = b.imageFormat,
            rawFormat = b.rawFormat,
            driveMode = b.driveMode,
            battery1 = b.battery1,
            battery2 = b.battery2,
            battery3 = b.battery3,
            battery4 = b.battery4,
            whiteBalanceMode = b.whiteBalanceMode,
            whiteBalanceAdjustMg = b.whiteBalanceAdjustMg,
            whiteBalanceAdjustBa = b.whiteBalanceAdjustBa,
            flashMode = b.flashMode,
            maxShutter = b.maxShutter,
            lensMinAperture = b.lensMinAperture,
            lensMaxAperture = b.lensMaxAperture,
            autoIsoMin = b.autoIsoMin,
            autoIsoMax = b.autoIsoMax,
            lightMeterFlags = b.lightMeterFlags,
            focusedAfPoint = b.focusedAfPoint,
            focusStatusSupported = model.focusStatus,
        )
    }

    private class Builder {
        var bufmask = 0
        var exposureMode = 0
        var currentIso = 0
        var fixedIso = 0
        var setShutter = Rational(0, 0)
        var currentShutter = Rational(0, 0)
        var setAperture = Rational(0, 0)
        var currentAperture = Rational(0, 0)
        var jpegQualityHw = 0
        var jpegResolution = 0
        var imageFormat = 0
        var rawFormat = 0
        var driveMode = 0
        var battery1 = 0
        var battery2 = 0
        var battery3 = 0
        var battery4 = 0
        var whiteBalanceMode = -1
        var whiteBalanceAdjustMg = -1
        var whiteBalanceAdjustBa = -1
        var flashMode = 0
        var maxShutter = Rational(0, 0)
        var lensMinAperture = Rational(0, 0)
        var lensMaxAperture = Rational(0, 0)
        var autoIsoMin = 0
        var autoIsoMax = 0
        var lightMeterFlags = 0
        var focusedAfPoint = 0

        fun applyCommon(b: ByteArray, shift: Int, le: Boolean) {
            bufmask = u16(b, 0x1E + shift, le)
            flashMode = u32(b, 0x28 + shift, le)
            setShutter = Rational(u32(b, 0x34 + shift, le), u32(b, 0x38 + shift, le))
            setAperture = Rational(u32(b, 0x3C + shift, le), u32(b, 0x40 + shift, le))
            driveMode = u32(b, 0x5C + shift, le)
            fixedIso = u32(b, 0x68 + shift, le)
            autoIsoMin = u32(b, 0x6C + shift, le)
            autoIsoMax = u32(b, 0x70 + shift, le)
            whiteBalanceMode = u32(b, 0x74 + shift, le)
            // 0: M7 / B7, 7: 0, 14: G7 / A7
            whiteBalanceAdjustMg = u32(b, 0x78 + shift, le)
            whiteBalanceAdjustBa = u32(b, 0x7C + shift, le)
            imageFormat = u32(b, 0x80 + shift, le)
            jpegResolution = u32(b, 0x84 + shift, le)
            jpegQualityHw = u32(b, 0x88 + shift, le)
            rawFormat = u32(b, 0x8C + shift, le)
            exposureMode = u32(b, 0xB4 + shift, le)
            currentShutter = Rational(u32(b, 0x10C + shift, le), u32(b, 0x110 + shift, le))
            currentAperture = Rational(u32(b, 0x114 + shift, le), u32(b, 0x118 + shift, le))
            maxShutter = Rational(u32(b, 0x12C + shift, le), u32(b, 0x130 + shift, le))
            currentIso = u32(b, 0x134 + shift, le)
            lensMinAperture = Rational(u32(b, 0x144 + shift, le), u32(b, 0x148 + shift, le))
            lensMaxAperture = Rational(u32(b, 0x14C + shift, le), u32(b, 0x150 + shift, le))
            lightMeterFlags = u32(b, 0x13C + shift, le)
            focusedAfPoint = u32(b, 0x168 + shift, le)
            battery1 = u32(b, 0x170 + shift, le)
            battery2 = u32(b, 0x174 + shift, le)
            battery3 = u32(b, 0x180 + shift, le)
            battery4 = u32(b, 0x184 + shift, le)
        }
    }

    private fun u16(b: ByteArray, o: Int, le: Boolean): Int {
        if (o < 0 || o + 2 > b.size) return 0
        return if (le) {
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        } else {
            ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        }
    }

    private fun u32(b: ByteArray, o: Int, le: Boolean): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return if (le) {
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
        } else {
            ((b[o].toInt() and 0xFF) shl 24) or
                ((b[o + 1].toInt() and 0xFF) shl 16) or
                ((b[o + 2].toInt() and 0xFF) shl 8) or
                (b[o + 3].toInt() and 0xFF)
        }
    }
}
