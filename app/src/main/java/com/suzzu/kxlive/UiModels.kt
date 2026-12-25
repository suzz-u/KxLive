package com.suzzu.kxlive

import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

data class UsbCandidate(
    val device: UsbDevice,
    val botInterface: UsbInterface?,
    val epIn: UsbEndpoint?,
    val epOut: UsbEndpoint?,
    val isPentaxVendor: Boolean,
    val isPtp: Boolean,
) {
    val canTether: Boolean get() = botInterface != null && epIn != null && epOut != null
    val label: String
        get() = if (isPentaxVendor) "PENTAX" else "USB マスストレージ"
    val detail: String
        get() = "VID %04X · PID %04X".format(device.vendorId, device.productId)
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
)
