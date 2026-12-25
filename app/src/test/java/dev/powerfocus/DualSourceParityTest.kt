package dev.powerfocus

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import dev.powerfocus.backup.UnifiedBackupCodec
import dev.powerfocus.bookkeeping.BillCsvImporter
import dev.powerfocus.bookkeeping.BookkeepingStore
import dev.powerfocus.bookkeeping.EntryType
import dev.powerfocus.bookkeeping.LedgerEntry
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavVisibility
import dev.powerfocus.ergonomics.NavigationLayoutPrefs
import dev.powerfocus.ergonomics.PowerFocusAppearanceSettings
import dev.powerfocus.focus.FocusSessionRecord
import dev.powerfocus.focus.FocusStore
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.AppMonitorEngine
import dev.powerfocus.monitor.MonitorAction
import dev.powerfocus.monitor.MonitorEventLog
import dev.powerfocus.monitor.MonitorPreset
import dev.powerfocus.monitor.MonitorSettings
import dev.powerfocus.monitor.MonitorStore
import dev.powerfocus.monitor.MonitoredAppRule
import dev.powerfocus.stats.StatsAggregator
import dev.powerfocus.stats.StatsRange
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h1400dp-xhdpi")
class DualSourceParityTest {

    @get:Rule
    val ui = createComposeRule()

