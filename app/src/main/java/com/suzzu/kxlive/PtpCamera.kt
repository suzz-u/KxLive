package com.suzzu.kxlive

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * PTP カメラ用のテザー実装。
 *
 * - Canon EOS (EOS 拡張のリモートレリーズ・イベント) は EOS 専用フロー
 * - それ以外の PTP カメラ (Canon PowerShot / Nikon / Sony / FUJIFILM / Olympus / LUMIX など) は
 *   汎用フロー: ストレージのオブジェクト一覧をポーリングして新しい写真を取り込み、
 *   リモートシャッターは標準 InitiateCapture や各社コマンドを順に試す
 *
 * プロトコルは libgphoto2 camlibs/ptp2 (usb.c / ptp.c / library.c / config.c / ptp-pack.c) を参照。
 */
class PtpCamera(
    private val bot: PtpUsbBot,
    private val usbVendorId: Int,
    private val log: (String) -> Unit,
) : TetherCamera, CameraImport {

    override var name: String = "USB カメラ"
        private set

    private var vendorExtId = 0
    private var manufacturer = ""
    private var vendor = 0
    private var ops: Set<Int> = emptySet()
    private var sessionOpen = false
    private var isEos = false

    private val objectQueue = ArrayDeque<PendingObject>()
    private val loggedCodes = mutableSetOf<Int>()

    // EOS 用
    private var lastKeepAlive = 0L

    // 汎用 PTP 用
    private val storages = mutableListOf<Int>()
    private val knownHandles = HashMap<Int, MutableSet<Int>>()
    private var baselineReady = false
    private var lastScan = 0L
    private var scanErrorLogged = false
    private var batteryPercent: Int? = null
    private var lastBatteryAt = 0L

    private data class PendingObject(
        val handle: Int,
        val storageId: Int,
        val objectFormat: Int,
        val size: Int,
        val name: String,
        val directTransfer: Boolean,
    )

    private data class PtpObjectInfo(
        val handle: Int,
        val objectFormat: Int,
        val size: Int,
        val name: String,
    )

    private data class DeviceInfo(
        val vendorExtId: Int,
        val manufacturer: String,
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
        private const val VENDOR_NIKON = 0x0000000A
        private const val VENDOR_PENTAX = 0x0000000D
        private const val VENDOR_FUJI = 0x0000000E
        private const val VENDOR_SONY = 0x00000011
        private const val VENDOR_SAMSUNG = 0x0000001A
        private const val VENDOR_PANASONIC = 0x0000001C

        private const val OC_GET_DEVICE_INFO = 0x1001
        private const val OC_OPEN_SESSION = 0x1002
        private const val OC_CLOSE_SESSION = 0x1003
        private const val OC_GET_STORAGE_IDS = 0x1004
        private const val OC_GET_OBJECT_HANDLES = 0x1007
        private const val OC_GET_OBJECT_INFO = 0x1008
        private const val OC_GET_OBJECT = 0x1009
        private const val OC_GET_THUMB = 0x100A
        private const val OC_DELETE_OBJECT = 0x100B
        private const val OC_GET_PARTIAL_OBJECT = 0x101B
        private const val OC_INITIATE_CAPTURE = 0x101C
        private const val OC_GET_DEVICE_PROP_VALUE = 0x1015
        private const val DPC_BATTERY_LEVEL = 0x5001

        private const val OC_CANON_INITIATE_CAPTURE_IN_MEMORY = 0x901A
        private const val OC_PANASONIC_INITIATE_CAPTURE = 0x9404
        private const val OC_OLYMPUS_OMD_CAPTURE = 0x9481
        private const val OC_NIKON_INITIATE_CAPTURE_REC_IN_MEDIA = 0x9207
        private const val OC_SONY_SDIO_CONTROL_DEVICE = 0x9207
        private const val DPC_SONY_SHUTTER_HALF = 0xD2C1
        private const val DPC_SONY_SHUTTER_FULL = 0xD2C2

        private const val EOS_GET_PARTIAL_OBJECT = 0x9107
        private const val EOS_DELETE_OBJECT = 0x9105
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
        private const val OFC_DEFINED = 0x3800
        private const val OFC_EXIF_JPEG = 0x3801
        private const val OFC_CANON_CRW = 0xB101
        private const val OFC_CANON_CRW3 = 0xB103
        private const val OFC_CANON_CR3 = 0xB108

        private const val ALL_STORAGES = -1 // 0xFFFFFFFF
        private const val KEEP_ALIVE_MS = 20_000L
        private const val DOWNLOAD_CHUNK = 1024 * 1024
        private const val MAX_DOWNLOAD = 64 * 1024 * 1024
        private const val GENERIC_SCAN_INTERVAL_MS = 450L
        private const val BATTERY_POLL_MS = 20_000L
        private const val PTP_RC_DEVICE_BUSY = 0x2019
        private const val PTP_RC_PARAMETER_NOT_SUPPORTED = 0x2006
        private const val PTP_RC_INVALID_PARAMETER = 0x201D
    }

    override fun open(): CameraInfo? {
        bot.resetTransactionId()
        var r = bot.transact(OC_OPEN_SESSION, intArrayOf(1))
        if (r.code == PtpUsbBot.PTP_RC_SESSION_ALREADY_OPENED || r.code == PTP_RC_INVALID_PARAMETER) {
            if (r.code == PtpUsbBot.PTP_RC_SESSION_ALREADY_OPENED) {
                log("PTP セッションが開いたままだったので開き直します")
            } else {
                log("PTP OpenSession エラー (0x%04X) のため開き直します".format(r.code))
            }
            runCatching { bot.transact(OC_CLOSE_SESSION) }
            bot.resetTransactionId()
            r = bot.transact(OC_OPEN_SESSION, intArrayOf(1))
        }
        if (!r.isOk) throw PtpException(r.code, "PTP OpenSession に失敗しました (0x%04X)".format(r.code))
        sessionOpen = true

        val di = getDeviceInfo()
        vendorExtId = di.vendorExtId
        manufacturer = di.manufacturer
        ops = di.ops
        vendor = resolveVendor()
        name = di.model.ifBlank { di.manufacturer.ifBlank { "USB カメラ" } }

        isEos = vendor == VENDOR_CANON &&
            ops.contains(EOS_GET_EVENT) &&
            (ops.contains(EOS_REMOTE_RELEASE) || ops.contains(EOS_REMOTE_RELEASE_ON))

        log("PTP DeviceInfo: model=\"%s\" manufacturer=\"%s\" vendorExt=0x%X ops=%d → %s".format(
            di.model, di.manufacturer, vendorExtId, ops.size,
            if (isEos) "Canon EOS モード" else "汎用 PTP モード"
        ))
        if (di.vendorExtId != 0 && manufacturer.isNotBlank()) {
            log("PTP Vendor: $manufacturer")
        }

        if (isEos) prepareEos() else prepareGeneric()
        updateBattery(force = true)
        return batteryInfo()
    }

    override fun close() {
        if (sessionOpen) {
            runCatching { bot.transact(OC_CLOSE_SESSION) }
            sessionOpen = false
        }
    }

    private fun resolveVendor(): Int = when {
        vendorExtId == VENDOR_CANON || vendorExtId == VENDOR_NIKON || vendorExtId == VENDOR_SONY ||
            vendorExtId == VENDOR_PANASONIC || vendorExtId == VENDOR_FUJI || vendorExtId == VENDOR_PENTAX ||
            vendorExtId == VENDOR_SAMSUNG -> vendorExtId
        usbVendorId == CANON_VENDOR_ID -> VENDOR_CANON
        usbVendorId == 0x04B0 -> VENDOR_NIKON
        usbVendorId == 0x054C -> VENDOR_SONY
        usbVendorId == 0x04DA -> VENDOR_PANASONIC
        usbVendorId == 0x04CB -> VENDOR_FUJI
        usbVendorId == PENTAX_VENDOR_ID || usbVendorId == PENTAX_VENDOR_ID_ALT -> VENDOR_PENTAX
        usbVendorId == 0x04E8 -> VENDOR_SAMSUNG
        else -> vendorExtId
    }

    // ---- 初期化: 共通 ----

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
        val maker = runCatching { reader.ptpString() }.getOrDefault("")
        val model = runCatching { reader.ptpString() }.getOrDefault("")
        return DeviceInfo(vendorExt, maker, model, operations)
    }

    // ---- 汎用 PTP モード ----

    private fun remoteCaptureKinds(): List<String> {
        val list = mutableListOf<String>()
        if (ops.contains(OC_INITIATE_CAPTURE)) list.add("InitiateCapture")
        if (vendor == VENDOR_CANON && ops.contains(OC_CANON_INITIATE_CAPTURE_IN_MEMORY)) list.add("Canon PowerShot")
        if (vendor == VENDOR_PANASONIC && ops.contains(OC_PANASONIC_INITIATE_CAPTURE)) list.add("Panasonic")
        if (ops.contains(OC_OLYMPUS_OMD_CAPTURE)) list.add("Olympus OMD")
        if (vendor == VENDOR_NIKON && ops.contains(OC_NIKON_INITIATE_CAPTURE_REC_IN_MEDIA)) list.add("Nikon")
        if (vendor == VENDOR_SONY && ops.contains(OC_SONY_SDIO_CONTROL_DEVICE)) list.add("Sony SDIO")
        return list
    }

    private fun prepareGeneric() {
        val remote = remoteCaptureKinds()
        if (remote.isEmpty()) {
            log("このカメラはリモートシャッター未対応のようです（カメラ本体のシャッター撮影は自動取り込みします）")
        } else {
            log("リモートシャッター候補: ${remote.joinToString(", ")}")
        }
        if (refreshBaseline()) {
            log("汎用 PTP テザー開始: ストレージ ${storages.size} 個、接続前からある写真は対象外")
        } else {
            log("ファイル一覧を取得できませんでした（本体シャッター撮影の自動取り込みは使えません）")
        }
        lastScan = System.currentTimeMillis()
    }

    private fun fetchStorageIds(): IntArray {
        if (!ops.contains(OC_GET_STORAGE_IDS)) return intArrayOf(ALL_STORAGES)
        val r = bot.transact(OC_GET_STORAGE_IDS, expectDataIn = true)
        if (!r.isOk) throw PtpException(r.code, "GetStorageIDs 失敗 (0x%04X)".format(r.code))
        val d = r.data ?: return IntArray(0)
        if (d.size < 4) return IntArray(0)
        val n = le32(d, 0)
        if (n < 0 || n > 64 || 4 + n * 4 > d.size) return IntArray(0)
        return IntArray(n) { le32(d, 4 + it * 4) }
    }

    private fun getObjectHandles(storageId: Int): Set<Int> {
        val r = bot.transact(OC_GET_OBJECT_HANDLES, intArrayOf(storageId, 0, 0), expectDataIn = true)
        if (!r.isOk) throw PtpException(r.code, "GetObjectHandles 失敗 (0x%04X)".format(r.code))
        val d = r.data ?: return emptySet()
        if (d.size < 4) return emptySet()
        val n = le32(d, 0)
        if (n < 0 || n > 200_000) return emptySet()
        val count = minOf(n, (d.size - 4) / 4)
        val set = HashSet<Int>(count * 2)
        for (i in 0 until count) set.add(le32(d, 4 + i * 4))
        return set
    }

    private fun refreshBaseline(): Boolean {
        val ids = try {
            fetchStorageIds()
        } catch (e: Exception) {
            return false
        }
        val list = if (ids.isEmpty()) intArrayOf(ALL_STORAGES) else ids
        var ok = false
        for (sid in list) {
            val handles = try {
                getObjectHandles(sid)
            } catch (e: Exception) {
                continue
            }
            knownHandles[sid] = handles.toMutableSet()
            if (sid !in storages) storages.add(sid)
            ok = true
        }
        if (ok) baselineReady = true
        return ok
    }

    private fun scanNewObjects() {
        for (sid in storages.toList()) {
            val handles = try {
                getObjectHandles(sid)
            } catch (e: PtpException) {
                if (e.code == 0) throw e
                logPtpErrorOnce("GetObjectHandles", e)
                continue
            }
            val known = knownHandles.getOrPut(sid) { mutableSetOf() }
            val newHandles = handles.filter { it !in known }.sorted()
            if (newHandles.isEmpty()) continue
            known.addAll(newHandles)
            for (h in newHandles) {
                val oi = try {
                    getObjectInfo(h)
                } catch (e: PtpException) {
                    if (e.code == 0) throw e
                    null
                }
                if (oi == null) {
                    objectQueue.addLast(PendingObject(h, sid, 0, 0, "", false))
                    continue
                }
                if (oi.objectFormat == OFC_ASSOCIATION) continue
                if (!isDisplayableJpeg(oi)) {
                    log("JPEG 以外のファイルをスキップ: format=0x%04X name=%s".format(oi.objectFormat, oi.name))
                    continue
                }
                objectQueue.addLast(PendingObject(h, sid, oi.objectFormat, oi.size, oi.name, false))
            }
        }
    }

    private fun getObjectInfo(handle: Int): PtpObjectInfo? {
        val r = bot.transact(OC_GET_OBJECT_INFO, intArrayOf(handle), expectDataIn = true)
        if (!r.isOk) return null
        val d = r.data ?: return null
        if (d.size < 53) return null
        return PtpObjectInfo(
            handle = handle,
            objectFormat = le16(d, 4),
            size = le32(d, 8),
            name = ptpStringAt(d, 52),
        )
    }

    private fun isDisplayableJpeg(oi: PtpObjectInfo): Boolean {
        val lower = oi.name.lowercase(Locale.US)
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return true
        return oi.objectFormat == OFC_EXIF_JPEG || oi.objectFormat == OFC_DEFINED
    }

    private fun pollGeneric(onBusy: (Boolean) -> Unit): PollResult {
        val now = System.currentTimeMillis()
        if (!baselineReady) {
            if (now - lastScan < 1500) return PollResult()
            lastScan = now
            if (!refreshBaseline()) return PollResult()
        }
        if (objectQueue.isEmpty()) {
            if (now - lastScan < GENERIC_SCAN_INTERVAL_MS) return PollResult()
            lastScan = now
            scanNewObjects()
        }
        while (true) {
            val obj = objectQueue.removeFirstOrNull() ?: return PollResult()
            onBusy(true)
            var bytes: ByteArray? = null
            var err: Exception? = null
            try {
                bytes = downloadObject(obj)
            } catch (e: Exception) {
                err = e
            } finally {
                onBusy(false)
            }
            if (err != null) {
                if (err is PtpException && err.code == 0) throw err
                log("画像取得失敗 (${obj.name}): ${err.message}")
                return PollResult(
                    notice = "画像の取り込みに失敗しました: ${err.message ?: err.javaClass.simpleName}",
                    captureFinished = true,
                )
            }
            val b = bytes
            if (b != null && b.size >= 2 && (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xFF) == 0xD8) {
                return PollResult(jpeg = b, captureFinished = true)
            }
            log("JPEG ではないデータのためスキップ (${b?.size ?: 0} bytes, ${obj.name})")
        }
    }

    private fun captureGeneric() {
        val attempts = mutableListOf<Pair<String, () -> PtpResult>>()
        if (ops.contains(OC_INITIATE_CAPTURE)) {
            attempts.add("InitiateCapture" to { bot.transact(OC_INITIATE_CAPTURE, intArrayOf(0, 0)) })
        }
        if (vendor == VENDOR_CANON && ops.contains(OC_CANON_INITIATE_CAPTURE_IN_MEMORY)) {
            attempts.add("Canon CaptureInMemory" to { bot.transact(OC_CANON_INITIATE_CAPTURE_IN_MEMORY) })
        }
        if (vendor == VENDOR_PANASONIC && ops.contains(OC_PANASONIC_INITIATE_CAPTURE)) {
            attempts.add("Panasonic Capture" to {
                bot.transact(OC_PANASONIC_INITIATE_CAPTURE, intArrayOf(0x03000011))
            })
        }
        if (ops.contains(OC_OLYMPUS_OMD_CAPTURE)) {
            attempts.add("Olympus Capture" to {
                val a = bot.transact(OC_OLYMPUS_OMD_CAPTURE, intArrayOf(0x3))
                if (!a.isOk) a else bot.transact(OC_OLYMPUS_OMD_CAPTURE, intArrayOf(0x6))
            })
        }
        if (vendor == VENDOR_NIKON && ops.contains(OC_NIKON_INITIATE_CAPTURE_REC_IN_MEDIA)) {
            attempts.add("Nikon Capture" to { nikonCapture() })
        }
        if (vendor == VENDOR_SONY && ops.contains(OC_SONY_SDIO_CONTROL_DEVICE)) {
            attempts.add("Sony Shutter" to { sonyShutter() })
        }
        if (attempts.isEmpty()) {
            throw PtpException(
                0,
                "このカメラはリモートシャッター未対応です。カメラ本体のシャッターで撮った写真は自動で取り込みます。"
            )
        }
        var lastError: PtpException? = null
        for ((label, call) in attempts) {
            val r = try {
                call()
            } catch (e: Exception) {
                lastError = if (e is PtpException) e else PtpException(0, e.message ?: "シャッター失敗")
                log("$label 例外: ${e.message}")
                continue
            }
            if (r.isOk) {
                log("リモートシャッター: $label")
                return
            }
            if (r.code == PTP_RC_DEVICE_BUSY) {
                var ok = false
                var busyCode = r.code
                for (i in 0 until 10) {
                    Thread.sleep(200)
                    val rr = try {
                        call()
                    } catch (e: Exception) {
                        break
                    }
                    if (rr.isOk) {
                        ok = true
                        break
                    }
                    busyCode = rr.code
                    if (rr.code != PTP_RC_DEVICE_BUSY) break
                }
                if (ok) {
                    log("リモートシャッター: $label")
                    return
                }
                lastError = PtpException(busyCode, "$label 失敗 (0x%04X)".format(busyCode))
            } else {
                lastError = PtpException(r.code, "$label 失敗 (0x%04X)".format(r.code))
            }
            log("$label が使えませんでした (0x%04X) — 別の方法を試します".format(r.code))
        }
        throw lastError ?: PtpException(0, "シャッターに失敗しました")
    }

    private fun nikonCapture(): PtpResult {
        // 第 1 引数: AF あり = 0xfffffffe / なし = 0xffffffff、第 2 引数: 0 = カードへ保存
        var r = bot.transact(OC_NIKON_INITIATE_CAPTURE_REC_IN_MEDIA, intArrayOf(-2, 0))
        if (r.code == PTP_RC_PARAMETER_NOT_SUPPORTED || r.code == PTP_RC_INVALID_PARAMETER) {
            r = bot.transact(OC_NIKON_INITIATE_CAPTURE_REC_IN_MEDIA, intArrayOf(-1))
        }
        return r
    }

    private fun sonyShutter(): PtpResult {
        fun setValue(prop: Int, value: Int): PtpResult =
            bot.transact(OC_SONY_SDIO_CONTROL_DEVICE, intArrayOf(prop), dataOut = le16Bytes(value))

        var r = setValue(DPC_SONY_SHUTTER_HALF, 2)
        if (!r.isOk) return r
        Thread.sleep(150)
        r = setValue(DPC_SONY_SHUTTER_FULL, 2)
        if (!r.isOk) {
            runCatching { setValue(DPC_SONY_SHUTTER_HALF, 1) }
            return r
        }
        Thread.sleep(300)
        runCatching { setValue(DPC_SONY_SHUTTER_FULL, 1) }
        runCatching { setValue(DPC_SONY_SHUTTER_HALF, 1) }
        return PtpResult(PtpUsbBot.PTP_RC_OK, IntArray(0), null)
    }

    // ---- Canon EOS モード ----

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

    private fun captureEos() {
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

    private fun pollEos(onBusy: (Boolean) -> Unit): PollResult {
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
                        logCodeOnce(code, "ObjectAdded: handle=0x%X storage=0x%X ofc=0x%04X size=%d name=%s".format(
                            handle, storage, ofc, objSize, fname
                        ))
                        if (ofc != OFC_ASSOCIATION) queueEosObject(handle, storage, ofc, objSize, fname, direct = false)
                    }
                }
                EC_REQUEST_OBJECT_TRANSFER, EC_REQUEST_OBJECT_TRANSFER64 -> {
                    if (size >= 0x20) {
                        val handle = le32(data, pos + 0x08)
                        val ofc = le16(data, pos + 0x0c)
                        val objSize = le32(data, pos + 0x14)
                        val fname = if (size > 0x1c) cString(data, pos + 0x1c, pos + size) else ""
                        logCodeOnce(code, "ObjectTransfer: handle=0x%X ofc=0x%04X size=%d name=%s".format(
                            handle, ofc, objSize, fname
                        ))
                        queueEosObject(handle, 0, ofc, objSize, fname, direct = true)
                    }
                }
                EC_CAMERA_STATUS_CHANGED -> {
                    if (size >= 12) {
                        val status = le32(data, pos + 8)
                        logCodeOnce(code, "CameraStatus=$status")
                    }
                }
                EC_OBJECT_REMOVED -> {
                    if (size >= 12) {
                        val handle = le32(data, pos + 8)
                        logCodeOnce(code, "ObjectRemoved: handle=0x%X".format(handle))
                    }
                }
                else -> {
                    if (code != 0 && loggedCodes.add(code)) {
                        log("EOS event 0x%04X (size=%d)".format(code, size))
                    }
                }
            }
            pos += size
        }
        return count
    }

    private fun queueEosObject(handle: Int, storageId: Int, ofc: Int, size: Int, name: String, direct: Boolean) {
        if (ofc == OFC_CANON_CRW || ofc == OFC_CANON_CRW3 || ofc == OFC_CANON_CR3) {
            val label = if (name.isNotEmpty()) name else "handle=0x%X".format(handle)
            log("RAW 写真のため表示はスキップします ($label)")
            return
        }
        objectQueue.addLast(PendingObject(handle, storageId, ofc, size, name, direct))
    }

    private fun logCodeOnce(code: Int, message: String) {
        if (loggedCodes.add(code)) log("EOS $message")
    }

    private fun logPtpErrorOnce(what: String, e: PtpException) {
        if (!scanErrorLogged) {
            scanErrorLogged = true
            log("$what エラー: 0x%04X".format(e.code))
        }
    }

    // ---- 画像の取得 (共通) ----

    private fun downloadObject(obj: PendingObject): ByteArray {
        if (obj.directTransfer) {
            return when {
                ops.contains(OC_GET_PARTIAL_OBJECT) -> getPartialChunks(obj.handle, obj.size, OC_GET_PARTIAL_OBJECT)
                ops.contains(EOS_GET_PARTIAL_OBJECT) -> getPartialChunks(obj.handle, obj.size, EOS_GET_PARTIAL_OBJECT)
                else -> throw PtpException(0, "このカメラから画像を取り出す方法がありません")
            }
        }
        val r = bot.transact(OC_GET_OBJECT, intArrayOf(obj.handle), expectDataIn = true)
        val data = r.data
        if (r.isOk && data != null && data.isNotEmpty()) return data
        log("GetObject 失敗 (0x%04X) — GetPartialObject を試します".format(r.code))
        if (ops.contains(OC_GET_PARTIAL_OBJECT) && obj.size > 0) {
            return getPartialChunks(obj.handle, obj.size, OC_GET_PARTIAL_OBJECT)
        }
        throw PtpException(r.code, "画像の取得に失敗しました (0x%04X)".format(r.code))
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

    private fun le16Bytes(v: Int): ByteArray =
        byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())

    private fun cString(b: ByteArray, start: Int, end: Int): String {
        val limit = minOf(end, b.size)
        var i = start
        while (i < limit && b[i].toInt() != 0) i++
        if (i <= start) return ""
        return String(b, start, i - start, Charsets.ISO_8859_1)
    }

    private fun ptpStringAt(b: ByteArray, offset: Int): String {
        if (offset < 0 || offset >= b.size) return ""
        val len = b[offset].toInt() and 0xFF
        val start = offset + 1
        val bytes = len * 2
        if (len == 0 || start + bytes > b.size) return ""
        return String(b, start, bytes, Charsets.UTF_16LE).trimEnd('\u0000')
    }

    // ---- カメラ内の写真の一覧・取り込み ----

    override fun listPhotos(): List<CameraPhoto> {
        if (!sessionOpen) throw PtpException(0, "カメラに接続されていません")
        if (!ops.contains(OC_GET_OBJECT_HANDLES) || !ops.contains(OC_GET_OBJECT)) {
            throw PtpException(0, "このカメラはカメラ内の写真の取り込みに対応していません")
        }
        val ids = fetchStorageIds()
        if (ids.isEmpty()) return emptyList()
        val out = ArrayList<CameraPhoto>()
        for (sid in ids) {
            val handles = try {
                getObjectHandles(sid)
            } catch (e: PtpException) {
                if (e.code == 0) throw e
                log("GetObjectHandles エラー (storage=0x%X): 0x%04X".format(sid, e.code))
                continue
            }
            for (h in handles) {
                val oi = try {
                    getObjectInfo(h)
                } catch (e: PtpException) {
                    if (e.code == 0) throw e
                    null
                }
                if (oi == null) continue
                if (oi.objectFormat == OFC_ASSOCIATION) continue
                if (!isDisplayableJpeg(oi)) continue
                out.add(
                    CameraPhoto(
                        handle = oi.handle,
                        storageId = sid,
                        name = oi.name.ifBlank { "IMG_%04d.jpg".format(oi.handle) },
                        sizeBytes = oi.size.toLong().coerceAtLeast(0L),
                        format = oi.objectFormat,
                    )
                )
            }
        }
        out.sortWith(compareByDescending<CameraPhoto> { it.handle }.thenByDescending { it.name })
        return out
    }

    override fun loadThumbnail(photo: CameraPhoto): ByteArray? {
        if (!sessionOpen || !ops.contains(OC_GET_THUMB)) return null
        val r = bot.transact(OC_GET_THUMB, intArrayOf(photo.handle), expectDataIn = true)
        if (!r.isOk) return null
        val d = r.data ?: return null
        return if (d.size >= 4) d else null
    }

    override fun downloadPhoto(photo: CameraPhoto): ByteArray {
        if (!sessionOpen) throw PtpException(0, "カメラに接続されていません")
        val obj = PendingObject(
            handle = photo.handle,
            storageId = photo.storageId,
            objectFormat = photo.format,
            size = photo.sizeBytes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            name = photo.name,
            directTransfer = false,
        )
        return downloadObject(obj)
    }

    override fun deletePhoto(photo: CameraPhoto) {
        if (!sessionOpen) throw PtpException(0, "カメラに接続されていません")
        val attempts = mutableListOf<Pair<String, Int>>()
        if (ops.contains(EOS_DELETE_OBJECT)) attempts.add("EOS DeleteObject" to EOS_DELETE_OBJECT)
        if (ops.contains(OC_DELETE_OBJECT)) attempts.add("DeleteObject" to OC_DELETE_OBJECT)
        if (attempts.isEmpty()) {
            throw PtpException(0, "このカメラは写真の削除に対応していません")
        }
        var lastError: PtpException? = null
        for ((label, opcode) in attempts) {
            val r = try {
                bot.transact(opcode, intArrayOf(photo.handle))
            } catch (e: Exception) {
                lastError = if (e is PtpException) e else PtpException(0, e.message ?: "削除に失敗しました")
                log("$label 例外: ${e.message}")
                continue
            }
            if (r.isOk) {
                log("カメラから削除しました: ${photo.name} ($label)")
                knownHandles[photo.storageId]?.remove(photo.handle)
                objectQueue.removeAll { it.handle == photo.handle }
                return
            }
            lastError = PtpException(r.code, "$label 失敗 (0x%04X)".format(r.code))
            log("$label 失敗: 0x%04X".format(r.code))
        }
        val err = lastError ?: PtpException(0, "削除に失敗しました")
        val message = when (err.code) {
            0x2005 -> "このカメラは写真の削除に対応していません"
            0x2009 -> "写真が見つかりませんでした"
            0x200D -> "保護された写真は削除できません"
            0x200F -> "カメラが削除を許可しませんでした（カードが書き込み禁止の可能性があります）"
            else -> err.message ?: "削除に失敗しました"
        }
        throw PtpException(err.code, message)
    }

    // ---- 電池残量 (標準 PTP プロパティ 0x5001) ----

    private fun readBatteryPercent(): Int? {
        if (!ops.contains(OC_GET_DEVICE_PROP_VALUE)) return null
        val r = try {
            bot.transact(OC_GET_DEVICE_PROP_VALUE, intArrayOf(DPC_BATTERY_LEVEL), expectDataIn = true)
        } catch (e: Exception) {
            return null
        }
        if (!r.isOk) return null
        val d = r.data ?: return null
        val v = when {
            d.size >= 4 -> le32(d, 0)
            d.size >= 2 -> le16(d, 0)
            d.size == 1 -> d[0].toInt() and 0xFF
            else -> return null
        }
        return if (v in 0..100) v else null
    }

    private fun updateBattery(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBatteryAt < BATTERY_POLL_MS) return
        lastBatteryAt = now
        val p = readBatteryPercent() ?: return
        if (p != batteryPercent) {
            batteryPercent = p
            log("電池残量: $p%")
        }
    }

    private fun batteryInfo(): CameraInfo? {
        val p = batteryPercent ?: return null
        return CameraInfo(
            exposureModeLabel = "—",
            shutterText = "—",
            apertureText = "—",
            isoText = "ISO —",
            batteryVolt = null,
            batteryLow = p <= 15,
            jpegMode = true,
            bufferCount = 0,
            batteryPercent = p,
            hasExposure = false,
        )
    }

    override fun capture() {
        if (!sessionOpen) throw PtpException(0, "カメラに接続されていません")
        if (isEos) captureEos() else captureGeneric()
    }

    override fun poll(onBusy: (Boolean) -> Unit): PollResult {
        val res = if (isEos) pollEos(onBusy) else pollGeneric(onBusy)
        if (res.info != null) return res
        updateBattery()
        val info = batteryInfo()
        return if (info != null) res.copy(info = info) else res
    }
}
