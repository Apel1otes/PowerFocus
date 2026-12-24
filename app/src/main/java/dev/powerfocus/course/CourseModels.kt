package dev.powerfocus.course

import dev.powerfulcalendar.core.Recurrence
import java.time.DayOfWeek
import java.time.ZoneId
import java.util.UUID

enum class CourseFileFormat(val label: String, val extensions: Set<String>) {
    ICS("ICS 日历", setOf("ics")),
    DOCX("Word 文档 (DOCX)", setOf("docx")),
    XLSX("Excel 表格 (XLSX)", setOf("xlsx")),
    PNG("PNG 图片", setOf("png")),
    JPG("JPG 图片", setOf("jpg", "jpeg"));

    companion object {
        fun fromFilename(name: String): CourseFileFormat? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

enum class WeekParity(val label: String) {
    ALL("每周"),
    ODD("单周"),
    EVEN("双周")
}

data class PeriodTimeSlot(
    val period: Int,
    val startTime: String,
    val endTime: String
) {
    companion object {
        /**
         * Optional convenience template ONLY filled when the user explicitly clicks "载入参考节次".
         * Never applied silently without user confirmation.
         */
        fun universitySampleTemplate(): List<PeriodTimeSlot> = listOf(
            PeriodTimeSlot(1, "08:00", "08:45"),
            PeriodTimeSlot(2, "08:55", "09:40"),
            PeriodTimeSlot(3, "10:00", "10:45"),
            PeriodTimeSlot(4, "10:55", "11:40"),
            PeriodTimeSlot(5, "14:00", "14:45"),
            PeriodTimeSlot(6, "14:55", "15:40"),
            PeriodTimeSlot(7, "16:00", "16:45"),
            PeriodTimeSlot(8, "16:55", "17:40"),
            PeriodTimeSlot(9, "19:00", "19:45"),
            PeriodTimeSlot(10, "19:55", "20:40"),
            PeriodTimeSlot(11, "20:50", "21:35"),
            PeriodTimeSlot(12, "21:45", "22:30")
        )
    }
}

data class CourseDraftItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val dayOfWeek: DayOfWeek,
    val startTime: String? = null,
    val endTime: String? = null,
    val startPeriod: Int? = null,
    val endPeriod: Int? = null,
    val classroom: String = "",
    val weeksSpec: String = "",
    val parity: WeekParity = WeekParity.ALL,
    /** Explicit first calendar date (`yyyy-MM-dd`) preserved directly from ICS; null for week-number timetables. */
    val explicitFirstDate: String? = null,
    val explicitUntilDate: String? = null,
    val explicitRecurrence: Recurrence? = null,
    val zoneId: String = ZoneId.systemDefault().id,
    val sourceUid: String? = null,
    val notes: String = ""
) {
    val hasExplicitTimes: Boolean
        get() = !startTime.isNullOrBlank() && !endTime.isNullOrBlank()

    val needsPeriodResolution: Boolean
        get() = !hasExplicitTimes && (startPeriod != null || endPeriod != null)

    val needsSemesterStartDate: Boolean
        get() = explicitFirstDate.isNullOrBlank()
}

data class CourseImportPreview(
    val filename: String,
    val format: CourseFileFormat,
    val items: List<CourseDraftItem>,
    val warnings: List<String> = emptyList(),
    val extractedText: String = "",
    val usedAi: Boolean = false
) {
    val needsPeriodSchedule: Boolean get() = items.any { it.needsPeriodResolution }
    val needsSemesterStartDate: Boolean get() = items.any { it.needsSemesterStartDate }
    val requiredPeriods: Set<Int>
        get() = buildSet {
            items.filter { it.needsPeriodResolution }.forEach { item ->
                val s = item.startPeriod ?: item.endPeriod ?: return@forEach
                val e = item.endPeriod ?: s
                for (p in minOf(s, e)..maxOf(s, e)) add(p)
            }
        }
}

data class CourseCommitReport(
    val importedCount: Int,
    val skippedDuplicates: Int,
    val committedSeqs: List<Long> = emptyList(),
    val errors: List<String> = emptyList()
)

fun DayOfWeek.chineseLabel(): String = when (this) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}
