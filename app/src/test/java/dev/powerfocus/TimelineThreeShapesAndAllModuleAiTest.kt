package dev.powerfocus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.powerfulcalendar.ai.AiChatMessage
import dev.powerfulcalendar.ai.AiSettings
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfulcalendar.core.TimelineCoordinate
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import dev.powerfulcalendar.ui.v2.TimelineScreen
import dev.powerfocus.ai.AiStreamingClient
import dev.powerfocus.ai.LocalContextSnapshot
import dev.powerfocus.ai.PowerFocusAiAction
import dev.powerfocus.ai.PowerFocusAiRouter
import dev.powerfocus.bookkeeping.EntryType
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavigationLayoutPrefs
import dev.powerfocus.focus.ActiveTimerState
import dev.powerfocus.focus.FocusSessionRecord
import dev.powerfocus.focus.FocusTimelineBridge
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TimelineThreeShapesAndAllModuleAiTest {

    @get:Rule
    val ui = createComposeRule()

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val day: LocalDate = LocalDate.of(2026, 12, 25)
    private val noon: Long = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun timelinePlacesAlarmAndDdlLeftAndEventsCoursesFocusRightWithThreeShapes() {
        val alarm = TemporalRecord(
            eventSeq = 101L,
            revision = 1,
            kind = TemporalKind.ALARM,
            title = "起床闹钟",
            startMillis = day.atTime(8, 30).atZone(zone).toInstant().toEpochMilli(),
            zoneId = zone.id
        )
        val ddl = TemporalRecord(
            eventSeq = 102L,
            revision = 1,
            kind = TemporalKind.DEADLINE,
            title = "高数作业截止",
            deadlineMillis = day.atTime(13, 0).atZone(zone).toInstant().toEpochMilli(),
            zoneId = zone.id
        )
        val course = TemporalRecord(
            eventSeq = 103L,
            revision = 1,
            kind = TemporalKind.ACTIVITY,
            title = "线性代数课",
            location = "理教 204",
            startMillis = day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = day.atTime(10, 40).atZone(zone).toInstant().toEpochMilli(),
            source = "course:linalg",
            zoneId = zone.id
        )
        val focusEvent = TemporalRecord(
            eventSeq = 104L,
            revision = 1,
            kind = TemporalKind.ACTIVITY,
            title = "番茄专注高数",
            startMillis = day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = day.atTime(14, 50).atZone(zone).toInstant().toEpochMilli(),
            source = "focus:sess-1",
            zoneId = zone.id
        )

        ui.setContent {
            PowerCalTheme {
                TimelineScreen(
                    records = listOf(alarm, ddl, course, focusEvent),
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

        val leftWing = ui.onNodeWithTag("timeline-left-lanes").fetchSemanticsNode().boundsInRoot
        val rightWing = ui.onNodeWithTag("timeline-right-lanes").fetchSemanticsNode().boundsInRoot

        // 1. Alarm (start-only) sits on LEFT wing with AlarmPillShape tag
        val alarmBounds = ui.onNodeWithTag("timeline-shape-alarm-101", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Alarm must be in LEFT wing", alarmBounds.right <= leftWing.right + 2f)

        // 2. DDL (end-only) sits on LEFT wing with DeadlineFlagShape tag
        val ddlBounds = ui.onNodeWithTag("timeline-shape-deadline-102", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("DDL must be in LEFT wing", ddlBounds.right <= leftWing.right + 2f)

        // 3. Course & Focus (Events with start..end) both sit on RIGHT wing
        val courseKey = "${course.eventSeq}:${RecurrenceEngine.keyFor(Instant.ofEpochMilli(course.startMillis!!).atZone(zone).toLocalDateTime())}"
        val focusKey = "${focusEvent.eventSeq}:${RecurrenceEngine.keyFor(Instant.ofEpochMilli(focusEvent.startMillis!!).atZone(zone).toLocalDateTime())}"
        val courseBounds = ui.onNodeWithTag(
            "timeline-event-geometry-103-${courseKey.hashCode().toUInt().toString(16)}",
            useUnmergedTree = true
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val focusBounds = ui.onNodeWithTag(
            "timeline-event-geometry-104-${focusKey.hashCode().toUInt().toString(16)}",
            useUnmergedTree = true
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Course must be in RIGHT wing", courseBounds.left >= rightWing.left - 2f)
        assertTrue("Focus session must be in RIGHT wing", focusBounds.left >= rightWing.left - 2f)
    }

    @Test
    fun focusTimelineBridgeSyncsCompletedAndLiveFocusSessionsIdempotently() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = PowerStore(ctx, "focus-bridge-test-${System.nanoTime()}.db")
        try {
            val session = FocusSessionRecord(
                id = "sess-bridge-1",
                startedAtMillis = day.atTime(15, 0).atZone(zone).toInstant().toEpochMilli(),
                endedAtMillis = day.atTime(15, 25).atZone(zone).toInstant().toEpochMilli(),
                durationMinutes = 25,
                mode = FocusTimerMode.POMODORO,
                title = "编译原理复习",
                reflection = "完成词法分析"
            )
            assertEquals(1, FocusTimelineBridge.syncSessionsToStore(store, listOf(session), zone))
            // Second sync must be idempotent (0 duplicates)
            assertEquals(0, FocusTimelineBridge.syncSessionsToStore(store, listOf(session), zone))

            val stored = store.all().single { it.source == "focus:sess-bridge-1" }
            assertEquals(TemporalKind.ACTIVITY, stored.kind)
            assertEquals("编译原理复习", stored.title)

            // Live timer projection
            FocusTimelineBridge.activeTimer = ActiveTimerState(
                running = true,
                mode = FocusTimerMode.SCOUT,
                targetSeconds = 300,
                startedAtMillis = noon,
                boundTitle = "英语阅读"
            )
            val live = FocusTimelineBridge.liveTimelineRecord(zone)
            assertNotNull(live)
            assertEquals(TemporalKind.ACTIVITY, live!!.kind)
            assertEquals(FocusTimelineBridge.LIVE_SOURCE, live.source)
            assertEquals(noon + 300_000L, live.endMillis)
        } finally {
            FocusTimelineBridge.activeTimer = null
            store.close()
        }
    }

    @Test
    fun aiRouterHandlesAllModulesAndStripsActionBlocks() {
        val raw = """
            好的，已为你记账并开启专注！
            [[POWERFOCUS_ACTION]]{"module":"ledger","action":"add_entry","type":"EXPENSE","amount":28.5,"category":"餐饮","note":"午饭"}[[/POWERFOCUS_ACTION]]
            [[POWERFOCUS_ACTION]]{"module":"focus","action":"start","title":"高数","minutes":25}[[/POWERFOCUS_ACTION]]
            [[POWERFOCUS_ACTION]]{"module":"monitor","action":"set_preset","preset":"EXAM_SPRINT"}[[/POWERFOCUS_ACTION]]
        """.trimIndent()

        val parsed = PowerFocusAiRouter.parseActions(raw)
        assertTrue(!parsed.cleanText.contains("POWERFOCUS_ACTION"))
        assertEquals(3, parsed.actions.size)
        val ledgerAct = parsed.actions[0] as PowerFocusAiAction.AddLedgerEntry
        assertEquals(EntryType.EXPENSE, ledgerAct.type)
        assertEquals(2850L, ledgerAct.amountCents)
        val focusAct = parsed.actions[1] as PowerFocusAiAction.StartFocus
        assertEquals("高数", focusAct.title)
        assertEquals(25, focusAct.minutes)
        assertEquals(MonitorPreset.SPRINT, (parsed.actions[2] as PowerFocusAiAction.SetMonitorPreset).preset)

        // Local offline multi-module handling
        val snap = LocalContextSnapshot(
            todayFocusMinutes = 45,
            monthExpenseCents = 12345L,
            monthIncomeCents = 50000L,
            monitorEnabled = true,
            monitorPresetLabel = "日常克制"
        )
        val summary = PowerFocusAiRouter.tryHandleLocal("总结今日状态", snap)
        assertNotNull(summary)
        assertTrue(summary!!.reply.contains("45 分钟") && summary.reply.contains("123.45"))

        val quickLedger = PowerFocusAiRouter.tryHandleLocal("午饭花了 18.5 元", snap)
        assertNotNull(quickLedger)
        assertEquals(1850L, (quickLedger!!.actions.single() as PowerFocusAiAction.AddLedgerEntry).amountCents)

        val quickFocus = PowerFocusAiRouter.tryHandleLocal("帮我专注英语 30 分钟", snap)
        assertNotNull(quickFocus)
        assertEquals(30, (quickFocus!!.actions.single() as PowerFocusAiAction.StartFocus).minutes)

        // System prompt & snapshot cover all modules
        val client = AiStreamingClient(
            AiSettings(enabled = true, endpoint = "https://example.com/v1", apiKey = "k", model = "m", shareContext = true),
            zone
        )
        val payload = client.buildRequestPayload(
            listOf(AiChatMessage(role = "user", content = "hi")),
            emptyList(),
            snap
        ).toString()
        assertTrue(payload.contains("POWERFOCUS_ACTION"))
        assertTrue(payload.contains("【记账】"))
        assertTrue(payload.contains("【应用监控】"))
    }

    @Test
    fun calendarTabIsRemovedFromDefaultNavigation() {
        val ids = NavModuleId.entries.map { it.name }
        assertTrue("MONTH tab should be removed", "MONTH" !in ids)
        assertEquals(5, NavigationLayoutPrefs.defaultSlots().count { it.visibility == dev.powerfocus.ergonomics.NavVisibility.BAR })
    }
}
