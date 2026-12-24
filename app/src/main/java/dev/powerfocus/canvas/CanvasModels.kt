package dev.powerfocus.canvas

import android.content.Context
import java.time.LocalTime

/**
 * Clean-room Canvas LMS sync configuration and daytime scheduling policy (GPL-2.0).
 * Network requests are only ever sent to the user's configured Canvas base URL.
 */
data class CanvasConfig(
    val baseUrl: String = "",
    val apiToken: String = "",
    val autoSyncDaytime: Boolean = false,
    val lastSyncMillis: Long = 0L,
    val lastSyncSummary: String = ""
) {
    val configured: Boolean
        get() = baseUrl.isNotBlank() && apiToken.isNotBlank()
}

data class CanvasCourse(
    val id: Long,
    val name: String,
    val courseCode: String = ""
)

data class CanvasAssignment(
    val courseId: Long,
    val courseName: String,
    val assignmentId: Long,
    val title: String,
    val dueAtMillis: Long,
    val htmlUrl: String = "",
    val submitted: Boolean = false
)

object CanvasDaytimePolicy {
    /** Daytime sync window: 08:00..22:59 local time. Overnight 23:00..07:59 is skipped. */
    fun isWithinDaytimeWindow(hourOfDay: Int): Boolean = hourOfDay in 8..22

    fun isNowWithinDaytimeWindow(): Boolean = isWithinDaytimeWindow(LocalTime.now().hour)
}

object CanvasConfigStore {
    private const val PREFS = "powerfocus_canvas_config"
    private const val KEY_URL = "base_url"
    private const val KEY_TOKEN = "api_token"
    private const val KEY_AUTO = "auto_sync_daytime"
    private const val KEY_LAST_MS = "last_sync_ms"
    private const val KEY_LAST_SUMMARY = "last_sync_summary"

    fun load(context: Context): CanvasConfig {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return CanvasConfig(
            baseUrl = sp.getString(KEY_URL, "").orEmpty(),
            apiToken = sp.getString(KEY_TOKEN, "").orEmpty(),
            autoSyncDaytime = sp.getBoolean(KEY_AUTO, false),
            lastSyncMillis = sp.getLong(KEY_LAST_MS, 0L),
            lastSyncSummary = sp.getString(KEY_LAST_SUMMARY, "").orEmpty()
        )
    }

    fun save(context: Context, config: CanvasConfig) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_URL, normalizeBaseUrl(config.baseUrl))
            .putString(KEY_TOKEN, config.apiToken.trim())
            .putBoolean(KEY_AUTO, config.autoSyncDaytime)
            .putLong(KEY_LAST_MS, config.lastSyncMillis)
            .putString(KEY_LAST_SUMMARY, config.lastSyncSummary)
            .apply()
    }

    fun recordSyncResult(context: Context, summary: String, atMillis: Long = System.currentTimeMillis()) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_MS, atMillis)
            .putString(KEY_LAST_SUMMARY, summary)
            .apply()
    }

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
        else "https://$trimmed"
    }
}
