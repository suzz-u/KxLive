package com.suzzu.kxlive

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

const val PENTAX_VENDOR_ID = 0x0A17
const val PENTAX_VENDOR_ID_ALT = 0x0A0C
const val CANON_VENDOR_ID = 0x04A9
const val CANON_EOS_KISS_DIGITAL_X_PID = 0x3110
const val NIKON_VENDOR_ID = 0x04B0
const val SONY_VENDOR_ID = 0x054C
const val FUJIFILM_VENDOR_ID = 0x04CB
const val OLYMPUS_VENDOR_ID = 0x07B4
const val PANASONIC_VENDOR_ID = 0x04DA
const val SAMSUNG_VENDOR_ID = 0x04E8
const val KODAK_VENDOR_ID = 0x040A
const val LEICA_VENDOR_ID = 0x1A98

private val PTP_CAMERA_VENDORS = setOf(
    CANON_VENDOR_ID, NIKON_VENDOR_ID, SONY_VENDOR_ID, FUJIFILM_VENDOR_ID, OLYMPUS_VENDOR_ID,
    PANASONIC_VENDOR_ID, SAMSUNG_VENDOR_ID, KODAK_VENDOR_ID, LEICA_VENDOR_ID,
)

fun bulkEndpoints(intf: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
    var epIn: UsbEndpoint? = null
    var epOut: UsbEndpoint? = null
    for (i in 0 until intf.endpointCount) {
        val ep = intf.getEndpoint(i)
        if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
        if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
    }
    return if (epIn != null && epOut != null) epIn to epOut else null
}

/** USB マスストレージ (SCSI transparent / Bulk-Only) のインターフェースを探す（PENTAX K-x 用）。 */
fun findMassStorageInterface(device: UsbDevice): UsbInterface? {
    for (i in 0 until device.interfaceCount) {
        val intf = device.getInterface(i)
        if (intf.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE &&
            intf.interfaceSubclass == 6 && // SCSI transparent command set
            intf.interfaceProtocol == 0x50 && // Bulk-Only Transport
            bulkEndpoints(intf) != null
        ) {
            return intf
        }
    }
    for (i in 0 until device.interfaceCount) {
        val intf = device.getInterface(i)
        if (intf.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE && bulkEndpoints(intf) != null) {
            return intf
        }
    }
    // ベンダ独自クラスでマスストレージを話すカメラ向けの最終フォールバック
    // (PTP の bulk インターフェースは除く)
    for (i in 0 until device.interfaceCount) {
        val intf = device.getInterface(i)
        if (intf.interfaceClass != 6 && bulkEndpoints(intf) != null) {
            return intf
        }
    }
    return null
}

/** Still Image / PTP インターフェース (class 6, subclass 1, protocol 1) を探す（Canon EOS 用）。 */
fun findPtpInterface(device: UsbDevice): UsbInterface? {
    for (i in 0 until device.interfaceCount) {
        val intf = device.getInterface(i)
        if (intf.interfaceClass == 6 &&
            intf.interfaceSubclass == 1 &&
            intf.interfaceProtocol == 1 &&
            bulkEndpoints(intf) != null
        ) {
            return intf
        }
    }
    return null
}

fun isPtpDevice(device: UsbDevice): Boolean = findPtpInterface(device) != null

fun candidateFor(device: UsbDevice): UsbCandidate {
    val pentax = device.vendorId == PENTAX_VENDOR_ID || device.vendorId == PENTAX_VENDOR_ID_ALT
    val canon = device.vendorId == CANON_VENDOR_ID
    val msc = findMassStorageInterface(device)
    val mscEps = msc?.let { bulkEndpoints(it) }
    val ptp = findPtpInterface(device)
    val ptpEps = ptp?.let { bulkEndpoints(it) }
    val kind = when {
        pentax && msc != null && mscEps != null -> CameraKind.PENTAX_SCSI
        !pentax && ptp != null && ptpEps != null && device.vendorId in PTP_CAMERA_VENDORS -> CameraKind.PTP
        else -> CameraKind.OTHER
    }
    return UsbCandidate(
        device = device,
        kind = kind,
        mscInterface = msc,
        mscEpIn = mscEps?.first,
        mscEpOut = mscEps?.second,
        ptpInterface = ptp,
        ptpEpIn = ptpEps?.first,
        ptpEpOut = ptpEps?.second,
        isPentaxVendor = pentax,
        isCanonVendor = canon,
        isPtp = ptp != null,
    )
}

/** 標準の SCSI INQUIRY でベンダー名・製品名を読む（PENTAX かどうかの確認用）。 */
fun inquiry(bot: ScsiBot): Pair<String, String> {
    val cdb = byteArrayOf(0x12, 0x00, 0x00, 0x00, 0x24, 0x00)
    val data = bot.read(cdb, 36)
    if (data.size < 36) throw ScsiException("INQUIRY 応答が短すぎます (${data.size} bytes)")
    val vendor = String(data, 8, 8, Charsets.US_ASCII).trim()
    val product = String(data, 16, 16, Charsets.US_ASCII).trim()
    return vendor to product
}
