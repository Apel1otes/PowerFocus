package dev.powerfocus.course

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import dev.powerfulcalendar.ai.AiSettingsStore
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.reminders.ReminderScheduler
import dev.powerfocus.ai.ImageCompressor
import dev.powerfocus.widget.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.resume

/**
 * Interactive 5-format Course Schedule Import dialog (ICS / DOCX / XLSX / PNG / JPG).
 * Always presents an editable preview and prompts for missing period timetable or semester Week-1
 * date instead of guessing silently.
 */
@Composable
fun CourseImportDialog(
    store: PowerStore,
    onDismiss: () -> Unit,
    onImported: (CourseCommitReport) -> Unit,
    initialItems: List<CourseDraftItem> = emptyList()
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val aiSettings = remember(appContext) { AiSettingsStore.load(appContext) }

    var busy by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<CourseImportPreview?>(null) }
    var items by remember { mutableStateOf(initialItems) }
    var useVisionForImage by remember { mutableStateOf(aiSettings.configured) }

    // User-supplied missing inputs (never silently fabricated)
    var semesterWeek1Text by remember { mutableStateOf("") }
    var periodSlots by remember { mutableStateOf<List<PeriodTimeSlot>>(emptyList()) }
    var editingItem by remember { mutableStateOf<CourseDraftItem?>(null) }
    var editingPeriodsOpen by remember { mutableStateOf(false) }

    val requiredPeriods = remember(items) {
        buildSet {
            items.filter { it.needsPeriodResolution }.forEach { item ->
                val s = item.startPeriod ?: item.endPeriod ?: return@forEach
                val e = item.endPeriod ?: s
                for (p in minOf(s, e)..maxOf(s, e)) add(p)
            }
        }
    }
    val missingPeriods = remember(requiredPeriods, periodSlots) {
        val defined = periodSlots.map { it.period }.toSet()
        requiredPeriods.filter { it !in defined }.sorted()
    }
    val needsSemesterDate = remember(items) { items.any { it.needsSemesterStartDate } }
    val parsedSemesterDate = remember(semesterWeek1Text) {
        runCatching { LocalDate.parse(semesterWeek1Text.trim()) }.getOrNull()
    }
    val canCommit = items.isNotEmpty() &&
        !busy &&
        missingPeriods.isEmpty() &&
        (!needsSemesterDate || parsedSemesterDate != null)

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        statusError = null
        scope.launch {
            val outcome = runCatching {
                val filename = CourseFileImporter.resolveDisplayName(appContext, uri)
                val format = CourseFileFormat.fromFilename(filename)
                    ?: error("文件「$filename」不在支持的五种课表格式内（ICS / DOCX / XLSX / PNG / JPG）")

                when (format) {
                    CourseFileFormat.ICS -> withContext(Dispatchers.IO) {
                        val bytes = CourseFileImporter.readBytesBounded(appContext, uri)
                        CourseFileImporter.parseDocumentBytes(filename, bytes, zone)
                    }
                    CourseFileFormat.DOCX, CourseFileFormat.XLSX -> withContext(Dispatchers.IO) {
                        val bytes = CourseFileImporter.readBytesBounded(appContext, uri)
                        val base = CourseFileImporter.parseDocumentBytes(filename, bytes, zone)
                        if (aiSettings.configured && base.extractedText.isNotBlank()) {
                            val aiItems = runCatching {
                                CourseFileImporter.recognizeWithAi(
                                    settings = aiSettings,
                                    filename = filename,
                                    format = format,
                                    extractedText = base.extractedText,
                                    defaultZone = zone
                                )
                            }.getOrDefault(emptyList())
                            if (aiItems.isNotEmpty()) {
                                base.copy(items = aiItems, warnings = emptyList(), usedAi = true)
                            } else base
                        } else base
                    }
                    CourseFileFormat.PNG, CourseFileFormat.JPG -> {
                        if (useVisionForImage && aiSettings.configured) {
                            withContext(Dispatchers.IO) {
                                val dataUri = ImageCompressor.toDataUri(appContext, uri)
                                val aiItems = CourseFileImporter.recognizeWithAi(
                                    settings = aiSettings,
                                    filename = filename,
                                    format = format,
                                    extractedText = "",
                                    imageDataUris = listOf(dataUri),
                                    defaultZone = zone
                                )
                                CourseImportPreview(
                                    filename = filename,
                                    format = format,
                                    items = aiItems,
                                    warnings = if (aiItems.isEmpty()) listOf("视觉模型未识别出课程，可切换离线 OCR 或手动补充") else emptyList(),
                                    usedAi = true
                                )
                            }
                        } else {
                            val ocrText = runLocalChineseOcr(appContext, uri)
                            withContext(Dispatchers.IO) {
                                val parsed = CourseFileImporter.parseCourseLines(ocrText.lines(), zone)
                                val aiEnhanced = if (parsed.isEmpty() && aiSettings.configured && ocrText.isNotBlank()) {
                                    runCatching {
                                        CourseFileImporter.recognizeWithAi(
                                            settings = aiSettings,
                                            filename = filename,
                                            format = format,
                                            extractedText = ocrText,
                                            defaultZone = zone
                                        )
                                    }.getOrDefault(emptyList())
                                } else emptyList()
                                val finalItems = aiEnhanced.ifEmpty { parsed }
                                CourseImportPreview(
                                    filename = filename,
                                    format = format,
                                    items = finalItems,
                                    warnings = if (finalItems.isEmpty()) listOf("离线 OCR 已提取文字，但未匹配到完整课程行，可手动新增或调整预览。") else emptyList(),
                                    extractedText = ocrText,
                                    usedAi = aiEnhanced.isNotEmpty()
                                )
                            }
                        }
                    }
                }
            }
            busy = false
            outcome.onSuccess { p ->
                preview = p
                items = p.items
            }.onFailure { err ->
                statusError = err.message ?: "读取课表失败"
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (!busy) {
                when {
                    editingItem != null -> editingItem = null
                    editingPeriodsOpen -> editingPeriodsOpen = false
                    else -> onDismiss()
                }
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = 700.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            val editTarget = editingItem
            if (editTarget != null) {
                var name by remember(editTarget.id) { mutableStateOf(editTarget.name) }
                var day by remember(editTarget.id) { mutableStateOf(editTarget.dayOfWeek) }
                var startTime by remember(editTarget.id) { mutableStateOf(editTarget.startTime.orEmpty()) }
                var endTime by remember(editTarget.id) { mutableStateOf(editTarget.endTime.orEmpty()) }
                var startPeriod by remember(editTarget.id) { mutableStateOf(editTarget.startPeriod?.toString().orEmpty()) }
                var endPeriod by remember(editTarget.id) { mutableStateOf(editTarget.endPeriod?.toString().orEmpty()) }
                var classroom by remember(editTarget.id) { mutableStateOf(editTarget.classroom) }
                var weeksSpec by remember(editTarget.id) { mutableStateOf(editTarget.weeksSpec) }
                var parity by remember(editTarget.id) { mutableStateOf(editTarget.parity) }

                Column(
                    Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("编辑课程预览项", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("课程名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(DayOfWeek.entries) { d ->
                            FilterChip(selected = day == d, onClick = { day = d }, label = { Text(d.chineseLabel()) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("开始 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("结束 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = startPeriod, onValueChange = { startPeriod = it }, label = { Text("开始节次") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endPeriod, onValueChange = { endPeriod = it }, label = { Text("结束节次") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = classroom, onValueChange = { classroom = it }, label = { Text("教室") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = weeksSpec, onValueChange = { weeksSpec = it }, label = { Text("教学周（如 1-16 或 1,3,5-9）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeekParity.entries.forEach { p ->
                            FilterChip(selected = parity == p, onClick = { parity = p }, label = { Text(p.label) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editingItem = null }) { Text("返回预览") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = name.isNotBlank(),
                            onClick = {
                                val updated = editTarget.copy(
                                    name = name.trim(),
                                    dayOfWeek = day,
                                    startTime = startTime.trim().ifBlank { null },
                                    endTime = endTime.trim().ifBlank { null },
                                    startPeriod = startPeriod.trim().toIntOrNull(),
                                    endPeriod = endPeriod.trim().toIntOrNull() ?: startPeriod.trim().toIntOrNull(),
                                    classroom = classroom.trim(),
                                    weeksSpec = weeksSpec.trim(),
                                    parity = parity
                                )
                                items = if (items.any { it.id == updated.id }) {
                                    items.map { if (it.id == updated.id) updated else it }
                                } else items + updated
                                editingItem = null
                            }
                        ) { Text("保存") }
                    }
                }
            } else if (editingPeriodsOpen) {
                val allNeeded = (requiredPeriods + periodSlots.map { it.period }).ifEmpty { setOf(1, 2, 3, 4) }.sorted()
                var draftMap by remember(editingPeriodsOpen, periodSlots) {
                    mutableStateOf(
                        allNeeded.associateWith { p ->
                            val existing = periodSlots.firstOrNull { it.period == p }
                            (existing?.startTime.orEmpty()) to (existing?.endTime.orEmpty())
                        }
                    )
                }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("补充节次时间表", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = {
                            val sample = PeriodTimeSlot.universitySampleTemplate().associateBy { it.period }
                            draftMap = allNeeded.associateWith { p ->
                                val s = sample[p]
                                (s?.startTime.orEmpty()) to (s?.endTime.orEmpty())
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("载入常见高校节次参考（请核对微调）") }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(allNeeded) { period ->
                            val pair = draftMap[period] ?: ("" to "")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("第 $period 节", modifier = Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium)
                                OutlinedTextField(
                                    value = pair.first,
                                    onValueChange = { v -> draftMap = draftMap + (period to (v to pair.second)) },
                                    label = { Text("开始") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = pair.second,
                                    onValueChange = { v -> draftMap = draftMap + (period to (pair.first to v)) },
                                    label = { Text("结束") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editingPeriodsOpen = false }) { Text("返回预览") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            periodSlots = draftMap.entries.mapNotNull { (p, pair) ->
                                val s = pair.first.trim()
                                val e = pair.second.trim()
                                if (s.isNotBlank() && e.isNotBlank()) PeriodTimeSlot(p, s, e) else null
                            }.sortedBy { it.period }
                            editingPeriodsOpen = false
                        }) { Text("保存节次表") }
                    }
                }
            } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("导入课表", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "支持 ICS、DOCX、XLSX、PNG、JPG。导入后课程将显示在时间轴最左侧「课表」专栏，重复导入自动去重。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // File selector & Image mode bar
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        enabled = !busy,
                        onClick = {
                            filePicker.launch(
                                arrayOf(
                                    "text/calendar",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "image/png",
                                    "image/jpeg",
                                    "*/*"
                                )
                            )
                        }
                    ) {
                        Text(if (preview == null) "选择课表文件" else "重新选择文件")
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            val blank = CourseDraftItem(
                                name = "",
                                dayOfWeek = DayOfWeek.MONDAY,
                                startPeriod = 3,
                                endPeriod = 4,
                                classroom = "",
                                weeksSpec = "1-16",
                                parity = WeekParity.ALL
                            )
                            editingItem = blank
                        }
                    ) {
                        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("手动加课")
                    }
                }

                // Image recognition engine selector
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("图片识别：", style = MaterialTheme.typography.labelMedium)
                    FilterChip(
                        selected = !useVisionForImage,
                        onClick = { useVisionForImage = false },
                        label = { Text("本地离线 OCR") }
                    )
                    FilterChip(
                        selected = useVisionForImage,
                        enabled = aiSettings.configured,
                        onClick = { useVisionForImage = true },
                        label = { Text(if (aiSettings.configured) "AI 视觉模型" else "AI 视觉（未配置）") }
                    )
                }

                if (busy) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("正在解析课表结构并识别课程…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                statusError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                preview?.let { p ->
                    Text(
                        "已解析：${p.filename}（${p.format.label}${if (p.usedAi) " · AI 辅助" else ""}）· 共 ${items.size} 门课程",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    p.warnings.forEach { w ->
                        Text(w, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                }

                // Required missing inputs: NEVER guessed silently!
                if (needsSemesterDate) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "需要补充：学期第 1 周周一日期（课表仅含教学周，系统不凭空推算）",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedTextField(
                                value = semesterWeek1Text,
                                onValueChange = { semesterWeek1Text = it },
                                label = { Text("格式 yyyy-MM-dd，例如 2026-09-07") },
                                singleLine = true,
                                isError = semesterWeek1Text.isNotBlank() && parsedSemesterDate == null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (missingPeriods.isNotEmpty() || requiredPeriods.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (missingPeriods.isNotEmpty()) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (missingPeriods.isNotEmpty()) {
                                        "需要补充节次时间表（缺少第 ${missingPeriods.joinToString(",")} 节）"
                                    } else {
                                        "节次时间表已补齐（共 ${periodSlots.size} 节）"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "文件仅写节次时，需你确认各节起止时间，绝不凭空推算。",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            OutlinedButton(onClick = { editingPeriodsOpen = true }) {
                                Text(if (missingPeriods.isNotEmpty()) "补充节次" else "修改节次")
                            }
                        }
                    }
                }

                // Editable course preview list
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name.ifBlank { "未命名课程" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val timeDesc = if (item.hasExplicitTimes) {
                                        "${item.startTime}–${item.endTime}"
                                    } else if (item.startPeriod != null) {
                                        "第 ${item.startPeriod}–${item.endPeriod ?: item.startPeriod} 节"
                                    } else "待补时间"
                                    val weekDesc = buildString {
                                        if (item.weeksSpec.isNotBlank()) append("第 ${item.weeksSpec} 周")
                                        else if (!item.explicitFirstDate.isNullOrBlank()) append(item.explicitFirstDate)
                                        if (item.parity != WeekParity.ALL) append(" · ${item.parity.label}")
                                    }
                                    Text(
                                        listOf(item.dayOfWeek.chineseLabel(), timeDesc, item.classroom, weekDesc)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editingItem = item }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Edit, "编辑课程", Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { items = items.filterNot { it.id == item.id } },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, "删除课程", Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Bottom action row
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = canCommit,
                        onClick = {
                            busy = true
                            scope.launch {
                                val report = withContext(Dispatchers.IO) {
                                    val r = CourseScheduleCommitter.commitAll(
                                        store = store,
                                        items = items,
                                        periodSlots = periodSlots,
                                        semesterWeek1Date = parsedSemesterDate,
                                        defaultZone = zone
                                    )
                                    if (r.importedCount > 0) {
                                        ReminderScheduler.reconcile(appContext, store)
                                        WidgetRefresher.refreshAll(appContext)
                                    }
                                    r
                                }
                                busy = false
                                onImported(report)
                            }
                        }
                    ) { Text("确认导入（${items.size}）") }
                }
            }
            }
        }
    }
}

private suspend fun runLocalChineseOcr(context: android.content.Context, uri: Uri): String =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
        if (image == null) {
            recognizer.close()
            cont.resume("")
            return@suspendCancellableCoroutine
        }
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.orEmpty())
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
            .addOnCompleteListener { recognizer.close() }
    }
