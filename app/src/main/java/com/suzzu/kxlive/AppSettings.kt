package com.suzzu.kxlive

import android.content.Context

enum class GridMode(val label: String) {
    NONE("なし"),
    THIRDS("三分割"),
    GOLDEN("黄金比"),
}

/** スライドショーで次の写真に進むまでの間隔 (秒) の選択肢。 */
val SLIDESHOW_SECONDS = listOf(2, 3, 5)

data class AppSettings(
    val brightness: Float = 0.8f,
    val keepScreenOn: Boolean = true,
    val gridMode: GridMode = GridMode.NONE,
    val shutterSound: Boolean = true,
    val vibration: Boolean = true,
    val autoConnect: Boolean = true,
    val showHistogram: Boolean = false,
    val slideshowSeconds: Int = 3,
    val slideshowRepeat: Boolean = false,
    val slideshowShuffle: Boolean = false,
)

data class RememberedCamera(val vendorId: Int, val productId: Int)

/** 表示・操作の設定を端末に保存する。 */
object SettingsStore {
    private const val PREFS_NAME = "kx_display_settings"
    private const val KEY_BRIGHTNESS = "brightness"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_GRID_MODE = "grid_mode"
    private const val KEY_SHUTTER_SOUND = "shutter_sound"
    private const val KEY_VIBRATION = "vibration"
    private const val KEY_AUTO_CONNECT = "auto_connect"
    private const val KEY_SHOW_HISTOGRAM = "show_histogram"
    private const val KEY_SLIDESHOW_SECONDS = "slideshow_seconds"
    private const val KEY_SLIDESHOW_REPEAT = "slideshow_repeat"
    private const val KEY_SLIDESHOW_SHUFFLE = "slideshow_shuffle"
    private const val KEY_LAST_VENDOR_ID = "last_vendor_id"
    private const val KEY_LAST_PRODUCT_ID = "last_product_id"

    fun load(context: Context): AppSettings {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val grid = runCatching {
            GridMode.valueOf(p.getString(KEY_GRID_MODE, GridMode.NONE.name) ?: GridMode.NONE.name)
        }.getOrDefault(GridMode.NONE)
        return AppSettings(
            brightness = p.getFloat(KEY_BRIGHTNESS, 0.8f).coerceIn(0.05f, 1f),
            keepScreenOn = p.getBoolean(KEY_KEEP_SCREEN_ON, true),
            gridMode = grid,
            shutterSound = p.getBoolean(KEY_SHUTTER_SOUND, true),
            vibration = p.getBoolean(KEY_VIBRATION, true),
            autoConnect = p.getBoolean(KEY_AUTO_CONNECT, true),
            showHistogram = p.getBoolean(KEY_SHOW_HISTOGRAM, false),
            slideshowSeconds = p.getInt(KEY_SLIDESHOW_SECONDS, 3)
                .takeIf { it in SLIDESHOW_SECONDS } ?: 3,
            slideshowRepeat = p.getBoolean(KEY_SLIDESHOW_REPEAT, false),
            slideshowShuffle = p.getBoolean(KEY_SLIDESHOW_SHUFFLE, false),
        )
    }

    fun save(context: Context, settings: AppSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_BRIGHTNESS, settings.brightness)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putString(KEY_GRID_MODE, settings.gridMode.name)
            .putBoolean(KEY_SHUTTER_SOUND, settings.shutterSound)
            .putBoolean(KEY_VIBRATION, settings.vibration)
            .putBoolean(KEY_AUTO_CONNECT, settings.autoConnect)
            .putBoolean(KEY_SHOW_HISTOGRAM, settings.showHistogram)
            .putInt(KEY_SLIDESHOW_SECONDS, settings.slideshowSeconds)
            .putBoolean(KEY_SLIDESHOW_REPEAT, settings.slideshowRepeat)
            .putBoolean(KEY_SLIDESHOW_SHUFFLE, settings.slideshowShuffle)
            .apply()
    }

    fun loadRememberedCamera(context: Context): RememberedCamera? {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val vendor = p.getInt(KEY_LAST_VENDOR_ID, -1)
        val product = p.getInt(KEY_LAST_PRODUCT_ID, -1)
        return if (vendor >= 0 && product >= 0) RememberedCamera(vendor, product) else null
    }

    fun saveRememberedCamera(context: Context, vendorId: Int, productId: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LAST_VENDOR_ID, vendorId)
            .putInt(KEY_LAST_PRODUCT_ID, productId)
            .apply()
    }
}
