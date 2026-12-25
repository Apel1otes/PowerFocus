package dev.powerfocus.stats

import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfocus.bookkeeping.BookkeepingStore
import dev.powerfocus.course.CourseScheduleCommitter
import dev.powerfocus.focus.FocusStore
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorStore
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class StatsRange(val label: String, val days: Int) {
    DAYS_7("近 7 天", 7),
    DAYS_30("近 30 天", 30)
}

data class DailyFocusPoint(
    val date: LocalDate,
    val minutes: Int
)

data class FocusStatsSummary(
    val totalMinutes: Int,
    val sessionCount: Int,
    val averageDailyMinutes: Int,
    val bestStreakDays: Int,
    val dailySeries: List<DailyFocusPoint>,
    val modeMinutes: Map<FocusTimerMode, Int>,
    val topTopics: List<Pair<String, Int>>
)

data class BookkeepingStatsSummary(
    val netExpenseCents: Long,
    val incomeCents: Long,
    val refundCents: Long,
    val totalBalanceCents: Long,
    val budgetCents: Long?,
    val topCategories: List<Pair<String, Long>>
)

data class ScheduleStatsSummary(
    val totalEvents: Int,
    val courseCount: Int,
    val deadlineCount: Int,
    val completedTrackingCount: Int,
    val pendingDraftCount: Int
)

data class MonitorStatsSummary(
    val enabled: Boolean,
    val presetLabel: String,
    val violationsToday: Int,
    val violationsInRange: Int,
    val returnedToFocusCount: Int,
    val topTriggeredApps: List<Pair<String, Int>>
)

data class UnifiedStatsSnapshot(
    val range: StatsRange,
    val focus: FocusStatsSummary,
    val bookkeeping: BookkeepingStatsSummary,
    val schedule: ScheduleStatsSummary,
    val monitor: MonitorStatsSummary
)

/**
 * Clean-room cross-module aggregator computing Focus, Bookkeeping, Schedule/Course, and App Monitor
 * insights purely on-device (GPL-2.0).
 */
object StatsAggregator {
    fun buildSnapshot(
        range: StatsRange,
        focusStore: FocusStore,
        bookkeepingStore: BookkeepingStore,
        powerStore: PowerStore,
        monitorStore: MonitorStore,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): UnifiedStatsSnapshot {
        val startDate = today.minusDays((range.days - 1).toLong())
        val startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()

        // 1. Focus aggregation
        val sessions = focusStore.recentSessions(limit = 400).filter { it.endedAtMillis >= startMillis }
        val totalFocusMin = sessions.sumOf { it.durationMinutes }
        val byDate = mutableMapOf<LocalDate, Int>()
        val byMode = linkedMapOf<FocusTimerMode, Int>()
        val byTopic = mutableMapOf<String, Int>()
        for (s in sessions) {
            val d = Instant.ofEpochMilli(s.endedAtMillis).atZone(zone).toLocalDate()
            byDate[d] = (byDate[d] ?: 0) + s.durationMinutes
            byMode[s.mode] = (byMode[s.mode] ?: 0) + s.durationMinutes
            val key = s.title.trim().ifBlank { "自由专注" }
            byTopic[key] = (byTopic[key] ?: 0) + s.durationMinutes
        }
        val seriesDays = if (range == StatsRange.DAYS_7) 7 else 14
        val seriesStart = today.minusDays((seriesDays - 1).toLong())
        val dailySeries = (0 until seriesDays).map { offset ->
            val d = seriesStart.plusDays(offset.toLong())
            DailyFocusPoint(d, byDate[d] ?: 0)
        }
        val focusOverview = focusStore.overview(today, zone)
        val focusStats = FocusStatsSummary(
            totalMinutes = totalFocusMin,
            sessionCount = sessions.size,
            averageDailyMinutes = totalFocusMin / range.days,
            bestStreakDays = focusOverview.bestStreak,
            dailySeries = dailySeries,
            modeMinutes = byMode,
            topTopics = byTopic.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        )

        // 2. Bookkeeping aggregation (current month summary + account balances)
        val ym = YearMonth.from(today)
        val monthSummary = bookkeepingStore.monthlySummary(ym, zone)
        val accounts = bookkeepingStore.accounts()
        val bookkeepingStats = BookkeepingStatsSummary(
            netExpenseCents = monthSummary.netExpenseCents,
            incomeCents = monthSummary.incomeCents,
            refundCents = monthSummary.refundCents,
            totalBalanceCents = accounts.sumOf { it.balanceCents },
            budgetCents = monthSummary.budgetCents.takeIf { it > 0L },
            topCategories = monthSummary.categoryBreakdown
                .sortedByDescending { it.amountCents }
                .take(6)
                .map { it.category to it.amountCents }
        )

        // 3. Schedule / Course aggregation
        val records = powerStore.all().filter { it.enabled }
        val courseCount = records.count { CourseScheduleCommitter.isCourseSource(it.source) }
        val deadlineCount = records.count { it.kind == TemporalKind.DEADLINE }
        val completedCount = records.sumOf { it.completedKeys.size }
        val pendingDrafts = powerStore.pendingCount()
        val scheduleStats = ScheduleStatsSummary(
            totalEvents = records.size,
            courseCount = courseCount,
            deadlineCount = deadlineCount,
            completedTrackingCount = completedCount,
            pendingDraftCount = pendingDrafts
        )

        // 4. App Monitor aggregation
        val mSettings = monitorStore.loadSettings()
        val mLogs = monitorStore.recentLogs(sinceMillis = startMillis, limit = 300)
        val violationsInRange = mLogs.count { it.action == "REMINDED" || it.action == "INTERCEPTED" }
        val returnedToFocus = mLogs.count { it.action == "RETURNED_FOCUS" }
        val topApps = mLogs
            .filter { it.action == "REMINDED" || it.action == "INTERCEPTED" }
            .groupingBy { it.appLabel }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }
        val monitorStats = MonitorStatsSummary(
            enabled = mSettings.enabled,
            presetLabel = mSettings.preset.label,
            violationsToday = monitorStore.todayViolations(today, zone),
            violationsInRange = violationsInRange,
            returnedToFocusCount = returnedToFocus,
            topTriggeredApps = topApps
        )

        return UnifiedStatsSnapshot(
            range = range,
            focus = focusStats,
            bookkeeping = bookkeepingStats,
            schedule = scheduleStats,
            monitor = monitorStats
        )
    }
}
