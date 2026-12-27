package com.suzzu.kxlive

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/** セルフタイマーのカウントダウンやインターバル撮影の完了に合わせて合図の音を鳴らす。 */
class CountdownTone {
    private var tickTrack: AudioTrack? = null
    private var finalTrack: AudioTrack? = null
    private var completeTrack: AudioTrack? = null

    fun prepare() {
        if (tickTrack == null) tickTrack = buildTrack(TICK_HZ, 70, 0.45f)
        if (finalTrack == null) finalTrack = buildTrack(FINAL_HZ, 150, 0.75f)
        if (completeTrack == null) completeTrack = buildTrack(COMPLETE_HZ, 220, 0.7f)
    }

    /** 残り秒数の合図（低めの短い音）。 */
    fun tick() = play(tickTrack)

    /** 撮影直前の合図（高めの音）。 */
    fun final() = play(finalTrack)

    /** インターバル撮影の完了の合図。 */
    fun complete() = play(completeTrack)

    fun release() {
        runCatching { tickTrack?.release() }
        runCatching { finalTrack?.release() }
        runCatching { completeTrack?.release() }
        tickTrack = null
        finalTrack = null
        completeTrack = null
    }

    private fun play(track: AudioTrack?) {
        if (track == null) return
        runCatching { track.stop() }
        runCatching { track.reloadStaticData() }
        runCatching { track.play() }
    }

    private fun buildTrack(freqHz: Double, durationMs: Int, volume: Float): AudioTrack? = runCatching {
        val sampleRate = 44100
        val count = sampleRate * durationMs / 1000
        val samples = ShortArray(count)
        // 前後でプツッと鳴らないよう、端をなめらかに絞る
        val edge = (sampleRate * 4 / 1000).coerceAtMost(count / 2)
        for (i in 0 until count) {
            val env = when {
                i < edge -> i.toFloat() / edge
                i >= count - edge -> (count - i).toFloat() / edge
                else -> 1f
            }
            val v = sin(2.0 * PI * freqHz * i / sampleRate) * volume * env
            samples[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
            .also { it.write(samples, 0, samples.size) }
    }.getOrNull()

    private companion object {
        const val TICK_HZ = 880.0
        const val FINAL_HZ = 1760.0
        const val COMPLETE_HZ = 1318.5
    }
}
