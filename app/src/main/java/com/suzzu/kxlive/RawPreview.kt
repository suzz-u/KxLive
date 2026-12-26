package com.suzzu.kxlive

import android.graphics.BitmapFactory

/**
 * PENTAX の RAW (PEF / DNG) バッファに埋め込まれた JPEG プレビューを取り出す。
 * いちばん画素数の大きい JPEG (フル解像度プレビュー) を選ぶ。
 */
object RawPreview {
    /** RAW データに内蔵されたフル解像度の JPEG プレビュー。見つからなければ null。 */
    fun extractFullJpeg(raw: ByteArray): ByteArray? {
        var best: ByteArray? = null
        var bestPixels = 0L
        val n = raw.size
        var i = 0
        while (i + 2 < n) {
            if (raw[i] == 0xFF.toByte() &&
                raw[i + 1] == 0xD8.toByte() &&
                raw[i + 2] == 0xFF.toByte()
            ) {
                val end = jpegEnd(raw, i)
                if (end != null && end > i + 2) {
                    val length = end - i
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(raw, i, length, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        val pixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
                        if (pixels > bestPixels) {
                            bestPixels = pixels
                            best = raw.copyOfRange(i, end)
                        }
                    }
                    i = end
                    continue
                }
            }
            i++
        }
        return best
    }

    /** offset の SOI から始まる JPEG の終端 (EOI の直後) を返す。壊れていれば null。 */
    private fun jpegEnd(b: ByteArray, start: Int): Int? {
        var pos = start + 2
        val n = b.size
        while (pos + 1 < n) {
            if ((b[pos].toInt() and 0xFF) != 0xFF) return null
            while (pos < n && (b[pos].toInt() and 0xFF) == 0xFF) pos++
            if (pos >= n) return null
            val marker = b[pos].toInt() and 0xFF
            pos++
            when {
                marker == 0xD9 -> return pos // EOI
                marker == 0xD8 -> return null // 入れ子の SOI は不正
                marker == 0x01 || marker in 0xD0..0xD7 -> Unit // 長さを持たないマーカー
                marker == 0x00 || marker == 0xFF -> return null
                else -> {
                    if (pos + 2 > n) return null
                    val len = ((b[pos].toInt() and 0xFF) shl 8) or (b[pos + 1].toInt() and 0xFF)
                    if (len < 2 || pos + len > n) return null
                    pos += len
                    if (marker == 0xDA) {
                        // SOS の後はエントロピー符号化データ。次のマーカーまで読み飛ばす
                        while (pos + 1 < n) {
                            if ((b[pos].toInt() and 0xFF) == 0xFF) {
                                val next = b[pos + 1].toInt() and 0xFF
                                if (next == 0x00) {
                                    pos += 2 // スタッフド 0xFF
                                    continue
                                }
                                if (next == 0xFF) {
                                    pos++
                                    continue
                                }
                                if (next in 0xD0..0xD7) {
                                    pos += 2 // RSTn
                                    continue
                                }
                                break
                            }
                            pos++
                        }
                    }
                }
            }
        }
        return null
    }
}
