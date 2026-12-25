package dev.powerfocus.monitor

import android.app.usage.UsageStatsManager
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * Isolated SQLite + SharedPreferences persistence for PowerFocus App Monitor (`powerfocus_monitor.db`).
 */
class MonitorStore(
    private val appContext: Context,
    databaseName: String = DATABASE_NAME
) : SQLiteOpenHelper(appContext.applicationContext, databaseName, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE monitored_apps(
                 package_name TEXT PRIMARY KEY,
                 app_label TEXT NOT NULL,
                 session_limit_min INTEGER NOT NULL,
                 daily_limit_min INTEGER NOT NULL,
                 grace_sec INTEGER NOT NULL,
                 enabled INTEGER NOT NULL DEFAULT 1
               )"""
        )
        db.execSQL(
            """CREATE TABLE monitor_logs(
                 id TEXT PRIMARY KEY,
                 package_name TEXT NOT NULL,
                 app_label TEXT NOT NULL,
                 occurred_ms INTEGER NOT NULL,
                 stay_min INTEGER NOT NULL,
                 action TEXT NOT NULL,
                 course_title TEXT
               )"""
        )
        db.execSQL("CREATE INDEX idx_monitor_logs_time ON monitor_logs(occurred_ms DESC)")

        // Seed 3 popular entertainment rules (inactive until user enables Monitor + grants permissions)
        val preset = MonitorPreset.BALANCED
        listOf(
            "com.ss.android.ugc.aweme" to "抖音",
            "tv.danmaku.bili" to "哔哩哔哩",
            "com.xingin.xhs" to "小红书"
        ).forEach { (pkg, label) ->
            db.insert("monitored_apps", null, ContentValues().apply {
                put("package_name", pkg)
                put("app_label", label)
                put("session_limit_min", preset.defaultSessionLimitMin)
                put("daily_limit_min", preset.defaultDailyLimitMin)
                put("grace_sec", preset.defaultGraceSec)
                put("enabled", 1)
            })
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // --- Settings -------------------------------------------------------------------------------

    fun loadSettings(): MonitorSettings {
        val sp = appContext.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val preset = runCatching {
            MonitorPreset.valueOf(sp.getString(KEY_PRESET, MonitorPreset.BALANCED.name).orEmpty())
        }.getOrDefault(MonitorPreset.BALANCED)
        val whitelist = sp.getStringSet(KEY_WHITELIST, emptySet()).orEmpty().toSet()
        return MonitorSettings(
            enabled = sp.getBoolean(KEY_ENABLED, false),
            preset = preset,
            courseGuardEnabled = sp.getBoolean(KEY_COURSE_GUARD, true),
            courseSessionLimitMinutes = sp.getInt(KEY_COURSE_LIMIT, 5).coerceIn(1, 30),
            focusAutoPauseEnabled = sp.getBoolean(KEY_FOCUS_PAUSE, false),
            focusAutoPauseGraceSeconds = sp.getInt(KEY_FOCUS_PAUSE_GRACE, 15).coerceIn(5, 60),
            focusWhitelistPackages = whitelist
        )
    }

    fun saveSettings(settings: MonitorSettings) {
        appContext.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putString(KEY_PRESET, settings.preset.name)
            .putBoolean(KEY_COURSE_GUARD, settings.courseGuardEnabled)
            .putInt(KEY_COURSE_LIMIT, settings.courseSessionLimitMinutes.coerceIn(1, 30))
            .putBoolean(KEY_FOCUS_PAUSE, settings.focusAutoPauseEnabled)
            .putInt(KEY_FOCUS_PAUSE_GRACE, settings.focusAutoPauseGraceSeconds.coerceIn(5, 60))
            .putStringSet(KEY_WHITELIST, settings.focusWhitelistPackages)
            .apply()
    }

    fun applyPreset(preset: MonitorPreset): MonitorSettings {
        val updated = loadSettings().copy(preset = preset)
        saveSettings(updated)
        writableDatabase.update(
            "monitored_apps",
            ContentValues().apply {
                put("session_limit_min", preset.defaultSessionLimitMin)
                put("daily_limit_min", preset.defaultDailyLimitMin)
                put("grace_sec", preset.defaultGraceSec)
            },
            null,
            null
        )
        return updated
    }

    fun recordSnooze(packageName: String, durationMinutes: Int, nowMillis: Long = System.currentTimeMillis()) {
        appContext.applicationContext.getSharedPreferences(PREFS_SNOOZE, Context.MODE_PRIVATE).edit()
            .putLong(packageName, nowMillis + durationMinutes * 60_000L)
            .apply()
    }

    fun snoozedUntil(packageName: String): Long =
        appContext.applicationContext.getSharedPreferences(PREFS_SNOOZE, Context.MODE_PRIVATE)
            .getLong(packageName, 0L)

    // --- Rules CRUD -----------------------------------------------------------------------------

    fun listRules(): List<MonitoredAppRule> = readableDatabase.rawQuery(
        "SELECT package_name,app_label,session_limit_min,daily_limit_min,grace_sec,enabled FROM monitored_apps ORDER BY enabled DESC, app_label ASC",
        null
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    MonitoredAppRule(
                        packageName = c.getString(0),
                        appLabel = c.getString(1),
                        sessionLimitMinutes = c.getInt(2),
                        dailyLimitMinutes = c.getInt(3),
                        graceSeconds = c.getInt(4),
                        enabled = c.getInt(5) != 0
                    )
                )
            }
        }
    }

    fun upsertRule(rule: MonitoredAppRule) {
        writableDatabase.insertWithOnConflict(
            "monitored_apps",
            null,
            ContentValues().apply {
                put("package_name", rule.packageName.trim())
                put("app_label", rule.appLabel.trim().ifBlank { rule.packageName.trim() })
                put("session_limit_min", rule.sessionLimitMinutes.coerceIn(1, 360))
                put("daily_limit_min", rule.dailyLimitMinutes.coerceIn(1, 720))
                put("grace_sec", rule.graceSeconds.coerceIn(5, 300))
                put("enabled", if (rule.enabled) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteRule(packageName: String) {
        writableDatabase.delete("monitored_apps", "package_name=?", arrayOf(packageName))
    }

    // --- Logs & Usage Stats ---------------------------------------------------------------------

    fun logEvent(event: MonitorEventLog) {
        writableDatabase.insertWithOnConflict(
            "monitor_logs",
            null,
            ContentValues().apply {
                put("id", event.id)
                put("package_name", event.packageName)
                put("app_label", event.appLabel)
                put("occurred_ms", event.occurredAtMillis)
                put("stay_min", event.stayMinutes)
                put("action", event.action)
                put("course_title", event.courseTitle)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun recentLogs(sinceMillis: Long = 0L, limit: Int = 80): List<MonitorEventLog> = readableDatabase.rawQuery(
        """SELECT id,package_name,app_label,occurred_ms,stay_min,action,course_title
           FROM monitor_logs WHERE occurred_ms >= ? ORDER BY occurred_ms DESC LIMIT ?""",
        arrayOf(sinceMillis.toString(), limit.toString())
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    MonitorEventLog(
                        id = c.getString(0),
                        packageName = c.getString(1),
                        appLabel = c.getString(2),
                        occurredAtMillis = c.getLong(3),
                        stayMinutes = c.getInt(4),
                        action = c.getString(5),
                        courseTitle = if (c.isNull(6)) null else c.getString(6)
                    )
                )
            }
        }
    }

    fun violationsCountSince(sinceMillis: Long): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM monitor_logs WHERE occurred_ms >= ? AND action IN ('REMINDED','INTERCEPTED')",
        arrayOf(sinceMillis.toString())
    ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun todayViolations(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int =
        violationsCountSince(today.atStartOfDay(zone).toInstant().toEpochMilli())

    /** Reads real Android UsageStats minutes for today when user granted Usage Access permission. */
    fun queryTodayUsageMinutes(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Map<String, Int> {
        if (!MonitorPermissionHelper.hasUsageStatsAccess(appContext)) return emptyMap()
        return runCatching {
            val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
            val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = System.currentTimeMillis()
            usm.queryAndAggregateUsageStats(start, end)
                .mapValues { (_, stat) -> (stat.totalTimeInForeground / 60_000L).toInt() }
                .filterValues { it > 0 }
        }.getOrDefault(emptyMap())
    }

    // --- Backup serialization helpers -----------------------------------------------------------

    fun exportJson(): JSONObject {
        val settings = loadSettings()
        return JSONObject().apply {
            put("settings", JSONObject().apply {
                put("enabled", settings.enabled)
                put("preset", settings.preset.name)
                put("courseGuardEnabled", settings.courseGuardEnabled)
                put("courseSessionLimitMinutes", settings.courseSessionLimitMinutes)
                put("focusAutoPauseEnabled", settings.focusAutoPauseEnabled)
                put("focusAutoPauseGraceSeconds", settings.focusAutoPauseGraceSeconds)
                put("focusWhitelistPackages", JSONArray(settings.focusWhitelistPackages.toList()))
            })
            put("rules", JSONArray().apply {
                listRules().forEach { r ->
                    put(JSONObject().apply {
                        put("packageName", r.packageName)
                        put("appLabel", r.appLabel)
                        put("sessionLimitMinutes", r.sessionLimitMinutes)
                        put("dailyLimitMinutes", r.dailyLimitMinutes)
                        put("graceSeconds", r.graceSeconds)
                        put("enabled", r.enabled)
                    })
                }
            })
            put("logs", JSONArray().apply {
                recentLogs(sinceMillis = 0L, limit = 300).forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id)
                        put("packageName", l.packageName)
                        put("appLabel", l.appLabel)
                        put("occurredAtMillis", l.occurredAtMillis)
                        put("stayMinutes", l.stayMinutes)
                        put("action", l.action)
                        if (l.courseTitle != null) put("courseTitle", l.courseTitle)
                    })
                }
            })
        }
    }

    fun importJson(obj: JSONObject): Int {
        obj.optJSONObject("settings")?.let { s ->
            val preset = runCatching { MonitorPreset.valueOf(s.optString("preset")) }.getOrDefault(MonitorPreset.BALANCED)
            val wlArr = s.optJSONArray("focusWhitelistPackages")
            val wl = buildSet {
                if (wlArr != null) for (i in 0 until wlArr.length()) {
                    wlArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            saveSettings(
                MonitorSettings(
                    enabled = s.optBoolean("enabled", false),
                    preset = preset,
                    courseGuardEnabled = s.optBoolean("courseGuardEnabled", true),
                    courseSessionLimitMinutes = s.optInt("courseSessionLimitMinutes", 5),
                    focusAutoPauseEnabled = s.optBoolean("focusAutoPauseEnabled", false),
                    focusAutoPauseGraceSeconds = s.optInt("focusAutoPauseGraceSeconds", 15),
                    focusWhitelistPackages = wl
                )
            )
        }
        var count = 0
        obj.optJSONArray("rules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val pkg = r.optString("packageName").trim()
                if (pkg.isBlank()) continue
                upsertRule(
                    MonitoredAppRule(
                        packageName = pkg,
                        appLabel = r.optString("appLabel", pkg),
                        sessionLimitMinutes = r.optInt("sessionLimitMinutes", 20),
                        dailyLimitMinutes = r.optInt("dailyLimitMinutes", 90),
                        graceSeconds = r.optInt("graceSeconds", 30),
                        enabled = r.optBoolean("enabled", true)
                    )
                )
                count++
            }
        }
        obj.optJSONArray("logs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val l = arr.optJSONObject(i) ?: continue
                val pkg = l.optString("packageName").trim()
                if (pkg.isBlank()) continue
                logEvent(
                    MonitorEventLog(
                        id = l.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        packageName = pkg,
                        appLabel = l.optString("appLabel", pkg),
                        occurredAtMillis = l.optLong("occurredAtMillis", System.currentTimeMillis()),
                        stayMinutes = l.optInt("stayMinutes", 0),
                        action = l.optString("action", "REMINDED"),
                        courseTitle = l.optString("courseTitle").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        return count
    }

    companion object {
        const val DATABASE_NAME = "powerfocus_monitor.db"
        const val VERSION = 1
        private const val PREFS = "powerfocus_monitor_prefs"
        private const val PREFS_SNOOZE = "powerfocus_monitor_snooze"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PRESET = "preset"
        private const val KEY_COURSE_GUARD = "course_guard"
        private const val KEY_COURSE_LIMIT = "course_limit_min"
        private const val KEY_FOCUS_PAUSE = "focus_auto_pause"
        private const val KEY_FOCUS_PAUSE_GRACE = "focus_auto_pause_grace_sec"
        private const val KEY_WHITELIST = "focus_whitelist"

        @Volatile
        private var instance: MonitorStore? = null

        fun get(context: Context): MonitorStore = instance ?: synchronized(this) {
            instance ?: MonitorStore(context.applicationContext).also { instance = it }
        }
    }
}
