package com.suzzu.kxlive

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val usbManager = application.getSystemService(Context.USB_SERVICE) as UsbManager
    private val cameraDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null
    private var bot: ScsiBot? = null
    private var camera: PentaxCamera? = null
    private var monitorJob: Job? = null
    private var failedBufferMask = 0
    private var captureStartedAt = 0L
    private var imageSeq = 0L

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_USB_PERMISSION -> {
                    val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    _state.update { it.copy(permissionPending = false) }
                    if (device == null) return
                    if (granted) {
                        connectNow(device)
                    } else {
                        log("USB アクセスが拒否されました")
                        _state.update { it.copy(notice = "USB へのアクセスが許可されませんでした。もう一度「接続」を押して許可してください。") }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    log("USB デバイスが外されました")
                    refreshDevices()
                    if (_state.value.connected || _state.value.connecting) {
                        disconnectDeviceGone("カメラが外されました")
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            application, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refreshDevices()
    }

    // ---- デバイス一覧・接続 ----

    fun refreshDevices() {
        val list = usbManager.deviceList.values.map { candidateFor(it) }
            .filter { it.canTether || it.isPentaxVendor || it.isPtp }
            .sortedWith(
                compareByDescending<UsbCandidate> { it.canTether && it.isPentaxVendor }
                    .thenByDescending { it.canTether }
            )
        _state.update { it.copy(candidates = list) }
    }

    fun onUsbAttached(device: UsbDevice?) {
        refreshDevices()
        if (_state.value.connected || _state.value.connecting || _state.value.permissionPending) return
        val target = device ?: _state.value.candidates.firstOrNull { it.canTether && it.isPentaxVendor }?.device
            ?: return
        val cand = _state.value.candidates.firstOrNull { it.device.deviceId == target.deviceId }
        if (cand != null && cand.canTether && cand.isPentaxVendor) {
            connectTo(target)
        }
    }

    fun connectTo(device: UsbDevice) {
        if (_state.value.connected || _state.value.connecting) return
        if (usbManager.hasPermission(device)) {
            connectNow(device)
        } else {
            requestUsbPermission(device)
        }
    }

    private fun requestUsbPermission(device: UsbDevice) {
        _state.update { it.copy(permissionPending = true, notice = null) }
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(getApplication<Application>().packageName)
        // UsbManager は結果の EXTRA_DEVICE / EXTRA_PERMISSION_GRANTED を fill-in Intent で渡すため、
        // FLAG_IMMUTABLE だと extras が落ちる。明示パッケージの mutable PendingIntent にする。
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getBroadcast(
            getApplication(),
            device.deviceId,
            intent,
            flags
        )
        usbManager.requestPermission(device, pending)
        viewModelScope.launch {
            delay(90_000)
            if (_state.value.permissionPending && !_state.value.connecting && !_state.value.connected) {
                _state.update { it.copy(permissionPending = false) }
            }
        }
    }

    private fun connectNow(device: UsbDevice) {
        _state.update { it.copy(connecting = true, permissionPending = false, notice = null) }
        viewModelScope.launch(cameraDispatcher) {
            try {
                closeCameraQuietly()
                val cand = candidateFor(device)
                val intf = cand.botInterface ?: throw PentaxException(
                    if (cand.isPtp) {
                        "PTP モードで接続されています。カメラの MENU で「USB接続」を「MSC」に変更してください。"
                    } else {
                        "USB マスストレージとして使えるカメラが見つかりませんでした。"
                    }
                )
                val epIn = cand.epIn ?: throw PentaxException("USB IN エンドポイントが見つかりません")
                val epOut = cand.epOut ?: throw PentaxException("USB OUT エンドポイントが見つかりません")
                log("デバイスを開きます (VID %04X PID %04X)".format(device.vendorId, device.productId))
                val conn = usbManager.openDevice(device) ?: throw PentaxException("USB デバイスを開けませんでした")
                connection = conn
                if (!conn.claimInterface(intf, true)) {
                    throw PentaxException("USB インターフェースを取得できませんでした")
                }
                claimedInterface = intf
                // USB Mass Storage Bulk-Only Transport のリセット (Best Effort)
                runCatching {
                    conn.controlTransfer(0x21, 0xFF, 0, intf.id, null, 0, 1000)
                    conn.controlTransfer(0xA1, 0xFE, 0, intf.id, ByteArray(1), 1, 1000)
                }.onFailure { log("BOT リセット: ${it.message}") }
                val transport = ScsiBot(conn, epIn, epOut)
                bot = transport
                runCatching { inquiry(transport) }
                    .onSuccess { (vendor, product) ->
                        log("SCSI INQUIRY: vendor=\"$vendor\" product=\"$product\"")
                        val v = vendor.uppercase(Locale.US)
                        if (v.isNotEmpty() && v !in listOf("PENTAX", "SAMSUNG", "RICOHIMG")) {
                            log("注意: PENTAX 以外のベンダー文字列です ($vendor)")
                        }
                    }
                    .onFailure { log("SCSI INQUIRY 失敗: ${it.message}") }
                val cam = PentaxCamera(transport) { msg -> log(msg) }
                camera = cam
                val st = cam.connect()
                launchMonitor(cam)
                _state.update {
                    it.copy(
                        connected = true,
                        connecting = false,
                        cameraName = "PENTAX K-x",
                        cameraInfo = toCameraInfo(st),
                        captureCount = 0,
                        notice = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("接続失敗: ${e.message}")
                closeCameraQuietly()
                _state.update {
                    it.copy(
                        connecting = false,
                        connected = false,
                        cameraInfo = null,
                        notice = "接続に失敗しました: ${e.message ?: e.javaClass.simpleName}\n" +
                            "カメラの「USB接続」が MSC になっているか、電源を入れ直して再試行してください。",
                    )
                }
            }
        }
    }

    fun disconnect() {
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                permissionPending = false,
                cameraInfo = null,
                capturing = false,
                downloading = false,
                notice = null,
            )
        }
        viewModelScope.launch(cameraDispatcher) {
            closeCameraQuietly()
        }
    }

    private fun closeCameraQuietly() {
        monitorJob?.cancel()
        monitorJob = null
        val cam = camera
        camera = null
        if (cam != null) runCatching { cam.disconnect() }
        bot?.close()
        bot = null
        val conn = connection
        connection = null
        val intf = claimedInterface
        claimedInterface = null
        if (conn != null) {
            if (intf != null) runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
        failedBufferMask = 0
        captureStartedAt = 0L
    }

    private fun disconnectDeviceGone(message: String) {
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                permissionPending = false,
                cameraInfo = null,
                capturing = false,
                downloading = false,
                notice = message,
            )
        }
        monitorJob?.cancel()
        monitorJob = null
        camera = null
        bot?.close()
        bot = null
        val conn = connection
        val intf = claimedInterface
        connection = null
        claimedInterface = null
        if (conn != null) {
            if (intf != null) runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
        failedBufferMask = 0
        captureStartedAt = 0L
    }

    // ---- 撮影・監視ループ ----

    fun capture() {
        val s = _state.value
        if (!s.connected || s.capturing || s.downloading) return
        _state.update { it.copy(capturing = true, notice = null) }
        viewModelScope.launch(cameraDispatcher) {
            val cam = camera
            if (cam == null) {
                _state.update { it.copy(capturing = false) }
                return@launch
            }
            try {
                cam.shutter()
                log("シャッターを切りました")
            } catch (e: Exception) {
                log("シャッター失敗: ${e.message}")
                _state.update {
                    it.copy(
                        capturing = false,
                        notice = "シャッターに失敗しました: ${e.message ?: e.javaClass.simpleName}"
                    )
                }
            }
        }
    }

    private fun launchMonitor(cam: PentaxCamera) {
        monitorJob?.cancel()
        monitorJob = viewModelScope.launch(cameraDispatcher) {
            var failures = 0
            while (isActive) {
                try {
                    val st = cam.fullStatus()
                    _state.update { it.copy(cameraInfo = toCameraInfo(st)) }
                    val mask = st.bufmask and 0xFFFF
                    if (mask != 0 && mask != failedBufferMask) {
                        val bufno = Integer.numberOfTrailingZeros(mask)
                        _state.update { it.copy(downloading = true, capturing = true) }
                        try {
                            val bytes = downloadBufferWithRetry(cam, bufno, st)
                            val frame = processImage(bytes)
                            _state.update {
                                it.copy(
                                    image = frame,
                                    notice = null,
                                    captureCount = it.captureCount + 1,
                                )
                            }
                            val deleted = runCatching { cam.deleteBuffer(bufno) }
                                .onFailure { log("バッファ削除失敗: ${it.message}") }
                                .isSuccess
                            failedBufferMask = if (deleted) 0 else mask
                        } catch (e: Exception) {
                            log("画像取り込み失敗: ${e.message}")
                            _state.update {
                                it.copy(notice = "画像の取り込みに失敗しました: ${e.message ?: e.javaClass.simpleName}")
                            }
                            failedBufferMask = mask
                        }
                        captureStartedAt = 0L
                        _state.update { it.copy(downloading = false, capturing = false) }
                    } else {
                        if (mask == 0) failedBufferMask = 0
                        val capturing = _state.value.capturing
                        if (capturing) {
                            if (captureStartedAt == 0L) captureStartedAt = System.currentTimeMillis()
                            if (System.currentTimeMillis() - captureStartedAt > 120_000) {
                                log("撮影待機がタイムアウトしました")
                                captureStartedAt = 0L
                                _state.update {
                                    it.copy(
                                        capturing = false,
                                        notice = "撮影が完了しませんでした。もう一度シャッターを押してみてください。"
                                    )
                                }
                            }
                        }
                        delay(if (capturing) 100 else 450)
                    }
                    failures = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                    log("状態取得エラー ($failures): ${e.message}")
                    if (failures >= 3) {
                        val msg = e.message ?: e.javaClass.simpleName
                        closeCameraQuietly()
                        _state.update {
                            it.copy(
                                connected = false,
                                connecting = false,
                                cameraInfo = null,
                                capturing = false,
                                downloading = false,
                                notice = "カメラとの接続が切れました: $msg",
                            )
                        }
                        break
                    }
                    delay(300)
                }
            }
        }
    }

    private fun downloadBufferWithRetry(cam: PentaxCamera, bufno: Int, st: PentaxStatus): ByteArray {
        val bufferType = 2 + st.jpegQualityHw.coerceIn(0, 3)
        var lastError: PentaxException? = null
        val deadline = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < deadline) {
            try {
                return cam.downloadBuffer(bufno, bufferType, st.jpegResolution)
            } catch (e: PentaxException) {
                lastError = e
                Thread.sleep(120)
            }
        }
        throw lastError ?: PentaxException("バッファ $bufno を読み出せませんでした")
    }

    private fun processImage(bytes: ByteArray): ImageFrame {
        if (bytes.size < 4) throw PentaxException("画像データが空です (${bytes.size} bytes)")
        val isJpeg = (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xD8
        log(
            "画像データを受信: ${bytes.size} bytes" +
                if (isJpeg) " (JPEG)" else " (JPEG シグネチャなし: %02X %02X)".format(bytes[0], bytes[1])
        )
        val bitmap = decodeBitmap(bytes)
            ?: throw PentaxException("JPEG をデコードできませんでした (${bytes.size} bytes)")
        val saved = runCatching { ImageStore.saveJpeg(getApplication(), bytes) }
            .onFailure { log("ギャラリー保存失敗: ${it.message}") }
            .getOrNull()
        if (saved != null) {
            log("保存しました: ${saved.name} (${if (saved.inGallery) "Pictures/KxLive" else "アプリ領域"})")
        }
        imageSeq++
        return ImageFrame(
            id = imageSeq,
            bitmap = bitmap,
            width = bitmap.width,
            height = bitmap.height,
            savedName = saved?.name,
            inGallery = saved?.inGallery ?: false,
            byteCount = bytes.size,
        )
    }

    private fun decodeBitmap(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 4096) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    // ---- 表示用 ----

    private fun toCameraInfo(st: PentaxStatus): CameraInfo {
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

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun logsText(): String = _state.value.logs.joinToString("\n")

    private fun log(message: String) {
        val t = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        android.util.Log.d("KxLive", message)
        val line = "$t $message"
        _state.update { s -> s.copy(logs = (s.logs + line).takeLast(500)) }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(usbReceiver) }
        monitorJob?.cancel()
        monitorJob = null
        camera = null
        bot?.close()
        bot = null
        val conn = connection
        val intf = claimedInterface
        connection = null
        claimedInterface = null
        if (conn != null) {
            if (intf != null) runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
        runCatching { cameraDispatcher.close() }
        super.onCleared()
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.suzzu.kxlive.USB_PERMISSION"
    }
}
