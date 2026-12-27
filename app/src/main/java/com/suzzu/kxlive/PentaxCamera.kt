package com.suzzu.kxlive

class PentaxException(message: String) : Exception(message)

data class Rational(val nom: Int, val denom: Int) {
    fun value(): Double = if (denom != 0) nom.toDouble() / denom else 0.0

    fun approxEquals(other: Rational): Boolean {
        if (denom == 0 || other.denom == 0) return false
        val a = value()
        val b = other.value()
        return kotlin.math.abs(a - b) <= 0.002 * maxOf(kotlin.math.abs(a), kotlin.math.abs(b), 1e-9)
    }

    fun formatShutter(): String {
        if (nom == 0 || denom == 0) return "—"
        if (nom >= denom) {
            val sec = nom.toDouble() / denom
            return if (sec == sec.toLong().toDouble()) "${sec.toLong()}\"" else "%.1f\"".format(sec)
        }
        val sec = nom.toDouble() / denom
        return if (sec >= 0.3) "%.1f\"".format(sec) else "1/${Math.round(denom.toDouble() / nom)}"
    }

    fun formatAperture(): String {
        if (nom == 0 || denom == 0) return "—"
        val v = nom.toDouble() / denom
        return if (v == v.toLong().toDouble()) "F${v.toLong()}" else "F%.1f".format(v)
    }
}

data class PentaxStatus(
    val bufmask: Int,
    val exposureMode: Int, // GUI モード (0=AUTO, 1=P, 2=Sv, 3=Tv, 4=Av, 5=TAv, 6=M, 7=B, 8=X)
    val currentIso: Int,
    val fixedIso: Int,
    val setShutter: Rational,
    val currentShutter: Rational,
    val setAperture: Rational,
    val currentAperture: Rational,
    val jpegQualityHw: Int,
    val jpegStars: Int,
    val jpegResolution: Int,
    val imageFormat: Int, // 0=JPEG, 1=RAW, 2=RAW+
    val rawFormat: Int,
    val driveMode: Int,
    val battery1: Int,
    val battery2: Int,
    val battery3: Int,
    val battery4: Int,
    val whiteBalanceMode: Int,
    val whiteBalanceAdjustMg: Int = -1,
    val whiteBalanceAdjustBa: Int = -1,
    val flashMode: Int,
    val maxShutter: Rational = Rational(0, 0),
    val lensMinAperture: Rational = Rational(0, 0),
    val lensMaxAperture: Rational = Rational(0, 0),
    val autoIsoMin: Int = 0,
    val autoIsoMax: Int = 0,
    val lightMeterFlags: Int = 0,
    val focusedAfPoint: Int = 0,
    val focusStatusSupported: Boolean = true,
)

/**
 * PENTAX DSLR の USB SCSI プロトコル実装。
 * pkTriggerCord の pslr.c / pslr_model.c を Kotlin に移植したもの。
 * 機種ごとのフラグ・ステータス解析は PentaxModels を参照。
 */
