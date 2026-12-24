package dev.powerfocus.canvas

import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.ReminderMethod
import dev.powerfulcalendar.core.ReminderTiming
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord

data class CanvasSyncReport(
    val coursesScanned: Int,
    val assignmentsFound: Int,
    val imported: Int,
    val skipped: Int
)

/**
 * Bridges Canvas LMS assignments into PowerCal's authoritative [PowerStore] as formal
 * DEADLINE records with deterministic deduplication via `source_links`.
 */
object CanvasSyncEngine {
    const val SOURCE_KEY = "canvas-lms"

    fun externalIdFor(assignment: CanvasAssignment): String =
        "course:${assignment.courseId}:assignment:${assignment.assignmentId}"

    fun toTemporalRecord(assignment: CanvasAssignment): TemporalRecord {
        val tag = assignment.courseName.take(28).trim()
        val displayTitle = if (tag.isNotEmpty()) "[$tag] ${assignment.title}" else assignment.title
        val notes = buildString {
            append("Canvas 作业")
            if (assignment.courseName.isNotBlank()) append(" · ").append(assignment.courseName)
            if (assignment.htmlUrl.isNotBlank()) append('\n').append(assignment.htmlUrl)
        }
        return TemporalRecord(
            eventSeq = 0L,
            revision = 0L,
            kind = TemporalKind.DEADLINE,
            title = displayTitle.take(180),
            notes = notes,
            deadlineMillis = assignment.dueAtMillis,
            reminderMinutes = 60,
            reminderTiming = ReminderTiming.OFFSET,
            reminderMethod = ReminderMethod.MESSAGE,
            enabled = !assignment.submitted,
            trackingEnabled = true,
            completedKeys = if (assignment.submitted) setOf("single") else emptySet(),
            source = SOURCE_KEY
        )
    }

    fun importAssignments(
        store: PowerStore,
        coursesCount: Int,
        assignments: List<CanvasAssignment>
    ): CanvasSyncReport {
        val batchId = store.beginMigration(SOURCE_KEY)
        var imported = 0
        var skipped = 0
        try {
            assignments.forEach { assignment ->
                val record = toTemporalRecord(assignment)
                val outcome = store.importStructured(
                    record = record,
                    externalId = externalIdFor(assignment),
                    batchId = batchId,
                    source = SOURCE_KEY
                )
                if (outcome is PowerStore.ImportOutcome.Imported) imported++ else skipped++
            }
        } finally {
            store.finishMigration(batchId)
        }
        return CanvasSyncReport(
            coursesScanned = coursesCount,
            assignmentsFound = assignments.size,
            imported = imported,
            skipped = skipped
        )
    }
}
