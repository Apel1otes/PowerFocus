package dev.powerfocus.ergonomics

import android.content.Context

/**
 * Ergonomics & accessibility preferences for PowerFocus.
 * Focused on single-hand thumb reachability, low-friction focus initiation,
 * tactile haptic feedback, and high-contrast legibility over glass surfaces.
 */
data class ErgonomicsConfig(
    val hapticsEnabled: Boolean = true,
    val highContrastGlass: Boolean = false,
    val defaultScoutMinutes: Int = 5,
    val showTimelineQuickFocus: Boolean = true
)

object ErgonomicsPrefs {
    private const val PREFS = "powerfocus_ergonomics"
    private const val KEY_HAPTICS = "haptics_enabled"
    private const val KEY_HIGH_CONTRAST = "high_contrast_glass"
    private const val KEY_SCOUT_MIN = "default_scout_minutes"
    private const val KEY_QUICK_FOCUS = "show_timeline_quick_focus"

    fun load(context: Context): ErgonomicsConfig {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ErgonomicsConfig(
            hapticsEnabled = sp.getBoolean(KEY_HAPTICS, true),
            highContrastGlass = sp.getBoolean(KEY_HIGH_CONTRAST, false),
            defaultScoutMinutes = sp.getInt(KEY_SCOUT_MIN, 5).coerceIn(1, 15),
            showTimelineQuickFocus = sp.getBoolean(KEY_QUICK_FOCUS, true)
        )
    }

    fun save(context: Context, config: ErgonomicsConfig) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HAPTICS, config.hapticsEnabled)
            .putBoolean(KEY_HIGH_CONTRAST, config.highContrastGlass)
            .putInt(KEY_SCOUT_MIN, config.defaultScoutMinutes.coerceIn(1, 15))
            .putBoolean(KEY_QUICK_FOCUS, config.showTimelineQuickFocus)
            .apply()
    }
}
