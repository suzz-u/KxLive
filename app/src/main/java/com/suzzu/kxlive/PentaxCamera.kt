package com.suzzu.kxlive

class PentaxException(message: String) : Exception(message)

data class Rational(val nom: Int, val denom: Int) {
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
    val flashMode: Int,
)

/**
 * PENTAX K-x の USB SCSI プロトコル実装。
 * pkTriggerCord の pslr.c / pslr_model.c (K-x 用のオフセット) をそのまま移植したもの。
 */
class PentaxCamera(
    private val bot: ScsiBot,
    private val log: (String) -> Unit,
) {
    var modelId: Int = 0
        private set

    companion object {
        const val MODEL_KX = 0x12DFE
        const val MAX_JPEG_STARS = 3
        private const val STATUS_LEN = 436
        private const val BLOCK_SIZE = 65536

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
        if (id != MODEL_KX) {
            throw PentaxException("未対応のカメラです (ID 0x%x)。このアプリは PENTAX K-x 用です。".format(id))
        }
        var st = fullStatus()
        cmd0009(2)
        st = fullStatus()
        cmd100a(1)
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
        command(0x10, 0x05, 0x04)
        val r = getStatus()
        if (r != 0) throw PentaxException("シャッターコマンドエラー 0x%02X".format(r))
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

    // ---- ステータス ----

    fun fullStatus(): PentaxStatus {
        command(0x00, 0x08, 0x00)
        val len = getResult()
        if (len != STATUS_LEN) {
            throw PentaxException("ステータス長が不正です ($len / 期待値 $STATUS_LEN)")
        }
        return parseKxStatus(readResult(len))
    }

    private fun parseKxStatus(buf: ByteArray): PentaxStatus {
        val hwQuality = u32be(buf, 0x88)
        val stars = (MAX_JPEG_STARS - hwQuality).coerceIn(0, MAX_JPEG_STARS)
        return PentaxStatus(
            bufmask = u16be(buf, 0x1E),
            exposureMode = exposureModeConversion(u32be(buf, 0xB4)),
            currentIso = u32be(buf, 0x134),
            fixedIso = u32be(buf, 0x68),
            setShutter = Rational(u32be(buf, 0x34), u32be(buf, 0x38)),
            currentShutter = Rational(u32be(buf, 0x10C), u32be(buf, 0x110)),
            setAperture = Rational(u32be(buf, 0x3C), u32be(buf, 0x40)),
            currentAperture = Rational(u32be(buf, 0x114), u32be(buf, 0x118)),
            jpegQualityHw = hwQuality,
            jpegStars = stars,
            jpegResolution = u32be(buf, 0x84),
            imageFormat = u32be(buf, 0x80),
            rawFormat = u32be(buf, 0x8C),
            driveMode = u32be(buf, 0x5C),
            battery1 = u32be(buf, 0x170),
            battery2 = u32be(buf, 0x174),
            battery3 = u32be(buf, 0x180),
            battery4 = u32be(buf, 0x184),
            whiteBalanceMode = u32be(buf, 0x74),
            flashMode = u32be(buf, 0x28),
        )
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
        writeArgs(bufno, bufferType, resolution, 0)
        command(0x02, 0x01, 0x10)
        return getStatus() == 0
    }

    private fun bufferSegmentInfo(): SegmentInfo {
        var tries = 20
        while (true) {
            command(0x04, 0x00, 0x00)
            val n = getResult()
            if (n != 16) throw PentaxException("セグメント情報が不正です ($n bytes)")
            val b = readResult(16)
            val info = SegmentInfo(u32be(b, 0), u32be(b, 4), u32be(b, 8), u32be(b, 12))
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
        val id = if ((b[0].toInt() and 0xFF) == 0) u32be(b, 0) else u32le(b, 0)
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

    private fun writeArgs(vararg args: Int) {
        require(args.size in 1..4) { "引数は 1〜4 個" }
        val data = ByteArray(args.size * 4)
        for (i in args.indices) put32be(data, i * 4, args[i])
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
                return u32le(s, 0)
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
        put32le(cdb, 4, n)
        val data = bot.read(cdb, n)
        if (data.size != n) throw PentaxException("応答データが不足しています (${data.size}/$n bytes)")
        return data
    }

    // ---- バイト列ユーティリティ ----

    private fun u16be(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 2 > b.size) return 0
        return ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    }

    private fun u32be(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)
    }

    private fun u32le(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)
    }

    private fun put32be(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 24).toByte()
        b[o + 1] = (v ushr 16).toByte()
        b[o + 2] = (v ushr 8).toByte()
        b[o + 3] = v.toByte()
    }

    private fun put32le(b: ByteArray, o: Int, v: Int) {
        b[o] = v.toByte()
        b[o + 1] = (v ushr 8).toByte()
        b[o + 2] = (v ushr 16).toByte()
        b[o + 3] = (v ushr 24).toByte()
    }
}
