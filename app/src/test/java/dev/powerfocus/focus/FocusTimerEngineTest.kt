package dev.powerfocus.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FocusTimerEngineTest {
    @Test
    fun formatClockHandlesMinutesAndHours() {
        assertEquals("00:00", FocusTimerEngine.formatClock(0))
        assertEquals("05:00", FocusTimerEngine.formatClock(300))
        assertEquals("1:02:05", FocusTimerEngine.formatClock(3725))
    }

    @Test
    fun segmentsSplitByFiveMinutes() {
        assertEquals(5, FocusTimerEngine.segmentCount(25))
        assertEquals(3, FocusTimerEngine.segmentCount(12))
        assertEquals(2, FocusTimerEngine.filledSegments(12, 25))
        assertEquals(5, FocusTimerEngine.filledSegments(40, 25))
    }

    @Test
    fun encouragingStreakCountsYesterdayWhenTodayNotDoneYet() {
        val today = LocalDate.of(2026, 12, 24)
        val dates = setOf(today.minusDays(1), today.minusDays(2), today.minusDays(3))
        assertEquals(3, FocusTimerEngine.computeStreak(dates, today))
        assertEquals(4, FocusTimerEngine.computeStreak(dates + today, today))
        assertEquals(0, FocusTimerEngine.computeStreak(setOf(today.minusDays(2)), today))
    }

    @Test
    fun buildTreeRowsFlattensAndHidesCompletedSubtrees() {
        val root = FocusNode(id = "r", chainId = "c", depth = 0, title = "Root", completed = true)
        val childDone = FocusNode(id = "c1", chainId = "c", parentId = "r", depth = 1, title = "Done", completed = true)
        val childOpen = FocusNode(id = "c2", chainId = "c", parentId = "r", depth = 1, title = "Open", completed = false)
        val allDoneRoot = FocusNode(id = "r2", chainId = "c", depth = 0, title = "Finished", completed = true)

        val visible = FocusTimerEngine.buildTreeRows(
            listOf(root, childDone, childOpen, allDoneRoot),
            hideCompleted = true
        )
        assertEquals(listOf("r", "c2"), visible.map { it.node.id })
        assertTrue(visible.first().hasChildren)
        assertFalse(visible.last().hasChildren)
    }
}
