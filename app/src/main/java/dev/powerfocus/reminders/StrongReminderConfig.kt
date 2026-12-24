package dev.powerfocus.reminders

import android.content.Context
import java.time.LocalTime

/**
 * Clean-room Wakeup-style strong reminder & alarm-stream TTS configuration (GPL-2.0).
 */
data class StrongReminderSettings(
    val fullScreenCardEnabled: Boolean = true,
    val ttsEnabled: Boolean = true,
    val ttsTemplate: String = "{title}，时间到了。{location}",
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val accentColorHex: Long = 0xFF76A9FAL
)

object StrongReminderPrefs {
    private const val PREFS = "powerfocus_strong_reminders"
    private const val KEY_FULLSCREEN = "fullscreen_card"
    private const val KEY_TTS = "tts_enabled"
    private const val KEY_TEMPLATE = "tts_template"
    private const val KEY_QUIET = "quiet_enabled"
    private const val KEY_QUIET_START = "quiet_start"
    private const val KEY_QUIET_END = "quiet_end"
    private const val KEY_ACCENT = "accent_color_hex"

    val ACCENT_PALETTE: List<Pair<String, Long>> = listOf(
        "平静蓝" to 0xFF76A9FAL,
        "琥珀橙" to 0xFFE6A23CL,
        "松石青" to 0xFF4FD1C5L,
        "珊瑚红" to 0xFFF87171L
    )

    fun load(context: Context): StrongReminderSettings {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return StrongReminderSettings(
            fullScreenCardEnabled = sp.getBoolean(KEY_FULLSCREEN, true),
            ttsEnabled = sp.getBoolean(KEY_TTS, true),
            ttsTemplate = sp.getString(KEY_TEMPLATE, "{title}，时间到了。{location}").orEmpty()
                .ifBlank { "{title}，时间到了。" },
            quietHoursEnabled = sp.getBoolean(KEY_QUIET, false),
            quietStartHour = sp.getInt(KEY_QUIET_START, 23).coerceIn(0, 23),
            quietEndHour = sp.getInt(KEY_QUIET_END, 7).coerceIn(0, 23),
            accentColorHex = sp.getLong(KEY_ACCENT, 0xFF76A9FAL)
        )
    }

    fun save(context: Context, settings: StrongReminderSettings) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_FULLSCREEN, settings.fullScreenCardEnabled)
            .putBoolean(KEY_TTS, settings.ttsEnabled)
            .putString(KEY_TEMPLATE, settings.ttsTemplate.trim().take(160))
            .putBoolean(KEY_QUIET, settings.quietHoursEnabled)
            .putInt(KEY_QUIET_START, settings.quietStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END, settings.quietEndHour.coerceIn(0, 23))
            .putLong(KEY_ACCENT, settings.accentColorHex)
            .apply()
    }

    fun isInQuietWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
        val h = hour.coerceIn(0, 23)
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        return if (s == e) false
        else if (s < e) h in s until e
        else h >= s || h < e
    }

    fun shouldSpeakNow(settings: StrongReminderSettings, nowHour: Int = LocalTime.now().hour): Boolean {
        if (!settings.ttsEnabled) return false
        if (settings.quietHoursEnabled && isInQuietWindow(nowHour, settings.quietStartHour, settings.quietEndHour)) {
            return false
        }
        return true
    }

    fun renderTtsScript(
        template: String,
        title: String,
        location: String = "",
        summary: String = ""
    ): String {
        val locText = if (location.isNotBlank()) "地点：$location" else ""
        return template
            .replace("{title}", title.trim())
            .replace("{location}", locText)
            .replace("{summary}", summary.trim())
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { title.trim().ifBlank { "日程提醒时间到了" } }
    }
}
