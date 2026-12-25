package dev.powerfocus.focus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import java.time.ZoneId

/**
 * Bridges Focus sessions (both live running timers and completed/backfilled sessions) onto
 * PowerFocus's central Timeline as right-side [TemporalKind.ACTIVITY] events ("事件").
 */
object FocusTimelineBridge {
    const val FOCUS_SOURCE_PREFIX = "focus:"
    const val LIVE_SOURCE = "focus:live"

    /** Live observable active focus timer so the Timeline displays ongoing focus blocks immediately. */
    var activeTimer by mutableStateOf<ActiveTimerState?>(null)

    fun isFocusSource(source: String): Boolean =
        source == "focus" || source.startsWith(FOCUS_SOURCE_PREFIX)

    /** Projects the currently active/paused focus timer as a live right-side Timeline Event. */
    fun liveTimelineRecord(zone: ZoneId = ZoneId.systemDefault()): TemporalRecord? {
        val state = activeTimer?.takeIf { it.active && it.startedAtMillis > 0L } ?: return null
        val plannedSeconds = maxOf(state.targetSeconds, state.elapsedSeconds, 60)
        val endMillis = state.startedAtMillis + plannedSeconds * 1000L
        val title = state.boundTitle.trim().ifBlank { state.mode.label }
        return TemporalRecord(
            eventSeq = -990_001L,
            revision = 1L,
            kind = TemporalKind.ACTIVITY,
            title = title,
            notes = "进行中的专注时段（${state.mode.label}）",
            startMillis = state.startedAtMillis,
            endMillis = endMillis,
            source = LIVE_SOURCE,
            zoneId = zone.id,
            createdAtMillis = state.startedAtMillis,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    /** Builds a formal [TemporalKind.ACTIVITY] record from a completed/backfilled [FocusSessionRecord]. */
    fun toTimelineRecord(
        session: FocusSessionRecord,
        zone: ZoneId = ZoneId.systemDefault()
    ): TemporalRecord {
        val start = session.startedAtMillis
        val minDurationMillis = maxOf(1, session.durationMinutes) * 60_000L
        val end = maxOf(session.endedAtMillis, start + minDurationMillis)
        val cleanTitle = session.title.trim().ifBlank { session.mode.label }
        val notes = buildString {
            append("专注模式：").append(session.mode.label)
            append(" · 时长 ").append(session.durationMinutes).append(" 分钟")
            if (session.reflection.isNotBlank()) {
                append("\n回想：").append(session.reflection.trim())
            }
        }
        return TemporalRecord(
            eventSeq = 0L,
            revision = 1L,
            kind = TemporalKind.ACTIVITY,
            title = cleanTitle,
            notes = notes,
            startMillis = start,
            endMillis = end,
            source = FOCUS_SOURCE_PREFIX + session.id,
            zoneId = zone.id,
            createdAtMillis = start,
            updatedAtMillis = end
        )
    }

    /** Idempotently writes one or more [FocusSessionRecord]s into [PowerStore] as right-side Events. */
    fun syncSessionsToStore(
        store: PowerStore,
        sessions: List<FocusSessionRecord>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int {
        if (sessions.isEmpty()) return 0
        val existingSources = store.all()
            .asSequence()
            .filter { isFocusSource(it.source) }
            .mapTo(mutableSetOf()) { it.source }
        val missing = sessions.filter { (FOCUS_SOURCE_PREFIX + it.id) !in existingSources }
        if (missing.isEmpty()) return 0

        val batchId = store.beginMigration("focus")
        var imported = 0
        try {
            missing.forEach { session ->
                val rec = toTimelineRecord(session, zone)
                val outcome = store.importStructured(
                    record = rec,
                    externalId = "focus_${session.id}",
                    batchId = batchId,
                    source = rec.source
                )
                if (outcome is PowerStore.ImportOutcome.Imported) {
                    imported++
                }
            }
        } finally {
            store.finishMigration(batchId)
        }
        return imported
    }
}
