package dev.powerfocus.course

import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.Recurrence
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfulcalendar.core.RecurrenceFreq
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Commits user-reviewed [CourseDraftItem]s into [PowerStore] as formal recurring [TemporalRecord]s
 * tagged with `source = "course:<fingerprint>"`.
 *
 * Guarantees:
 * 1. Never invents missing period times or semester Week-1 Monday dates.
 * 2. Correctly models odd-week (`单周`), even-week (`双周`), and custom teaching-week sets.
 * 3. Idempotent deduplication: re-importing the same course schedule creates zero duplicate events.
 */
object CourseScheduleCommitter {

    const val COURSE_SOURCE_PREFIX = "course:"

    fun isCourseSource(source: String): Boolean =
        source == "course" || source.startsWith(COURSE_SOURCE_PREFIX)

    /** Expands a week specification (e.g. "1-16", "1-8,10-16") filtered by [WeekParity]. */
    fun parseTeachingWeeks(weeksSpec: String, parity: WeekParity): List<Int> {
        val cleaned = CourseFileImporter.normalizeWeeksSpec(weeksSpec)
        if (cleaned.isBlank()) return emptyList()
        val weeks = sortedSetOf<Int>()
        cleaned.split(',').forEach { token ->
            val part = token.trim()
            if (part.isEmpty()) return@forEach
            if ('-' in part) {
                val bounds = part.split('-')
                val start = bounds.getOrNull(0)?.toIntOrNull()
                val end = bounds.getOrNull(1)?.toIntOrNull()
                if (start != null && end != null && start in 1..52 && end in 1..52) {
                    for (w in minOf(start, end)..maxOf(start, end)) weeks += w
                }
            } else {
                part.toIntOrNull()?.takeIf { it in 1..52 }?.let { weeks += it }
            }
        }
        return weeks.filter { w ->
            when (parity) {
                WeekParity.ALL -> true
                WeekParity.ODD -> w % 2 == 1
                WeekParity.EVEN -> w % 2 == 0
            }
        }
    }

