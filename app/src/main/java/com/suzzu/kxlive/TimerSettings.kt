package com.suzzu.kxlive

import android.content.Context

/** タイマー (セルフタイマー / インターバル撮影) の設定。 */
data class TimerSettings(
    val selfTimerSeconds: Int = 0,
    val intervalSeconds: Int = 10,
    val intervalCount: Int = 10,
)

/** タイマーの設定を端末に保存する。 */
object TimerStore {
    private const val PREFS_NAME = "kx_timer_settings"
    private const val KEY_SELF_TIMER = "self_timer_seconds"
    private const val KEY_INTERVAL_SECONDS = "interval_seconds"
    private const val KEY_INTERVAL_COUNT = "interval_count"

    fun load(context: Context): TimerSettings {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TimerSettings(
            selfTimerSeconds = p.getInt(KEY_SELF_TIMER, 0).coerceIn(0, 60),
            intervalSeconds = p.getInt(KEY_INTERVAL_SECONDS, 10).coerceIn(1, 3600),
            intervalCount = p.getInt(KEY_INTERVAL_COUNT, 10).coerceIn(1, 999),
        )
    }

    fun save(context: Context, settings: TimerSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SELF_TIMER, settings.selfTimerSeconds)
            .putInt(KEY_INTERVAL_SECONDS, settings.intervalSeconds)
            .putInt(KEY_INTERVAL_COUNT, settings.intervalCount)
            .apply()
    }
}
