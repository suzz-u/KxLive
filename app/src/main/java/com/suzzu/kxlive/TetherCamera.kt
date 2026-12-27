package com.suzzu.kxlive

data class PollResult(
    val info: CameraInfo? = null,
    val jpeg: ByteArray? = null,
    /** 低解像度のプレビュー。フル解像度の JPEG より先に画面へ出すために使う。 */
    val previewJpeg: ByteArray? = null,
    val notice: String? = null,
    val captureFinished: Boolean = false,
    /** 連写でこのセッション中に取り込んだ枚数。 */
    val burstCount: Int = 0,
    /** カメラ内にまだ取り込む連写のバッファが残っている。 */
    val burstImporting: Boolean = false,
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
    /** ホワイトバランスの色味 (グリーン〜マゼンタ / ブルー〜アンバー、0〜14・7 が無調整) を調整する。 */
    fun applyWhiteBalanceAdjustment(wbMode: Int, mg: Int, ba: Int): CameraInfo?
    /** ドライブモード (単写 / 連写 / セルフタイマー / リモート) を切り替える。 */
    fun applyDriveMode(mode: DriveModeOption): CameraInfo?
    /** 保存しておいた露出設定のプリセットをまとめて反映する。 */
    fun applyPreset(preset: ExposurePreset): CameraInfo?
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

/** カメラのストレージにある既存の写真を一覧・取得・削除できるカメラ。 */
interface CameraImport {
    fun listPhotos(): List<CameraPhoto>
    fun loadThumbnail(photo: CameraPhoto): ByteArray?
    fun downloadPhoto(photo: CameraPhoto): ByteArray
    /** カメラのストレージから写真を削除する。 */
    fun deletePhoto(photo: CameraPhoto)
}
