package dev.powerfocus.backup

import android.content.Context
import dev.powerfocus.bookkeeping.BookkeepingStore
import dev.powerfocus.bookkeeping.EntryType
import dev.powerfocus.bookkeeping.LedgerEntry
import dev.powerfocus.ergonomics.ErgonomicsConfig
import dev.powerfocus.ergonomics.ErgonomicsPrefs
import dev.powerfocus.ergonomics.NavigationLayoutPrefs
import dev.powerfocus.focus.FocusSessionRecord
import dev.powerfocus.focus.FocusStore
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorStore
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.util.UUID

data class UnifiedBackupReport(
    val focusSessions: Int,
    val checkIns: Int,
    val ledgerEntries: Int,
    val monitorRules: Int
)

/**
 * Clean-room unified JSON snapshot export/restore for all PowerFocus extension stores
 * (Focus + Bookkeeping + App Monitor + Navigation/Ergonomics prefs).
 * Intentionally kept orthogonal to PowerCal's frozen schedule `BackupEnvelope`.
 */
object UnifiedBackupCodec {
    const val FORMAT = "powerfocus-unified-backup-v1"

    fun exportJson(
        context: Context,
        focusStore: FocusStore = FocusStore.get(context),
        bookkeepingStore: BookkeepingStore = BookkeepingStore.get(context),
        monitorStore: MonitorStore = MonitorStore.get(context)
    ): String {
        val sessions = focusStore.recentSessions(limit = 1000)
        val checkIns = focusStore.listCheckIns()
        val entries = bookkeepingStore.allEntries(limit = 5000)
        val ergo = ErgonomicsPrefs.load(context)
        val navSlots = NavigationLayoutPrefs.load(context)

        val root = JSONObject().apply {
            put("format", FORMAT)
            put("exportedAtMillis", System.currentTimeMillis())
            put("focus", JSONObject().apply {
                put("checkIns", JSONArray().apply {
                    checkIns.forEach { ci ->
                        put(JSONObject().apply {
                            put("id", ci.id)
                            put("title", ci.title)
                            put("targetMinutes", ci.targetMinutes)
                        })
                    }
                })
                put("sessions", JSONArray().apply {
                    sessions.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("startedAtMillis", s.startedAtMillis)
                            put("endedAtMillis", s.endedAtMillis)
                            put("durationMinutes", s.durationMinutes)
                            put("mode", s.mode.name)
                            put("title", s.title)
                            put("reflection", s.reflection)
                        })
                    }
                })
            })
            put("bookkeeping", JSONObject().apply {
                put("entries", JSONArray().apply {
                    entries.forEach { e ->
                        put(JSONObject().apply {
                            put("id", e.id)
                            put("type", e.type.name)
                            put("amountCents", e.amountCents)
                            put("category", e.category)
                            put("accountId", e.accountId)
                            put("merchant", e.merchant)
                            put("note", e.note)
                            put("occurredAtMillis", e.occurredAtMillis)
                            if (e.dedupHash != null) put("dedupHash", e.dedupHash)
                        })
                    }
                })
            })
            put("monitor", monitorStore.exportJson())
            put("ergonomics", JSONObject().apply {
                put("hapticsEnabled", ergo.hapticsEnabled)
                put("highContrastGlass", ergo.highContrastGlass)
                put("defaultScoutMinutes", ergo.defaultScoutMinutes)
                put("showTimelineQuickFocus", ergo.showTimelineQuickFocus)
            })
            put("navigation", NavigationLayoutPrefs.exportJson(navSlots))
        }
        return root.toString(2)
    }

    fun restoreJson(
        context: Context,
        rawJson: String,
        focusStore: FocusStore = FocusStore.get(context),
        bookkeepingStore: BookkeepingStore = BookkeepingStore.get(context),
        monitorStore: MonitorStore = MonitorStore.get(context),
        zone: ZoneId = ZoneId.systemDefault()
    ): UnifiedBackupReport {
        val root = JSONObject(rawJson)
        require(root.optString("format") == FORMAT) { "不是有效的 PowerFocus 统一备份文件" }

        var restoredSessions = 0
        var restoredCheckIns = 0
        var restoredLedger = 0
        var restoredMonitor = 0

        root.optJSONObject("focus")?.let { fObj ->
            val existingCheckInTitles = focusStore.listCheckIns().map { it.title }.toSet()
            fObj.optJSONArray("checkIns")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    if (title.isBlank() || title in existingCheckInTitles) continue
                    focusStore.createCheckIn(title, o.optInt("targetMinutes", 25))
                    restoredCheckIns++
                }
            }
            val existingSessionIds = focusStore.recentSessions(2000).map { it.id }.toSet()
            fObj.optJSONArray("sessions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                    if (id in existingSessionIds) continue
                    val mode = runCatching { FocusTimerMode.valueOf(o.optString("mode")) }
                        .getOrDefault(FocusTimerMode.MANUAL)
                    focusStore.recordSession(
                        FocusSessionRecord(
                            id = id,
                            startedAtMillis = o.optLong("startedAtMillis"),
                            endedAtMillis = o.optLong("endedAtMillis"),
                            durationMinutes = o.optInt("durationMinutes", 1).coerceAtLeast(1),
                            mode = mode,
                            title = o.optString("title", "补录专注"),
                            reflection = o.optString("reflection")
                        ),
                        zone = zone
                    )
                    restoredSessions++
                }
            }
        }

        root.optJSONObject("bookkeeping")?.optJSONArray("entries")?.let { arr ->
            val existingIds = bookkeepingStore.allEntries(5000).map { it.id }.toSet()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                if (id in existingIds) continue
                val type = runCatching { EntryType.valueOf(o.optString("type")) }.getOrDefault(EntryType.EXPENSE)
                bookkeepingStore.addEntry(
                    LedgerEntry(
                        id = id,
                        type = type,
                        amountCents = o.optLong("amountCents", 0L).coerceAtLeast(1L),
                        category = o.optString("category", "其他"),
                        accountId = o.optString("accountId", "acc_wechat"),
                        merchant = o.optString("merchant"),
                        note = o.optString("note"),
                        occurredAtMillis = o.optLong("occurredAtMillis", System.currentTimeMillis()),
                        dedupHash = o.optString("dedupHash").takeIf { it.isNotBlank() }
                    )
                )
                restoredLedger++
            }
        }

        root.optJSONObject("monitor")?.let { mObj ->
            restoredMonitor = monitorStore.importJson(mObj)
        }

        root.optJSONObject("ergonomics")?.let { eObj ->
            ErgonomicsPrefs.save(
                context,
                ErgonomicsConfig(
                    hapticsEnabled = eObj.optBoolean("hapticsEnabled", true),
                    highContrastGlass = eObj.optBoolean("highContrastGlass", false),
                    defaultScoutMinutes = eObj.optInt("defaultScoutMinutes", 5),
                    showTimelineQuickFocus = eObj.optBoolean("showTimelineQuickFocus", true)
                )
            )
        }

        root.optJSONArray("navigation")?.let { navArr ->
            NavigationLayoutPrefs.save(context, NavigationLayoutPrefs.parseJson(navArr.toString()))
        }

        return UnifiedBackupReport(
            focusSessions = restoredSessions,
            checkIns = restoredCheckIns,
            ledgerEntries = restoredLedger,
            monitorRules = restoredMonitor
        )
    }
}
