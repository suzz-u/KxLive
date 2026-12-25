package com.suzzu.kxlive

import kotlin.math.roundToInt

class PentaxTetherCamera(
    private val cam: PentaxCamera,
    private val log: (String) -> Unit,
) : TetherCamera {

    override var name: String = "PENTAX"
        private set
    private var failedBufferMask = 0

    override fun open(): CameraInfo? {
        val st = cam.connect()
        name = "PENTAX ${cam.modelName}"
        return toCameraInfo(st)
    }

    override fun close() {
        cam.disconnect()
    }

    override fun capture() {
        cam.shutter()
    }

    override fun poll(onBusy: (Boolean) -> Unit): PollResult {
        val st = cam.fullStatus()
        val info = toCameraInfo(st)
        val mask = st.bufmask and 0xFFFF
        if (mask == 0 || mask == failedBufferMask) {
            if (mask == 0) failedBufferMask = 0
            return PollResult(info = info)
        }
        val bufno = Integer.numberOfTrailingZeros(mask)
        val bufferType = 2 + st.jpegQualityHw.coerceIn(0, 3)
        onBusy(true)
        try {
            val bytes = downloadWithRetry(bufno, bufferType, st.jpegResolution)
            val deleted = runCatching { cam.deleteBuffer(bufno) }
                .onFailure { log("バッファ削除失敗: ${it.message}") }
                .isSuccess
            failedBufferMask = if (deleted) 0 else mask
            return PollResult(info = info, jpeg = bytes, captureFinished = true)
        } catch (e: Exception) {
            log("画像取り込み失敗: ${e.message}")
            failedBufferMask = mask
            return PollResult(
                info = info,
                notice = "画像の取り込みに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                captureFinished = true,
            )
        } finally {
            onBusy(false)
        }
    }

    private fun downloadWithRetry(bufno: Int, bufferType: Int, resolution: Int): ByteArray {
        var lastError: PentaxException? = null
        val deadline = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < deadline) {
            try {
                return cam.downloadBuffer(bufno, bufferType, resolution)
            } catch (e: PentaxException) {
                lastError = e
                Thread.sleep(120)
            }
        }
        throw lastError ?: PentaxException("バッファ $bufno を読み出せませんでした")
    }

    private fun toCameraInfo(st: PentaxStatus): CameraInfo {
        val shutter = if (st.setShutter.nom != 0 && st.setShutter.denom != 0) st.setShutter else st.currentShutter
        val aperture = if (st.setAperture.nom != 0 && st.setAperture.denom != 0) st.setAperture else st.currentAperture
        val iso = if (st.currentIso > 0) st.currentIso else st.fixedIso
        // battery_1 は無負荷時、battery_2 は負荷時の電圧 (0.01V 単位)
        val noLoad = st.battery1.takeIf { it in 10..1500 }?.let { it / 100.0 }
        val underLoad = st.battery2.takeIf { it in 10..1500 }?.let { it / 100.0 }
        val volts = underLoad ?: noLoad
        val percent = (noLoad ?: underLoad)?.let { estimateBatteryPercent(it, cam.isAaBattery) }
        return CameraInfo(
            exposureModeLabel = exposureModeLabel(st.exposureMode),
            shutterText = shutter.formatShutter(),
            apertureText = aperture.formatAperture(),
            isoText = if (iso > 0) "ISO $iso" else "ISO —",
            batteryVolt = volts,
            batteryLow = percent?.let { it <= 15 } ?: false,
            jpegMode = st.imageFormat == 0,
            bufferCount = Integer.bitCount(st.bufmask and 0xFFFF),
            batteryPercent = percent,
        )
    }

    /**
     * 電圧から電池残量 (%) を推定する。PENTAX は残量そのものは返さないため目安。
     * 単三 4 本の機種は 4.2V〜6.2V、リチウムイオンパックは 6.7V〜8.4V を 0〜100% に対応させる。
     */
    private fun estimateBatteryPercent(volts: Double, aaModel: Boolean): Int? {
        if (volts <= 0.5 || volts > 12.0) return null
        val useAa = if (aaModel) volts < 7.0 else volts < 6.2
        val empty = if (useAa) 4.2 else 6.7
        val full = if (useAa) 6.2 else 8.4
        if (volts < empty - 0.8 || volts > full + 0.8) return null
        val ratio = (volts - empty) / (full - empty)
        return (ratio * 100).roundToInt().coerceIn(0, 100)
    }

    private fun exposureModeLabel(mode: Int): String = when (mode) {
        0 -> "AUTO"
        1 -> "P"
        2 -> "Sv"
        3 -> "Tv"
        4 -> "Av"
        5 -> "TAv"
        6 -> "M"
        7 -> "B"
        8 -> "X"
        else -> "—"
    }
}
