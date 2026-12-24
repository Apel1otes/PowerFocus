package dev.powerfocus.widget

import android.content.Context
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfocus.focus.DailyCheckIn
import dev.powerfocus.focus.FocusStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class WidgetEventRow(
    val eventSeq: Long,
    val title: String,
    val timeLabel: String,
    val kindLabel: String
)

data class TodayTimelineSnapshot(
    val dateLabel: String,
    val rows: List<WidgetEventRow>,
    val totalTodayCount: Int
)

data class TodaySummarySnapshot(
    val dateLabel: String,
    val todayEventCount: Int,
    val pendingDraftCount: Int,
    val todayFocusMinutes: Int,
    val bestStreakDays: Int,
    val activeChainTitle: String
)

data class QuickFocusSnapshot(
    val todayFocusMinutes: Int,
    val checkIns: List<DailyCheckIn>
)

/** Pure snapshot builders shared by Glance widgets and unit tests. */
object WidgetSnapshots {
    private val DATE_FMT = DateTimeFormatter.ofPattern("M月d日 EEE", java.util.Locale.SIMPLIFIED_CHINESE)
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

    fun buildTodayTimeline(
        records: List<TemporalRecord>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): TodayTimelineSnapshot {
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val todayEvents = records
            .filter { "single" !in it.completedKeys && it.kind != TemporalKind.MEMO }
            .mapNotNull { rec ->
                val anchor = rec.anchorMillis() ?: return@mapNotNull null
                if (anchor in dayStart until dayEnd) rec to anchor else null
            }
            .sortedBy { it.second }

        val rows = todayEvents.take(4).map { (rec, anchor) ->
            val timeStr = if (rec.isDateOnlyDeadline()) "全天截止"
            else Instant.ofEpochMilli(anchor).atZone(zone).format(TIME_FMT)
            WidgetEventRow(
                eventSeq = rec.eventSeq,
                title = rec.title,
                timeLabel = timeStr,
                kindLabel = rec.kind.label
            )
        }
        return TodayTimelineSnapshot(
            dateLabel = today.format(DATE_FMT),
            rows = rows,
            totalTodayCount = todayEvents.size
        )
    }

    fun loadTodayTimeline(context: Context): TodayTimelineSnapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val store = PowerStore(context.applicationContext)
        return try {
            buildTodayTimeline(store.all(), today, zone)
        } finally {
            store.close()
        }
    }

    fun loadQuickFocus(context: Context): QuickFocusSnapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val store = FocusStore.get(context.applicationContext)
        return QuickFocusSnapshot(
            todayFocusMinutes = store.todayFocusMinutes(today, zone),
            checkIns = store.listCheckIns(today).take(3)
        )
    }

    fun loadTodaySummary(context: Context): TodaySummarySnapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val powerStore = PowerStore(context.applicationContext)
        val timeline = try {
            val all = powerStore.all()
            val pending = powerStore.pendingCount()
            buildTodayTimeline(all, today, zone) to pending
        } finally {
            powerStore.close()
        }
        val focusOverview = FocusStore.get(context.applicationContext).overview(today, zone)
        return TodaySummarySnapshot(
            dateLabel = today.format(DATE_FMT),
            todayEventCount = timeline.first.totalTodayCount,
            pendingDraftCount = timeline.second,
            todayFocusMinutes = focusOverview.todayMinutes,
            bestStreakDays = focusOverview.bestStreak,
            activeChainTitle = focusOverview.activeChainTitle ?: "未设置专注链"
        )
    }
}
