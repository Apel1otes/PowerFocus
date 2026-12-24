package dev.powerfocus.reminders

import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfocus.widget.WidgetSnapshots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StrongReminderAndWidgetTest {
    @Test
    fun overnightQuietWindowHandlesMidnightWrap() {
        assertTrue(StrongReminderPrefs.isInQuietWindow(hour = 23, startHour = 23, endHour = 7))
        assertTrue(StrongReminderPrefs.isInQuietWindow(hour = 3, startHour = 23, endHour = 7))
        assertFalse(StrongReminderPrefs.isInQuietWindow(hour = 7, startHour = 23, endHour = 7))
        assertFalse(StrongReminderPrefs.isInQuietWindow(hour = 14, startHour = 23, endHour = 7))
    }

    @Test
    fun rendersTtsScriptCleanly() {
        val withLoc = StrongReminderPrefs.renderTtsScript(
            "{title}，时间到了。{location}",
            title = "线性代数",
            location = "东中院 201"
        )
        assertEquals("线性代数，时间到了。地点：东中院 201", withLoc)

        val noLoc = StrongReminderPrefs.renderTtsScript(
            "{title}，时间到了。{location}",
            title = "提交实验报告",
            location = ""
        )
        assertEquals("提交实验报告，时间到了。", noLoc)
    }

    @Test
    fun todayTimelineWidgetFiltersAndSortsTodayEvents() {
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 12, 24)
        val t1 = today.atTime(9, 30).atZone(zone).toInstant().toEpochMilli()
        val t2 = today.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        val tomorrow = today.plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val records = listOf(
            TemporalRecord(eventSeq = 2, revision = 1, kind = TemporalKind.ACTIVITY, title = "组会", startMillis = t2, endMillis = t2 + 3600_000L),
            TemporalRecord(eventSeq = 1, revision = 1, kind = TemporalKind.ALARM, title = "晨间站会", startMillis = t1),
            TemporalRecord(eventSeq = 3, revision = 1, kind = TemporalKind.ACTIVITY, title = "明天日程", startMillis = tomorrow, endMillis = tomorrow + 3600_000L)
        )
        val snap = WidgetSnapshots.buildTodayTimeline(records, today, zone)
        assertEquals(2, snap.totalTodayCount)
        assertEquals(listOf("晨间站会", "组会"), snap.rows.map { it.title })
        assertEquals(listOf("09:30", "14:00"), snap.rows.map { it.timeLabel })
    }
}
