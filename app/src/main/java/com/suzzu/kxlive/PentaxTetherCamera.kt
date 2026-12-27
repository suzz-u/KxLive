package com.suzzu.kxlive

class PentaxTetherCamera(
    private val cam: PentaxCamera,
    private val log: (String) -> Unit,
) : TetherCamera, ExposureControl, ShootingControl {

    companion object {
        // pkTriggerCord の PSLR_BUF_PREVIEW (低解像度プレビュー) と、その取得手順
        private const val PREVIEW_BUFFER_TYPE = 8
        private const val PREVIEW_RESOLUTION = 4

        // pkTriggerCord の pslr_buffer_type: PEF=0, DNG=1
        private const val RAW_BUFFER_PEF = 0
        private const val RAW_BUFFER_DNG = 1
    }

    override var name: String = "PENTAX"
        private set
    /** 取り込みに失敗して飛ばすバッファ番号 (ビットごと)。 */
    private var failedBuffers = 0
    /** 連写でこの取り込みセッション中に保存した枚数。 */
    private var burstShots = 0
    /** プレビューを取得済みのバッファ番号。同じバッファで二度取得しない。 */
    private var previewShownBufno = -1
    /** 取得したプレビュー画像。RAW / RAW+ の表示や JPEG バッファ失敗時の差し替えに使う。 */
    private var cachedPreviewBufno = -1
    private var cachedPreviewBytes: ByteArray? = null

    override fun open(): CameraInfo? {
        failedBuffers = 0
        burstShots = 0
        previewShownBufno = -1
        clearPreviewCache()
        val st = cam.connect()
        name = "PENTAX ${cam.modelName}"
        return toCameraInfo(st)
    }

    override fun close() {
        cam.disconnect()
    }

    override fun capture() {
        burstShots = 0
        cam.shutter()
    }

    // ---- 露出・ISO 設定 ----

    override fun applyExposureMode(mode: ExposureModeOption): CameraInfo? {
        cam.setExposureMode(mode)
        return refreshInfo()
    }

    override fun applyShutterSpeed(shutter: Rational): CameraInfo? {
        cam.setShutterSpeed(shutter)
        return refreshInfo()
    }

    override fun applyAperture(aperture: Rational): CameraInfo? {
        cam.setAperture(aperture)
        return refreshInfo()
    }

    override fun applyIso(iso: Int, autoMin: Int, autoMax: Int): CameraInfo? {
        cam.setIso(iso, autoMin, autoMax)
        return refreshInfo()
    }

    override fun applyWhiteBalance(wb: WhiteBalanceOption): CameraInfo? {
        cam.setWhiteBalance(wb.mode)
        return refreshInfo()
    }

    override fun applyWhiteBalanceAdjustment(wbMode: Int, mg: Int, ba: Int): CameraInfo? {
        cam.setWhiteBalanceAdjustment(wbMode, mg, ba)
        return refreshInfo()
    }

    override fun applyDriveMode(mode: DriveModeOption): CameraInfo? {
        cam.setDriveMode(mode.value)
        return refreshInfo()
    }

    override fun applyPreset(preset: ExposurePreset): CameraInfo? {
        var firstError: Exception? = null
        fun step(block: () -> Unit) {
            try {
                block()
            } catch (e: Exception) {
                if (firstError == null) firstError = e
            }
        }
        ExposureSettings.exposureModes.firstOrNull { it.gui == preset.exposureMode }?.let { mode ->
            step { cam.setExposureMode(mode) }
        }
        preset.shutter?.takeIf { it.nom > 0 && it.denom > 0 }?.let { shutter ->
            step { cam.setShutterSpeed(shutter) }
        }
        preset.aperture?.takeIf { it.nom > 0 && it.denom > 0 }?.let { aperture ->
            step { cam.setAperture(aperture) }
        }
        if (preset.iso > 0) step { cam.setIso(preset.iso, 0, 0) }
        if (preset.whiteBalanceMode >= 0) step { cam.setWhiteBalance(preset.whiteBalanceMode) }
        val wbAdjustSupported = runCatching { cam.fullStatus() }
            .getOrNull()
            ?.let { it.whiteBalanceAdjustMg in 0..14 && it.whiteBalanceAdjustBa in 0..14 }
            ?: false
        if (wbAdjustSupported && preset.whiteBalanceMode >= 0 &&
            preset.whiteBalanceAdjustMg in 0..14 && preset.whiteBalanceAdjustBa in 0..14
        ) {
            step {
                cam.setWhiteBalanceAdjustment(
                    preset.whiteBalanceMode,
                    preset.whiteBalanceAdjustMg,
                    preset.whiteBalanceAdjustBa,
                )
            }
        }
        if (preset.driveMode >= 0) step { cam.setDriveMode(preset.driveMode) }
        val error = firstError
        if (error != null) {
            log("プリセットの一部を適用できませんでした: ${error.message}")
            throw PentaxException(
                "プリセットを完全には適用できませんでした: ${error.message ?: error.javaClass.simpleName}"
            )
        }
        return refreshInfo()
    }

    // ---- AF (半押し)・AE ロック・グリーンボタン ----

    override fun halfPressFocus(): CameraInfo? {
        cam.focusHalfPress()
        // カメラが合焦するまで少し待ちながら状態を確認する
        var info = refreshInfo()
        val deadline = System.currentTimeMillis() + 2500
        while (info.focusDetected == false && System.currentTimeMillis() < deadline) {
            Thread.sleep(200)
            info = refreshInfo()
        }
        return info
    }

    override fun applyAeLock(locked: Boolean): CameraInfo? {
        cam.setAeLock(locked)
        return refreshInfo()
    }

    override fun pressGreenButton(): CameraInfo? {
        cam.greenButton()
        return refreshInfo()
    }

    /** 設定コマンドの後にステータスを読み直し、HUD 用の値を最新にする。 */
    private fun refreshInfo(): CameraInfo = toCameraInfo(cam.fullStatus())

    override fun poll(onBusy: (Boolean) -> Unit): PollResult {
        val st = cam.fullStatus()
        val info = toCameraInfo(st)
        val mask = st.bufmask and 0xFFFF
        if (mask == 0) {
            failedBuffers = 0
            burstShots = 0
            previewShownBufno = -1
            clearPreviewCache()
            return PollResult(info = info)
        }
        val pending = mask and failedBuffers.inv()
        if (pending == 0) {
            // 取り込めなかったバッファだけが残っているときは、連写の取り込みを終える
            if (burstShots > 0) {
                val total = burstShots
                burstShots = 0
                return PollResult(info = info, captureFinished = true, burstCount = total)
            }
            return PollResult(info = info)
        }
        val bufno = Integer.numberOfTrailingZeros(pending)
        val bufferType = 2 + st.jpegQualityHw.coerceIn(0, 3)

        // まず低解像度のプレビューを読み出して、すぐ画面に出せるようにする
        if (previewShownBufno != bufno) {
            previewShownBufno = bufno
            onBusy(true)
            val previewBytes = loadPreview(bufno)
            if (previewBytes != null) {
                return PollResult(info = info, previewJpeg = previewBytes)
            }
        }

        onBusy(true)
        try {
            val bytes = when {
                st.imageFormat != 0 -> {
                    // RAW / RAW+ は RAW バッファから内蔵のフル解像度 JPEG プレビューを取り出す
                    val fullPreview = try {
                        val rawType = if (st.rawFormat == 1) RAW_BUFFER_DNG else RAW_BUFFER_PEF
                        val raw = downloadWithRetry(bufno, rawType, st.jpegResolution)
                        RawPreview.extractFullJpeg(raw)
                    } catch (e: Exception) {
                        log("RAW バッファの取得に失敗: ${e.message}")
                        null
                    }
                    if (fullPreview != null) {
                        log("RAW の内蔵プレビューを取り出しました (${fullPreview.size} bytes)")
                        fullPreview
                    } else {
                        // フル解像度プレビューが取れないときだけ、低解像度のプレビューを使う
                        val preview = previewFor(bufno)
                            ?: throw PentaxException("RAW のプレビュー画像を取得できませんでした")
                        log("RAW の低解像度プレビューを表示します (${preview.size} bytes)")
                        preview
                    }
                }
                else -> {
                    try {
                        downloadWithRetry(bufno, bufferType, st.jpegResolution)
                    } catch (e: Exception) {
                        // JPEG バッファが取れないときは、内蔵プレビュー画像で表示する
                        val preview = previewFor(bufno)
                        if (preview != null) {
                            log("JPEG バッファを取得できないためプレビュー画像で表示します: ${e.message}")
                            preview
                        } else {
                            throw e
                        }
                    }
                }
            }
            val deleted = runCatching { cam.deleteBuffer(bufno) }
                .onFailure { log("バッファ削除失敗: ${it.message}") }
                .isSuccess
            if (!deleted) failedBuffers = failedBuffers or (1 shl bufno)
            previewShownBufno = -1
            clearPreviewCache()
            burstShots++
            // 連写で複数のバッファがたまっているときは、残りを続けて取り込む
            val afterSt = runCatching { cam.fullStatus() }
                .onFailure { log("残りのバッファ確認失敗: ${it.message}") }
                .getOrNull()
            val afterMask = afterSt?.let { it.bufmask and 0xFFFF } ?: mask
            val remaining = afterMask and (1 shl bufno).inv() and failedBuffers.inv()
            val finished = remaining == 0
            val total = burstShots
            if (finished) burstShots = 0
            return PollResult(
                info = afterSt?.let { toCameraInfo(it) } ?: info,
                jpeg = bytes,
                captureFinished = finished,
                burstCount = total,
                burstImporting = !finished,
            )
        } catch (e: Exception) {
            log("画像取り込み失敗: ${e.message}")
            // 失敗したバッファを消して、続く連写のコマに進めるようにする
            val deleted = runCatching { cam.deleteBuffer(bufno) }
                .onFailure { log("バッファ削除失敗: ${it.message}") }
                .isSuccess
            if (!deleted) failedBuffers = failedBuffers or (1 shl bufno)
            previewShownBufno = -1
            clearPreviewCache()
            val afterSt = runCatching { cam.fullStatus() }.getOrNull()
            val afterMask = afterSt?.let { it.bufmask and 0xFFFF } ?: mask
            val remaining = afterMask and (1 shl bufno).inv() and failedBuffers.inv()
            val finished = remaining == 0
            val total = burstShots
            if (finished) burstShots = 0
            return PollResult(
                info = info,
                notice = "画像の取り込みに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                captureFinished = finished,
                burstCount = total,
                burstImporting = !finished,
            )
        } finally {
            onBusy(false)
        }
    }

    /** プレビューバッファを読み出してキャッシュする。失敗したら null。 */
    private fun loadPreview(bufno: Int): ByteArray? {
        val bytes = runCatching {
            cam.downloadBuffer(bufno, PREVIEW_BUFFER_TYPE, PREVIEW_RESOLUTION)
        }.onFailure {
            log("プレビュー取得失敗: ${it.message}")
        }.getOrNull()
        if (bytes != null && bytes.isNotEmpty()) {
            cachedPreviewBufno = bufno
            cachedPreviewBytes = bytes
            return bytes
        }
        return null
    }

    private fun previewFor(bufno: Int): ByteArray? {
        if (cachedPreviewBufno == bufno) cachedPreviewBytes?.let { return it }
        return loadPreview(bufno)
    }

    private fun clearPreviewCache() {
        cachedPreviewBufno = -1
        cachedPreviewBytes = null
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
        val modeGui = if (cam.needExposureModeConversion) st.exposureMode else ExposureSettings.pslrToGui(st.exposureMode)
        // battery_1 は無負荷時、battery_2 は負荷時の電圧 (0.01V 単位)。
        // PENTAX は残量そのものを返さないため、推定はせず電圧だけを表示する。
        val noLoad = st.battery1.takeIf { it in 10..1500 }?.let { it / 100.0 }
        val underLoad = st.battery2.takeIf { it in 10..1500 }?.let { it / 100.0 }
        val volts = underLoad ?: noLoad
        return CameraInfo(
            exposureModeLabel = ExposureSettings.exposureModeLabel(modeGui),
            shutterText = shutter.formatShutter(),
            apertureText = aperture.formatAperture(),
            isoText = if (iso > 0) "ISO $iso" else "ISO —",
            batteryVolt = volts,
            batteryLow = false,
            jpegMode = st.imageFormat == 0,
            bufferCount = Integer.bitCount(st.bufmask and 0xFFFF),
            exposureMode = modeGui,
            shutter = shutter.takeIf { it.nom > 0 && it.denom > 0 },
            aperture = aperture.takeIf { it.nom > 0 && it.denom > 0 },
            isoValue = iso,
            whiteBalanceMode = st.whiteBalanceMode,
            whiteBalanceAdjustMg = if (st.whiteBalanceAdjustMg in 0..14) st.whiteBalanceAdjustMg else -1,
            whiteBalanceAdjustBa = if (st.whiteBalanceAdjustBa in 0..14) st.whiteBalanceAdjustBa else -1,
            driveMode = st.driveMode,
            lensMinAperture = st.lensMinAperture.takeIf { it.nom > 0 && it.denom > 0 },
            lensMaxAperture = st.lensMaxAperture.takeIf { it.nom > 0 && it.denom > 0 },
            maxShutter = st.maxShutter.takeIf { it.nom > 0 && it.denom > 0 },
            autoIsoMin = st.autoIsoMin,
            autoIsoMax = st.autoIsoMax,
            focusDetected = if (st.focusStatusSupported) st.focusedAfPoint != 0 else null,
        )
    }
}
