package com.suzzu.kxlive

import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

enum class CameraKind { PENTAX_KX, CANON_EOS, OTHER }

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
            CameraKind.PENTAX_KX -> mscInterface != null && mscEpIn != null && mscEpOut != null
            CameraKind.CANON_EOS -> ptpInterface != null && ptpEpIn != null && ptpEpOut != null
            else -> false
        }

    val needsMscForPentax: Boolean
        get() = isPentaxVendor && isPtp && kind != CameraKind.PENTAX_KX

    val label: String
        get() = when (kind) {
            CameraKind.PENTAX_KX -> "PENTAX K-x"
            CameraKind.CANON_EOS ->
                if (device.productId == CANON_EOS_KISS_DIGITAL_X_PID) "Canon EOS Kiss Digital X"
                else "Canon EOS カメラ"
            else -> if (isPentaxVendor) "PENTAX カメラ (PTP)" else "USB デバイス"
        }

    val detail: String
        get() {
            val bus = if (kind == CameraKind.CANON_EOS || needsMscForPentax) "PTP" else "MSC"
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
)

data class ImageFrame(
    val id: Long,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val savedName: String?,
    val inGallery: Boolean,
    val byteCount: Int,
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
    val notice: String? = null,
    val logs: List<String> = emptyList(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val updateChecking: Boolean = false,
    val updateAvailable: UpdateInfo? = null,
    val updateDialogOpen: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateProgress: Float? = null,
    val updateReady: Boolean = false,
)
