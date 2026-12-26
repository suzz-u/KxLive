package com.suzzu.kxlive

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PtpException(val code: Int, message: String) : Exception(message)

data class PtpResult(val code: Int, val params: IntArray, val data: ByteArray?) {
    val isOk: Boolean get() = code == PtpUsbBot.PTP_RC_OK
}

/**
 * PTP (Picture Transfer Protocol) over USB。
 *
 * Canon EOS を USB 接続すると Still Image クラス (PTP) のデバイスになり、
 * bulk IN/OUT エンドポイントに 12 バイトの PTP コンテナを直接乗せて通信する
 * (USB マスストレージの CBW/CSW は使わない)。
 * 参照: libgphoto2 camlibs/ptp2/usb.c
 */
class PtpUsbBot(
    private val connection: UsbDeviceConnection,
    private val epIn: UsbEndpoint,
    private val epOut: UsbEndpoint,
) {
    companion object {
        const val TYPE_COMMAND = 1
        const val TYPE_DATA = 2
        const val TYPE_RESPONSE = 3
        const val TYPE_EVENT = 4
        const val PTP_RC_OK = 0x2001
        const val PTP_RC_SESSION_ALREADY_OPENED = 0x201E
        private const val IO_TIMEOUT_MS = 15000
        private const val CHUNK = 16 * 1024
    }

    private data class Container(val length: Int, val type: Int, val code: Int, val txId: Int, val payload: ByteArray)

    private var transactionId = 0
    private var open = true
    private val packetIn = epIn.maxPacketSize.coerceAtLeast(512)
    private val packetOut = epOut.maxPacketSize.coerceAtLeast(512)
    private var pendingResponse: Container? = null

    fun close() {
        open = false
    }

    @Synchronized
    fun resetTransactionId() {
        transactionId = 0
        pendingResponse = null
    }

    @Synchronized
    fun transact(
        code: Int,
        params: IntArray = IntArray(0),
        dataOut: ByteArray? = null,
        expectDataIn: Boolean = false,
    ): PtpResult {
        ensureOpen()
        val id = transactionId
        transactionId = (transactionId + 1) and 0x0FFFFFFF

        sendContainer(TYPE_COMMAND, code, id, serializeParams(params))
        if (dataOut != null) {
            sendContainer(TYPE_DATA, code, id, dataOut)
        }

        var data: ByteArray? = null
        if (expectDataIn) {
            val c = pendingResponse ?: readContainer()
            pendingResponse = null
            when (c.type) {
                TYPE_DATA -> data = c.payload
                TYPE_RESPONSE -> {
                    // データの代わりにエラーレスポンスが返ってきた
                    pendingResponse = c
                    data = ByteArray(0)
                }
                else -> throw PtpException(0, "PTP データの代わりに不明なコンテナを受信しました (type=${c.type})")
            }
        }

        val resp = pendingResponse ?: readContainer()
        pendingResponse = null
        if (resp.type != TYPE_RESPONSE) {
            throw PtpException(0, "PTP レスポンスが不正です (type=${resp.type})")
        }
        return PtpResult(code = resp.code, params = parseParams(resp.payload), data = data)
    }

    private fun sendContainer(type: Int, code: Int, id: Int, payload: ByteArray) {
        val total = 12 + payload.size
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(total)
            .putShort(type.toShort())
            .putShort(code.toShort())
            .putInt(id)
            .array()
        // ヘッダーと引数は 1 回の USB 転送にまとめて送る。
        // 分けて送ると古い Canon EOS (Kiss Digital X など) が引数を受け取れず 0x201D になる。
        val container = ByteArray(total)
        System.arraycopy(header, 0, container, 0, header.size)
        if (payload.isNotEmpty()) System.arraycopy(payload, 0, container, header.size, payload.size)
        var off = 0
        while (off < total) {
            val n = minOf(CHUNK, total - off)
            writeOut(container, off, n)
            off += n
        }
        if (total % packetOut == 0) {
            // パケット長ちょうどの時は ZLP で転送終了を示す
            connection.bulkTransfer(epOut, ByteArray(0), 0, 1000)
        }
    }

    private fun writeOut(buf: ByteArray, offset: Int, length: Int) {
        val n = connection.bulkTransfer(epOut, buf, offset, length, IO_TIMEOUT_MS)
        if (n != length) throw PtpException(0, "USB 送信に失敗しました ($n/$length bytes)")
    }

    private fun readContainer(): Container {
        val first = ByteArray(packetIn)
        var n = connection.bulkTransfer(epIn, first, 0, packetIn, IO_TIMEOUT_MS)
        if (n == 0) {
            // 直前の転送が残した ZLP を読み飛ばす
            n = connection.bulkTransfer(epIn, first, 0, packetIn, IO_TIMEOUT_MS)
        }
        if (n < 0) throw PtpException(0, "USB 読み取りがタイムアウトしました")
        if (n < 12) throw PtpException(0, "PTP コンテナが短すぎます ($n bytes)")

        val bb = ByteBuffer.wrap(first, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        val length = bb.int
        val type = bb.short.toInt() and 0xFFFF
        val code = bb.short.toInt() and 0xFFFF
        val txId = bb.int

        if (length == -1) { // 0xFFFFFFFF: 長さ不明。ショートパケットまで読み続ける
            val out = ByteArrayOutputStream()
            out.write(first, 12, n - 12)
            var last = n
            while (last >= packetIn) {
                val tmp = ByteArray(CHUNK)
                val m = connection.bulkTransfer(epIn, tmp, 0, CHUNK, IO_TIMEOUT_MS)
                if (m < 0) throw PtpException(0, "PTP データ受信がタイムアウトしました")
                if (m == 0) break
                out.write(tmp, 0, m)
                last = m
            }
            return Container(-1, type, code, txId, out.toByteArray())
        }
        if (length < 12 || length > 128 * 1024 * 1024) {
            throw PtpException(0, "PTP コンテナ長が不正です ($length)")
        }

        val out = ByteArray(length)
        val have = minOf(n, length)
        System.arraycopy(first, 0, out, 0, have)
        var got = have
        var zeroCount = 0
        while (got < length) {
            val want = minOf(length - got, CHUNK)
            val m = connection.bulkTransfer(epIn, out, got, want, IO_TIMEOUT_MS)
            if (m < 0) throw PtpException(0, "PTP 受信がタイムアウトしました ($got/$length bytes)")
            if (m == 0) {
                if (++zeroCount > 5) throw PtpException(0, "PTP 受信が進みません ($got/$length bytes)")
                continue
            }
            zeroCount = 0
            got += m
        }
        val payload = if (length > 12) out.copyOfRange(12, length) else ByteArray(0)
        return Container(length, type, code, txId, payload)
    }

    private fun serializeParams(params: IntArray): ByteArray {
        if (params.isEmpty()) return ByteArray(0)
        val bb = ByteBuffer.allocate(params.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (p in params) bb.putInt(p)
        return bb.array()
    }

    private fun parseParams(payload: ByteArray): IntArray {
        val count = payload.size / 4
        if (count <= 0) return IntArray(0)
        val bb = ByteBuffer.wrap(payload, 0, count * 4).order(ByteOrder.LITTLE_ENDIAN)
        return IntArray(count) { bb.int }
    }

    private fun ensureOpen() {
        if (!open) throw PtpException(0, "USB 接続が閉じています")
    }
}
