package com.suzzu.kxlive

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

    companion object {
        fun toCameraInfo(st: PentaxStatus): CameraInfo {
            val shutter = if (st.setShutter.nom != 0 && st.setShutter.denom != 0) st.setShutter else st.currentShutter
            val aperture = if (st.setAperture.nom != 0 && st.setAperture.denom != 0) st.setAperture else st.currentAperture
            val iso = if (st.currentIso > 0) st.currentIso else st.fixedIso
            val volts = listOf(st.battery1, st.battery2, st.battery3, st.battery4).filter { it in 1..1000 }
            val avg = if (volts.isNotEmpty()) volts.average() / 100.0 else 0.0
            return CameraInfo(
                exposureModeLabel = exposureModeLabel(st.exposureMode),
                shutterText = shutter.formatShutter(),
                apertureText = aperture.formatAperture(),
                isoText = if (iso > 0) "ISO $iso" else "ISO —",
                batteryVolt = if (avg > 0.5) avg else null,
                batteryLow = avg in 0.5..1.10,
                jpegMode = st.imageFormat == 0,
                bufferCount = Integer.bitCount(st.bufmask and 0xFFFF),
            )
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
}
