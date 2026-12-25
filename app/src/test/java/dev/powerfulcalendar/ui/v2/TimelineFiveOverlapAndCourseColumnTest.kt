package dev.powerfulcalendar.ui.v2

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    private fun eventTag(record: TemporalRecord, startMillis: Long = record.anchorMillis()!!): String {
        val localStart = Instant.ofEpochMilli(startMillis).atZone(record.zone).toLocalDateTime()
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

        // Week 1 (Odd week): Course is an Event (ACTIVITY) rendered in the RIGHT wing, visible & tappable
        val rightWing = ui.onNodeWithTag("timeline-right-lanes").assertIsDisplayed()
        val leftWing = ui.onNodeWithTag("timeline-left-lanes").assertIsDisplayed()
        val week1Card = ui.onNodeWithTag(eventTag(course, week1Start)).assertIsDisplayed()
        assertTrue(
            "Course (Event) must sit in the right wing of the timeline",
            week1Card.fetchSemanticsNode().boundsInRoot.left >= leftWing.fetchSemanticsNode().boundsInRoot.right
        )
        assertTrue(
            "Course (Event) must sit inside the right wing bounds",
            week1Card.fetchSemanticsNode().boundsInRoot.left >= rightWing.fetchSemanticsNode().boundsInRoot.left - 2f
        )
        week1Card.performClick()
        ui.waitForIdle()
        assertEquals("高等数学", openedCourse?.title)

        // Week 2 (Even week): Odd-week course must NOT appear
        ui.runOnIdle { cam.value = TimelineCoordinate.Camera(week2Noon, 12.0) }
        ui.waitForIdle()
        ui.onNodeWithTag(eventTag(course, week2Start)).assertDoesNotExist()
        store.close()
    }

    @Test
    fun overlappingCoursesSplitSideBySideInCourseColumnAndShortEventDoesNotStretch() {
        val courseA = TemporalRecord(
            eventSeq = 901L,
            revision = 1,
            kind = TemporalKind.ACTIVITY,
            title = "大学英语",
            location = "外语楼 201",
            startMillis = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = day.atTime(11, 40).atZone(zone).toInstant().toEpochMilli(),
            source = "course:a",
            zoneId = zone.id
        )
        val courseB = TemporalRecord(
            eventSeq = 902L,
            revision = 1,
            kind = TemporalKind.ACTIVITY,
            title = "算法选修",
            location = "软件楼 108",
            startMillis = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = day.atTime(11, 40).atZone(zone).toInstant().toEpochMilli(),
            source = "course:b",
            zoneId = zone.id
        )
        val shortEvent = activity(903L, 14, 0, 14, 5, "5分钟站会")
        val longEvent = activity(904L, 15, 0, 17, 0, "两小时评审")

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = listOf(courseA, courseB, shortEvent, longEvent),
                    camera = TimelineCoordinate.Camera(noon, 12.0),
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = {},
                    onOpenEvent = {},
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }

        // Overlapping courses both exist inside the RIGHT event wing and scroll horizontally into separate columns
        val cATag = eventTag(courseA, courseA.startMillis!!)
        val cBTag = eventTag(courseB, courseB.startMillis!!)
        ui.onNodeWithTag(cATag).assertIsDisplayed()
        ui.onNodeWithTag(cBTag).assertExists()
        val cABounds = ui.onNodeWithTag(cATag).fetchSemanticsNode().boundsInRoot
        val rightLanes = ui.onNodeWithTag("timeline-right-lanes")
        repeat(4) { rightLanes.performTouchInput { swipeLeft() } }
        ui.waitForIdle()
        val cBBounds = ui.onNodeWithTag(cBTag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals("Overlapping courses must stay vertically aligned to true time", cABounds.top, cBBounds.top, 1.5f)
        assertEquals("Overlapping courses must keep identical duration height", cABounds.bottom, cBBounds.bottom, 1.5f)
        // Scroll right wing back to lane 0 so shortEvent's outside title is back in the visible viewport
        repeat(4) { rightLanes.performTouchInput { swipeRight() } }
        ui.waitForIdle()

        // Short 5-minute event keeps its true tiny geometry height (not stretched to match a 2h event)
        val shortKey = "${shortEvent.eventSeq}:${RecurrenceEngine.keyFor(Instant.ofEpochMilli(shortEvent.startMillis!!).atZone(zone).toLocalDateTime())}"
        val longKey = "${longEvent.eventSeq}:${RecurrenceEngine.keyFor(Instant.ofEpochMilli(longEvent.startMillis!!).atZone(zone).toLocalDateTime())}"
        val shortGeo = ui.onNodeWithTag(
            "timeline-event-geometry-${shortEvent.eventSeq}-${shortKey.hashCode().toUInt().toString(16)}",
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val longGeo = ui.onNodeWithTag(
            "timeline-event-geometry-${longEvent.eventSeq}-${longKey.hashCode().toUInt().toString(16)}",
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Short 5m event (${shortGeo.height}px) must stay much shorter than 2h event (${longGeo.height}px)",
            shortGeo.height < longGeo.height * 0.15f
        )
        // Title sits outside/above the short event box
        val shortTitleStable = "${shortEvent.eventSeq}:$shortKey"
        val shortTitleNode = ui.onNodeWithTag("timeline-title-${shortEvent.eventSeq}-${shortTitleStable.hashCode().toUInt().toString(16)}")
            .assertExists()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Short event title must be placed outside (above) the box rather than stretching it",
            shortTitleNode.bottom <= shortGeo.top + 1f
        )
    }

    @Test
    fun eventTitlesDisplayAtLeastEightChineseCharactersWithUpToTwoLines() {
        val longChinese = "数据库系统原理课程设计汇报讨论"
        val alarmTitle = "操作系统期末复习打卡提醒清单"
        var activityMeasurement: TimelineTitleTextMeasurement? = null
        var alarmMeasurement: TimelineTitleTextMeasurement? = null

        ui.setContent {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            // 100.dp minimum lane width minus 6.dp horizontal padding = 94.dp
            val availablePx = with(density) { 94.dp.roundToPx() }
            val style = TextStyle(fontSize = 12.5.sp, lineHeight = 15.sp)
            val m1 = measureTimelineTitleText(measurer, longChinese, style, availablePx, maxLines = 2)
            val m2 = measureTimelineTitleText(measurer, "09:00 · $alarmTitle", style, availablePx, maxLines = 2)
            SideEffect {
                activityMeasurement = m1
                alarmMeasurement = m2
            }
        }
        ui.waitForIdle()

        ui.runOnIdle {
            val act = requireNotNull(activityMeasurement)
            assertTrue("Should wrap up to 2 lines (actual=${act.layout.lineCount})", act.layout.lineCount in 1..2)
            val actCjkCount = act.displayText.count { it in '\u4E00'..'\u9FFF' }
            assertTrue(
                "Activity title must show at least 8 Chinese characters (got $actCjkCount: '${act.displayText}')",
                actCjkCount >= 8
            )

            val alm = requireNotNull(alarmMeasurement)
            assertTrue("Alarm title should wrap up to 2 lines (actual=${alm.layout.lineCount})", alm.layout.lineCount in 1..2)
            val almCjkCount = alm.displayText.count { it in '\u4E00'..'\u9FFF' }
            assertTrue(
                "Alarm title must show at least 8 Chinese characters after clock prefix (got $almCjkCount: '${alm.displayText}')",
                almCjkCount >= 8
            )
        }
    }

    @Test
    fun tallActivityDisplaysTitleDirectlyInsideItsBorderedCard() {
        val tall = activity(950L, 10, 0, 12, 0, "计算机体系结构实验小组讨论")
        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = listOf(tall),
                    camera = TimelineCoordinate.Camera(noon, 12.0),
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = {},
                    onOpenEvent = {},
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }
        val key = "${tall.eventSeq}:${RecurrenceEngine.keyFor(Instant.ofEpochMilli(tall.startMillis!!).atZone(zone).toLocalDateTime())}"
        val insideTag = "timeline-inside-title-${tall.eventSeq}-${key.hashCode().toUInt().toString(16)}"
        ui.onNodeWithTag(insideTag, useUnmergedTree = true).assertExists()
        ui.onNodeWithText("计算机体系结构实验小组讨论", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun oneTapJumpToNowToolbarAndFloatingPillRestoreCurrentInstantAndPreserveZoom() {
        val threeDaysLater = day.plusDays(3).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val cameraState = mutableStateOf(TimelineCoordinate.Camera(threeDaysLater, 8.0))

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = emptyList(),
                    camera = cameraState.value,
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = { cameraState.value = it },
                    onOpenEvent = {},
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }
        ui.waitForIdle()

        // Scrolled 3 days ahead -> floating "↑ 回到当前" pill appears and jumps straight back to nowMillis
        ui.onNodeWithTag("timeline-jump-now").assertIsDisplayed()
        ui.onNodeWithTag("timeline-floating-now").assertIsDisplayed().performClick()
        ui.waitForIdle()
        assertEquals(noon, cameraState.value.anchorMillis)
        assertEquals(8.0, cameraState.value.hours, 0.001)
        // Once centered on now, floating pill hides cleanly
        ui.onNodeWithTag("timeline-floating-now").assertDoesNotExist()

        // Scroll 2 days earlier -> toolbar "回到当前" button also restores nowMillis in one tap
        val twoDaysEarlier = day.minusDays(2).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        ui.runOnIdle { cameraState.value = TimelineCoordinate.Camera(twoDaysEarlier, 6.0) }
        ui.waitForIdle()
        ui.onNodeWithTag("timeline-floating-now").assertIsDisplayed()
        ui.onNodeWithTag("timeline-jump-now").performClick()
        ui.waitForIdle()
        assertEquals(noon, cameraState.value.anchorMillis)
        assertEquals(6.0, cameraState.value.hours, 0.001)
    }

    @Test
    fun zoomPlusMinusButtonsStepThrough24h12h8hAnd6h() {
        val cameraState = mutableStateOf(TimelineCoordinate.Camera(noon, 24.0))
        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = emptyList(),
                    camera = cameraState.value,
                    nowMillis = noon,
                    zone = zone,
                    pendingCount = 0,
                    aiLocked = false,
                    onCameraChange = { cameraState.value = it },
                    onOpenEvent = {},
                    onMoveEvent = { _, _ -> },
                    onCreate = { _, _ -> },
                    onToday = {},
                    onOpenDeck = {},
                    onOpenTools = {}
                )
            }
        }
        val zoomOut = ui.onNodeWithContentDescription("缩小，显示更长时间")
        val zoomIn = ui.onNodeWithContentDescription("放大，显示更短时间")

        zoomOut.assertIsNotEnabled()
        listOf(12.0, 8.0, 6.0).forEach { expected ->
            zoomIn.assertIsEnabled().performClick()
            ui.waitForIdle()
            assertEquals(expected, cameraState.value.hours, 0.0)
        }
        zoomIn.assertIsNotEnabled()

        listOf(8.0, 12.0, 24.0).forEach { expected ->
            zoomOut.assertIsEnabled().performClick()
            ui.waitForIdle()
            assertEquals(expected, cameraState.value.hours, 0.0)
        }
        zoomOut.assertIsNotEnabled()
    }
}
