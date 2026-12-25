package dev.powerfocus.bookkeeping

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

data class ParsedBillRow(
    val type: EntryType,
    val amountCents: Long,
    val category: String,
    val merchant: String,
    val note: String,
    val occurredAtMillis: Long,
    val dedupHash: String
)

data class CsvParseResult(
    val detectedSource: String,
    val rows: List<ParsedBillRow>,
    val skippedLines: Int
)

/**
 * Clean-room WeChat Pay & Alipay CSV bill parser, auto-categorizer, and payment notification /
 * campus-card OCR draft extractor (GPL-2.0).
 */
object BillCsvImporter {
    private val DATE_FORMATS = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
    )

    private val CATEGORY_RULES: List<Pair<String, List<String>>> = listOf(
        "餐饮" to listOf("食堂", "餐厅", "外卖", "美团", "饿了么", "咖啡", "奶茶", "瑞幸", "星巴克", "麦当劳", "肯德基", "早饭", "午饭", "晚饭", "宵夜", "面包", "水果", "超市", "罗森", "全家", "便利店"),
        "交通" to listOf("地铁", "公交", "滴滴", "打车", "高德", "铁路", "12306", "机票", "共享单车", "哈啰", "青桔", "停车", "加油"),
        "学习" to listOf("书店", "教材", "打印", "复印", "文具", "课程", "考试", "报名", "论文", "知网", "云服务", "GitHub"),
        "日用" to listOf("京东", "淘宝", "拼多多", "快递", "日用品", "洗衣", "理发", "水电", "话费", "充值", "宽带"),
        "娱乐" to listOf("电影", "游戏", "Steam", "会员", "音乐", "视频", "演出", "景点", "KTV"),
        "医疗" to listOf("医院", "药房", "药店", "体检", "挂号", "医保"),
        "服饰" to listOf("优衣库", "服饰", "鞋", "服装", "衣")
    )

    fun autoCategorize(merchant: String, note: String = "", type: EntryType = EntryType.EXPENSE): String {
        if (type == EntryType.REFUND) return "退款"
        val haystack = "$merchant $note".lowercase()
        if (type == EntryType.INCOME) {
            return when {
                haystack.contains("奖学") -> "奖学金"
                haystack.contains("工资") || haystack.contains("薪") -> "工资"
                haystack.contains("红包") -> "红包"
                haystack.contains("兼职") || haystack.contains("助教") -> "兼职"
                else -> "生活费"
            }
        }
        for ((cat, keywords) in CATEGORY_RULES) {
            if (keywords.any { haystack.contains(it.lowercase()) }) return cat
        }
        return "其他"
    }

    /** Automatically handles UTF-8 (with BOM) and GB18030/GBK (common in Alipay exports). */
    fun decodeCsvBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        if (utf8.contains("交易时间") || utf8.contains("金额") || !utf8.contains('\uFFFD')) {
            return utf8
        }
        return runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
    }

    /**
     * Unified entry point supporting both WeChat/Alipay CSV (UTF-8 / GB18030) and XLSX workbooks.
     * Detects XLSX via ZIP magic bytes (`PK\x03\x04`) and reuses the same header/dedup pipeline.
     */
    fun parseBillFile(bytes: ByteArray, zone: ZoneId = ZoneId.systemDefault()): CsvParseResult {
        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        if (isZip) {
            return parseXlsxBytes(bytes, zone)
        }
        return parseCsv(decodeCsvBytes(bytes), zone)
    }

    /** Parses WeChat Pay / Alipay exported `.xlsx` spreadsheets using standard Zip + XmlPullParser. */
    fun parseXlsxBytes(bytes: ByteArray, zone: ZoneId = ZoneId.systemDefault()): CsvParseResult {
        var sharedStringsXml = ""
        val sheetXmls = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val lower = entry.name.lowercase()
                    when {
                        lower == "xl/sharedstrings.xml" ->
                            sharedStringsXml = zis.readBytes().toString(Charsets.UTF_8)
                        lower.startsWith("xl/worksheets/sheet") && lower.endsWith(".xml") ->
                            sheetXmls[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val firstSheet = sheetXmls.entries.sortedBy { it.key }.firstOrNull()?.value
            ?: return CsvParseResult("XLSX 账单", emptyList(), 0)
        val shared = if (sharedStringsXml.isNotBlank()) parseSharedStrings(sharedStringsXml) else emptyList()
        val rows = parseSheetRows(firstSheet, shared)
        val joined = rows.take(15).joinToString("\n") { it.joinToString(",") }
        val detectedSource = when {
            joined.contains("微信支付账单") -> "微信账单(XLSX)"
            joined.contains("支付宝") -> "支付宝账单(XLSX)"
            else -> "XLSX 账单"
        }
        return parseTableRows(rows, detectedSource, zone)
    }

    fun parseCsv(text: String, zone: ZoneId = ZoneId.systemDefault()): CsvParseResult {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val detectedSource = when {
            text.contains("微信支付账单") -> "微信账单"
            text.contains("支付宝") -> "支付宝账单"
            else -> "CSV 账单"
        }
        val rows = lines.map { splitCsvLine(it) }
        return parseTableRows(rows, detectedSource, zone)
    }

    private fun parseTableRows(
        rows: List<List<String>>,
        detectedSource: String,
        zone: ZoneId
    ): CsvParseResult {
        val headerIndex = rows.indexOfFirst { cols ->
            val joined = cols.joinToString(",")
            joined.contains("交易时间") && (joined.contains("金额") || joined.contains("收/支"))
        }
        if (headerIndex < 0) return CsvParseResult(detectedSource, emptyList(), rows.size)

        val headerCols = rows[headerIndex].map { it.trim().trim('\uFEFF') }
        val timeIdx = headerCols.indexOfFirst { it.contains("交易时间") }
        val dirIdx = headerCols.indexOfFirst { it.contains("收/支") || it == "收支" }
        val amountIdx = headerCols.indexOfFirst { it.contains("金额") }
        val merchantIdx = headerCols.indexOfFirst { it.contains("交易对方") || it.contains("商户") }
        val itemIdx = headerCols.indexOfFirst { it.contains("商品") || it.contains("说明") }
        val statusIdx = headerCols.indexOfFirst { it.contains("状态") }
        if (timeIdx < 0 || amountIdx < 0) return CsvParseResult(detectedSource, emptyList(), rows.size)

        val parsed = mutableListOf<ParsedBillRow>()
        var skipped = 0
        for (i in (headerIndex + 1) until rows.size) {
            val cols = rows[i]
            if (cols.all { it.isBlank() }) continue
            val timeRaw = cols.getOrNull(timeIdx)?.trim().orEmpty()
            val amountRaw = cols.getOrNull(amountIdx)?.trim().orEmpty()
            val amountCents = MoneyFormat.parseYuanToCents(amountRaw)
            val millis = parseTimestamp(timeRaw, zone)
            if (amountCents == null || millis == null) {
                skipped++
                continue
            }
            val dirRaw = cols.getOrNull(dirIdx)?.trim().orEmpty()
            val statusRaw = cols.getOrNull(statusIdx)?.trim().orEmpty()
            val merchant = cols.getOrNull(merchantIdx)?.trim().orEmpty().ifBlank { "未知商户" }
            val item = cols.getOrNull(itemIdx)?.trim().orEmpty().takeUnless { it == "/" }.orEmpty()

            if (statusRaw.contains("交易关闭") || statusRaw.contains("失败")) {
                skipped++
                continue
            }

            val type = when {
                statusRaw.contains("退款") || item.contains("退款") || merchant.contains("退款") -> EntryType.REFUND
                dirRaw.contains("收入") -> EntryType.INCOME
                dirRaw.contains("支出") -> EntryType.EXPENSE
                dirRaw.contains("不计收支") -> {
                    skipped++
                    continue
                }
                else -> EntryType.EXPENSE
            }

            val category = autoCategorize(merchant, item, type)
            val dedup = computeDedupHash(detectedSource.removeSuffix("(XLSX)"), millis, type, amountCents, merchant)
            parsed += ParsedBillRow(
                type = type,
                amountCents = amountCents,
                category = category,
                merchant = merchant.take(80),
                note = item.take(140),
                occurredAtMillis = millis,
                dedupHash = dedup
            )
        }
        return CsvParseResult(detectedSource, parsed, skipped)
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val out = mutableListOf<String>()
        val clean = xml.trimStart('\uFEFF').trimStart()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(clean))
        var inSi = false
        val sb = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> if (parser.name.substringAfter(':') == "si") {
                    inSi = true
                    sb.clear()
                }
                XmlPullParser.TEXT -> if (inSi) sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> if (parser.name.substringAfter(':') == "si") {
                    out += sb.toString()
                    inSi = false
                }
            }
            ev = parser.next()
        }
        return out
    }

    private fun parseSheetRows(xml: String, shared: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val clean = xml.trimStart('\uFEFF').trimStart()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        parser.setInput(StringReader(clean))
        var currentRow = mutableListOf<String>()
        var inRow = false
        var cellType = ""
        var cellColIdx = -1
        var readingVal = false
        val valBuf = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "c" -> if (inRow) {
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            cellColIdx = excelColIndex(ref)
                            valBuf.clear()
                        }
                        "v", "t" -> if (inRow) readingVal = true
                    }
                }
                XmlPullParser.TEXT -> if (readingVal) valBuf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "v", "t" -> readingVal = false
                        "c" -> if (inRow) {
                            val raw = valBuf.toString().trim()
                            val resolved = if (cellType == "s") {
                                raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                            } else {
                                raw
                            }
                            val targetIdx = if (cellColIdx >= 0) cellColIdx else currentRow.size
                            while (currentRow.size < targetIdx) currentRow += ""
                            if (targetIdx == currentRow.size) currentRow += resolved else currentRow[targetIdx] = resolved
                        }
                        "row" -> {
                            if (currentRow.any { it.isNotBlank() }) rows += currentRow
                            inRow = false
                        }
                    }
                }
            }
            ev = parser.next()
        }
        return rows
    }

    private fun excelColIndex(cellRef: String): Int {
        val letters = cellRef.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return -1
        var acc = 0
        for (ch in letters) acc = acc * 26 + (ch - 'A' + 1)
        return acc - 1
    }

    /**
     * Extracts a structured payment draft from a payment notification, SMS, or campus-card OCR text.
     */
    fun extractPaymentDraft(
        rawText: String,
        sourceApp: String = "通知识别",
        defaultAccountId: String = "acc_wechat",
        nowMillis: Long = System.currentTimeMillis()
    ): PaymentDraft? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val amountRegex = Regex("(?:[¥￥]|RMB|支付|付款|消费|支出|收款|退款|扣款)\\s*([0-9]+(?:\\.[0-9]{1,2})?)")
        val fallbackRegex = Regex("([0-9]+\\.[0-9]{1,2})\\s*元?")
        val match = amountRegex.find(text) ?: fallbackRegex.find(text) ?: return null
        val cents = MoneyFormat.parseYuanToCents(match.groupValues[1]) ?: return null

        val type = when {
            text.contains("退款") -> EntryType.REFUND
            text.contains("收款") || text.contains("到账") || text.contains("转入") -> EntryType.INCOME
            else -> EntryType.EXPENSE
        }
        val merchant = Regex("(?:商户|向|在|来自)[：:\\s]*([^，,。\\n¥￥0-9]{2,20})")
            .find(text)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: text.replace(Regex("[0-9¥￥.,元]+"), " ").trim().take(24).ifBlank { sourceApp }

        val accountId = when {
            text.contains("支付宝") -> "acc_alipay"
            text.contains("校园卡") || text.contains("食堂") -> "acc_campus"
            text.contains("银行") || text.contains("储蓄") -> "acc_bank"
            else -> defaultAccountId
        }
        val category = autoCategorize(merchant, text, type)
        return PaymentDraft(
            sourceApp = sourceApp,
            type = type,
            amountCents = cents,
            merchant = merchant,
            suggestedCategory = category,
            accountId = accountId,
            occurredAtMillis = nowMillis,
            rawText = text.take(240)
        )
    }

    fun computeDedupHash(
        source: String,
        occurredAtMillis: Long,
        type: EntryType,
        amountCents: Long,
        merchant: String
    ): String {
        val minuteBucket = occurredAtMillis / 60_000L
        val payload = "$source|$minuteBucket|${type.name}|$amountCents|${merchant.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(24)
    }

    internal fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out += cur.toString()
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        out += cur.toString()
        return out
    }

    private fun parseTimestamp(raw: String, zone: ZoneId): Long? {
        val clean = raw.trim().removePrefix("\"").removeSuffix("\"")
        for (fmt in DATE_FORMATS) {
            val parsed = runCatching {
                LocalDateTime.parse(clean, fmt).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull()
            if (parsed != null) return parsed
        }
        // Handle Excel serial date numbers (days since 1899-12-30) in XLSX bills
        clean.toDoubleOrNull()?.takeIf { it > 30_000.0 && it < 80_000.0 }?.let { serial ->
            val wholeDays = serial.toLong()
            val fracSec = ((serial - wholeDays) * 86_400.0).toLong()
            val dt = LocalDate.of(1899, 12, 30).plusDays(wholeDays).atStartOfDay().plusSeconds(fracSec)
            return dt.atZone(zone).toInstant().toEpochMilli()
        }
        return null
    }
}