    /**
     * Resolves [CourseDraftItem] to a formal [TemporalRecord] without guessing missing inputs.
     * Returns either the built record or an explicit user-facing validation error.
     */
    fun buildRecord(
        item: CourseDraftItem,
        periodSlots: Map<Int, PeriodTimeSlot>,
        semesterWeek1Date: LocalDate?,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): Result<TemporalRecord> {
        val name = item.name.trim()
        if (name.isBlank()) return Result.failure(IllegalArgumentException("课程名不能为空"))
        val zone = runCatching { ZoneId.of(item.zoneId) }.getOrDefault(defaultZone)

        // 1. Resolve start/end clock times (explicit OR from user-provided period timetable)
        val startClock: LocalTime
        val endClock: LocalTime
        if (item.hasExplicitTimes) {
            startClock = runCatching { LocalTime.parse(item.startTime!!) }.getOrElse {
                return Result.failure(IllegalArgumentException("课程「$name」开始时间格式无效：${item.startTime}"))
            }
            endClock = runCatching { LocalTime.parse(item.endTime!!) }.getOrElse {
                return Result.failure(IllegalArgumentException("课程「$name」结束时间格式无效：${item.endTime}"))
            }
        } else {
            val sp = item.startPeriod
                ?: return Result.failure(IllegalArgumentException("课程「$name」缺少起止时间或节次"))
            val ep = item.endPeriod ?: sp
            val startSlot = periodSlots[sp]
                ?: return Result.failure(IllegalArgumentException("请先补充第 $sp 节的起止时间"))
            val endSlot = periodSlots[ep]
                ?: return Result.failure(IllegalArgumentException("请先补充第 $ep 节的起止时间"))
            startClock = runCatching { LocalTime.parse(startSlot.startTime) }.getOrElse {
                return Result.failure(IllegalArgumentException("第 $sp 节开始时间无效：${startSlot.startTime}"))
            }
            endClock = runCatching { LocalTime.parse(endSlot.endTime) }.getOrElse {
                return Result.failure(IllegalArgumentException("第 $ep 节结束时间无效：${endSlot.endTime}"))
            }
        }
        if (!endClock.isAfter(startClock)) {
            return Result.failure(IllegalArgumentException("课程「$name」结束时间必须晚于开始时间"))
        }

        // 2. Resolve first date and recurrence rule
        val firstDate: LocalDate
        val recurrence: Recurrence
        if (!item.explicitFirstDate.isNullOrBlank()) {
            firstDate = runCatching { LocalDate.parse(item.explicitFirstDate) }.getOrElse {
                return Result.failure(IllegalArgumentException("课程「$name」日期格式无效：${item.explicitFirstDate}"))
            }
            recurrence = item.explicitRecurrence ?: Recurrence.NONE
        } else {
            val semDate = semesterWeek1Date
                ?: return Result.failure(IllegalArgumentException("请先填写学期第一周日期，不能凭空推算教学周"))
            // Normalize supplied semester Week 1 date to Monday of Week 1
            val week1Monday = semDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val activeWeeks = parseTeachingWeeks(item.weeksSpec, item.parity)
            if (activeWeeks.isEmpty()) {
                return Result.failure(IllegalArgumentException("课程「$name」缺少有效教学周（如 1-16）"))
            }
            val dayOffset = (item.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()
            firstDate = week1Monday.plusWeeks((activeWeeks.first() - 1).toLong()).plusDays(dayOffset)
            val lastDate = week1Monday.plusWeeks((activeWeeks.last() - 1).toLong()).plusDays(dayOffset)

            recurrence = if (activeWeeks.size == 1) {
                Recurrence.NONE
            } else {
                val diffs = activeWeeks.zipWithNext { a, b -> b - a }.toSet()
                when {
                    diffs == setOf(2) -> Recurrence(
                        freq = RecurrenceFreq.WEEKLY,
                        interval = 2,
                        byDay = setOf(item.dayOfWeek),
                        activeFromDate = firstDate.toString(),
                        activeUntilDate = lastDate.toString()
                    )
                    diffs == setOf(1) -> Recurrence(
                        freq = RecurrenceFreq.WEEKLY,
                        interval = 1,
                        byDay = setOf(item.dayOfWeek),
                        activeFromDate = firstDate.toString(),
                        activeUntilDate = lastDate.toString()
                    )
                    else -> {
                        val activeSet = activeWeeks.toSet()
                        val skippedKeys = buildSet {
                            for (w in activeWeeks.first()..activeWeeks.last()) {
                                if (w !in activeSet) {
                                    val skipDate = week1Monday.plusWeeks((w - 1).toLong()).plusDays(dayOffset)
                                    add(RecurrenceEngine.keyFor(skipDate.atTime(startClock)))
                                }
                            }
                        }
                        Recurrence(
                            freq = RecurrenceFreq.WEEKLY,
                            interval = 1,
                            byDay = setOf(item.dayOfWeek),
                            activeFromDate = firstDate.toString(),
                            activeUntilDate = lastDate.toString(),
                            exceptions = skippedKeys
                        )
                    }
                }
            }
        }

        val startMillis = firstDate.atTime(startClock).atZone(zone).toInstant().toEpochMilli()
        val endMillis = firstDate.atTime(endClock).atZone(zone).toInstant().toEpochMilli()

        val fingerprint = computeFingerprint(
            name = name,
            dayOfWeek = item.dayOfWeek,
            startMillis = startMillis,
            endMillis = endMillis,
            classroom = item.classroom,
            recurrence = recurrence,
            sourceUid = item.sourceUid
        )

        val notesSummary = buildString {
            if (item.weeksSpec.isNotBlank()) {
                append("教学周：${item.weeksSpec}")
                if (item.parity != WeekParity.ALL) append("（${item.parity.label}）")
            }
            if (item.startPeriod != null) {
                if (isNotEmpty()) append(" · ")
                val ep = item.endPeriod ?: item.startPeriod
                append("第 ${item.startPeriod}–$ep 节")
            }
            if (item.notes.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(item.notes)
            }
        }

        val record = TemporalRecord(
            eventSeq = 0L,
            revision = 1L,
            kind = TemporalKind.ACTIVITY,
            title = name,
            notes = notesSummary,
            location = item.classroom.trim(),
            startMillis = startMillis,
            endMillis = endMillis,
            recurrence = recurrence,
            reminderMinutes = 15,
            enabled = true,
            source = COURSE_SOURCE_PREFIX + fingerprint,
            zoneId = zone.id
        )
        val validationError = record.validate()
        if (validationError != null) {
            return Result.failure(IllegalArgumentException("课程「$name」校验失败：$validationError"))
        }
        return Result.success(record)
    }

    /**
     * Commits all reviewed courses idempotently into [PowerStore].
     * Re-importing the same timetable skips existing identical course records without duplicating.
     */
    fun commitAll(
        store: PowerStore,
        items: List<CourseDraftItem>,
        periodSlots: List<PeriodTimeSlot>,
        semesterWeek1Date: LocalDate?,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): CourseCommitReport {
        val periodMap = periodSlots.associateBy { it.period }
        val existingCourses = store.all().filter { isCourseSource(it.source) }
        val existingSources = existingCourses.mapTo(mutableSetOf()) { it.source }

        val batchId = store.beginMigration("course")
        var imported = 0
        var skipped = 0
        val seqs = mutableListOf<Long>()
        val errors = mutableListOf<String>()

        try {
            for (item in items) {
                val built = buildRecord(item, periodMap, semesterWeek1Date, defaultZone)
                val record = built.getOrElse { err ->
                    errors += err.message ?: "课程解析失败"
                    continue
                }
                if (record.source in existingSources) {
                    skipped++
                    continue
                }
                val externalId = record.source.removePrefix(COURSE_SOURCE_PREFIX).ifBlank { record.source }
                when (val outcome = store.importStructured(
                    record = record,
                    externalId = externalId,
                    batchId = batchId,
                    source = record.source
                )) {
                    is PowerStore.ImportOutcome.Imported -> {
                        existingSources += record.source
                        seqs += outcome.eventSeq
                        imported++
                    }
                    is PowerStore.ImportOutcome.AlreadyImported -> {
                        skipped++
                    }
                    is PowerStore.ImportOutcome.Rejected -> {
                        errors += outcome.reason
                    }
                }
            }
        } finally {
            store.finishMigration(batchId)
        }
        return CourseCommitReport(
            importedCount = imported,
            skippedDuplicates = skipped,
            committedSeqs = seqs,
            errors = errors
        )
    }

    internal fun computeFingerprint(
        name: String,
        dayOfWeek: DayOfWeek,
        startMillis: Long,
        endMillis: Long,
        classroom: String,
        recurrence: Recurrence,
        sourceUid: String?
    ): String {
        val payload = listOf(
            name.trim().lowercase(),
            dayOfWeek.name,
            startMillis.toString(),
            endMillis.toString(),
            classroom.trim().lowercase(),
            recurrence.freq.name,
            recurrence.interval.toString(),
            recurrence.count?.toString().orEmpty(),
            recurrence.untilMillis?.toString().orEmpty(),
            recurrence.activeFromDate.orEmpty(),
            recurrence.activeUntilDate.orEmpty(),
            recurrence.exceptions.sorted().joinToString(","),
            sourceUid?.trim().orEmpty()
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(20)
    }
}
