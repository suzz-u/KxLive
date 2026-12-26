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

/** カメラ内のストレージにある既存の写真。 */
data class CameraPhoto(
    val handle: Int,
    val storageId: Int,
    val name: String,
    val sizeBytes: Long,
    val format: Int,
) {
    val key: String get() = "$storageId:$handle"
}

/** カメラのストレージにある既存の写真を一覧・取得できるカメラ。 */
interface CameraImport {
    fun listPhotos(): List<CameraPhoto>
    fun loadThumbnail(photo: CameraPhoto): ByteArray?
    fun downloadPhoto(photo: CameraPhoto): ByteArray
}
