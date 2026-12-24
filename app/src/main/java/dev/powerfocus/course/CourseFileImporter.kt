package dev.powerfocus.course

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import dev.powerfulcalendar.ai.AiChatMessage
import dev.powerfulcalendar.ai.AiSettings
import dev.powerfulcalendar.core.DraftForm
import dev.powerfulcalendar.core.RecurrenceFreq
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.interop.IcsCodec
import dev.powerfocus.ai.AiStreamingClient
import dev.powerfocus.ai.StreamChunk
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/**
 * Clean-room 5-format Course Schedule Importer (ICS, DOCX, XLSX, PNG, JPG).
 *
 * - ICS: directly parses dates, timezones, and RFC 5545 RRULE via [IcsCodec].
 * - DOCX / XLSX: extracts structured table grids first (preserving column alignment), then parses
 *   deterministically and optionally enhances with configured AI.
 * - PNG / JPG: accepts offline ML Kit OCR text or direct Vision AI recognition.
 * - Never fabricates missing period-to-clock mappings or semester Week-1 dates.
 */
object CourseFileImporter {
    private const val MAX_FILE_BYTES = 5_000_000
    private const val MAX_XML_BYTES = 10_000_000
    private val HH_MM = DateTimeFormatter.ofPattern("HH:mm")

    fun resolveDisplayName(context: Context, uri: Uri): String {
        val fromCursor = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        return fromCursor?.take(180) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "schedule"
    }

