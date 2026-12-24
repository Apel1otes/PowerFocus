package dev.powerfocus.focus

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FocusStoreTest {
    private lateinit var store: FocusStore
    private lateinit var dbName: String

    @Before
    fun setUp() {
        dbName = "pf-${UUID.randomUUID().toString().take(8)}.db"
        store = FocusStore(ApplicationProvider.getApplicationContext(), dbName)
    }

    @After
    fun tearDown() {
        store.close()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase(dbName)
    }

    @Test
    fun chainEnforcesMaxFourLevelsAndTracksSteps() {
        val chain = store.createChain("期末冲刺")
        val l0 = store.addNode(chain.id, null, "高数")
        val l1 = store.addNode(chain.id, l0.id, "级数")
        val l2 = store.addNode(chain.id, l1.id, "泰勒展开")
        val l3 = store.addNode(chain.id, l2.id, "刷 5 道题")
        assertEquals(3, l3.depth)

        val failedDepth = runCatching { store.addNode(chain.id, l3.id, "超过4层") }.isFailure
        assertTrue(failedDepth)

        val withStep = store.addStep(l3.id, "完成例题 1")
        assertNotNull(withStep)
        val toggled = store.toggleStep(l3.id, withStep!!.steps.first().id)
        assertTrue(toggled!!.allStepsDone)
    }

    @Test
    fun checkInSupportsIncrementUndoAndSessionLinkage() {
        val today = LocalDate.of(2026, 12, 24)
        val zone = ZoneId.of("Asia/Shanghai")
        val item = store.createCheckIn("英语阅读", targetMinutes = 20)
        store.adjustCheckInMinutes(item.id, today, 5)
        store.adjustCheckInMinutes(item.id, today, -5)
        assertEquals(0, store.listCheckIns(today).first().todayMinutes)

        val ended = today.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        store.recordSession(
            FocusSessionRecord(
                startedAtMillis = ended - 20 * 60_000L,
                endedAtMillis = ended,
                durationMinutes = 20,
                mode = FocusTimerMode.POMODORO,
                title = "英语阅读",
                checkInId = item.id,
                reflection = "状态不错"
            ),
            zone
        )
        val updated = store.listCheckIns(today).first()
        assertEquals(20, updated.todayMinutes)
        assertEquals(1, updated.streakDays)
        assertTrue(updated.completedToday)
        assertEquals(20, store.todayFocusMinutes(today, zone))
    }
}
