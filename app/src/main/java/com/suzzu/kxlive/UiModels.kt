package com.suzzu.kxlive

import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

enum class CameraKind { PENTAX_SCSI, PTP, OTHER }

/** AF (半押し) の状態。HUD の表示に使う。 */
enum class FocusState { IDLE, FOCUSING, FOCUSED, NOT_FOCUSED }

data class UsbCandidate(
    val device: UsbDevice,
    val kind: CameraKind,
    val mscInterface: UsbInterface?,
    val mscEpIn: UsbEndpoint?,
    val mscEpOut: UsbEndpoint?,
    val ptpInterface: UsbInterface?,
    val ptpEpIn: UsbEndpoint?,
    val ptpEpOut: UsbEndpoint?,
    val isPentaxVendor: Boolean,
    val isCanonVendor: Boolean,
    val isPtp: Boolean,
) {
    val canTether: Boolean
        get() = when (kind) {
            CameraKind.PENTAX_SCSI -> mscInterface != null && mscEpIn != null && mscEpOut != null
            CameraKind.PTP -> ptpInterface != null && ptpEpIn != null && ptpEpOut != null
            else -> false
        }

    val needsMscForPentax: Boolean
        get() = isPentaxVendor && isPtp && kind != CameraKind.PENTAX_SCSI

    val label: String
        get() = when (kind) {
            CameraKind.PENTAX_SCSI -> "PENTAX カメラ"
            CameraKind.PTP -> when (device.vendorId) {
                CANON_VENDOR_ID ->
                    if (device.productId == CANON_EOS_KISS_DIGITAL_X_PID) "Canon EOS Kiss Digital X"
                    else "Canon カメラ"
                0x04B0 -> "Nikon カメラ"
                0x054C -> "Sony カメラ"
                0x04CB -> "FUJIFILM カメラ"
                0x07B4 -> "Olympus カメラ"
                0x04DA -> "LUMIX カメラ"
                0x04E8 -> "Samsung カメラ"
                0x040A -> "Kodak カメラ"
                0x1A98 -> "Leica カメラ"
                else -> "カメラ"
            }
            else -> if (isPentaxVendor) "PENTAX カメラ (PTP)" else "USB デバイス"
        }

    val detail: String
        get() {
            val bus = if (kind == CameraKind.PTP || needsMscForPentax) "PTP" else "MSC"
            return "$bus · VID %04X PID %04X".format(device.vendorId, device.productId)
        }
}

data class CameraInfo(
    val exposureModeLabel: String,
    val shutterText: String,
    val apertureText: String,
    val isoText: String,
    val batteryVolt: Double?,
    val batteryLow: Boolean,
    val jpegMode: Boolean,
    val bufferCount: Int,
    val batteryPercent: Int? = null,
    val hasExposure: Boolean = true,
    val exposureMode: Int = -1,
    val shutter: Rational? = null,
    val aperture: Rational? = null,
    val isoValue: Int = 0,
    val whiteBalanceMode: Int = -1,
    val whiteBalanceAdjustMg: Int = -1,
    val whiteBalanceAdjustBa: Int = -1,
    val driveMode: Int = -1,
    val lensMinAperture: Rational? = null,
    val lensMaxAperture: Rational? = null,
    val maxShutter: Rational? = null,
    val autoIsoMin: Int = 0,
    val autoIsoMax: Int = 0,
    /** true = 合焦, false = 未合焦, null = このカメラでは合焦状態を取得できない。 */
    val focusDetected: Boolean? = null,
)

data class ImageFrame(
    val id: Long,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val savedName: String?,
    val inGallery: Boolean,
    val byteCount: Int,
    val details: List<PhotoDetail> = emptyList(),
    /** 低解像度のプレビュー表示中 (フル解像度の写真が届くと差し替わる)。 */
    val isPreview: Boolean = false,
)

data class UpdateInfo(
    val updatedAtMs: Long,
    val sizeBytes: Long,
    val downloadUrl: String,
    val htmlUrl: String,
)

data class UiState(
    val candidates: List<UsbCandidate> = emptyList(),
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val permissionPending: Boolean = false,
    val cameraName: String? = null,
    val cameraInfo: CameraInfo? = null,
    val image: ImageFrame? = null,
    val capturing: Boolean = false,
    val downloading: Boolean = false,
    val captureCount: Int = 0,
    /** 連写で取り込んだ枚数（2枚以上のとき画面に表示する）。 */
    val burstCount: Int = 0,
    /** カメラ内に残る連写のバッファを取り込み中。 */
    val burstImporting: Boolean = false,
    val notice: String? = null,
    val logs: List<String> = emptyList(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val updateChecking: Boolean = false,
    val updateAvailable: UpdateInfo? = null,
    val updateDialogOpen: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateProgress: Float? = null,
    val updateReady: Boolean = false,
    val canEditExposure: Boolean = false,
    val exposureApplying: Boolean = false,
    val exposurePresets: List<ExposurePreset> = emptyList(),
    val selfTimerSeconds: Int = 0,
    val countdown: Int? = null,
    val intervalSeconds: Int = 10,
    val intervalCount: Int = 10,
    val intervalRunning: Boolean = false,
    val intervalRemaining: Int = 0,
    val intervalNextIn: Int = 0,
    /** インターバル撮影が最後まで終わった回数 (完了の合図を 1 回だけ出すために使う)。 */
    val intervalFinishedCue: Int = 0,
    /** 電池残量が少なくなった警告の合図を出す回数。 */
    val batteryLowCue: Int = 0,
    /** AF が合焦した合図を出す回数。 */
    val focusLockedCue: Int = 0,
    val canShootControl: Boolean = false,
    val shootControlBusy: Boolean = false,
    val focusState: FocusState = FocusState.IDLE,
    val aeLocked: Boolean = false,
    val canImportPhotos: Boolean = false,
    val cameraPhotos: List<CameraPhoto> = emptyList(),
    val cameraPhotosLoading: Boolean = false,
    val cameraPhotosLoaded: Boolean = false,
    val cameraPhotosDeleting: Boolean = false,
    val cameraImporting: Boolean = false,
    val cameraImportDone: Int = 0,
    val cameraImportTotal: Int = 0,
    val settings: AppSettings = AppSettings(),
)