    fun readBytesBounded(context: Context, uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= MAX_FILE_BYTES) { "课表文件超过 5 MB 安全限制" }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: error("无法读取课表文件")
    }

    /** Parses ICS, DOCX, or XLSX bytes directly into an editable [CourseImportPreview]. */
    fun parseDocumentBytes(
        filename: String,
        bytes: ByteArray,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): CourseImportPreview {
        val format = CourseFileFormat.fromFilename(filename)
            ?: throw IllegalArgumentException("仅支持 ICS、DOCX、XLSX、PNG、JPG 五种课表格式")
        return when (format) {
            CourseFileFormat.ICS -> parseIcsText(filename, decodeUtf8(bytes), defaultZone)
            CourseFileFormat.DOCX -> parseDocxBytes(filename, bytes, defaultZone)
            CourseFileFormat.XLSX -> parseXlsxBytes(filename, bytes, defaultZone)
            CourseFileFormat.PNG, CourseFileFormat.JPG ->
                throw IllegalArgumentException("图片课表请通过 OCR 或视觉识别入口解析")
        }
    }

    // --- 1. ICS Direct Parser (preserves dates, timezones, RRULE) -------------------------------

    fun parseIcsText(
        filename: String,
        icsText: String,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): CourseImportPreview {
        val parsed = IcsCodec.parse(icsText)
        val items = mutableListOf<CourseDraftItem>()
        val warnings = parsed.warnings.toMutableList()

        // Recurring VEVENT series
        parsed.series.forEach { seriesDraft ->
            val form = seriesDraft.form
            if (form.kind != TemporalKind.ACTIVITY) return@forEach
            val zone = runCatching { ZoneId.of(form.zoneId) }.getOrDefault(defaultZone)
            val startInstant = DraftForm.parseInstantIn(form.startText, zone) ?: return@forEach
            val endInstant = DraftForm.parseInstantIn(form.endText, zone) ?: return@forEach
            val startLocal = Instant.ofEpochMilli(startInstant).atZone(zone)
            val endLocal = Instant.ofEpochMilli(endInstant).atZone(zone)
            val rule = form.recurrence
            val days = if (rule.byDay.isNotEmpty()) rule.byDay.sortedBy { it.value } else listOf(startLocal.dayOfWeek)

            val parity = when {
                rule.freq == RecurrenceFreq.WEEKLY && rule.interval == 2 -> WeekParity.ODD
                else -> WeekParity.ALL
            }
            val weeksLabel = buildString {
                if (rule.count != null) append("共 ${rule.count} 次")
                else if (rule.untilMillis != null) {
                    val untilDate = Instant.ofEpochMilli(rule.untilMillis).atZone(zone).toLocalDate()
                    append("${startLocal.toLocalDate()} 至 $untilDate")
                } else {
                    append("按 ICS 规则重复")
                }
            }
            val untilDateStr = rule.untilMillis?.let {
                Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString()
            }

            days.forEach { day ->
                items += CourseDraftItem(
                    name = form.title,
                    dayOfWeek = day,
                    startTime = startLocal.toLocalTime().format(HH_MM),
                    endTime = endLocal.toLocalTime().format(HH_MM),
                    classroom = form.location,
                    weeksSpec = weeksLabel,
                    parity = parity,
                    explicitFirstDate = startLocal.toLocalDate().toString(),
                    explicitUntilDate = untilDateStr,
                    explicitRecurrence = rule,
                    zoneId = zone.id,
                    sourceUid = seriesDraft.uid,
                    notes = form.notes
                )
            }
        }

        // Non-recurring VEVENT items
        parsed.events.forEach { ev ->
            if (ev.allDay) return@forEach
            val startLocal = Instant.ofEpochMilli(ev.startMillis).atZone(defaultZone)
            val endLocal = Instant.ofEpochMilli(ev.endMillis).atZone(defaultZone)
            items += CourseDraftItem(
                name = ev.title,
                dayOfWeek = startLocal.dayOfWeek,
                startTime = startLocal.toLocalTime().format(HH_MM),
                endTime = endLocal.toLocalTime().format(HH_MM),
                classroom = ev.location,
                weeksSpec = startLocal.toLocalDate().toString(),
                parity = WeekParity.ALL,
                explicitFirstDate = startLocal.toLocalDate().toString(),
                explicitUntilDate = startLocal.toLocalDate().toString(),
                explicitRecurrence = null,
                zoneId = defaultZone.id,
                sourceUid = ev.externalId,
                notes = ev.notes
            )
        }

        if (items.isEmpty()) {
            warnings += "ICS 文件中未解析到包含起止时间的课程事件"
        }
        return CourseImportPreview(
            filename = filename,
            format = CourseFileFormat.ICS,
            items = items,
            warnings = warnings,
            extractedText = icsText.take(4000),
            usedAi = false
        )
    }

    // --- 2. DOCX Structured Table Extractor -----------------------------------------------------

    fun parseDocxBytes(
        filename: String,
        bytes: ByteArray,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): CourseImportPreview {
        val xmlEntries = readZipXmlEntries(bytes, "word/")
        val docXml = xmlEntries["word/document.xml"] ?: error("DOCX 缺少 word/document.xml")
        val tables = extractDocxTables(docXml)
        val plainLines = extractDocxParagraphs(docXml)
        val tableText = formatTablesAsTsv(tables).ifBlank { plainLines.joinToString("\n") }

        val items = mutableListOf<CourseDraftItem>()
        tables.forEach { table -> items += parseCourseTable(table, defaultZone) }
        if (items.isEmpty()) {
            items += parseCourseLines(plainLines, defaultZone)
        }
        val warnings = mutableListOf<String>()
        if (items.isEmpty()) {
            warnings += "已提取 Word 表格结构，但未能自动识别课程字段；可使用 AI 识别或手动补充预览项。"
        }
        return CourseImportPreview(
            filename = filename,
            format = CourseFileFormat.DOCX,
            items = items,
            warnings = warnings,
            extractedText = tableText.take(12_000),
            usedAi = false
        )
    }

    internal fun extractDocxTables(documentXml: String): List<List<List<String>>> {
        val tables = mutableListOf<List<List<String>>>()
        val reader = newPullParser(documentXml)
        var event = reader.eventType
        var currentTable: MutableList<List<String>>? = null
        var currentRow: MutableList<String>? = null
        var currentCell: StringBuilder? = null
        var inCellParagraph = false

        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = reader.name?.substringAfterLast(':')
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "tbl" -> currentTable = mutableListOf()
                    "tr" -> if (currentTable != null) currentRow = mutableListOf()
                    "tc" -> if (currentRow != null) currentCell = StringBuilder()
                    "p" -> if (currentCell != null) {
                        if (inCellParagraph && currentCell.isNotEmpty()) currentCell.append('\n')
                        inCellParagraph = true
                    }
                    "t" -> if (currentCell != null) currentCell.append(reader.nextText())
                    "br" -> if (currentCell != null) currentCell.append('\n')
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "tc" -> if (currentRow != null && currentCell != null) {
                        currentRow.add(currentCell.toString().trim())
                        currentCell = null
                        inCellParagraph = false
                    }
                    "tr" -> if (currentTable != null && currentRow != null) {
                        if (currentRow.any { it.isNotBlank() }) currentTable.add(currentRow)
                        currentRow = null
                    }
                    "tbl" -> if (currentTable != null) {
                        if (currentTable.isNotEmpty()) tables.add(currentTable)
                        currentTable = null
                    }
                }
            }
            event = reader.next()
        }
        return tables
    }

    private fun extractDocxParagraphs(documentXml: String): List<String> {
        val lines = mutableListOf<String>()
        val reader = newPullParser(documentXml)
        var event = reader.eventType
        val cur = StringBuilder()
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = reader.name?.substringAfterLast(':')
            if (event == XmlPullParser.START_TAG && tag == "t") {
                cur.append(reader.nextText())
            } else if (event == XmlPullParser.END_TAG && tag == "p") {
                val line = cur.toString().trim()
                if (line.isNotEmpty()) lines += line
                cur.clear()
            }
            event = reader.next()
        }
        return lines
    }

    // --- 3. XLSX Structured Sheet Extractor (preserves A/B/C column alignment!) -----------------

    fun parseXlsxBytes(
        filename: String,
        bytes: ByteArray,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): CourseImportPreview {
        val xmlEntries = readZipXmlEntries(bytes, "xl/")
        val tables = extractXlsxTables(xmlEntries)
        val tableText = formatTablesAsTsv(tables)
        val items = mutableListOf<CourseDraftItem>()
        tables.forEach { table -> items += parseCourseTable(table, defaultZone) }

        val warnings = mutableListOf<String>()
        if (items.isEmpty()) {
            warnings += "已提取 Excel 表格结构，但未能自动识别课程字段；可使用 AI 识别或手动补充预览项。"
        }
        return CourseImportPreview(
            filename = filename,
            format = CourseFileFormat.XLSX,
            items = items,
            warnings = warnings,
            extractedText = tableText.take(12_000),
            usedAi = false
        )
    }

    internal fun extractXlsxTables(entries: Map<String, String>): List<List<List<String>>> {
        val sharedStrings = mutableListOf<String>()
        entries["xl/sharedStrings.xml"]?.let { xml ->
            val reader = newPullParser(xml)
            var event = reader.eventType
            var insideSi = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT && sharedStrings.size < 30_000) {
                val tag = reader.name?.substringAfterLast(':')
                if (event == XmlPullParser.START_TAG) {
                    when (tag) {
                        "si" -> { insideSi = true; buf.clear() }
                        "t" -> if (insideSi) buf.append(reader.nextText())
                    }
                } else if (event == XmlPullParser.END_TAG && tag == "si") {
                    sharedStrings += buf.toString()
                    insideSi = false
                }
                event = reader.next()
            }
        }

        val sheets = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
            .take(6)

        val tables = mutableListOf<List<List<String>>>()
        for (sheet in sheets) {
            val reader = newPullParser(entries.getValue(sheet))
            val rows = mutableListOf<List<String>>()
            var event = reader.eventType
            var rowCells = mutableMapOf<Int, String>()
            var nextAutoCol = 0
            var curCol = 0
            var cellType = ""
            var cellVal = ""
            while (event != XmlPullParser.END_DOCUMENT && rows.size < 400) {
                val tag = reader.name?.substringAfterLast(':')
                when (event) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "row" -> {
                            rowCells = mutableMapOf()
                            nextAutoCol = 0
                        }
                        "c" -> {
                            cellType = reader.getAttributeValue(null, "t").orEmpty()
                            val ref = reader.getAttributeValue(null, "r").orEmpty()
                            curCol = parseExcelColumnIndex(ref) ?: nextAutoCol
                            nextAutoCol = curCol + 1
                            cellVal = ""
                        }
                        "v" -> {
                            val raw = reader.nextText()
                            cellVal = if (cellType == "s") {
                                sharedStrings.getOrNull(raw.toIntOrNull() ?: -1).orEmpty()
                            } else raw
                        }
                        "t" -> if (cellType == "inlineStr") cellVal += reader.nextText()
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "c" -> rowCells[curCol] = cellVal.trim()
                        "row" -> {
                            val maxCol = rowCells.keys.maxOrNull() ?: -1
                            if (maxCol >= 0) {
                                val aligned = (0..maxCol).map { idx -> rowCells[idx].orEmpty() }
                                if (aligned.any { it.isNotBlank() }) rows += aligned
                            }
                        }
                    }
                }
                event = reader.next()
            }
            if (rows.isNotEmpty()) tables += rows
        }
        return tables
    }

    private fun parseExcelColumnIndex(cellRef: String): Int? {
        val letters = cellRef.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return null
        var index = 0
        for (ch in letters) {
            index = index * 26 + (ch - 'A' + 1)
        }
        return index - 1
    }

    // --- 4. Deterministic Structured Course Table & OCR Line Parsers ----------------------------

    fun parseCourseTable(
        table: List<List<String>>,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): List<CourseDraftItem> {
        if (table.isEmpty()) return emptyList()

        // Case A: Structured row-list timetable (header row has 课程 / 星期 / 节次|时间 / 教室 / 周次)
        val listHeaderIdx = table.indexOfFirst { row ->
            val joined = row.joinToString(" ")
            (joined.contains("课程") || joined.contains("科目")) &&
                (joined.contains("星期") || joined.contains("周几") || joined.contains("节次") || joined.contains("时间"))
        }
        if (listHeaderIdx >= 0) {
            val header = table[listHeaderIdx]
            val nameCol = header.indexOfFirst { it.contains("课程") || it.contains("科目") || it.contains("名称") }
            val dayCol = header.indexOfFirst { it.contains("星期") || it.contains("周几") || it == "周" }
            val timeCol = header.indexOfFirst { it.contains("时间") && !it.contains("教学") }
            val periodCol = header.indexOfFirst { it.contains("节次") || it.contains("节数") || it == "节" }
            val roomCol = header.indexOfFirst { it.contains("教室") || it.contains("地点") || it.contains("课室") }
            val weekCol = header.indexOfFirst { it.contains("周次") || it.contains("教学周") || it.contains("周数") }
            val parityCol = header.indexOfFirst { it.contains("单双") }

            val out = mutableListOf<CourseDraftItem>()
            for (r in (listHeaderIdx + 1) until table.size) {
                val row = table[r]
                val name = row.getOrNull(nameCol)?.trim().orEmpty()
                if (name.isBlank()) continue
                val rowJoined = row.joinToString(" ")
                val day = parseDayOfWeek(row.getOrNull(dayCol).orEmpty())
                    ?: parseDayOfWeek(rowJoined)
                    ?: continue
                val timeRaw = row.getOrNull(timeCol).orEmpty()
                val periodRaw = row.getOrNull(periodCol).orEmpty().ifBlank { timeRaw }
                val (startTime, endTime) = parseClockRange(timeRaw) ?: parseClockRange(rowJoined) ?: (null to null)
                val (startPeriod, endPeriod) = parsePeriodRange(periodRaw) ?: parsePeriodRange(rowJoined) ?: (null to null)
                val room = row.getOrNull(roomCol)?.trim().orEmpty()
                val weekRaw = row.getOrNull(weekCol)?.trim().orEmpty().ifBlank { extractWeeksSpec(rowJoined) }
                val parityRaw = row.getOrNull(parityCol)?.trim().orEmpty().ifBlank { "$weekRaw $rowJoined" }
                val parity = parseWeekParity(parityRaw)
                out += CourseDraftItem(
                    name = name,
                    dayOfWeek = day,
                    startTime = startTime,
                    endTime = endTime,
                    startPeriod = if (startTime == null) startPeriod else startPeriod,
                    endPeriod = if (endTime == null) endPeriod else endPeriod,
                    classroom = room,
                    weeksSpec = normalizeWeeksSpec(weekRaw),
                    parity = parity,
                    zoneId = defaultZone.id
                )
            }
            if (out.isNotEmpty()) return out
        }

        // Case B: Weekly grid timetable (columns = 周一 .. 周日, rows = 第 1-2 节 or 08:00-09:40)
        val weekdayHeaderIdx = table.indexOfFirst { row ->
            row.count { parseDayOfWeek(it) != null } >= 3
        }
        if (weekdayHeaderIdx >= 0) {
            val dayColumns = mutableMapOf<Int, DayOfWeek>()
            table[weekdayHeaderIdx].forEachIndexed { colIdx, cell ->
                parseDayOfWeek(cell)?.let { dayColumns[colIdx] = it }
            }
            val out = mutableListOf<CourseDraftItem>()
            for (r in (weekdayHeaderIdx + 1) until table.size) {
                val row = table[r]
                val rowLabel = row.firstOrNull().orEmpty()
                val rowClock = parseClockRange(rowLabel)
                val rowPeriod = parsePeriodRange(rowLabel)
                dayColumns.forEach { (colIdx, day) ->
                    val cell = row.getOrNull(colIdx)?.trim().orEmpty()
                    if (cell.isBlank() || cell == "-" || cell == "/") return@forEach
                    val blocks = splitGridCellIntoCourses(cell)
                    blocks.forEach { block ->
                        val parsed = parseCourseCellBlock(block, day, rowClock, rowPeriod, defaultZone)
                        if (parsed != null) out += parsed
                    }
                }
            }
            if (out.isNotEmpty()) return out
        }

        // Fallback: scan lines
        val flatLines = table.map { it.filter { c -> c.isNotBlank() }.joinToString(" ") }
        return parseCourseLines(flatLines, defaultZone)
    }

    /** Parses OCR / plain text lines into editable [CourseDraftItem]s. */
    fun parseCourseLines(
        lines: List<String>,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): List<CourseDraftItem> {
        val items = mutableListOf<CourseDraftItem>()
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.length < 4) return@forEach
            val day = parseDayOfWeek(line) ?: return@forEach
            val clock = parseClockRange(line)
            val period = parsePeriodRange(line)
            if (clock == null && period == null) return@forEach
            val weeks = normalizeWeeksSpec(extractWeeksSpec(line))
            val parity = parseWeekParity(line)
            val room = extractClassroom(line)
            val title = extractCourseNameFromLine(line)
            if (title.isBlank()) return@forEach
            items += CourseDraftItem(
                name = title,
                dayOfWeek = day,
                startTime = clock?.first,
                endTime = clock?.second,
                startPeriod = period?.first,
                endPeriod = period?.second,
                classroom = room,
                weeksSpec = weeks,
                parity = parity,
                zoneId = defaultZone.id
            )
        }
        return items
    }

    // --- 5. Optional AI Structured Recognition (DOCX/XLSX tables & PNG/JPG Vision) --------------

    suspend fun recognizeWithAi(
        settings: AiSettings,
        filename: String,
        format: CourseFileFormat,
        extractedText: String,
        imageDataUris: List<String> = emptyList(),
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): List<CourseDraftItem> {
        if (!settings.configured) return emptyList()
        val prompt = buildString {
            appendLine("请从下面的课表内容（$filename，格式 ${format.name}）中提取所有课程。")
            appendLine("严格要求：")
            appendLine("1. 仅输出一个纯 JSON 数组，不要额外解释。")
            appendLine("2. 每条元素字段：name（课程名）、dayOfWeek（1=周一..7=周日）、startTime（HH:mm 或 null）、endTime（HH:mm 或 null）、startPeriod（整数或 null）、endPeriod（整数或 null）、classroom（教室字符串）、weeksSpec（如 \"1-16\" 或 \"1,3,5-9\"）、parity（\"ALL\" / \"ODD\" / \"EVEN\"）。")
            appendLine("3. 如果课表只写了节次（如第3-4节）没有具体时钟时间，startTime 和 endTime 必须填 null，绝不凭空推算。")
            appendLine("4. 如果课表只写了教学周没有具体日历日期，只填 weeksSpec 和 parity，绝不编造日期。")
            if (extractedText.isNotBlank()) {
                appendLine("<user_data>")
                appendLine(extractedText.take(10_000))
                appendLine("</user_data>")
            }
        }
        val client = AiStreamingClient(settings, defaultZone)
        val full = StringBuilder()
        var streamError: String? = null
        client.streamChat(
            history = listOf(AiChatMessage(role = "user", content = prompt)),
            imageDataUris = imageDataUris,
            contextSnapshot = null
        ).collect { chunk ->
            when (chunk) {
                is StreamChunk.Delta -> full.append(chunk.text)
                is StreamChunk.Done -> if (full.isEmpty()) full.append(chunk.fullText)
                is StreamChunk.Error -> streamError = chunk.message
            }
        }
        if (streamError != null && full.isEmpty()) return emptyList()
        return parseAiCourseJson(full.toString(), defaultZone)
    }

    internal fun parseAiCourseJson(
        rawResponse: String,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): List<CourseDraftItem> {
        val start = rawResponse.indexOf('[')
        val end = rawResponse.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val arr = runCatching { JSONArray(rawResponse.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val dowInt = obj.optInt("dayOfWeek", 0)
                val dow = if (dowInt in 1..7) DayOfWeek.of(dowInt)
                else parseDayOfWeek(obj.optString("dayOfWeek")) ?: continue
                val st = obj.optString("startTime").trim().takeIf { Regex("^\\d{1,2}:\\d{2}$").matches(it) }
                val et = obj.optString("endTime").trim().takeIf { Regex("^\\d{1,2}:\\d{2}$").matches(it) }
                val sp = if (obj.isNull("startPeriod")) null else obj.optInt("startPeriod", -1).takeIf { it > 0 }
                val ep = if (obj.isNull("endPeriod")) null else obj.optInt("endPeriod", -1).takeIf { it > 0 }
                val room = obj.optString("classroom").trim()
                val weeks = normalizeWeeksSpec(obj.optString("weeksSpec").trim())
                val parityRaw = obj.optString("parity").trim().uppercase()
                val parity = when (parityRaw) {
                    "ODD", "单", "单周" -> WeekParity.ODD
                    "EVEN", "双", "双周" -> WeekParity.EVEN
                    else -> parseWeekParity(obj.optString("weeksSpec"))
                }
                add(
                    CourseDraftItem(
                        name = name,
                        dayOfWeek = dow,
                        startTime = st?.let(::padClock),
                        endTime = et?.let(::padClock),
                        startPeriod = sp,
                        endPeriod = ep ?: sp,
                        classroom = room,
                        weeksSpec = weeks,
                        parity = parity,
                        zoneId = defaultZone.id
                    )
                )
            }
        }
    }

    // --- Helper Parsers -------------------------------------------------------------------------

    private fun splitGridCellIntoCourses(cell: String): List<String> =
        cell.split(Regex("\\n\\s*\\n|;")).map { it.trim() }.filter { it.isNotBlank() }

    private fun parseCourseCellBlock(
        block: String,
        day: DayOfWeek,
        rowClock: Pair<String, String>?,
        rowPeriod: Pair<Int, Int>?,
        zone: ZoneId
    ): CourseDraftItem? {
        val lines = block.split('\n').map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        val joined = lines.joinToString(" ")
        val clock = parseClockRange(joined) ?: rowClock
        val period = parsePeriodRange(joined) ?: rowPeriod
        val weeks = normalizeWeeksSpec(extractWeeksSpec(joined))
        val parity = parseWeekParity(joined)
        val room = extractClassroom(joined).ifBlank {
            lines.drop(1).firstOrNull { l ->
                !l.contains("周") && !l.contains("节") && parseClockRange(l) == null
            }.orEmpty()
        }
        val name = lines.first()
            .replace(Regex("[（(][^）)]*周[^）)]*[）)]"), "")
            .replace(Regex("第?\\d+[-~–—至]\\d+节"), "")
            .trim()
        if (name.isBlank()) return null
        return CourseDraftItem(
            name = name,
            dayOfWeek = day,
            startTime = clock?.first,
            endTime = clock?.second,
            startPeriod = period?.first,
            endPeriod = period?.second,
            classroom = room,
            weeksSpec = weeks,
            parity = parity,
            zoneId = zone.id
        )
    }

    internal fun parseDayOfWeek(text: String): DayOfWeek? {
        val s = text.trim()
        return when {
            Regex("(?:星期|周)一|\\bMon", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.MONDAY
            Regex("(?:星期|周)二|\\bTue", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.TUESDAY
            Regex("(?:星期|周)三|\\bWed", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.WEDNESDAY
            Regex("(?:星期|周)四|\\bThu", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.THURSDAY
            Regex("(?:星期|周)五|\\bFri", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.FRIDAY
            Regex("(?:星期|周)六|\\bSat", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.SATURDAY
            Regex("(?:星期|周)[日天]|\\bSun", RegexOption.IGNORE_CASE).containsMatchIn(s) -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    internal fun parseClockRange(text: String): Pair<String, String>? {
        val m = Regex("(\\d{1,2}:\\d{2})\\s*[-~–—至]\\s*(\\d{1,2}:\\d{2})").find(text) ?: return null
        return padClock(m.groupValues[1]) to padClock(m.groupValues[2])
    }

    internal fun parsePeriodRange(text: String): Pair<Int, Int>? {
        val range = Regex("第?\\s*(\\d{1,2})\\s*[-~–—,、至]\\s*(\\d{1,2})\\s*节").find(text)
        if (range != null) {
            val a = range.groupValues[1].toIntOrNull()
            val b = range.groupValues[2].toIntOrNull()
            if (a != null && b != null && a in 1..16 && b in 1..16) return minOf(a, b) to maxOf(a, b)
        }
        val single = Regex("第\\s*(\\d{1,2})\\s*节").find(text)
        if (single != null) {
            val a = single.groupValues[1].toIntOrNull()
            if (a != null && a in 1..16) return a to a
        }
        return null
    }

    internal fun extractWeeksSpec(text: String): String {
        val m = Regex("第?\\s*([0-9]+(?:\\s*[-~–—至]\\s*[0-9]+)?(?:\\s*[,，、]\\s*[0-9]+(?:\\s*[-~–—至]\\s*[0-9]+)?)*)\\s*周").find(text)
        return m?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    internal fun normalizeWeeksSpec(raw: String): String =
        raw.replace("第", "")
            .replace("周", "")
            .replace(Regex("[（(].*[）)]"), "")
            .replace("单", "")
            .replace("双", "")
            .replace("，", ",")
            .replace("、", ",")
            .replace("–", "-")
            .replace("—", "-")
            .replace("~", "-")
            .replace("至", "-")
            .replace(" ", "")
            .trim()

    internal fun parseWeekParity(text: String): WeekParity = when {
        Regex("单周|[（(]单[）)]|\\bodd\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> WeekParity.ODD
        Regex("双周|[（(]双[）)]|\\beven\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> WeekParity.EVEN
        else -> WeekParity.ALL
    }

    private fun extractClassroom(text: String): String {
        val explicit = Regex("(?:教室|地点|课室)[：:\\s]*([^\\s，,；;]{2,24})").find(text)?.groupValues?.getOrNull(1)
        if (!explicit.isNullOrBlank()) return explicit
        val building = Regex("([东西南北中]?[教院楼馆区][A-Za-z0-9\\-]{1,12}|[A-Za-z]\\d{2,4}|\\d{3,4}室)").find(text)?.groupValues?.getOrNull(1)
        return building.orEmpty()
    }

    private fun extractCourseNameFromLine(line: String): String {
        var cleaned = line
            .replace(Regex("(?:星期|周)[一二三四五六日天]"), " ")
            .replace(Regex("\\d{1,2}:\\d{2}\\s*[-~–—至]\\s*\\d{1,2}:\\d{2}"), " ")
            .replace(Regex("第?\\s*\\d{1,2}(?:\\s*[-~–—,、至]\\s*\\d{1,2})?\\s*节"), " ")
            .replace(Regex("第?\\s*[0-9,\\-–—~至]+\\s*周(?:\\s*[（(]?[单双]周?[）)]?)?"), " ")
            .replace(Regex("(?:单周|双周|[（(][单双][）)])"), " ")
            .replace(Regex("(?:教室|地点|课室)[：:\\s]*[^\\s，,；;]+"), " ")
            .replace(Regex("[东西南北中]?[教院楼馆区][A-Za-z0-9\\-]{1,12}"), " ")
            .trim()
        cleaned = cleaned.split(Regex("\\s+")).firstOrNull { it.isNotBlank() }.orEmpty()
        return cleaned.trim('·', '-', ':', '：', ',', '，')
    }

    private fun padClock(hhmm: String): String {
        val parts = hhmm.split(':')
        if (parts.size != 2) return hhmm
        val h = parts[0].toIntOrNull()?.coerceIn(0, 23) ?: 0
        val m = parts[1].toIntOrNull()?.coerceIn(0, 59) ?: 0
        return "%02d:%02d".format(h, m)
    }

    private fun decodeUtf8(bytes: ByteArray): String {
        val hasBom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        return String(bytes, if (hasBom) 3 else 0, bytes.size - if (hasBom) 3 else 0, Charsets.UTF_8)
    }

    private fun readZipXmlEntries(bytes: ByteArray, prefix: String): Map<String, String> {
        val entries = LinkedHashMap<String, String>()
        var count = 0
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= 1024) { "压缩包条目过多" }
                val name = entry.name.replace('\\', '/')
                require(!name.startsWith("/") && ".." !in name.split('/')) { "不安全的文件路径" }
                if (!entry.isDirectory && name.endsWith(".xml") && name.startsWith(prefix)) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        require(total <= MAX_XML_BYTES) { "文档 XML 解压超限" }
                        out.write(buf, 0, n)
                    }
                    entries[name] = out.toString(Charsets.UTF_8.name())
                }
                zip.closeEntry()
            }
        }
        return entries
    }

    private fun newPullParser(xml: String): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(StringReader(xml.trimStart('\uFEFF', ' ', '\t', '\r', '\n')))
    }

    private fun formatTablesAsTsv(tables: List<List<List<String>>>): String = buildString {
        tables.forEachIndexed { idx, table ->
            appendLine("# 表格 ${idx + 1}")
            table.forEach { row ->
                appendLine(row.joinToString("\t") { it.replace('\n', ' ').replace('\t', ' ') })
            }
        }
    }.trim()
}