    @Test
    fun composeDragHandleReordersAndCrossesSectionsInsideVerticalScroll() {
        val ctx = RuntimeEnvironment.getApplication()
        NavigationLayoutPrefs.save(ctx, NavigationLayoutPrefs.defaultSlots())

        ui.setContent {
            PowerCalTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    PowerFocusAppearanceSettings(onNotice = {})
                }
            }
        }
        ui.waitForIdle()

        // Default rows in nav-drag-list (fixed 32dp header + 58dp items + 6dp spacing):
        // Row 0: header_BAR (0..32dp)
        // Row 1: TIMELINE (38..96dp)
        // Row 2: MONTH (102..160dp)  -> center ~ 131dp
        // Row 3: FOCUS (166..224dp)  -> center ~ 195dp
        // Row 4: LEDGER (230..288dp)
        // Default layout (5 BAR items, MONTH removed):
        // Row 0: header_BAR (0..32dp)
        // Row 1: TIMELINE (38..96dp)
        // Row 2: FOCUS (102..160dp) -> center ~ 131dp
        // Row 3: LEDGER (166..224dp)
        // Row 4: AI (230..288dp)
        // Row 5: TOOLS (294..352dp)
        // Row 6: header_DRAWER (358..390dp)
        // Row 7: STATS (396..454dp) -> center ~ 425dp
        val listNode = ui.onNodeWithTag("nav-drag-list")
        val density = ctx.resources.displayMetrics.density

        // 1. Drag FOCUS (row 2) down by 70dp on right-side handle -> swaps with LEDGER
        listNode.performTouchInput {
            val handleX = width - 20f * density
            val startY = 131f * density
            down(Offset(handleX, startY))
            repeat(8) { moveBy(Offset(0f, 9f * density), delayMillis = 16L) }
            up()
        }
        ui.waitForIdle()
        val afterSwap = NavigationLayoutPrefs.load(ctx).filter { it.visibility == NavVisibility.BAR }.map { it.id }
        assertTrue(
            "Expected LEDGER moved ahead of FOCUS, got $afterSwap",
            afterSwap.indexOf(NavModuleId.LEDGER) < afterSwap.indexOf(NavModuleId.FOCUS)
        )

        // 2. Drag STATS (row 7 in DRAWER) up by 95dp across DRAWER header -> enters BAR (6th bar item)
        listNode.performTouchInput {
            val handleX = width - 20f * density
            val startY = 425f * density
            down(Offset(handleX, startY))
            repeat(10) { moveBy(Offset(0f, -10f * density), delayMillis = 16L) }
            up()
        }
        ui.waitForIdle()
        val afterPromote = NavigationLayoutPrefs.load(ctx)
        assertEquals(
            "Expected STATS promoted into BAR after dragging up across DRAWER header",
            NavVisibility.BAR,
            afterPromote.first { it.id == NavModuleId.STATS }.visibility
        )
        assertEquals(NavigationLayoutPrefs.MAX_BAR_ITEMS, afterPromote.count { it.visibility == NavVisibility.BAR })
    }

    @Test
    fun appMonitorEnforcesGracePeriodClassGuardAndSnooze() {
        val rule = MonitoredAppRule(
            packageName = "tv.danmaku.bili",
            appLabel = "哔哩哔哩",
            sessionLimitMinutes = 20,
            dailyLimitMinutes = 90,
            graceSeconds = 30,
            enabled = true
        )
        val settings = MonitorSettings(
            enabled = true,
            preset = MonitorPreset.BALANCED,
            courseGuardEnabled = true,
            courseSessionLimitMinutes = 5,
            focusAutoPauseEnabled = true
        )

        // Below threshold -> NONE
        val ok = AppMonitorEngine.evaluate(settings, rule, continuousMinutes = 10, todayMinutes = 10, graceElapsedSeconds = 0)
        assertEquals(MonitorAction.NONE, ok.action)

        // Over session limit, inside grace -> WARN_GRACE
        val warn = AppMonitorEngine.evaluate(settings, rule, continuousMinutes = 20, todayMinutes = 20, graceElapsedSeconds = 10)
        assertEquals(MonitorAction.WARN_GRACE, warn.action)

        // Over session limit, after grace -> INTERCEPT_OVERLAY
        val intercept = AppMonitorEngine.evaluate(settings, rule, continuousMinutes = 20, todayMinutes = 20, graceElapsedSeconds = 30)
        assertEquals(MonitorAction.INTERCEPT_OVERLAY, intercept.action)

        // Class-linked guard tightens limit to 5 minutes during active course
        val inClass = AppMonitorEngine.evaluate(
            settings = settings,
            rule = rule,
            continuousMinutes = 6,
            todayMinutes = 6,
            graceElapsedSeconds = 35,
            activeCourseTitle = "高等数学"
        )
        assertEquals(MonitorAction.INTERCEPT_OVERLAY, inClass.action)
        assertEquals("高等数学", inClass.courseTitle)
        assertEquals(5, inClass.effectiveLimitMinutes)

        // Snooze window suppresses overlay
        val now = 1_766_600_000_000L
        val snoozed = AppMonitorEngine.evaluate(
            settings = settings,
            rule = rule,
            continuousMinutes = 30,
            todayMinutes = 30,
            graceElapsedSeconds = 60,
            snoozedUntilMillis = now + 180_000L,
            nowMillis = now
        )
        assertEquals(MonitorAction.NONE, snoozed.action)

        // Focus auto-pause triggers for monitored app, skips host & whitelist
        assertTrue(AppMonitorEngine.shouldAutoPauseFocus(settings, "tv.danmaku.bili", "dev.powerfocus", listOf(rule)))
        assertFalse(AppMonitorEngine.shouldAutoPauseFocus(settings, "dev.powerfocus", "dev.powerfocus", listOf(rule)))
        assertFalse(
            AppMonitorEngine.shouldAutoPauseFocus(
                settings.copy(focusWhitelistPackages = setOf("tv.danmaku.bili")),
                "tv.danmaku.bili",
                "dev.powerfocus",
                listOf(rule)
            )
        )
    }

    @Test
    fun navigationLayoutSupportsTriStateReorderingAndProtectsHomeAndSettings() {
        val ctx = RuntimeEnvironment.getApplication()
        var slots = NavigationLayoutPrefs.defaultSlots()

        // Protected TIMELINE & TOOLS cannot be hidden
        slots = NavigationLayoutPrefs.setVisibility(slots, NavModuleId.TIMELINE, NavVisibility.HIDDEN)
        slots = NavigationLayoutPrefs.setVisibility(slots, NavModuleId.TOOLS, NavVisibility.HIDDEN)
        assertEquals(NavVisibility.BAR, slots.first { it.id == NavModuleId.TIMELINE }.visibility)
        assertEquals(NavVisibility.BAR, slots.first { it.id == NavModuleId.TOOLS }.visibility)

        // Promote STATS & MONITOR to BAR; total BAR items stay capped at MAX_BAR_ITEMS (6)
        slots = NavigationLayoutPrefs.setVisibility(slots, NavModuleId.STATS, NavVisibility.BAR)
        slots = NavigationLayoutPrefs.setVisibility(slots, NavModuleId.MONITOR, NavVisibility.BAR)
        assertTrue(slots.count { it.visibility == NavVisibility.BAR } <= NavigationLayoutPrefs.MAX_BAR_ITEMS)
        assertEquals(NavVisibility.BAR, slots.first { it.id == NavModuleId.STATS }.visibility)
        assertEquals(NavVisibility.BAR, slots.first { it.id == NavModuleId.MONITOR }.visibility)

        // Reorder and persist
        val beforeIdx = slots.indexOfFirst { it.id == NavModuleId.STATS }
        slots = NavigationLayoutPrefs.move(slots, NavModuleId.STATS, -1)
        assertEquals(beforeIdx - 1, slots.indexOfFirst { it.id == NavModuleId.STATS })

        NavigationLayoutPrefs.save(ctx, slots)
        val reloaded = NavigationLayoutPrefs.load(ctx)
        assertEquals(slots.map { it.id to it.visibility }, reloaded.map { it.id to it.visibility })

        // Dragging STATS up across the DRAWER header promotes it to BAR and slides last non-protected BAR item down
        var dragSlots = NavigationLayoutPrefs.defaultSlots()
        assertEquals(NavVisibility.DRAWER, dragSlots.first { it.id == NavModuleId.STATS }.visibility)
        dragSlots = NavigationLayoutPrefs.moveEditorModuleByStep(dragSlots, NavModuleId.STATS, -1)
        assertEquals(NavVisibility.BAR, dragSlots.first { it.id == NavModuleId.STATS }.visibility)
        assertEquals(NavigationLayoutPrefs.MAX_BAR_ITEMS, dragSlots.count { it.visibility == NavVisibility.BAR })

        // Dragging LEDGER down across DRAWER header demotes it to DRAWER, and further down across HIDDEN hides it
        var ledgerSlots = NavigationLayoutPrefs.defaultSlots()
        repeat(4) { ledgerSlots = NavigationLayoutPrefs.moveEditorModuleByStep(ledgerSlots, NavModuleId.LEDGER, +1) }
        assertEquals(NavVisibility.DRAWER, ledgerSlots.first { it.id == NavModuleId.LEDGER }.visibility)
        repeat(5) { ledgerSlots = NavigationLayoutPrefs.moveEditorModuleByStep(ledgerSlots, NavModuleId.LEDGER, +1) }
        assertEquals(NavVisibility.HIDDEN, ledgerSlots.first { it.id == NavModuleId.LEDGER }.visibility)

        // Protected TIMELINE can reorder within BAR but cannot be dragged out of BAR
        var protectedSlots = NavigationLayoutPrefs.defaultSlots()
        repeat(10) { protectedSlots = NavigationLayoutPrefs.moveEditorModuleByStep(protectedSlots, NavModuleId.TIMELINE, +1) }
        assertEquals(NavVisibility.BAR, protectedSlots.first { it.id == NavModuleId.TIMELINE }.visibility)
    }

    @Test
    fun billImporterParsesWeChatXlsxWorkbooksWithDeduplication() {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>微信支付账单明细</t></si>
              <si><t>交易时间</t></si>
              <si><t>交易对方</t></si>
              <si><t>商品</t></si>
              <si><t>收/支</t></si>
              <si><t>金额(元)</t></si>
              <si><t>当前状态</t></si>
              <si><t>2026-12-24 12:10:00</t></si>
              <si><t>第一食堂</t></si>
              <si><t>午饭套餐</t></si>
              <si><t>支出</t></si>
              <si><t>¥18.50</t></si>
              <si><t>支付成功</t></si>
              <si><t>2026-12-24 15:30:00</t></si>
              <si><t>校园书店</t></si>
              <si><t>教材退款</t></si>
              <si><t>收入</t></si>
              <si><t>¥32.00</t></si>
              <si><t>已全额退款</t></si>
            </sst>
        """.trimIndent()
        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c></row>
                <row r="2">
                  <c r="A2" t="s"><v>1</v></c>
                  <c r="B2" t="s"><v>2</v></c>
                  <c r="C2" t="s"><v>3</v></c>
                  <c r="D2" t="s"><v>4</v></c>
                  <c r="E2" t="s"><v>5</v></c>
                  <c r="F2" t="s"><v>6</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>7</v></c>
                  <c r="B3" t="s"><v>8</v></c>
                  <c r="C3" t="s"><v>9</v></c>
                  <c r="D3" t="s"><v>10</v></c>
                  <c r="E3" t="s"><v>11</v></c>
                  <c r="F3" t="s"><v>12</v></c>
                </row>
                <row r="4">
                  <c r="A4" t="s"><v>13</v></c>
                  <c r="B4" t="s"><v>14</v></c>
                  <c r="C4" t="s"><v>15</v></c>
                  <c r="D4" t="s"><v>16</v></c>
                  <c r="E4" t="s"><v>17</v></c>
                  <c r="F4" t="s"><v>18</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(sharedStrings.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheet1.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = BillCsvImporter.parseBillFile(baos.toByteArray(), ZoneId.of("Asia/Shanghai"))
        assertEquals("微信账单(XLSX)", parsed.detectedSource)
        assertEquals(2, parsed.rows.size)
        assertEquals(EntryType.EXPENSE, parsed.rows[0].type)
        assertEquals(1850L, parsed.rows[0].amountCents)
        assertEquals("餐饮", parsed.rows[0].category)
        assertEquals(EntryType.REFUND, parsed.rows[1].type)
        assertEquals(3200L, parsed.rows[1].amountCents)
    }

    @Test
    fun unifiedStatsAndBackupRoundTripAcrossFocusBookkeepingAndMonitor() {
        val ctx = RuntimeEnvironment.getApplication()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val focus1 = FocusStore(ctx, "parity-focus-1-${System.nanoTime()}.db")
        val ledger1 = BookkeepingStore(ctx, "parity-ledger-1-${System.nanoTime()}.db")
        val monitor1 = MonitorStore(ctx, "parity-monitor-1-${System.nanoTime()}.db")
        val power1 = PowerStore(ctx, "parity-power-1-${System.nanoTime()}.db")

        val focus2 = FocusStore(ctx, "parity-focus-2-${System.nanoTime()}.db")
        val ledger2 = BookkeepingStore(ctx, "parity-ledger-2-${System.nanoTime()}.db")
        val monitor2 = MonitorStore(ctx, "parity-monitor-2-${System.nanoTime()}.db")

        try {
            // Populate data across all stores (including MANUAL focus backfill)
            focus1.createCheckIn("背单词", 20)
            focus1.recordSession(
                FocusSessionRecord(
                    startedAtMillis = now - 30 * 60_000L,
                    endedAtMillis = now,
                    durationMinutes = 30,
                    mode = FocusTimerMode.MANUAL,
                    title = "英语精读",
                    reflection = "补录完成两篇阅读"
                ),
                zone
            )
            ledger1.addEntry(
                LedgerEntry(
                    type = EntryType.EXPENSE,
                    amountCents = 2500L,
                    category = "餐饮",
                    accountId = "acc_wechat",
                    merchant = "食堂",
                    occurredAtMillis = now
                )
            )
            monitor1.applyPreset(MonitorPreset.SPRINT)
            monitor1.logEvent(
                MonitorEventLog(
                    packageName = "tv.danmaku.bili",
                    appLabel = "哔哩哔哩",
                    occurredAtMillis = now,
                    stayMinutes = 12,
                    action = "INTERCEPTED",
                    courseTitle = "线性代数"
                )
            )
            monitor1.logEvent(
                MonitorEventLog(
                    packageName = "tv.danmaku.bili",
                    appLabel = "哔哩哔哩",
                    occurredAtMillis = now + 1000L,
                    stayMinutes = 12,
                    action = "RETURNED_FOCUS"
                )
            )

            // Verify unified stats aggregator
            val stats = StatsAggregator.buildSnapshot(
                range = StatsRange.DAYS_7,
                focusStore = focus1,
                bookkeepingStore = ledger1,
                powerStore = power1,
                monitorStore = monitor1,
                today = today,
                zone = zone
            )
            assertEquals(30, stats.focus.totalMinutes)
            assertEquals(30, stats.focus.modeMinutes[FocusTimerMode.MANUAL])
            assertEquals(2500L, stats.bookkeeping.netExpenseCents)
            assertEquals(1, stats.monitor.violationsInRange)
            assertEquals(1, stats.monitor.returnedToFocusCount)

            // Export and restore into fresh stores
            val json = UnifiedBackupCodec.exportJson(ctx, focus1, ledger1, monitor1)
            val report1 = UnifiedBackupCodec.restoreJson(ctx, json, focus2, ledger2, monitor2, zone)
            assertEquals(1, report1.focusSessions)
            assertEquals(1, report1.checkIns)
            assertEquals(1, report1.ledgerEntries)
            assertTrue(report1.monitorRules >= 3)

            // Idempotent second restore adds 0 duplicate focus sessions / check-ins / ledger entries
            val report2 = UnifiedBackupCodec.restoreJson(ctx, json, focus2, ledger2, monitor2, zone)
            assertEquals(0, report2.focusSessions)
            assertEquals(0, report2.checkIns)
            assertEquals(0, report2.ledgerEntries)
        } finally {
            focus1.close(); ledger1.close(); monitor1.close(); power1.close()
            focus2.close(); ledger2.close(); monitor2.close()
        }
    }
}
