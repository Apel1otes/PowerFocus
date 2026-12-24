package dev.powerfocus.course

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class CourseScheduleImportTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var store: PowerStore
    private val zone = ZoneId.of("Asia/Shanghai")

    @Before
    fun setUp() {
        store = PowerStore(RuntimeEnvironment.getApplication(), "test_course_import_${System.nanoTime()}.db")
    }

    @After
    fun tearDown() {
        store.close()
    }

    @Test
    fun icsImportPreservesDateTimezoneAndRecurrenceDirectly() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:math-odd-001@campus.edu
            SUMMARY:线性代数
            LOCATION:西区教学楼 302
            DTSTART;TZID=Asia/Shanghai:20260907T080000
            DTEND;TZID=Asia/Shanghai:20260907T094000
            RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;COUNT=8
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val preview = CourseFileImporter.parseDocumentBytes("timetable.ics", ics.toByteArray(Charsets.UTF_8), zone)
        assertEquals(CourseFileFormat.ICS, preview.format)
        assertEquals(1, preview.items.size)
        val item = preview.items.single()
        assertEquals("线性代数", item.name)
        assertEquals("西区教学楼 302", item.classroom)
        assertEquals("08:00", item.startTime)
        assertEquals("09:40", item.endTime)
        assertEquals("Asia/Shanghai", item.zoneId)
        assertEquals(WeekParity.ODD, item.parity)
        assertFalse(preview.needsPeriodSchedule)
        assertFalse(preview.needsSemesterStartDate)
    }

    @Test
    fun docxTableExtractionRequiresPeriodScheduleAndSemesterDateWithoutGuessing() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>课程名</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>星期</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>节次</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>教室</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>教学周</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>单双周</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>操作系统</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>周三</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>第3-4节</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>软件楼 205</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>1-16周</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>单周</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()
        val docxBytes = buildZip(mapOf("word/document.xml" to docXml))
        val preview = CourseFileImporter.parseDocumentBytes("fall.docx", docxBytes, zone)

        assertEquals(CourseFileFormat.DOCX, preview.format)
        assertEquals(1, preview.items.size)
        val item = preview.items.single()
        assertEquals("操作系统", item.name)
        assertEquals(DayOfWeek.WEDNESDAY, item.dayOfWeek)
        assertNull("Must not guess clock startTime when DOCX only specifies periods", item.startTime)
        assertEquals(3, item.startPeriod)
        assertEquals(4, item.endPeriod)
        assertEquals("软件楼 205", item.classroom)
        assertEquals("1-16", item.weeksSpec)
        assertEquals(WeekParity.ODD, item.parity)
        assertTrue(preview.needsPeriodSchedule)
        assertTrue(preview.needsSemesterStartDate)

        // Attempting to commit without period schedule or semester date must fail explicitly
        val missingCheck = CourseScheduleCommitter.buildRecord(item, emptyMap(), null, zone)
        assertTrue(missingCheck.isFailure)
    }

    @Test
    fun xlsxGridExtractionPreservesSparseColumnAlignment() {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>节次</t></si>
              <si><t>周一</t></si>
              <si><t>周二</t></si>
              <si><t>周三</t></si>
              <si><t>第1-2节</t></si>
              <si><t>数据结构
1-16周(双)
电院 3-101</t></si>
            </sst>
        """.trimIndent()
        // Notice cell D2 skips B2 and C2 -> must still land on 周三 (col index 3)!
        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>4</v></c>
                  <c r="D2" t="s"><v>5</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()
        val xlsxBytes = buildZip(
            mapOf(
                "xl/sharedStrings.xml" to sharedStrings,
                "xl/worksheets/sheet1.xml" to sheet1
            )
        )
        val preview = CourseFileImporter.parseDocumentBytes("grid.xlsx", xlsxBytes, zone)
        assertEquals(CourseFileFormat.XLSX, preview.format)
        assertEquals(1, preview.items.size)
        val item = preview.items.single()
        assertEquals("数据结构", item.name)
        assertEquals(DayOfWeek.WEDNESDAY, item.dayOfWeek)
        assertEquals(1, item.startPeriod)
        assertEquals(2, item.endPeriod)
        assertEquals(WeekParity.EVEN, item.parity)
    }

    @Test
    fun ocrLinesAndAiJsonParseCoursesForImageFormats() {
        val ocrItems = CourseFileImporter.parseCourseLines(
            listOf("计算机网络 周四 14:00-15:40 1-16周(单) 东中院4-101"),
            zone
        )
        assertEquals(1, ocrItems.size)
        assertEquals("计算机网络", ocrItems.single().name)
        assertEquals(DayOfWeek.THURSDAY, ocrItems.single().dayOfWeek)
        assertEquals("14:00", ocrItems.single().startTime)
        assertEquals(WeekParity.ODD, ocrItems.single().parity)

        val aiJson = """
            ```json
            [{"name":"编译原理","dayOfWeek":2,"startTime":null,"endTime":null,"startPeriod":5,"endPeriod":6,"classroom":"教1-301","weeksSpec":"1-16","parity":"ODD"}]
            ```
        """.trimIndent()
        val aiItems = CourseFileImporter.parseAiCourseJson(aiJson, zone)
        assertEquals(1, aiItems.size)
        assertEquals("编译原理", aiItems.single().name)
        assertEquals(DayOfWeek.TUESDAY, aiItems.single().dayOfWeek)
        assertEquals(5, aiItems.single().startPeriod)
        assertEquals(WeekParity.ODD, aiItems.single().parity)
        assertNull(aiItems.single().startTime)
    }

    @Test
    fun oddWeekCourseVisibleOnOddWeeksAbsentOnEvenWeeksAndReimportIsIdempotent() {
        val week1Monday = LocalDate.of(2026, 9, 7)
        val slots = listOf(
            PeriodTimeSlot(3, "10:00", "10:45"),
            PeriodTimeSlot(4, "10:55", "11:40")
        )
        val items = listOf(
            CourseDraftItem(
                name = "离散数学",
                dayOfWeek = DayOfWeek.WEDNESDAY,
                startPeriod = 3,
                endPeriod = 4,
                classroom = "东中院 2-104",
                weeksSpec = "1-16",
                parity = WeekParity.ODD,
                zoneId = zone.id
            )
        )

        val firstImport = CourseScheduleCommitter.commitAll(store, items, slots, week1Monday, zone)
        assertEquals(1, firstImport.importedCount)
        assertEquals(0, firstImport.skippedDuplicates)

        val record = store.all().single()
        assertTrue(CourseScheduleCommitter.isCourseSource(record.source))

        fun occurrencesOn(date: LocalDate) = RecurrenceEngine.occurrences(
            record,
            date.atStartOfDay(zone).toInstant().toEpochMilli(),
            date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        )

        // Week 1 Wednesday (odd): visible at 10:00–11:40
        val w1Wed = week1Monday.plusDays(2) // 2026-09-09
        val w1Occs = occurrencesOn(w1Wed)
        assertEquals(1, w1Occs.size)
        assertEquals(w1Wed.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), w1Occs.single().startMillis)
        assertEquals(w1Wed.atTime(11, 40).atZone(zone).toInstant().toEpochMilli(), w1Occs.single().endMillis)

        // Week 2 Wednesday (even): MUST NOT appear
        assertTrue(occurrencesOn(w1Wed.plusWeeks(1)).isEmpty())

        // Week 3 Wednesday (odd): visible
        assertEquals(1, occurrencesOn(w1Wed.plusWeeks(2)).size)

        // Week 15 Wednesday (odd): visible; Week 16 Wednesday (even): absent
        assertEquals(1, occurrencesOn(w1Wed.plusWeeks(14)).size)
        assertTrue(occurrencesOn(w1Wed.plusWeeks(15)).isEmpty())

        // Re-importing the exact same schedule must create 0 duplicate records
        val secondImport = CourseScheduleCommitter.commitAll(store, items, slots, week1Monday, zone)
        assertEquals(0, secondImport.importedCount)
        assertEquals(1, secondImport.skippedDuplicates)
        assertEquals(1, store.all().size)
    }

    @Test
    fun courseImportDialogPromptsForMissingPeriodScheduleAndSemesterDateBeforeEnablingCommit() {
        val periodOnlyCourse = CourseDraftItem(
            name = "高等代数",
            dayOfWeek = DayOfWeek.MONDAY,
            startPeriod = 3,
            endPeriod = 4,
            classroom = "教1-202",
            weeksSpec = "1-16",
            parity = WeekParity.ODD,
            zoneId = zone.id
        )
        ui.setContent {
            PowerCalTheme {
                CourseImportDialog(
                    store = store,
                    onDismiss = {},
                    onImported = {},
                    initialItems = listOf(periodOnlyCourse)
                )
            }
        }
        ui.waitForIdle()
        ui.onNodeWithText("导入课表").assertIsDisplayed()
        ui.onNodeWithText("选择课表文件").assertIsDisplayed()
        ui.onNodeWithText("本地离线 OCR").assertIsDisplayed()
        ui.onNodeWithText("高等代数").assertIsDisplayed()
        ui.onNodeWithText("需要补充：学期第 1 周周一日期（课表仅含教学周，系统不凭空推算）").assertIsDisplayed()
        ui.onNodeWithText("补充节次").assertIsDisplayed()
        ui.onNodeWithText("确认导入（1）").assertIsNotEnabled()
    }

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