class PentaxCamera(
    private val bot: ScsiBot,
    private val log: (String) -> Unit,
) {
    var modelId: Int = 0
        private set

    private var model: PentaxModel? = null

    val modelName: String get() = model?.name ?: "PENTAX"

    /** 単三電池 (4 本) で動く機種かどうか。電池残量の推定レンジに使う。 */
    val isAaBattery: Boolean get() = model?.aaBattery ?: false

    /** 露出モードを生の値から GUI 値へ変換する機種かどうか。 */
    val needExposureModeConversion: Boolean get() = model?.needExposureModeConversion ?: false

    private val littleEndian: Boolean get() = model?.littleEndian ?: false

    companion object {
        private const val BLOCK_SIZE = 65536

        // 0x18 コマンドのサブコマンド (pkTriggerCord の x18_subcommands_t)
        private const val X18_EXPOSURE_MODE = 0x01
        private const val X18_WHITE_BALANCE = 0x10
        private const val X18_WHITE_BALANCE_ADJ = 0x11
        private const val X18_ISO = 0x15
        private const val X18_SHUTTER = 0x16
        private const val X18_APERTURE = 0x17
        private const val X18_DRIVE_MODE = 0x1C

        // 0x10 コマンドのボタン操作 (pkTriggerCord の x10_subcommands_t)
        private const val X10_SHUTTER = 0x05
        private const val X10_AE_LOCK = 0x06
        private const val X10_GREEN = 0x07
        private const val X10_AE_UNLOCK = 0x08

        private fun exposureModeConversion(raw: Int): Int = when (raw) {
            1 -> 0 // GREEN (オート)
            0 -> 1 // P
            15 -> 2 // Sv
            4 -> 3 // Tv
            5, 10 -> 4 // Av
            13 -> 5 // TAv
            8, 11 -> 6 // M
            9, 12 -> 7 // B
            16 -> 8 // X
            else -> -1
        }
    }

    // ---- 初期化 ----

    fun connect(): PentaxStatus {
        log("カメラの初期化を開始")
        briefStatus()
        setMode(1)
        briefStatus()
        val id = identify()
        val m = PentaxModels.byId(id)
            ?: throw PentaxException("未対応の PENTAX カメラです (ID 0x%x)".format(id))
        model = m
        log("カメラ: PENTAX ${m.name} (ID 0x%x)".format(id))
        var st = fullStatus()
        if (!m.oldScsiCommand) {
            cmd0009(2)
            st = fullStatus()
        }
        cmd100a(1)
        if (m.oldScsiCommand) {
            cmd0005()
        }
        st = fullStatus()
        log("カメラ初期化完了 (バッファ 0x%04X)".format(st.bufmask and 0xFFFF))
        return st
    }

    fun disconnect() {
        runCatching { cmd100a(0) }
        runCatching { setMode(0) }
        runCatching { briefStatus() }
    }

    // ---- 撮影・画像取得 ----

    fun shutter() {
        fullStatus()
        writeArgs(2) // full press
        command(0x10, X10_SHUTTER, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("シャッターコマンドエラー 0x%02X".format(r))
    }

    /** シャッター半押し (AF 合焦)。pkTriggerCord の pslr_focus と同じ手順。 */
    fun focusHalfPress() {
        fullStatus()
        writeArgs(1) // half press
        command(0x10, X10_SHUTTER, 0x04)
        val r = getStatus()
        if (r != 0) log("AF 半押しの応答コード: 0x%02X".format(r))
    }

    /** AE ロック / 解除。pkTriggerCord の pslr_ae_lock と同じ。 */
    fun setAeLock(lock: Boolean) {
        command(0x10, if (lock) X10_AE_LOCK else X10_AE_UNLOCK, 0x00)
        val r = getStatus()
        if (r != 0) {
            throw PentaxException("AE ロック%sエラー 0x%02X".format(if (lock) "" else "解除", r))
        }
    }

    /** グリーンボタン。pkTriggerCord の pslr_green_button と同じ。 */
    fun greenButton() {
        command(0x10, X10_GREEN, 0x00)
        val r = getStatus()
        if (r != 0) throw PentaxException("グリーンボタンエラー 0x%02X".format(r))
    }

    fun deleteBuffer(bufno: Int) {
        writeArgs(bufno)
        command(0x02, 0x03, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("バッファ削除エラー 0x%02X".format(r))
    }

    fun downloadBuffer(bufno: Int, bufferType: Int, resolution: Int): ByteArray {
        val st = fullStatus()
        if ((st.bufmask and (1 shl bufno)) == 0) {
            throw PentaxException("バッファ $bufno に画像がありません")
        }
        val segments = openBuffer(bufno, bufferType, resolution)
        val size = segments.fold(0) { acc, s -> acc + s.length }
        if (size <= 0 || size > 96 * 1024 * 1024) {
            throw PentaxException("画像サイズが不正です ($size bytes)")
        }
        log("画像バッファを読み出します ($size bytes / ${segments.size} セグメント)")
        val out = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val n = readSegmentChunk(segments, offset, out)
            if (n <= 0) throw PentaxException("画像データを読み出せませんでした ($offset/$size)")
            offset += n
        }
        return out
    }

    // ---- 露出・ISO 設定 (0x18 コマンド) ----

    fun setExposureMode(option: ExposureModeOption) {
        val m = model ?: throw PentaxException("カメラが識別されていません")
        val mode = if (m.needExposureModeConversion) exposureModeConversion(option.pslr) else option.pslr
        if (mode < 0) throw PentaxException("この露出モードは設定できません (${option.label})")
        commandX18(true, X18_EXPOSURE_MODE, 1, mode)
    }

    fun setShutterSpeed(shutter: Rational) {
        if (shutter.nom <= 0 || shutter.denom <= 0) {
            throw PentaxException("シャッタースピードの値が不正です")
        }
        commandX18(true, X18_SHUTTER, shutter.nom, shutter.denom)
    }

    fun setAperture(aperture: Rational) {
        if (aperture.nom <= 0 || aperture.denom <= 0) {
            throw PentaxException("絞りの値が不正です")
        }
        commandX18(false, X18_APERTURE, aperture.nom, aperture.denom, 0)
    }

    fun setIso(value: Int, autoMin: Int, autoMax: Int) {
        if (value <= 0) throw PentaxException("ISO の値が不正です")
        commandX18(true, X18_ISO, value, autoMin.coerceAtLeast(0), autoMax.coerceAtLeast(0))
    }

    fun setWhiteBalance(mode: Int) {
        if (mode < 0) throw PentaxException("ホワイトバランスの値が不正です")
        commandX18(true, X18_WHITE_BALANCE, mode)
    }

    /** pkTriggerCord の pslr_set_white_balance_adjustment と同じ (0: M7/B7, 7: 0, 14: G7/A7)。 */
    fun setWhiteBalanceAdjustment(wbMode: Int, mg: Int, ba: Int) {
        if (wbMode < 0) throw PentaxException("ホワイトバランスの値が不正です")
        if (mg !in 0..14 || ba !in 0..14) throw PentaxException("色味の調整値が不正です")
        commandX18(true, X18_WHITE_BALANCE_ADJ, wbMode, mg, ba)
    }

    /** pkTriggerCord の pslr_set_drive_mode と同じ。 */
    fun setDriveMode(mode: Int) {
        if (mode < 0) throw PentaxException("ドライブモードの値が不正です")
        commandX18(true, X18_DRIVE_MODE, mode)
    }

    /**
     * pkTriggerCord の ipslr_handle_command_x18 と同じ手順。
     * cmd9Wrap のコマンドは 00-09 でカメラを囲んでから引数を書き、0x18 を実行する。
     */
    private fun commandX18(cmd9Wrap: Boolean, subcommand: Int, vararg args: Int) {
        if (cmd9Wrap) cmd0009(1)
        writeArgs(*args)
        command(0x18, subcommand, args.size * 4)
        val r = getStatus()
        if (r != 0) throw PentaxException("設定コマンド 0x%02X エラー 0x%02X".format(subcommand, r))
        if (cmd9Wrap) cmd0009(2)
    }

    // ---- ステータス ----

    fun fullStatus(): PentaxStatus {
        val m = model ?: throw PentaxException("カメラが識別されていません")
        command(0x00, 0x08, 0x00)
        val len = getResult()
        if (len != m.statusBufferSize) {
            throw PentaxException("ステータス長が不正です ($len / 期待値 ${m.statusBufferSize})")
        }
        val raw = PentaxModels.parse(m, readResult(len))
        val st = if (m.needExposureModeConversion) {
            raw.copy(exposureMode = exposureModeConversion(raw.exposureMode))
        } else {
            raw
        }
        if (m.bufmaskCommand) {
            return st.copy(bufmask = getBufferStatus() and 0xFFFF)
        }
        return st
    }

    private fun getBufferStatus(): Int {
        command(0x02, 0x00, 0x00)
        val n = getResult()
        if (n != 8) throw PentaxException("バッファステータスの応答が不正です ($n bytes)")
        val b = readResult(8)
        return u32(b, 0, littleEndian)
    }

    // ---- バッファ読み出し ----

    private data class SegmentInfo(val a: Int, val b: Int, val addr: Int, val length: Int)
    private data class Segment(val addr: Int, val length: Int)

    private fun openBuffer(bufno: Int, bufferType: Int, resolution: Int): List<Segment> {
        var attempt = 0
        while (!selectBuffer(bufno, bufferType, resolution)) {
            attempt++
            if (attempt >= 3) {
                throw PentaxException("バッファ選択に失敗しました（画質がRAWの可能性があります）")
            }
            // 本家と同じ復帰手順: セグメント情報を最後 (b=2) まで進めてから再試行
            var retry = 0
            do {
                val info = bufferSegmentInfo()
                nextSegment()
                retry++
            } while (retry < 10 && info.b != 2)
            log("バッファ選択をリトライします ($attempt)")
        }

        val segments = mutableListOf<Segment>()
        var i = 0
        while (i < 9) {
            val info = bufferSegmentInfo()
            if (info.b == 3) {
                if (segments.size >= 4) throw PentaxException("セグメント数が多すぎます")
                segments.add(Segment(info.addr, info.length))
            }
            nextSegment()
            i++
            if (info.b == 2) break
        }
        if (segments.isEmpty()) throw PentaxException("画像セグメントが見つかりません")
        return segments
    }

    private fun selectBuffer(bufno: Int, bufferType: Int, resolution: Int): Boolean {
        if (model?.oldScsiCommand == true) {
            writeArgs(bufno, bufferType, resolution)
            command(0x02, 0x01, 0x0C)
        } else {
            writeArgs(bufno, bufferType, resolution, 0)
            command(0x02, 0x01, 0x10)
        }
        return getStatus() == 0
    }

    private fun bufferSegmentInfo(): SegmentInfo {
        var tries = 20
        while (true) {
            command(0x04, 0x00, 0x00)
            val n = getResult()
            if (n != 16) throw PentaxException("セグメント情報が不正です ($n bytes)")
            val b = readResult(16)
            val le = littleEndian
            val info = SegmentInfo(u32(b, 0, le), u32(b, 4, le), u32(b, 8, le), u32(b, 12, le))
            if (info.b != 0) return info
            if (--tries <= 0) throw PentaxException("セグメント情報を取得できませんでした")
            Thread.sleep(100)
        }
    }

    private fun nextSegment() {
        writeArgs(0)
        command(0x04, 0x01, 0x04)
        Thread.sleep(100) // 本家いわく 100ms 必要
        val r = getStatus()
        if (r != 0) throw PentaxException("セグメント移動エラー 0x%02X".format(r))
    }

    private fun readSegmentChunk(segments: List<Segment>, offset: Int, out: ByteArray): Int {
        var pos = 0
        for (s in segments) {
            if (offset < pos + s.length) {
                val segOff = offset - pos
                val block = minOf(s.length - segOff, BLOCK_SIZE, out.size - offset)
                if (block <= 0) return 0
                download(s.addr + segOff, block, out, offset)
                return block
            }
            pos += s.length
        }
        return 0
    }

    private fun download(address: Int, length: Int, out: ByteArray, outOffset: Int) {
        val cdb = byteArrayOf(0xF0.toByte(), 0x24, 0x06, 0x02, 0x00, 0x00, 0x00, 0x00)
        var addr = address
        var remaining = length
        var outPos = outOffset
        var retry = 0
        while (remaining > 0) {
            val block = minOf(remaining, BLOCK_SIZE)
            writeArgs(addr, block)
            command(0x06, 0x00, 0x08)
            getStatus()
            val data = bot.read(cdb, block)
            getStatus()
            if (data.isEmpty()) {
                if (++retry > 3) throw PentaxException("画像データの読み出しに失敗しました")
                continue
            }
            System.arraycopy(data, 0, out, outPos, data.size)
            outPos += data.size
            addr += data.size
            remaining -= data.size
            retry = 0
        }
    }

    // ---- 低レベルコマンド ----

    private fun briefStatus(): ByteArray {
        command(0x00, 0x01, 0x00)
        val n = getResult()
        if (n != 16 && n != 28) throw PentaxException("ステータス応答が不正です ($n bytes)")
        return readResult(n)
    }

    private fun identify(): Int {
        command(0x00, 0x04, 0x00)
        val n = getResult()
        if (n != 8) throw PentaxException("カメラ ID の長さが不正です ($n bytes)")
        val b = readResult(8)
        val id = if ((b[0].toInt() and 0xFF) == 0) u32(b, 0, false) else u32(b, 0, true)
        modelId = id
        return id
    }

    private fun setMode(mode: Int) {
        writeArgs(mode)
        command(0x00, 0x00, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("モード設定エラー 0x%02X".format(r))
    }

    private fun cmd0009(mode: Int) {
        writeArgs(mode)
        command(0x00, 0x09, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("コマンド 00-09 エラー 0x%02X".format(r))
    }

    private fun cmd100a(mode: Int) {
        writeArgs(mode)
        command(0x10, 0x0A, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("接続コマンドエラー 0x%02X".format(r))
    }

    private fun cmd0005() {
        command(0x00, 0x05, 0x00)
        val n = getResult()
        if (n != 0xB8) throw PentaxException("コマンド 00-05 の応答が不正です ($n bytes)")
        readResult(n)
    }

    private fun writeArgs(vararg args: Int) {
        require(args.size in 1..4) { "引数は 1〜4 個" }
        val le = littleEndian
        if (model?.oldScsiCommand == true) {
            // 旧機種は 1 引数ずつ送る
            for (i in args.indices) {
                val one = ByteArray(4)
                put32(one, 0, args[i], le)
                val cdb = byteArrayOf(
                    0xF0.toByte(), 0x4F, (i * 4).toByte(), 0x00, 0x04, 0x00, 0x00, 0x00
                )
                bot.write(cdb, one)
            }
            return
        }
        val data = ByteArray(args.size * 4)
        for (i in args.indices) put32(data, i * 4, args[i], le)
        val cdb = byteArrayOf(
            0xF0.toByte(), 0x4F, 0x00, 0x00,
            (args.size * 4).toByte(), 0x00, 0x00, 0x00
        )
        bot.write(cdb, data)
    }

    private fun command(a: Int, b: Int, c: Int) {
        val cdb = byteArrayOf(
            0xF0.toByte(), 0x24, a.toByte(), b.toByte(), c.toByte(),
            0x00, 0x00, 0x00
        )
        bot.write(cdb, null)
    }

    private fun getStatus(): Int {
        val deadline = System.currentTimeMillis() + 70_000
        while (true) {
            val s = readStatusRaw()
            val code = s[7].toInt() and 0xFF
            if (code != 0x01) return code
            if (System.currentTimeMillis() > deadline) {
                throw PentaxException("カメラの応答待ちがタイムアウトしました")
            }
            Thread.sleep(50)
        }
    }

    private fun getResult(): Int {
        val deadline = System.currentTimeMillis() + 15_000
        while (true) {
            val s = readStatusRaw()
            if ((s[6].toInt() and 0xFF) == 0x01) {
                val code = s[7].toInt() and 0xFF
                if (code != 0) throw PentaxException("コマンドエラー 0x%02X".format(code))
                return u32(s, 0, true)
            }
            if (System.currentTimeMillis() > deadline) {
                throw PentaxException("結果待ちがタイムアウトしました")
            }
            Thread.sleep(50)
        }
    }

    private fun readStatusRaw(): ByteArray {
        val cdb = byteArrayOf(0xF0.toByte(), 0x26, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val data = bot.read(cdb, 8)
        if (data.size != 8) throw PentaxException("ステータス応答が短すぎます (${data.size} bytes)")
        return data
    }

    private fun readResult(n: Int): ByteArray {
        val cdb = ByteArray(8)
        cdb[0] = 0xF0.toByte()
        cdb[1] = 0x49
        put32(cdb, 4, n, true)
        val data = bot.read(cdb, n)
        if (data.size != n) throw PentaxException("応答データが不足しています (${data.size}/$n bytes)")
        return data
    }

    // ---- バイト列ユーティリティ ----

    private fun u32(b: ByteArray, o: Int, le: Boolean): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return if (le) {
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
        } else {
            ((b[o].toInt() and 0xFF) shl 24) or
                ((b[o + 1].toInt() and 0xFF) shl 16) or
                ((b[o + 2].toInt() and 0xFF) shl 8) or
                (b[o + 3].toInt() and 0xFF)
        }
    }

    private fun put32(b: ByteArray, o: Int, v: Int, le: Boolean) {
        if (le) {
            b[o] = v.toByte()
            b[o + 1] = (v ushr 8).toByte()
            b[o + 2] = (v ushr 16).toByte()
            b[o + 3] = (v ushr 24).toByte()
        } else {
            b[o] = (v ushr 24).toByte()
            b[o + 1] = (v ushr 16).toByte()
            b[o + 2] = (v ushr 8).toByte()
            b[o + 3] = v.toByte()
        }
    }
}
