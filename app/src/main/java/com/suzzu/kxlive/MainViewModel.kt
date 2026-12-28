package com.suzzu.kxlive

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.File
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
    private var scsiBot: ScsiBot? = null
    private var ptpBot: PtpUsbBot? = null
    private var camera: TetherCamera? = null
    private var monitorJob: Job? = null
    private var countdownJob: Job? = null
    private var intervalJob: Job? = null
    private var captureStartedAt = 0L
    private var imageSeq = 0L
    private var rememberedCamera: RememberedCamera? = null
    @Volatile
    private var batteryLowWarned = false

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
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    log("USB デバイスが接続されました")
                    refreshDevices()
                    val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    if (device != null) onUsbAttached(device)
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
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            application, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refreshDevices()
        _state.update { it.copy(settings = SettingsStore.load(application)) }
        _state.update { it.copy(exposurePresets = ExposurePresetStore.load(application)) }
        val timer = TimerStore.load(application)
        _state.update {
            it.copy(
                selfTimerSeconds = timer.selfTimerSeconds,
                intervalSeconds = timer.intervalSeconds,
                intervalCount = timer.intervalCount,
            )
        }
        rememberedCamera = SettingsStore.loadRememberedCamera(application)
        checkForUpdate(userInitiated = false)
        tryAutoConnect()
    }

    /** 最後に使ったカメラが接続されていて自動接続が有効なら、自動で接続を試す。 */
    private fun tryAutoConnect() {
        val s = _state.value
        if (!s.settings.autoConnect) return
        if (s.connected || s.connecting || s.permissionPending) return
        val remembered = rememberedCamera ?: return
        val cand = s.candidates.firstOrNull {
            it.canTether &&
                it.device.vendorId == remembered.vendorId &&
                it.device.productId == remembered.productId
        } ?: return
        log("最後に使ったカメラに自動接続します (${cand.label})")
        connectTo(cand.device)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value.settings)
        _state.update { it.copy(settings = next) }
        SettingsStore.save(getApplication(), next)
    }

    // ---- デバイス一覧・接続 ----

    fun refreshDevices() {
        val list = usbManager.deviceList.values.map { candidateFor(it) }
            .filter { it.canTether || it.needsMscForPentax }
            .sortedWith(
                compareByDescending<UsbCandidate> { it.canTether && (it.isPentaxVendor || it.isCanonVendor) }
                    .thenByDescending { it.canTether }
            )
        _state.update { it.copy(candidates = list) }
    }

    fun rescanDevices() {
        refreshDevices()
        val count = _state.value.candidates.count { it.canTether || it.needsMscForPentax }
        log("USB デバイスを再確認しました ($count 台)")
        _state.update {
            it.copy(
                notice = if (count == 0) {
                    "カメラが見つかりませんでした。USB ケーブルとカメラの電源を確認してください。"
                } else {
                    null
                }
            )
        }
    }

    fun onUsbAttached(device: UsbDevice?) {
        refreshDevices()
        if (_state.value.connected || _state.value.connecting || _state.value.permissionPending) return
        val target = device ?: return
        if (!_state.value.settings.autoConnect) return
        val remembered = rememberedCamera ?: return
        if (target.vendorId != remembered.vendorId || target.productId != remembered.productId) return
        val cand = candidateFor(target)
        if (!cand.canTether) return
        log("USB 接続を検出しました。自動で接続します (${cand.label})")
        connectTo(target)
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
                log("デバイスを開きます (VID %04X PID %04X, kind=${cand.kind})".format(device.vendorId, device.productId))
                val conn = usbManager.openDevice(device) ?: throw PentaxException("USB デバイスを開けませんでした")
                connection = conn

                val tether: TetherCamera = when (cand.kind) {
                    CameraKind.PENTAX_SCSI -> {
                        val intf = cand.mscInterface
                            ?: throw PentaxException("USB マスストレージのインターフェースが見つかりません")
                        val epIn = cand.mscEpIn ?: throw PentaxException("USB IN エンドポイントが見つかりません")
                        val epOut = cand.mscEpOut ?: throw PentaxException("USB OUT エンドポイントが見つかりません")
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
                        scsiBot = transport
                        runCatching { inquiry(transport) }
                            .onSuccess { (vendor, product) ->
                                log("SCSI INQUIRY: vendor=\"$vendor\" product=\"$product\"")
                                val v = vendor.uppercase(Locale.US)
                                if (v.isNotEmpty() && v !in listOf("PENTAX", "SAMSUNG", "RICOHIMG")) {
                                    log("注意: PENTAX 以外のベンダー文字列です ($vendor)")
                                }
                            }
                            .onFailure { log("SCSI INQUIRY 失敗: ${it.message}") }
                        PentaxTetherCamera(PentaxCamera(transport) { msg -> log(msg) }) { msg -> log(msg) }
                    }
                    CameraKind.PTP -> {
                        val intf = cand.ptpInterface
                            ?: throw PentaxException("PTP インターフェースが見つかりません")
                        val epIn = cand.ptpEpIn ?: throw PentaxException("USB IN エンドポイントが見つかりません")
                        val epOut = cand.ptpEpOut ?: throw PentaxException("USB OUT エンドポイントが見つかりません")
                        if (!conn.claimInterface(intf, true)) {
                            throw PentaxException("USB インターフェースを取得できませんでした")
                        }
                        claimedInterface = intf
                        val transport = PtpUsbBot(conn, epIn, epOut)
                        ptpBot = transport
                        PtpCamera(transport, device.vendorId) { msg -> log(msg) }
                    }
                    CameraKind.OTHER -> throw PentaxException(
                        if (cand.needsMscForPentax) {
                            "PTP モードで接続されています。カメラの MENU で「USB接続」を「MSC」に変更してください。"
                        } else {
                            "対応していない USB デバイスです。"
                        }
                    )
                }

                camera = tether
                val info = tether.open()
                val initialLowBattery = info?.batteryLow == true
                batteryLowWarned = initialLowBattery
                launchMonitor(tether)
                rememberedCamera = RememberedCamera(device.vendorId, device.productId)
                SettingsStore.saveRememberedCamera(getApplication<Application>(), device.vendorId, device.productId)
                log("使用したカメラを記憶しました (VID %04X PID %04X)".format(device.vendorId, device.productId))
                _state.update {
                    it.copy(
                        connected = true,
                        connecting = false,
                        cameraName = tether.name,
                        cameraInfo = info,
                        captureCount = 0,
                        burstCount = 0,
                        burstImporting = false,
                        notice = if (initialLowBattery) BATTERY_LOW_MESSAGE else null,
                        batteryLowCue = if (initialLowBattery) it.batteryLowCue + 1 else it.batteryLowCue,
                        canEditExposure = tether is ExposureControl,
                        exposureApplying = false,
                        countdown = null,
                        intervalRunning = false,
                        intervalRemaining = 0,
                        intervalNextIn = 0,
                        canShootControl = tether is ShootingControl,
                        shootControlBusy = false,
                        focusState = FocusState.IDLE,
                        aeLocked = false,
                        canImportPhotos = tether is CameraImport,
                        cameraPhotos = emptyList(),
                        cameraPhotosLoading = false,
                        cameraPhotosLoaded = false,
                        cameraImporting = false,
                        cameraImportDone = 0,
                        cameraImportTotal = 0,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("接続失敗: ${e.message}")
                val wasPtp = candidateFor(device).kind == CameraKind.PTP
                closeCameraQuietly()
                _state.update {
                    it.copy(
                        connecting = false,
                        connected = false,
                        cameraInfo = null,
                        canEditExposure = false,
                        exposureApplying = false,
                        canShootControl = false,
                        shootControlBusy = false,
                        focusState = FocusState.IDLE,
                        aeLocked = false,
                        canImportPhotos = false,
                        cameraPhotos = emptyList(),
                        cameraPhotosLoading = false,
                        cameraPhotosLoaded = false,
                        cameraImporting = false,
                        cameraImportDone = 0,
                        cameraImportTotal = 0,
                        notice = "接続に失敗しました: ${e.message ?: e.javaClass.simpleName}\n" +
                            if (wasPtp) {
                                "カメラの USB 接続モード（PC接続 / PTP）と電源を確認して再試行してください。"
                            } else {
                                "PENTAX はカメラの「USB接続」を MSC にし、電源を入れ直して再試行してください。"
                            },
                    )
                }
            }
        }
    }

    fun disconnect() {
        batteryLowWarned = false
        cancelTimerJobs()
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                permissionPending = false,
                cameraInfo = null,
                capturing = false,
                downloading = false,
                canEditExposure = false,
                exposureApplying = false,
                countdown = null,
                intervalRunning = false,
                intervalRemaining = 0,
                intervalNextIn = 0,
                intervalFinishedCue = 0,
                canShootControl = false,
                shootControlBusy = false,
                focusState = FocusState.IDLE,
                aeLocked = false,
                canImportPhotos = false,
                cameraPhotos = emptyList(),
                cameraPhotosLoading = false,
                cameraPhotosLoaded = false,
                cameraImporting = false,
                cameraImportDone = 0,
                cameraImportTotal = 0,
                notice = null,
            )
        }
        viewModelScope.launch(cameraDispatcher) {
            closeCameraQuietly()
        }
    }

    private fun disconnectDeviceGone(message: String) {
        batteryLowWarned = false
        cancelTimerJobs()
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                permissionPending = false,
                cameraInfo = null,
                capturing = false,
                downloading = false,
                canEditExposure = false,
                exposureApplying = false,
                countdown = null,
                intervalRunning = false,
                intervalRemaining = 0,
                intervalNextIn = 0,
                intervalFinishedCue = 0,
                canShootControl = false,
                shootControlBusy = false,
                focusState = FocusState.IDLE,
                aeLocked = false,
                canImportPhotos = false,
                cameraPhotos = emptyList(),
                cameraPhotosLoading = false,
                cameraPhotosLoaded = false,
                cameraImporting = false,
                cameraImportDone = 0,
                cameraImportTotal = 0,
                notice = message,
            )
        }
        monitorJob?.cancel()
        monitorJob = null
        camera = null
        scsiBot?.close()
        scsiBot = null
        ptpBot?.close()
        ptpBot = null
        val conn = connection
        val intf = claimedInterface
        connection = null
        claimedInterface = null
        if (conn != null) {
            if (intf != null) runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
        captureStartedAt = 0L
    }

    private fun closeCameraQuietly() {
        monitorJob?.cancel()
        monitorJob = null
        val cam = camera
        camera = null
        if (cam != null) runCatching { cam.close() }
        scsiBot?.close()
        scsiBot = null
        ptpBot?.close()
        ptpBot = null
        val conn = connection
        connection = null
        val intf = claimedInterface
        claimedInterface = null
        if (conn != null) {
            if (intf != null) runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
        captureStartedAt = 0L
    }

    // ---- 露出・ISO 設定 ----

    fun setExposureMode(option: ExposureModeOption) =
        applyExposure("露出モード ${option.label}") { it.applyExposureMode(option) }

    fun setShutterSpeed(shutter: Rational) =
        applyExposure("シャッター ${shutter.formatShutter()}") { it.applyShutterSpeed(shutter) }

    fun setApertureValue(aperture: Rational) =
        applyExposure("絞り ${aperture.formatAperture()}") { it.applyAperture(aperture) }

    fun setIsoValue(iso: Int) = applyExposure("ISO $iso") { ctl ->
        // pkTriggerCord と同じく固定 ISO の設定では自動 ISO 範囲に 0 を渡す
        ctl.applyIso(iso, 0, 0)
    }

    fun setWhiteBalance(option: WhiteBalanceOption) =
        applyExposure("ホワイトバランス ${option.label}") { it.applyWhiteBalance(option) }

    /** ホワイトバランスの色味 (mg / ba は 0〜14、7 が無調整) を調整する。 */
    fun setWhiteBalanceAdjustment(mg: Int, ba: Int) {
        val wb = _state.value.cameraInfo?.whiteBalanceMode ?: return
        if (wb < 0) return
        val label = "${ExposureSettings.mgAdjustLabel(mg)} / ${ExposureSettings.baAdjustLabel(ba)}"
        applyExposure("ホワイトバランスの色味 $label") { it.applyWhiteBalanceAdjustment(wb, mg, ba) }
    }

    fun setDriveMode(option: DriveModeOption) =
        applyExposure("ドライブモード ${option.label}") { it.applyDriveMode(option) }

    // ---- 露出設定のプリセット ----

    private fun presetFromInfo(info: CameraInfo, id: Long, name: String) = ExposurePreset(
        id = id,
        name = name,
        exposureMode = info.exposureMode,
        shutter = info.shutter,
        aperture = info.aperture,
        iso = info.isoValue,
        whiteBalanceMode = info.whiteBalanceMode,
        whiteBalanceAdjustMg = info.whiteBalanceAdjustMg.takeIf { it in 0..14 } ?: -1,
        whiteBalanceAdjustBa = info.whiteBalanceAdjustBa.takeIf { it in 0..14 } ?: -1,
        driveMode = info.driveMode,
    )

    /** いまのカメラの露出設定をプリセットとして端末に保存する。 */
    fun saveExposurePreset(name: String) {
        val info = _state.value.cameraInfo ?: return
        val preset = presetFromInfo(info, System.currentTimeMillis(), name.trim())
        if (!preset.hasSettings()) return
        val current = _state.value.exposurePresets
        val duplicate = current.firstOrNull { it.sameSettings(preset) }
        val next = if (duplicate != null) {
            current.map { if (it.id == duplicate.id) preset.copy(id = duplicate.id) else it }
        } else {
            current + preset
        }
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットを保存しました: ${preset.displayName}")
    }

    /** いまのカメラの露出設定で、指定したプリセットを上書きする。 */
    fun overwriteExposurePreset(id: Long) {
        val info = _state.value.cameraInfo ?: return
        val current = _state.value.exposurePresets
        val target = current.firstOrNull { it.id == id } ?: return
        val updated = presetFromInfo(info, target.id, target.name)
        if (!updated.hasSettings()) return
        val next = current.map { if (it.id == id) updated else it }
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットを上書きしました: ${updated.displayName}")
    }

    /** プリセットの名前を変更する。空にすると設定内容から付けた名前になる。 */
    fun renameExposurePreset(id: Long, name: String) {
        val current = _state.value.exposurePresets
        val target = current.firstOrNull { it.id == id } ?: return
        val renamed = target.copy(name = name.trim())
        val next = current.map { if (it.id == id) renamed else it }
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットの名前を変更しました: ${renamed.displayName}")
    }

    /** プリセットを複製して、元の隣に並べる。 */
    fun duplicateExposurePreset(id: Long) {
        val current = _state.value.exposurePresets
        val from = current.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = current[from]
        var newId = System.currentTimeMillis()
        while (current.any { it.id == newId }) newId++
        val copy = target.copy(id = newId, name = target.displayName + "のコピー")
        val next = current.toMutableList()
        next.add(from + 1, copy)
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットを複製しました: ${copy.displayName}")
    }

    /** プリセットの並び順を左右に動かす (delta: -1 = 左へ、+1 = 右へ)。 */
    fun moveExposurePreset(id: Long, delta: Int) {
        val current = _state.value.exposurePresets
        val from = current.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, current.lastIndex)
        if (to == from) return
        val next = current.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットの並び順を変更しました: ${item.displayName}")
    }

    fun deleteExposurePreset(id: Long) {
        val next = _state.value.exposurePresets.filterNot { it.id == id }
        ExposurePresetStore.save(getApplication(), next)
        _state.update { it.copy(exposurePresets = next) }
        log("露出プリセットを削除しました")
    }

    fun applyExposurePreset(preset: ExposurePreset) =
        applyExposure("プリセット ${preset.displayName}") { it.applyPreset(preset) }

    private fun applyExposure(description: String, block: (ExposureControl) -> CameraInfo?) {
        val s = _state.value
        if (!s.connected) return
        if (s.exposureApplying) return
        val ctl = camera as? ExposureControl
        if (ctl == null) {
            _state.update { it.copy(notice = "このカメラは露出設定の変更に対応していません") }
            return
        }
        if (s.capturing || s.downloading) {
            _state.update { it.copy(notice = "撮影・取り込み中は設定を変更できません") }
            return
        }
        _state.update { it.copy(exposureApplying = true, notice = null) }
        viewModelScope.launch(cameraDispatcher) {
            try {
                if (_state.value.capturing || _state.value.downloading) {
                    _state.update {
                        it.copy(exposureApplying = false, notice = "撮影・取り込み中は設定を変更できません")
                    }
                    return@launch
                }
                val info = block(ctl)
                log("設定を変更しました: $description")
                _state.update {
                    it.copy(
                        exposureApplying = false,
                        cameraInfo = info ?: it.cameraInfo,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("設定変更失敗 ($description): ${e.message}")
                _state.update {
                    it.copy(
                        exposureApplying = false,
                        notice = "設定を変更できませんでした: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    // ---- AF (半押し)・AE ロック・グリーンボタン ----

    /** AF (シャッター半押し)。実行中は focusState を FOCUSING にして HUD に出す。 */
    fun pressAfHalf() {
        val s = _state.value
        if (!s.connected || s.shootControlBusy) return
        if (s.capturing || s.downloading || s.intervalRunning) return
        val ctl = camera as? ShootingControl
        if (ctl == null) {
            _state.update { it.copy(notice = "このカメラはピント合わせに対応していません") }
            return
        }
        _state.update {
            it.copy(shootControlBusy = true, focusState = FocusState.FOCUSING, notice = null)
        }
        log("AF 半押し")
        viewModelScope.launch(cameraDispatcher) {
            try {
                val info = ctl.halfPressFocus()
                val detected = info?.focusDetected
                val next = when (detected) {
                    true -> FocusState.FOCUSED
                    false -> FocusState.NOT_FOCUSED
                    null -> FocusState.IDLE
                }
                log(
                    when (detected) {
                        true -> "ピント合焦"
                        false -> "ピント未合焦"
                        null -> "AF 完了"
                    }
                )
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        focusState = next,
                        cameraInfo = info ?: it.cameraInfo,
                        focusLockedCue = if (next == FocusState.FOCUSED) it.focusLockedCue + 1 else it.focusLockedCue,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("AF 失敗: ${e.message}")
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        focusState = FocusState.IDLE,
                        notice = "ピント合わせに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    /** AE ロックの切り替え。 */
    fun toggleAeLock() {
        val s = _state.value
        if (!s.connected || s.shootControlBusy) return
        if (s.capturing || s.downloading || s.intervalRunning) return
        val ctl = camera as? ShootingControl
        if (ctl == null) {
            _state.update { it.copy(notice = "このカメラは AE ロックに対応していません") }
            return
        }
        val lock = !s.aeLocked
        _state.update { it.copy(shootControlBusy = true, notice = null) }
        viewModelScope.launch(cameraDispatcher) {
            try {
                val info = ctl.applyAeLock(lock)
                log(if (lock) "AE ロックしました" else "AE ロックを解除しました")
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        aeLocked = lock,
                        cameraInfo = info ?: it.cameraInfo,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("AE ロック失敗: ${e.message}")
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        notice = "AE ロックを変更できませんでした: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    /** グリーンボタン。 */
    fun pressGreenButton() {
        val s = _state.value
        if (!s.connected || s.shootControlBusy) return
        if (s.capturing || s.downloading || s.intervalRunning) return
        val ctl = camera as? ShootingControl
        if (ctl == null) {
            _state.update { it.copy(notice = "このカメラはグリーンボタンに対応していません") }
            return
        }
        _state.update { it.copy(shootControlBusy = true, notice = null) }
        viewModelScope.launch(cameraDispatcher) {
            try {
                val info = ctl.pressGreenButton()
                log("グリーンボタンを押しました")
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        cameraInfo = info ?: it.cameraInfo,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("グリーンボタン失敗: ${e.message}")
                _state.update {
                    it.copy(
                        shootControlBusy = false,
                        notice = "グリーンボタンを押せませんでした: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    // ---- カメラ内の写真の取り込み ----

    fun loadCameraPhotos() {
        val s = _state.value
        if (!s.connected || s.cameraPhotosLoading || s.cameraPhotosDeleting) return
        val imp = camera as? CameraImport
        if (imp == null) {
            _state.update {
                it.copy(
                    cameraPhotos = emptyList(),
                    cameraPhotosLoading = false,
                    cameraPhotosLoaded = true,
                    notice = "このカメラはカメラ内の写真の取り込みに対応していません",
                )
            }
            return
        }
        _state.update {
            it.copy(
                cameraPhotos = emptyList(),
                cameraPhotosLoading = true,
                cameraPhotosLoaded = false,
                notice = null,
            )
        }
        log("カメラ内の写真を読み込みます")
        viewModelScope.launch(cameraDispatcher) {
            try {
                val photos = imp.listPhotos()
                if ((camera as? CameraImport) !== imp) return@launch
                log("カメラ内の写真: ${photos.size} 枚")
                _state.update {
                    it.copy(
                        cameraPhotos = photos,
                        cameraPhotosLoading = false,
                        cameraPhotosLoaded = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("カメラ内の写真の読み込み失敗: ${e.message}")
                _state.update {
                    it.copy(
                        cameraPhotos = emptyList(),
                        cameraPhotosLoading = false,
                        cameraPhotosLoaded = true,
                        notice = "カメラ内の写真を読み込めませんでした: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    suspend fun loadCameraPhotoThumbnail(photo: CameraPhoto): Bitmap? {
        val imp = camera as? CameraImport ?: return null
        val bytes = withContext(cameraDispatcher) {
            runCatching { imp.loadThumbnail(photo) }.getOrNull()
        } ?: return null
        return withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
    }

    fun importCameraPhotos(photos: List<CameraPhoto>) {
        val s = _state.value
        if (!s.connected || s.cameraImporting || s.cameraPhotosDeleting || photos.isEmpty()) return
        val imp = camera as? CameraImport
        if (imp == null) {
            _state.update { it.copy(notice = "このカメラはカメラ内の写真の取り込みに対応していません") }
            return
        }
        _state.update {
            it.copy(
                cameraImporting = true,
                cameraImportDone = 0,
                cameraImportTotal = photos.size,
                notice = null,
            )
        }
        log("カメラから ${photos.size} 枚を取り込みます")
        viewModelScope.launch(cameraDispatcher) {
            var saved = 0
            var failed = 0
            try {
                for ((index, photo) in photos.withIndex()) {
                    if (!_state.value.connected || (camera as? CameraImport) !== imp) break
                    try {
                        val bytes = imp.downloadPhoto(photo)
                        ImageStore.saveJpeg(getApplication(), bytes)
                        saved++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        log("取り込み失敗 (${photo.name}): ${e.message}")
                    }
                    _state.update { it.copy(cameraImportDone = index + 1) }
                }
            } finally {
                val msg = when {
                    saved > 0 && failed > 0 -> "$saved 枚を取り込みました（$failed 枚は失敗）"
                    saved > 0 -> "$saved 枚を取り込みました"
                    failed > 0 -> "$failed 枚の取り込みに失敗しました"
                    else -> null
                }
                if (saved > 0 || failed > 0) {
                    log("カメラからの取り込み完了: $saved 枚${if (failed > 0) " (失敗 $failed 枚)" else ""}")
                }
                _state.update {
                    it.copy(
                        cameraImporting = false,
                        notice = msg ?: it.notice,
                    )
                }
            }
        }
    }

    /** カメラ内の写真をカメラのストレージから削除する。 */
    fun deleteCameraPhotos(photos: List<CameraPhoto>) {
        val s = _state.value
        if (!s.connected || s.cameraImporting || s.cameraPhotosDeleting || photos.isEmpty()) return
        val imp = camera as? CameraImport
        if (imp == null) {
            _state.update { it.copy(notice = "このカメラはカメラ内の写真の削除に対応していません") }
            return
        }
        _state.update { it.copy(cameraPhotosDeleting = true, notice = null) }
        log("カメラから ${photos.size} 枚を削除します")
        viewModelScope.launch(cameraDispatcher) {
            val deleted = mutableListOf<CameraPhoto>()
            var failed = 0
            var lastError: String? = null
            try {
                for (photo in photos) {
                    if (!_state.value.connected || (camera as? CameraImport) !== imp) break
                    try {
                        imp.deletePhoto(photo)
                        deleted.add(photo)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        lastError = e.message ?: e.javaClass.simpleName
                        log("カメラからの削除失敗 (${photo.name}): ${e.message}")
                    }
                }
            } finally {
                val msg = when {
                    deleted.isNotEmpty() && failed > 0 ->
                        "${deleted.size} 枚を削除しました（$failed 枚は失敗: $lastError）"
                    failed > 0 -> "カメラから削除できませんでした: $lastError"
                    deleted.isNotEmpty() -> "${deleted.size} 枚を削除しました"
                    else -> null
                }
                if (deleted.isNotEmpty() || failed > 0) {
                    log("カメラからの削除完了: ${deleted.size} 枚${if (failed > 0) " (失敗 $failed 枚)" else ""}")
                }
                val deletedKeys = deleted.map { it.key }.toSet()
                _state.update {
                    it.copy(
                        cameraPhotosDeleting = false,
                        cameraPhotos = if (deletedKeys.isEmpty()) {
                            it.cameraPhotos
                        } else {
                            it.cameraPhotos.filterNot { photo -> photo.key in deletedKeys }
                        },
                        notice = msg ?: it.notice,
                    )
                }
            }
        }
    }

    // ---- タイマー (セルフタイマー / インターバル撮影) ----

    private fun saveTimerSettings() {
        val s = _state.value
        TimerStore.save(
            getApplication(),
            TimerSettings(
                selfTimerSeconds = s.selfTimerSeconds,
                intervalSeconds = s.intervalSeconds,
                intervalCount = s.intervalCount,
            ),
        )
    }

    fun setSelfTimer(seconds: Int) {
        _state.update { it.copy(selfTimerSeconds = seconds.coerceIn(0, 60)) }
        saveTimerSettings()
    }

    fun setIntervalSeconds(seconds: Int) {
        if (_state.value.intervalRunning) return
        _state.update { it.copy(intervalSeconds = seconds.coerceIn(1, 3600)) }
        saveTimerSettings()
    }

    fun setIntervalCount(count: Int) {
        if (_state.value.intervalRunning) return
        _state.update { it.copy(intervalCount = count.coerceIn(1, 999)) }
        saveTimerSettings()
    }

    /** シャッター操作。セルフタイマーのカウントダウン中にもう一度押すとキャンセルする。 */
    fun onShutterPressed() {
        val s = _state.value
        if (!s.connected) return
        if (s.countdown != null) {
            cancelCountdown()
            return
        }
        if (s.capturing || s.downloading || s.intervalRunning) return
        val delaySec = s.selfTimerSeconds
        if (delaySec <= 0) {
            capture()
            return
        }
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in delaySec downTo 1) {
                _state.update { it.copy(countdown = sec) }
                delay(1000)
            }
            countdownJob = null
            _state.update { it.copy(countdown = null) }
            val cur = _state.value
            if (cur.connected && !cur.capturing && !cur.downloading && !cur.intervalRunning) {
                capture()
            }
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _state.update { it.copy(countdown = null) }
    }

    fun startInterval() {
        val s = _state.value
        if (!s.connected || s.intervalRunning) return
        val interval = s.intervalSeconds.coerceIn(1, 3600)
        val count = s.intervalCount.coerceIn(1, 999)
        cancelCountdown()
        intervalJob?.cancel()
        _state.update {
            it.copy(
                intervalRunning = true,
                intervalRemaining = count,
                intervalNextIn = interval,
                notice = null,
            )
        }
        log("インターバル撮影を開始: ${interval}秒間隔・${count}枚")
        intervalJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            var remaining = count
            var completed = false
            try {
                while (isActive && remaining > 0 && _state.value.connected) {
                    var waited = 0
                    while (waited < interval && isActive) {
                        _state.update { it.copy(intervalNextIn = (interval - waited).coerceAtLeast(1)) }
                        delay(1000)
                        waited++
                    }
                    if (!isActive || !_state.value.connected) break

                    // 前の取り込みが終わるのを待ってからシャッターを切る
                    var busyWait = 0L
                    while (isActive && (_state.value.capturing || _state.value.downloading) && busyWait < 120_000) {
                        delay(200)
                        busyWait += 200
                    }
                    if (!isActive || !_state.value.connected) break

                    _state.update { it.copy(intervalNextIn = 0) }
                    capture()

                    // 撮影と取り込みが終わるのを待つ
                    var shotWait = 0L
                    while (isActive && (_state.value.capturing || _state.value.downloading) && shotWait < 130_000) {
                        delay(200)
                        shotWait += 200
                    }
                    remaining--
                    _state.update { it.copy(intervalRemaining = remaining) }
                }
                completed = remaining <= 0 && _state.value.connected
            } finally {
                if (intervalJob === myJob) {
                    intervalJob = null
                    _state.update {
                        it.copy(
                            intervalRunning = false,
                            intervalRemaining = 0,
                            intervalNextIn = 0,
                            notice = if (completed) "インターバル撮影が終わりました" else it.notice,
                            intervalFinishedCue = if (completed) it.intervalFinishedCue + 1 else it.intervalFinishedCue,
                        )
                    }
                    if (completed) log("インターバル撮影が完了しました")
                }
            }
        }
    }

    /** インターバル撮影の完了の合図を鳴らし終えたら呼ぶ。 */
    fun consumeIntervalFinishedCue() {
        _state.update { if (it.intervalFinishedCue == 0) it else it.copy(intervalFinishedCue = 0) }
    }

    /** 電池残量が少なくなったら一度だけ警告する。残量が戻ったらまた知らせられるようにする。 */
    private fun checkBatteryWarning(info: CameraInfo?) {
        if (info?.batteryLow != true) {
            batteryLowWarned = false
            return
        }
        if (batteryLowWarned) return
        batteryLowWarned = true
        log("カメラの電池残量が少なくなっています")
        _state.update {
            it.copy(
                notice = BATTERY_LOW_MESSAGE,
                batteryLowCue = it.batteryLowCue + 1,
            )
        }
    }

    /** 電池残量の警告の合図を鳴らし終えたら呼ぶ。 */
    fun consumeBatteryLowCue() {
        _state.update { if (it.batteryLowCue == 0) it else it.copy(batteryLowCue = 0) }
    }

    /** AF の合焦の合図を鳴らし終えたら呼ぶ。 */
    fun consumeFocusLockedCue() {
        _state.update { if (it.focusLockedCue == 0) it else it.copy(focusLockedCue = 0) }
    }

    fun stopInterval() {
        val job = intervalJob
        intervalJob = null
        job?.cancel()
        _state.update { it.copy(intervalRunning = false, intervalRemaining = 0, intervalNextIn = 0) }
    }

    private fun cancelTimerJobs() {
        countdownJob?.cancel()
        countdownJob = null
        val job = intervalJob
        intervalJob = null
        job?.cancel()
    }

    // ---- 撮影・監視ループ ----

    fun capture() {
        val s = _state.value
        if (!s.connected || s.capturing || s.downloading) return
        _state.update {
            it.copy(
                capturing = true,
                notice = null,
                focusState = FocusState.IDLE,
                burstCount = 0,
                burstImporting = false,
            )
        }
        viewModelScope.launch(cameraDispatcher) {
            val cam = camera
            if (cam == null) {
                _state.update { it.copy(capturing = false) }
                return@launch
            }
            try {
                cam.capture()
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

    private fun launchMonitor(cam: TetherCamera) {
        monitorJob?.cancel()
        monitorJob = viewModelScope.launch(cameraDispatcher) {
            var failures = 0
            while (isActive) {
                if (camera !== cam) break
                try {
                    val res = cam.poll { busy ->
                        _state.update { it.copy(downloading = busy && it.connected) }
                    }
                    if (res.info != null) {
                        _state.update { it.copy(cameraInfo = res.info) }
                    }
                    checkBatteryWarning(res.info ?: _state.value.cameraInfo)
                    if (res.notice != null) {
                        _state.update { it.copy(notice = res.notice) }
                    }
                    if (res.previewJpeg != null) {
                        try {
                            val frame = processPreview(res.previewJpeg)
                            log("プレビューを表示しました (${res.previewJpeg.size} bytes)")
                            _state.update { it.copy(image = frame) }
                        } catch (e: Exception) {
                            log("プレビュー表示失敗: ${e.message}")
                        }
                    }
                    if (res.jpeg != null) {
                        try {
                            val frame = processImage(res.jpeg)
                            _state.update {
                                it.copy(
                                    image = frame,
                                    notice = null,
                                    captureCount = it.captureCount + 1,
                                    burstCount = if (res.burstCount >= 2) res.burstCount else 0,
                                    burstImporting = res.burstImporting,
                                )
                            }
                            if (res.captureFinished && res.burstCount >= 2) {
                                // 連写の枚数表示はしばらくしたら消す
                                viewModelScope.launch {
                                    delay(2500)
                                    _state.update {
                                        if (!it.burstImporting && it.burstCount == res.burstCount) {
                                            it.copy(burstCount = 0)
                                        } else {
                                            it
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            log("画像処理失敗: ${e.message}")
                            _state.update {
                                it.copy(
                                    notice = "画像の取り込みに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                                    burstImporting = res.burstImporting,
                                )
                            }
                        }
                    }
                    if (res.captureFinished) {
                        captureStartedAt = 0L
                        _state.update { it.copy(capturing = false, downloading = false, burstImporting = false) }
                    }

                    if (_state.value.capturing) {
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
                    failures = 0
                    delay(if (_state.value.capturing) 100 else 350)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                    log("状態取得エラー ($failures): ${e.message}")
                    if (failures >= 3) {
                        val msg = e.message ?: e.javaClass.simpleName
                        cancelTimerJobs()
                        closeCameraQuietly()
                        _state.update {
                            it.copy(
                                connected = false,
                                connecting = false,
                                cameraInfo = null,
                                capturing = false,
                                downloading = false,
                                canEditExposure = false,
                                exposureApplying = false,
                                countdown = null,
                                intervalRunning = false,
                                intervalRemaining = 0,
                                intervalNextIn = 0,
                                canShootControl = false,
                                shootControlBusy = false,
                                focusState = FocusState.IDLE,
                                aeLocked = false,
                                canImportPhotos = false,
                                cameraPhotos = emptyList(),
                                cameraPhotosLoading = false,
                                cameraPhotosLoaded = false,
                                cameraImporting = false,
                                cameraImportDone = 0,
                                cameraImportTotal = 0,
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

    private fun processPreview(bytes: ByteArray): ImageFrame {
        if (bytes.size < 4) throw PentaxException("プレビューが空です (${bytes.size} bytes)")
        val bitmap = decodeBitmap(bytes)
            ?: throw PentaxException("プレビューをデコードできませんでした (${bytes.size} bytes)")
        imageSeq++
        return ImageFrame(
            id = imageSeq,
            bitmap = bitmap,
            width = bitmap.width,
            height = bitmap.height,
            savedName = null,
            inGallery = false,
            byteCount = bytes.size,
            details = emptyList(),
            isPreview = true,
        )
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
        val capturedAt = System.currentTimeMillis()
        val details = runCatching {
            PhotoInfo.extract(bytes, bitmap, saved?.name, bytes.size, capturedAt)
        }.onFailure { log("写真情報の解析失敗: ${it.message}") }.getOrDefault(emptyList())
        return ImageFrame(
            id = imageSeq,
            bitmap = bitmap,
            width = bitmap.width,
            height = bitmap.height,
            savedName = saved?.name,
            inGallery = saved?.inGallery ?: false,
            byteCount = bytes.size,
            details = details,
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

    // ---- アプリのアップデート (GitHub Releases) ----

    fun checkForUpdate(userInitiated: Boolean = false) {
        if (_state.value.updateChecking || _state.value.updateDownloading) return
        _state.update { it.copy(updateChecking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = Updater.fetchLatest()
                val available = Updater.isNewer(info, BuildConfig.BUILD_TIME_MS)
                log("アップデート確認: 配信 ${Updater.formatTimestamp(info.updatedAtMs)} / このビルド ${Updater.formatTimestamp(BuildConfig.BUILD_TIME_MS)} → ${if (available) "更新あり" else "最新"}")
                val old = _state.value.updateAvailable
                val sameAsBefore = old?.updatedAtMs == info.updatedAtMs
                if (available && !sameAsBefore) {
                    runCatching { Updater.apkFile(getApplication()).delete() }
                }
                _state.update {
                    it.copy(
                        updateChecking = false,
                        updateAvailable = if (available) info else null,
                        updateDialogOpen = if (available && userInitiated) true else it.updateDialogOpen,
                        updateReady = if (available && sameAsBefore) it.updateReady else false,
                    )
                }
                if (userInitiated && !available) {
                    _state.update { it.copy(notice = "このアプリは最新です (v${BuildConfig.VERSION_NAME})") }
                }
            } catch (e: Exception) {
                log("アップデート確認失敗: ${e.message}")
                _state.update { it.copy(updateChecking = false) }
                if (userInitiated) {
                    _state.update { it.copy(notice = "アップデートを確認できませんでした: ${e.message ?: e.javaClass.simpleName}") }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_state.value.updateAvailable != null) {
            _state.update { it.copy(updateDialogOpen = true) }
        }
    }

    fun dismissUpdateDialog() {
        if (!_state.value.updateDownloading) {
            _state.update { it.copy(updateDialogOpen = false) }
        }
    }

    fun startUpdate() {
        if (_state.value.updateDownloading) return
        val info = _state.value.updateAvailable ?: return
        val existing = Updater.apkFile(getApplication())
        if (_state.value.updateReady && existing.exists()) {
            installApk(existing)
            return
        }
        _state.update { it.copy(updateDownloading = true, updateProgress = 0f, notice = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = Updater.download(getApplication(), info) { p ->
                    _state.update { it.copy(updateProgress = p) }
                }
                log("APK をダウンロードしました (${file.length()} bytes)")
                _state.update { it.copy(updateDownloading = false, updateProgress = 1f, updateReady = true) }
                withContext(Dispatchers.Main) { installApk(file) }
            } catch (e: Exception) {
                log("APK ダウンロード失敗: ${e.message}")
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        updateProgress = null,
                        notice = "ダウンロードに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun installUpdate() {
        val file = Updater.apkFile(getApplication())
        if (file.exists()) installApk(file)
    }

    private fun installApk(file: File) {
        val ctx = getApplication<Application>()
        try {
            if (!isSameSigner(ctx, file)) {
                log("署名が現在インストールされているアプリと一致しません")
                _state.update {
                    it.copy(
                        notice = "以前のバージョンと署名が異なるため、そのままでは上書きできません。一度アプリをアンインストールしてから、GitHub Releases の APK をインストールしてください（Pictures/KxLive の写真は残ります）。"
                    )
                }
                return
            }
            if (!ctx.packageManager.canRequestPackageInstalls()) {
                val settings = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(settings)
                _state.update { it.copy(notice = "「この提供元のアプリ」を許可して戻り、もう一度「インストール」を押してください") }
                return
            }
            val uri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            _state.update { it.copy(notice = "インストーラーを開きました。「更新」を押してください") }
        } catch (e: Exception) {
            log("インストーラー起動失敗: ${e.message}")
            _state.update { it.copy(notice = "インストーラーを開けませんでした: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    private fun isSameSigner(context: Context, apk: File): Boolean {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val installed = signingCerts(pm.getPackageInfo(context.packageName, flags))
            val archiveInfo = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return true
            val archive = signingCerts(archiveInfo)
            if (installed.isEmpty() || archive.isEmpty()) return true
            installed.any { a -> archive.any { b -> a.contentEquals(b) } }
        } catch (e: Exception) {
            log("署名確認に失敗: ${e.message}")
            true
        }
    }

    private fun signingCerts(info: PackageInfo): List<ByteArray> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo ?: return emptyList()
            val list = mutableListOf<ByteArray>()
            si.apkContentsSigners?.forEach { list.add(it.toByteArray()) }
            si.signingCertificateHistory?.forEach { list.add(it.toByteArray()) }
            list
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() } ?: emptyList()
        }
    }

    // ---- 表示用 ----

    fun announceBattery() {
        val info = _state.value.cameraInfo ?: return
        val pct = info.batteryPercent
        val volt = info.batteryVolt
        if (pct == null && volt == null) return
        val value = when {
            pct != null -> "$pct%"
            volt != null -> "%.2fV".format(volt)
            else -> return
        }
        val suffix = if (info.batteryLow) "（残りわずか）" else ""
        _state.update { it.copy(notice = "カメラの電池: $value$suffix") }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun log(message: String) {
        val t = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        android.util.Log.d("KxLive", message)
        val line = "$t $message"
        _state.update { s -> s.copy(logs = (s.logs + line).takeLast(500)) }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(usbReceiver) }
        cancelTimerJobs()
        monitorJob?.cancel()
        monitorJob = null
        camera = null
        scsiBot?.close()
        scsiBot = null
        ptpBot?.close()
        ptpBot = null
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
        private const val BATTERY_LOW_MESSAGE = "カメラの電池残量が少なくなっています。電池を交換してください。"
    }
}
