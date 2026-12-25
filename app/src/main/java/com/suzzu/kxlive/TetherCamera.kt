package com.suzzu.kxlive

data class PollResult(
    val info: CameraInfo? = null,
    val jpeg: ByteArray? = null,
    val notice: String? = null,
    val captureFinished: Boolean = false,
)

/** カメラごとの違いを吸収するテザー用インターフェース。 */
interface TetherCamera {
    val name: String
    fun open(): CameraInfo?
    fun close()
    fun capture()
    fun poll(onBusy: (Boolean) -> Unit): PollResult
}
