package com.suzzu.kxlive

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

const val PENTAX_VENDOR_ID = 0x0A17
const val PENTAX_VENDOR_ID_ALT = 0x0A0C

/** USB マスストレージ (SCSI transparent / Bulk-Only) のインターフェースを探す。 */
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

fun isPtpDevice(device: UsbDevice): Boolean {
    for (i in 0 until device.interfaceCount) {
        val intf = device.getInterface(i)
        if (intf.interfaceClass == 6 && // Still Image
            intf.interfaceSubclass == 1 &&
            intf.interfaceProtocol == 1
        ) {
            return true
        }
    }
    return false
}

fun candidateFor(device: UsbDevice): UsbCandidate {
    val intf = findMassStorageInterface(device)
    val eps = intf?.let { bulkEndpoints(it) }
    return UsbCandidate(
        device = device,
        botInterface = intf,
        epIn = eps?.first,
        epOut = eps?.second,
        isPentaxVendor = device.vendorId == PENTAX_VENDOR_ID || device.vendorId == PENTAX_VENDOR_ID_ALT,
        isPtp = isPtpDevice(device),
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
