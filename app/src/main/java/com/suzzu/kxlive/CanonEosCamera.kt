package com.suzzu.kxlive

import java.io.ByteArrayOutputStream

/**
 * Canon EOS (PTP) カメラ用のテザー実装。
 * EOS Kiss Digital X / EOS 400D / Digital Rebel XTi (USB PID 0x3110) を対象に、
 * Canon EOS 拡張のリモートレリーズとイベント (ObjectAdded / ObjectTransfer) を使う。
 * プロトコルは libgphoto2 camlibs/ptp2 (usb.c / ptp.c / library.c / config.c) を参照。
 */
class CanonEosCamera(
    private val bot: PtpUsbBot,
    private val log: (String) -> Unit,
) : TetherCamera {

    override var name: String = "Canon EOS"
        private set

    private var ops: Set<Int> = emptySet()
    private var sessionOpen = false
    private var lastKeepAlive = 0L
    private val loggedUnknownCodes = mutableSetOf<Int>()
    private val objectQueue = ArrayDeque<PendingObject>()

    private data class PendingObject(
        val handle: Int,
        val storageId: Int,
        val objectFormat: Int,
        val size: Int,
        val name: String,
        val directTransfer: Boolean,
    )

    private data class DeviceInfo(
        val vendorExtId: Int,
        val model: String,
        val ops: Set<Int>,
    )

    private class PtpReader(private val b: ByteArray) {
        private var pos = 0
        fun u16(): Int {
            if (pos + 2 > b.size) throw PtpException(0, "DeviceInfo の解析に失敗しました")
            val v = (b[pos].toInt() and 0xFF) or ((b[pos + 1].toInt() and 0xFF) shl 8)
            pos += 2
            return v
        }
        fun u32(): Int {
            if (pos + 4 > b.size) throw PtpException(0, "DeviceInfo の解析に失敗しました")
            val v = (b[pos].toInt() and 0xFF) or
                ((b[pos + 1].toInt() and 0xFF) shl 8) or
                ((b[pos + 2].toInt() and 0xFF) shl 16) or
                ((b[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        fun u16Set(): Set<Int> {
            val n = u32()
            if (n < 0 || n > 4096) throw PtpException(0, "DeviceInfo の配列長が不正です ($n)")
            val set = HashSet<Int>(n * 2)
            repeat(n) { set.add(u16()) }
            return set
        }
        fun ptpString(): String {
            if (pos + 1 > b.size) return ""
            val len = b[pos].toInt() and 0xFF
            pos += 1
            if (len == 0) return ""
            val bytes = len * 2
            if (pos + bytes > b.size) {
                pos = b.size
                return ""
            }
            val s = String(b, pos, bytes, Charsets.UTF_16LE).trimEnd('\u0000')
            pos += bytes
            return s
        }
    }

    companion object {
        private const val VENDOR_CANON = 0x0000000B
        private const val OC_GET_DEVICE_INFO = 0x1001
        private const val OC_OPEN_SESSION = 0x1002
        private const val OC_CLOSE_SESSION = 0x1003
        private const val OC_GET_OBJECT = 0x1009
        private const val OC_GET_PARTIAL_OBJECT = 0x101B

        private const val EOS_GET_PARTIAL_OBJECT = 0x9107
        private const val EOS_REMOTE_RELEASE = 0x910F
        private const val EOS_SET_REMOTE_MODE = 0x9114
        private const val EOS_SET_EVENT_MODE = 0x9115
        private const val EOS_GET_EVENT = 0x9116
        private const val EOS_TRANSFER_COMPLETE = 0x9117
        private const val EOS_KEEP_DEVICE_ON = 0x911D
        private const val EOS_REMOTE_RELEASE_ON = 0x9128
        private const val EOS_REMOTE_RELEASE_OFF = 0x9129

        private const val EC_OBJECT_ADDED_EX = 0xC181
        private const val EC_OBJECT_REMOVED = 0xC182
        private const val EC_REQUEST_OBJECT_TRANSFER = 0xC186
        private const val EC_CAMERA_STATUS_CHANGED = 0xC18B
        private const val EC_OBJECT_ADDED_EX64 = 0xC1A7
        private const val EC_REQUEST_OBJECT_TRANSFER64 = 0xC1A9

        private const val OFC_ASSOCIATION = 0x3001
        private const val OFC_CANON_CRW = 0xB101
        private const val OFC_CANON_CRW3 = 0xB103
        private const val OFC_CANON_CR3 = 0xB108

        private const val KEEP_ALIVE_MS = 20_000L
        private const val DOWNLOAD_CHUNK = 1024 * 1024
        private const val MAX_DOWNLOAD = 64 * 1024 * 1024
    }

    override fun open(): CameraInfo? {
        bot.resetTransactionId()
        var r = bot.transact(OC_OPEN_SESSION, intArrayOf(1))
        if (r.code == PtpUsbBot.PTP_RC_SESSION_ALREADY_OPENED) {
            log("PTP セッションが開いたままだったので開き直します")
            runCatching { bot.transact(OC_CLOSE_SESSION) }
            bot.resetTransactionId()
            r = bot.transact(OC_OPEN_SESSION, intArrayOf(1))
        }
        if (!r.isOk) throw PtpException(r.code, "PTP OpenSession に失敗しました (0x%04X)".format(r.code))
        sessionOpen = true

        val di = getDeviceInfo()
        name = di.model.ifBlank { "Canon EOS" }
        ops = di.ops
        log("PTP DeviceInfo: model=\"%s\" vendorExt=0x%X ops=%d".format(name, di.vendorExtId, ops.size))
        if (di.vendorExtId != VENDOR_CANON) {
            log("注意: Canon 以外の PTP カメラです (vendorExt=0x%X)".format(di.vendorExtId))
        }

        prepareEos()
        return null
    }

    override fun close() {
        if (sessionOpen) {
            runCatching { bot.transact(OC_CLOSE_SESSION) }
            sessionOpen = false
        }
    }

    override fun capture() {
        if (!sessionOpen) throw PtpException(0, "カメラに接続されていません")
        // 古いイベントを片付けてからレリーズする (残っているとビジーになることがある)
        runCatching { drainEvents() }

        if (ops.contains(EOS_REMOTE_RELEASE_ON)) {
            // 新しい EOS: 半押し → 全押し → 解放
            val half = bot.transact(EOS_REMOTE_RELEASE_ON, intArrayOf(1, 0))
            if (!half.isOk) log("半押しエラー (0x%04X)".format(half.code))
            Thread.sleep(250)
            runCatching { drainEvents() }
            val full = bot.transact(EOS_REMOTE_RELEASE_ON, intArrayOf(2, 0))
            if (!full.isOk) throw PtpException(full.code, "シャッターに失敗しました (0x%04X)".format(full.code))
            runCatching { bot.transact(EOS_REMOTE_RELEASE_OFF, intArrayOf(2)) }
            runCatching { bot.transact(EOS_REMOTE_RELEASE_OFF, intArrayOf(1)) }
        } else if (ops.contains(EOS_REMOTE_RELEASE)) {
            // EOS 400D / Kiss Digital X 方式
            val r = bot.transact(EOS_REMOTE_RELEASE)
            if (!r.isOk) throw PtpException(r.code, "シャッターに失敗しました (0x%04X)".format(r.code))
            val result = r.params.firstOrNull() ?: 0
            if (result != 0) {
                val reason = when (result) {
                    1 -> "ピントが合いませんでした"
                    3 -> "ミラーアップ中です"
                    7 -> "カードの空き容量がありません"
                    8 -> "カードが書き込み禁止です"
                    else -> "エラー ($result)"
                }
                throw PtpException(0, "シャッターを切れませんでした: $reason")
            }
        } else {
            throw PtpException(0, "このカメラはリモートシャッターに対応していないようです")
        }
        log("リモートシャッターを切りました")
    }

    override fun poll(onBusy: (Boolean) -> Unit): PollResult {
        val now = System.currentTimeMillis()
        if (now - lastKeepAlive > KEEP_ALIVE_MS) {
            lastKeepAlive = now
            if (ops.contains(EOS_KEEP_DEVICE_ON)) {
                runCatching { bot.transact(EOS_KEEP_DEVICE_ON) }
            }
        }

        drainEvents()
        val obj = objectQueue.removeFirstOrNull() ?: return PollResult()
        log("新しい写真: handle=0x%X format=0x%04X size=%d name=%s".format(
            obj.handle, obj.objectFormat, obj.size, obj.name
        ))
        onBusy(true)
        try {
            val bytes = downloadObject(obj)
            if (obj.directTransfer && ops.contains(EOS_TRANSFER_COMPLETE)) {
                runCatching { bot.transact(EOS_TRANSFER_COMPLETE, intArrayOf(obj.handle)) }
            }
            return PollResult(jpeg = bytes, captureFinished = true)
        } catch (e: Exception) {
            log("Canon 画像取得失敗: ${e.message}")
            return PollResult(
                notice = "画像の取り込みに失敗しました: ${e.message ?: e.javaClass.simpleName}",
                captureFinished = true,
            )
        } finally {
            onBusy(false)
        }
    }

    // ---- 初期化 ----

    private fun getDeviceInfo(): DeviceInfo {
        val r = bot.transact(OC_GET_DEVICE_INFO, expectDataIn = true)
        val data = r.data
        if (!r.isOk || data == null || data.size < 16) {
            throw PtpException(r.code, "GetDeviceInfo に失敗しました (0x%04X)".format(r.code))
        }
        val reader = PtpReader(data)
        reader.u16() // StandardVersion
        val vendorExt = reader.u32()
        reader.u16() // VendorExtensionVersion
        reader.ptpString() // VendorExtensionDesc
        reader.u16() // FunctionalMode
        val operations = reader.u16Set()
        reader.u16Set() // EventsSupported
        reader.u16Set() // DevicePropertiesSupported
        reader.u16Set() // CaptureFormats
        reader.u16Set() // ImageFormats
        val manufacturer = runCatching { reader.ptpString() }.getOrDefault("")
        val model = runCatching { reader.ptpString() }.getOrDefault("")
        if (manufacturer.isNotBlank()) log("PTP Manufacturer: $manufacturer")
        return DeviceInfo(vendorExt, model, operations)
    }

    private fun prepareEos() {
        if (ops.contains(EOS_SET_REMOTE_MODE)) {
            val r = bot.transact(EOS_SET_REMOTE_MODE, intArrayOf(1))
            if (!r.isOk) log("EOS SetRemoteMode 失敗 (0x%04X)".format(r.code))
        } else {
            log("EOS SetRemoteMode 非対応")
        }
        if (ops.contains(EOS_SET_EVENT_MODE)) {
            val r = bot.transact(EOS_SET_EVENT_MODE, intArrayOf(1))
            if (!r.isOk) log("EOS SetEventMode 失敗 (0x%04X)".format(r.code))
        } else {
            log("EOS SetEventMode 非対応")
        }
        if (!ops.contains(EOS_REMOTE_RELEASE) && !ops.contains(EOS_REMOTE_RELEASE_ON)) {
            log("注意: EOS リモートレリーズに対応していないカメラのようです")
        }
        runCatching {
            drainEvents()
            objectQueue.clear() // 接続前からあるイベントは無視する
        }.onFailure { log("初期 EOS イベント取得失敗: ${it.message}") }
        lastKeepAlive = System.currentTimeMillis()
    }

    // ---- EOS イベント ----

    private fun drainEvents() {
        if (!ops.contains(EOS_GET_EVENT)) return
        var rounds = 0
        while (rounds < 8) {
            rounds++
            val r = bot.transact(EOS_GET_EVENT, expectDataIn = true)
            if (!r.isOk) throw PtpException(r.code, "EOS GetEvent に失敗しました (0x%04X)".format(r.code))
            val data = r.data ?: ByteArray(0)
            if (data.size < 8) return
            val count = parseEosEvents(data)
            if (count == 0) return
        }
    }

    private fun parseEosEvents(data: ByteArray): Int {
        var pos = 0
        var count = 0
        while (pos + 8 <= data.size) {
            val size = le32(data, pos)
            val code = le32(data, pos + 4)
            if (size == 8 && code == 0) break
            if (size < 8 || pos + size > data.size) break
            count++
            when (code) {
                EC_OBJECT_ADDED_EX, EC_OBJECT_ADDED_EX64 -> {
                    if (size >= 0x1e) {
                        val handle = le32(data, pos + 0x08)
                        val storage = le32(data, pos + 0x0c)
                        val ofc = le16(data, pos + 0x10)
                        val objSize = le32(data, pos + 0x1c)
                        val nameOff = if (code == EC_OBJECT_ADDED_EX64) 0x2c else 0x28
                        val fname = if (size > nameOff) cString(data, pos + nameOff, pos + size) else ""
                        logEosEventOnce(code, "ObjectAdded: handle=0x%X storage=0x%X ofc=0x%04X size=%d name=%s".format(
                            handle, storage, ofc, objSize, fname
                        ))
                        if (ofc != OFC_ASSOCIATION) queueObject(handle, storage, ofc, objSize, fname, direct = false)
                    }
                }
                EC_REQUEST_OBJECT_TRANSFER, EC_REQUEST_OBJECT_TRANSFER64 -> {
                    if (size >= 0x20) {
                        val handle = le32(data, pos + 0x08)
                        val ofc = le16(data, pos + 0x0c)
                        val objSize = le32(data, pos + 0x14)
                        val fname = if (size > 0x1c) cString(data, pos + 0x1c, pos + size) else ""
                        logEosEventOnce(code, "ObjectTransfer: handle=0x%X ofc=0x%04X size=%d name=%s".format(
                            handle, ofc, objSize, fname
                        ))
                        queueObject(handle, 0, ofc, objSize, fname, direct = true)
                    }
                }
                EC_CAMERA_STATUS_CHANGED -> {
                    if (size >= 12) {
                        val status = le32(data, pos + 8)
                        logEosEventOnce(code, "CameraStatus=$status")
                    }
                }
                EC_OBJECT_REMOVED -> {
                    if (size >= 12) {
                        val handle = le32(data, pos + 8)
                        logEosEventOnce(code, "ObjectRemoved: handle=0x%X".format(handle))
                    }
                }
                else -> {
                    if (code != 0 && loggedUnknownCodes.add(code)) {
                        log("EOS event 0x%04X (size=%d)".format(code, size))
                    }
                }
            }
            pos += size
        }
        return count
    }

    private fun queueObject(handle: Int, storageId: Int, ofc: Int, size: Int, name: String, direct: Boolean) {
        if (ofc == OFC_CANON_CRW || ofc == OFC_CANON_CRW3 || ofc == OFC_CANON_CR3) {
            val label = if (name.isNotEmpty()) name else "handle=0x%X".format(handle)
            log("RAW 写真のため表示はスキップします ($label)")
            return
        }
        objectQueue.addLast(PendingObject(handle, storageId, ofc, size, name, direct))
    }

    private fun logEosEventOnce(code: Int, message: String) {
        if (loggedUnknownCodes.add(code)) log("EOS $message")
    }

    // ---- 画像の取得 ----

    private fun downloadObject(obj: PendingObject): ByteArray {
        if (!obj.directTransfer) {
            val r = bot.transact(OC_GET_OBJECT, intArrayOf(obj.handle), expectDataIn = true)
            val data = r.data
            if (r.isOk && data != null && data.isNotEmpty()) return data
            log("GetObject 失敗 (0x%04X) — GetPartialObject を試します".format(r.code))
            if (ops.contains(OC_GET_PARTIAL_OBJECT) && obj.size > 0) {
                return getPartialChunks(obj.handle, obj.size, OC_GET_PARTIAL_OBJECT)
            }
            throw PtpException(r.code, "画像の取得に失敗しました (0x%04X)".format(r.code))
        }

        // カメラのメモリ (SDRAM) から直接転送される写真
        return when {
            ops.contains(OC_GET_PARTIAL_OBJECT) -> getPartialChunks(obj.handle, obj.size, OC_GET_PARTIAL_OBJECT)
            ops.contains(EOS_GET_PARTIAL_OBJECT) -> getEosPartialChunks(obj.handle, obj.size)
            else -> throw PtpException(0, "このカメラから画像を取り出す方法がありません")
        }
    }

    private fun getPartialChunks(handle: Int, size: Int, opcode: Int): ByteArray {
        if (size <= 0 || size > MAX_DOWNLOAD) throw PtpException(0, "画像サイズが不正です ($size)")
        val out = ByteArrayOutputStream(size)
        var offset = 0
        while (offset < size) {
            val len = minOf(DOWNLOAD_CHUNK, size - offset)
            val r = bot.transact(opcode, intArrayOf(handle, offset, len), expectDataIn = true)
            if (!r.isOk) throw PtpException(r.code, "画像データ取得に失敗しました (0x%04X)".format(r.code))
            val chunk = r.data ?: ByteArray(0)
            if (chunk.isEmpty()) break
            out.write(chunk)
            offset += chunk.size
        }
        return out.toByteArray()
    }

    private fun getEosPartialChunks(handle: Int, size: Int): ByteArray {
        if (size <= 0 || size > MAX_DOWNLOAD) throw PtpException(0, "画像サイズが不正です ($size)")
        val out = ByteArrayOutputStream(size)
        var offset = 0
        while (offset < size) {
            val len = minOf(DOWNLOAD_CHUNK, size - offset)
            val r = bot.transact(EOS_GET_PARTIAL_OBJECT, intArrayOf(handle, offset, len), expectDataIn = true)
            if (!r.isOk) throw PtpException(r.code, "画像データ取得に失敗しました (0x%04X)".format(r.code))
            val chunk = r.data ?: ByteArray(0)
            if (chunk.isEmpty()) break
            out.write(chunk)
            offset += chunk.size
        }
        return out.toByteArray()
    }

    // ---- バイト列ユーティリティ ----

    private fun le16(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 2 > b.size) return 0
        return (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    }

    private fun le32(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)
    }

    private fun cString(b: ByteArray, start: Int, end: Int): String {
        val limit = minOf(end, b.size)
        var i = start
        while (i < limit && b[i].toInt() != 0) i++
        if (i <= start) return ""
        return String(b, start, i - start, Charsets.ISO_8859_1)
    }
}
