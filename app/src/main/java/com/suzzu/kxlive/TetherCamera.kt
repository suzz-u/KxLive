package com.suzzu.kxlive

data class PollResult(
    val info: CameraInfo? = null,
    val jpeg: ByteArray? = null,
    /** 低解像度のプレビュー。フル解像度の JPEG より先に画面へ出すために使う。 */
    val previewJpeg: ByteArray? = null,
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

/** 露出モード・シャッター・絞り・ISO・ホワイトバランスをアプリから設定できるカメラ。 */
interface ExposureControl {
    fun applyExposureMode(mode: ExposureModeOption): CameraInfo?
    fun applyShutterSpeed(shutter: Rational): CameraInfo?
    fun applyAperture(aperture: Rational): CameraInfo?
    fun applyIso(iso: Int, autoMin: Int, autoMax: Int): CameraInfo?
    fun applyWhiteBalance(wb: WhiteBalanceOption): CameraInfo?
}

/** AF (シャッター半押し)・AE ロック・グリーンボタンをアプリから操作できるカメラ。 */
interface ShootingControl {
    fun halfPressFocus(): CameraInfo?
    fun applyAeLock(locked: Boolean): CameraInfo?
    fun pressGreenButton(): CameraInfo?
}
