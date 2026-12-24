package dev.powerfulcalendar.ui.v2

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfulcalendar.core.TimelineCoordinate
import dev.powerfocus.course.CourseDraftItem
import dev.powerfocus.course.CourseScheduleCommitter
import dev.powerfocus.course.PeriodTimeSlot
import dev.powerfocus.course.WeekParity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class TimelineFiveOverlapAndCourseColumnTest {
    @get:Rule val ui = createComposeRule()

    private val zone = ZoneId.of("Asia/Shanghai")
    private val day = LocalDate.of(2026, 9, 7) // Monday (Semester Week 1)
    private val noon = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun activity(seq: Long, startHour: Int, startMin: Int, endHour: Int, endMin: Int, title: String) =
        TemporalRecord(
            eventSeq = seq,
            revision = 1,
            kind = TemporalKind.ACTIVITY,
            title = title,
            startMillis = day.atTime(startHour, startMin).atZone(zone).toInstant().toEpochMilli(),
            endMillis = day.atTime(endHour, endMin).atZone(zone).toInstant().toEpochMilli(),
            zoneId = zone.id
        )

    private fun eventTag(record: TemporalRecord): String {
        val anchor = record.anchorMillis()!!
        val localStart = Instant.ofEpochMilli(anchor).atZone(record.zone).toLocalDateTime()
        val key = "${record.eventSeq}:${RecurrenceEngine.keyFor(localStart)}"
        return "timeline-event-${record.eventSeq}-${key.hashCode().toUInt().toString(16)}"
    }

    private fun courseTag(record: TemporalRecord, startMillis: Long): String {
        val localStart = Instant.ofEpochMilli(startMillis).atZone(record.zone).toLocalDateTime()
        val key = "${record.eventSeq}:${RecurrenceEngine.keyFor(localStart)}"
        return "timeline-course-${record.eventSeq}-${key.hashCode().toUInt().toString(16)}"
    }

    @Test
    fun fiveSimultaneousEventsRenderSideBySideAtTrueTimeAndAllFiveAreIndividuallyTappable() {
        val fiveEvents = (1L..5L).map { idx ->
            activity(700L + idx, 10, 0, 11, 30, "并行日程_$idx")
        }
        val opened = mutableListOf<Long>()

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = fiveEvents,
                    camera = TimelineCoordinate.Camera(noon, 12.0),
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = {},
                    onOpenEvent = { opened += it.eventSeq },
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }

        // Never merged into a "+N" badge
        ui.onAllNodesWithText("+3", substring = true).assertCountEquals(0)
        ui.onAllNodesWithText("+4", substring = true).assertCountEquals(0)

        // All 5 exist in semantics tree; scroll horizontally to verify each one stays aligned to
        // the exact same true vertical slot, sits in its own non-overlapping column, and opens on tap.
        fiveEvents.forEach { ev -> ui.onNodeWithTag(eventTag(ev)).assertExists() }
        val firstVisibleBounds = ui.onNodeWithTag(eventTag(fiveEvents.first()))
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val secondVisibleBounds = ui.onNodeWithTag(eventTag(fiveEvents[1]))
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals("Adjacent overlapping cards must align vertically to true time", firstVisibleBounds.top, secondVisibleBounds.top, 1.5f)
        assertEquals("Adjacent overlapping cards must keep true duration height", firstVisibleBounds.bottom, secondVisibleBounds.bottom, 1.5f)
        assertTrue("Second lane must sit strictly to the right of first lane", secondVisibleBounds.left >= firstVisibleBounds.right - 1f)

        val rightWing = ui.onNodeWithTag("timeline-right-lanes")
        fiveEvents.forEach { ev ->
            var attempts = 0
            while (attempts < 8) {
                val node = ui.onNodeWithTag(eventTag(ev))
                val visible = runCatching { node.assertIsDisplayed(); true }.getOrDefault(false)
                if (visible) {
                    val b = node.fetchSemanticsNode().boundsInRoot
                    assertEquals("Every visible overlapping card must keep true start Y", firstVisibleBounds.top, b.top, 1.5f)
                    assertEquals("Every visible overlapping card must keep true end Y", firstVisibleBounds.bottom, b.bottom, 1.5f)
                    node.performClick()
                    break
                }
                rightWing.performTouchInput { swipeLeft() }
                ui.waitForIdle()
                attempts++
            }
        }
        ui.waitForIdle()
        assertEquals(fiveEvents.map { it.eventSeq }, opened)
    }

    @Test
    fun draggingVerticallyStartingOnEventCardMovesCameraWithoutOpeningDetailWhileTapOpensIt() {
        val target = activity(801L, 11, 0, 13, 0, "可拖动事件卡")
        val cameraState = mutableStateOf(TimelineCoordinate.Camera(noon, 12.0))
        var opened: TemporalRecord? = null

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = listOf(target),
                    camera = cameraState.value,
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = { cameraState.value = it },
                    onOpenEvent = { opened = it },
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }

        val initialAnchor = cameraState.value.anchorMillis
        val cardNode = ui.onNodeWithTag(eventTag(target))
        cardNode.assertIsDisplayed()

        // Vertical swipe starting directly ON the event card
        cardNode.performTouchInput {
            down(center)
            moveBy(Offset(0f, -140f))
            up()
        }
        ui.waitForIdle()

        assertTrue(
            "Dragging vertically starting on an event box must pan the timeline camera",
            abs(cameraState.value.anchorMillis - initialAnchor) > 15 * 60_000L
        )
        assertNull("Vertical drag starting on an event box must NOT open event details", opened)

        // Reset camera and verify a clean tap opens the event
        ui.runOnIdle { cameraState.value = TimelineCoordinate.Camera(noon, 12.0) }
        ui.waitForIdle()
        ui.onNodeWithTag(eventTag(target)).performClick()
        ui.waitForIdle()
        assertEquals(target.eventSeq, opened?.eventSeq)
    }

    @Test
    fun oddWeekCourseAppearsInLeftmostCourseColumnOnOddWeekAndDisappearsOnEvenWeek() {
        val store = PowerStore(RuntimeEnvironment.getApplication(), "timeline-course-test-${System.nanoTime()}.db")
        val slots = listOf(
            PeriodTimeSlot(3, "10:00", "10:45"),
            PeriodTimeSlot(4, "10:55", "11:40")
        )
        val report = CourseScheduleCommitter.commitAll(
            store = store,
            items = listOf(
                CourseDraftItem(
                    name = "高等数学",
                    dayOfWeek = DayOfWeek.MONDAY,
                    startPeriod = 3,
                    endPeriod = 4,
                    classroom = "东中院 1-203",
                    weeksSpec = "1-16",
                    parity = WeekParity.ODD,
                    zoneId = zone.id
                )
            ),
            periodSlots = slots,
            semesterWeek1Date = day,
            defaultZone = zone
        )
        assertEquals(1, report.importedCount)
        val records = store.all()
        val course = records.single()
        val week1Start = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val week2Noon = day.plusWeeks(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val week2Start = day.plusWeeks(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val cam = mutableStateOf(TimelineCoordinate.Camera(noon, 12.0))
        var openedCourse: TemporalRecord? = null

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = records,
                    camera = cam.value,
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = { cam.value = it },
                    onOpenEvent = { openedCourse = it },
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }

        // Week 1 (Odd week): Course column sits at leftmost edge and course is visible & tappable
        val courseCol = ui.onNodeWithTag("timeline-course-column").assertIsDisplayed()
        val leftWing = ui.onNodeWithTag("timeline-left-lanes")
        assertTrue(
            "Course column must sit to the left of regular timeline wings",
            courseCol.fetchSemanticsNode().boundsInRoot.right <= leftWing.fetchSemanticsNode().boundsInRoot.left + 2f
        )
        val week1Card = ui.onNodeWithTag(courseTag(course, week1Start)).assertIsDisplayed()
        week1Card.performClick()
        ui.waitForIdle()
        assertEquals("高等数学", openedCourse?.title)

        // Week 2 (Even week): Odd-week course must NOT appear
        ui.runOnIdle { cam.value = TimelineCoordinate.Camera(week2Noon, 12.0) }
        ui.waitForIdle()
        ui.onNodeWithTag(courseTag(course, week2Start)).assertDoesNotExist()
        store.close()
    }
}
