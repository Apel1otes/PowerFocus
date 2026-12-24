package dev.powerfocus.canvas

import androidx.test.core.app.ApplicationProvider
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.TemporalKind
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CanvasSyncEngineTest {
    private lateinit var store: PowerStore
    private lateinit var dbName: String

    @Before
    fun setUp() {
        dbName = "cs-${UUID.randomUUID().toString().take(8)}.db"
        store = PowerStore(ApplicationProvider.getApplicationContext(), dbName)
    }

    @After
    fun tearDown() {
        store.close()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase(dbName)
    }

    @Test
    fun daytimePolicySkipsOvernightHours() {
        assertTrue(CanvasDaytimePolicy.isWithinDaytimeWindow(8))
        assertTrue(CanvasDaytimePolicy.isWithinDaytimeWindow(22))
        assertFalse(CanvasDaytimePolicy.isWithinDaytimeWindow(23))
        assertFalse(CanvasDaytimePolicy.isWithinDaytimeWindow(0))
        assertFalse(CanvasDaytimePolicy.isWithinDaytimeWindow(7))
    }

    @Test
    fun importAssignmentsIsIdempotentInPowerStore() {
        val course = CanvasCourse(id = 101L, name = "Algorithms", courseCode = "CS301")
        val raw = JSONArray(
            """
            [
              {
                "id": 5001,
                "name": "Homework 4",
                "due_at": "2026-12-28T15:59:00Z",
                "html_url": "https://canvas.example.edu/courses/101/assignments/5001",
                "submission": { "workflow_state": "unsubmitted" }
              }
            ]
            """.trimIndent()
        )
        val parsed = CanvasApiClient.parseAssignmentsJson(
            course, raw, cutoffMillis = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        )
        assertEquals(1, parsed.size)

        val first = CanvasSyncEngine.importAssignments(store, 1, parsed)
        assertEquals(1, first.imported)
        assertEquals(0, first.skipped)

        val second = CanvasSyncEngine.importAssignments(store, 1, parsed)
        assertEquals(0, second.imported)
        assertEquals(1, second.skipped)

        val saved = store.all()
        assertEquals(1, saved.size)
        assertEquals(TemporalKind.DEADLINE, saved.first().kind)
        assertEquals("[CS301] Homework 4", saved.first().title)
    }
}
