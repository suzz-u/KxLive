package com.suzzu.kxlive

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ScsiException(message: String) : Exception(message)

/**
 * USB Mass Storage Bulk-Only Transport (BOT) の上で SCSI コマンドを送る。
 *
 * PENTAX K-x はカメラ側の [USB接続] を MSC にすると USB マスストレージとして見え、
 * ベンダ独自の SCSI コマンド (opcode 0xF0) で制御できる。
 * プロトコルは pkTriggerCord (pslr_scsi_linux.c / pentax_scsi_protocol.md) を参照。
 */
class ScsiBot(
    private val connection: UsbDeviceConnection,
    private val epIn: UsbEndpoint,
    private val epOut: UsbEndpoint,
) {
    private var tag = 0
    private var open = true

    private companion object {
        const val CBW_SIGNATURE = 0x43425355 // "USBC"
        const val CSW_SIGNATURE = 0x53425355.toInt() // "USBS"
        const val IO_TIMEOUT_MS = 8000
        const val MAX_CHUNK = 16 * 1024
    }

    fun close() {
        open = false
    }

    /** ホスト→デバイスのデータ転送を伴う SCSI コマンド。data が null ならデータステージなし。 */
    @Synchronized
    fun write(cdb: ByteArray, data: ByteArray?): Int {
        ensureOpen()
        val t = nextTag()
        val len = data?.size ?: 0
        sendCbw(t, len, hostToDevice = true, cdb = cdb)
        if (data != null && len > 0) {
            val sent = connection.bulkTransfer(epOut, data, len, IO_TIMEOUT_MS)
            if (sent != len) throw ScsiException("データ送信に失敗しました ($sent/$len bytes)")
            // パケット境界ちょうどの時は ZLP でアウト転送を終える機種がある
            if (len % epOut.maxPacketSize.coerceAtLeast(1) == 0) {
                runCatching { connection.bulkTransfer(epOut, ByteArray(0), 0, 1000) }
            }
        }
        return readCsw(t)
    }

    /** デバイス→ホストのデータ転送を伴う SCSI コマンド。受信できたデータを返す。 */
    @Synchronized
    fun read(cdb: ByteArray, length: Int): ByteArray {
        ensureOpen()
        val t = nextTag()
        sendCbw(t, length, hostToDevice = false, cdb = cdb)
        val buf = ByteArray(length)
        val got = readDataStage(buf, length)
        readCsw(t)
        return if (got == length) buf else buf.copyOf(got.coerceIn(0, length))
    }

    private fun readDataStage(buf: ByteArray, length: Int): Int {
        var got = 0
        while (got < length) {
            val want = minOf(length - got, MAX_CHUNK)
            val n = connection.bulkTransfer(epIn, buf, got, want, IO_TIMEOUT_MS)
            if (n < 0) throw ScsiException("USB 読み取りがタイムアウトしました ($got/$length bytes)")
            got += n
            if (n < want) break // ショートパケット = このデータステージの終わり
        }
        return got
    }

    private fun sendCbw(tag: Int, dataLen: Int, hostToDevice: Boolean, cdb: ByteArray) {
        val cbw = ByteArray(31)
        val bb = ByteBuffer.wrap(cbw).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(CBW_SIGNATURE)
        bb.putInt(tag)
        bb.putInt(dataLen)
        bb.put(if (hostToDevice) 0x00 else 0x80.toByte())
        bb.put(0) // LUN 0
        bb.put(cdb.size.toByte())
        System.arraycopy(cdb, 0, cbw, 15, minOf(cdb.size, 16))
        val sent = connection.bulkTransfer(epOut, cbw, cbw.size, IO_TIMEOUT_MS)
        if (sent != cbw.size) throw ScsiException("CBW の送信に失敗しました ($sent bytes)")
    }

    private fun readCsw(tag: Int): Int {
        val csw = ByteArray(13)
        var got = 0
        var zeroRetries = 0
        while (got < 13) {
            val n = connection.bulkTransfer(epIn, csw, got, 13 - got, IO_TIMEOUT_MS)
            if (n < 0) throw ScsiException("CSW の受信がタイムアウトしました ($got/13 bytes)")
            if (n == 0) {
                if (++zeroRetries > 3) throw ScsiException("CSW を受信できませんでした")
                continue
            }
            got += n
        }
        val bb = ByteBuffer.wrap(csw).order(ByteOrder.LITTLE_ENDIAN)
        val signature = bb.int
        val cswTag = bb.int
        val residue = bb.int
        val status = bb.get().toInt() and 0xFF
        if (signature != CSW_SIGNATURE) {
            throw ScsiException("CSW シグネチャが不正です (0x%08X)".format(signature))
        }
        if (cswTag != tag) {
            // 通常は一致する。一致しなくてもステータス自体は使えるので続行。
        }
        if (status != 0) {
            throw ScsiException("SCSI コマンドが失敗しました (status=$status, residue=$residue)")
        }
        return residue
    }

    private fun nextTag(): Int {
        tag += 1
        if (tag == 0) tag = 1
        return tag
    }

    private fun ensureOpen() {
        if (!open) throw ScsiException("USB 接続が閉じています")
    }
}
