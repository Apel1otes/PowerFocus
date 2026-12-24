package dev.powerfocus.bookkeeping

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import dev.powerfocus.ergonomics.ErgonomicsPrefs
import dev.powerfocus.theme.Handedness
import dev.powerfocus.theme.PowerFocusThemeController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Clean-room local-first Bookkeeping screen for PowerFocus (GPL-2.0):
 *  - Monthly summary, budget progress, and collapsible category report
 *  - Multi-account balances (WeChat / Alipay / Campus Card / Bank)
 *  - WeChat/Alipay CSV import with deduplication & atomic batch rollback
 *  - Payment draft review (from pasted text or local ML Kit campus-card OCR)
 *  - Photo attachments (up to 9 per entry) & 4-second Undo rollback
 */
@Composable
fun BookkeepingScreen(
    store: BookkeepingStore,
    onShowUndoNotice: (String, (() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val ergo = remember(context) { ErgonomicsPrefs.load(context) }

    fun pulse(heavy: Boolean = false) {
        if (ergo.hapticsEnabled) {
            haptics.performHapticFeedback(
                if (heavy) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
        }
    }

    var currentMonth by remember { mutableStateOf(YearMonth.now(zone)) }
    var summary by remember { mutableStateOf<MonthlyBudgetSummary?>(null) }
    var accounts by remember { mutableStateOf<List<LedgerAccount>>(emptyList()) }
    var entries by remember { mutableStateOf<List<LedgerEntry>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<PaymentDraft>>(emptyList()) }
    var batches by remember { mutableStateOf<List<ImportBatchRecord>>(emptyList()) }
    var reportExpanded by rememberSaveable { mutableStateOf(false) }

    // Dialog states
    var addEntryOpen by remember { mutableStateOf(false) }
    var budgetDialogOpen by remember { mutableStateOf(false) }
    var quickDraftDialogOpen by remember { mutableStateOf(false) }
    var selectedAttachments by remember { mutableStateOf<List<String>>(emptyList()) }

    suspend fun reload() {
        val ym = currentMonth
        val loaded = withContext(Dispatchers.IO) {
            val acc = store.accounts()
            val ent = store.entriesForMonth(ym, zone)
            val sum = store.monthlySummary(ym, zone)
            val dr = store.pendingPaymentDrafts()
            val bt = store.recentImportBatches(5).filter { !it.rolledBack && it.importedCount > 0 }
            listOf(acc, ent, sum, dr, bt)
        }
        @Suppress("UNCHECKED_CAST")
        accounts = loaded[0] as List<LedgerAccount>
        @Suppress("UNCHECKED_CAST")
        entries = loaded[1] as List<LedgerEntry>
        summary = loaded[2] as MonthlyBudgetSummary
        @Suppress("UNCHECKED_CAST")
        drafts = loaded[3] as List<PaymentDraft>
        @Suppress("UNCHECKED_CAST")
        batches = loaded[4] as List<ImportBatchRecord>
    }

    LaunchedEffect(currentMonth) { reload() }

    // CSV bill file picker (WeChat Pay / Alipay CSV)
    val csvPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) {
                        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取账单文件")
                        val decoded = BillCsvImporter.decodeCsvBytes(bytes)
                        val parsed = BillCsvImporter.parseCsv(decoded, zone)
                        require(parsed.rows.isNotEmpty()) { "未解析到有效账单记录，请确认为微信或支付宝导出的 CSV" }
                        val targetAccount = if (parsed.detectedSource.contains("支付宝")) "acc_alipay" else "acc_wechat"
                        store.importCsvBatch(parsed.detectedSource, parsed.rows, targetAccount)
                    }
                }
                outcome.onSuccess { batch ->
                    pulse(heavy = true)
                    reload()
                    onShowUndoNotice(
                        "${batch.sourceLabel}导入 ${batch.importedCount} 笔（去重跳过 ${batch.skippedDuplicates} 笔）"
                    ) {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.rollbackImportBatch(batch.batchId) }
                            reload()
                        }
                    }
                }.onFailure { err ->
                    onShowUndoNotice("账单导入失败：${err.message ?: "格式不支持"}", null)
                }
            }
        }
    }

    // Campus-card / receipt local ML Kit OCR picker
    val receiptOcrPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            val img = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
            if (img == null) {
                recognizer.close()
                onShowUndoNotice("无法读取所选截图", null)
            } else {
                recognizer.process(img)
                    .addOnSuccessListener { result ->
                        val draft = BillCsvImporter.extractPaymentDraft(
                            rawText = result.text,
                            sourceApp = "截图离线 OCR"
                        )
                        if (draft == null) {
                            onShowUndoNotice("未能从截图中识别出有效金额", null)
                        } else {
                            scope.launch {
                                withContext(Dispatchers.IO) { store.addPaymentDraft(draft) }
                                reload()
                                onShowUndoNotice(
                                    "已生成支付草稿：${draft.merchant} ${MoneyFormat.formatYuan(draft.amountCents)}",
                                    null
                                )
                            }
                        }
                    }
                    .addOnFailureListener { onShowUndoNotice("本地 OCR 失败：${it.message}", null) }
                    .addOnCompleteListener { recognizer.close() }
            }
        }
    }

    // Attachment picker for manual entry (up to 9 items)
    val attachmentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            selectedAttachments = (selectedAttachments + uris.map { it.toString() })
                .distinct()
                .take(LedgerEntry.MAX_ATTACHMENTS)
        }
    }

    val isLeftHand = PowerFocusThemeController.handedness == Handedness.LEFT
    val timeFmt = remember { DateTimeFormatter.ofPattern("M/d HH:mm") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 14.dp)
    ) {
        // Month Selector Header
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { pulse(); currentMonth = currentMonth.minusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上个月")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${currentMonth.year} 年 ${currentMonth.monthValue} 月",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "本地记账 · 微信/支付宝 CSV 去重导入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { pulse(); currentMonth = currentMonth.plusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下个月")
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            // 1. Monthly Summary & Collapsible Category Report
            item(key = "monthly_summary") {
                val sum = summary ?: MonthlyBudgetSummary(currentMonth.toString(), 200_000L, 0L, 0L, 0L, emptyList())
                val ratio = sum.budgetUsageRatio
                val barColor = when {
                    ratio > 1f -> MaterialTheme.colorScheme.error
                    ratio >= 0.8f -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("本月净支出", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    MoneyFormat.formatYuan(sum.netExpenseCents),
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("收入 ${MoneyFormat.formatYuan(sum.incomeCents)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                if (sum.refundCents > 0L) {
                                    Text("已扣退款 ${MoneyFormat.formatYuan(sum.refundCents)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("结余 ${MoneyFormat.formatYuan(sum.balanceCents, showSign = true)}", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        // Budget progress bar
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { budgetDialogOpen = true }
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "月度预算 ${MoneyFormat.formatYuan(sum.budgetCents)}（点击调整）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${(ratio * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = barColor
                                )
                            }
                            LinearProgressIndicator(
                                progress = { ratio.coerceIn(0f, 1f) },
                                color = barColor,
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }

                        // Collapsible category breakdown
                        if (sum.categoryBreakdown.isNotEmpty()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { reportExpanded = !reportExpanded }
                                    .padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("分类支出报表（${sum.categoryBreakdown.size} 类）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Icon(
                                    if (reportExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "展开/收起分类报表",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = reportExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sum.categoryBreakdown.forEach { cat ->
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("${cat.category}（${cat.count} 笔）", style = MaterialTheme.typography.bodySmall)
                                                Text(
                                                    "${MoneyFormat.formatYuan(cat.amountCents)} · ${(cat.ratio * 100).toInt()}%",
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { cat.ratio },
                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Accounts Horizontal Strip
            item(key = "accounts_strip") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(accounts, key = { it.id }) { acc ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(acc.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    MoneyFormat.formatYuan(acc.balanceCents),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 3. Pending Payment Drafts (Notification / OCR)
            if (drafts.isNotEmpty()) {
                item(key = "payment_drafts") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "待确认支付草稿（${drafts.size}）",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            drafts.take(3).forEach { dr ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${dr.merchant} · ${dr.suggestedCategory}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text("${dr.sourceApp} · ${MoneyFormat.formatYuan(dr.amountCents)}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            pulse()
                                            scope.launch {
                                                val created = withContext(Dispatchers.IO) { store.confirmPaymentDraft(dr.id) }
                                                reload()
                                                if (created != null) {
                                                    onShowUndoNotice("已入账 ${created.merchant} ${MoneyFormat.formatYuan(created.amountCents)}") {
                                                        scope.launch {
                                                            withContext(Dispatchers.IO) { store.deleteEntry(created.id) }
                                                            reload()
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("入账", fontSize = 12.sp) }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) { store.ignorePaymentDraft(dr.id) }
                                                reload()
                                            }
                                        }
                                    ) { Text("忽略", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Recent CSV Import Batches (with Atomic Batch Rollback)
            if (batches.isNotEmpty()) {
                item(key = "import_batches") {
                    val latest = batches.first()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("最近导入：${latest.sourceLabel}", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "共导入 ${latest.importedCount} 笔 · 自动去重 ${latest.skippedDuplicates} 笔",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = {
                                pulse(heavy = true)
                                scope.launch {
                                    val count = withContext(Dispatchers.IO) { store.rollbackImportBatch(latest.batchId) }
                                    reload()
                                    onShowUndoNotice("已整批撤销 ${latest.sourceLabel}（移除 $count 笔并恢复账户余额）", null)
                                }
                            }) { Text("批次撤销") }
                        }
                    }
                }
            }

            // 5. Transaction Feed
            if (entries.isEmpty()) {
                item(key = "empty_ledger") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "本月暂无记账流水，点底部「记一笔」或导入微信/支付宝 CSV 账单开始。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(entries, key = { it.id }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        entry.merchant.ifBlank { entry.category },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.attachmentUris.isNotEmpty()) {
                                        Text(
                                            "附件 ${entry.attachmentUris.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    buildString {
                                        append(entry.category)
                                        append(" · ").append(entry.accountName)
                                        append(" · ").append(Instant.ofEpochMilli(entry.occurredAtMillis).atZone(zone).format(timeFmt))
                                        if (entry.note.isNotBlank()) append(" · ").append(entry.note)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                when (entry.type) {
                                    EntryType.EXPENSE -> "-${MoneyFormat.formatYuan(entry.amountCents)}"
                                    EntryType.INCOME -> "+${MoneyFormat.formatYuan(entry.amountCents)}"
                                    EntryType.REFUND -> "+${MoneyFormat.formatYuan(entry.amountCents)} 退"
                                    EntryType.TRANSFER -> MoneyFormat.formatYuan(entry.amountCents)
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = when (entry.type) {
                                    EntryType.EXPENSE -> MaterialTheme.colorScheme.onSurface
                                    EntryType.INCOME, EntryType.REFUND -> MaterialTheme.colorScheme.secondary
                                    EntryType.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            IconButton(
                                onClick = {
                                    pulse()
                                    scope.launch {
                                        val removed = withContext(Dispatchers.IO) { store.deleteEntry(entry.id) }
                                        reload()
                                        if (removed != null) {
                                            onShowUndoNotice("已删除 ${removed.merchant.ifBlank { removed.category }}") {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) { store.addEntry(removed) }
                                                    reload()
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, "删除流水", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Ergonomic Thumb-Zone Dock (Handedness-aware)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Row(
                Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryAdd: @Composable RowScope.() -> Unit = {
                    Button(
                        onClick = {
                            pulse()
                            selectedAttachments = emptyList()
                            addEntryOpen = true
                        },
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("记一笔")
                    }
                }
                val csvBtn: @Composable RowScope.() -> Unit = {
                    OutlinedButton(
                        onClick = { csvPicker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*")) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("账单 CSV", maxLines = 1) }
                }
                val ocrBtn: @Composable RowScope.() -> Unit = {
                    OutlinedButton(
                        onClick = { quickDraftDialogOpen = true },
                        modifier = Modifier.weight(0.95f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("识图/文本", maxLines = 1) }
                }
                if (isLeftHand) {
                    primaryAdd()
                    csvBtn()
                    ocrBtn()
                } else {
                    csvBtn()
                    ocrBtn()
                    primaryAdd()
                }
            }
        }
    }

    // --- Dialogs --------------------------------------------------------------------------------

    if (addEntryOpen) {
        var entryType by remember { mutableStateOf(EntryType.EXPENSE) }
        var amountText by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("餐饮") }
        var accountId by remember { mutableStateOf(accounts.firstOrNull()?.id ?: "acc_wechat") }
        var merchant by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }

        val categories = if (entryType == EntryType.INCOME || entryType == EntryType.REFUND) {
            MoneyFormat.INCOME_CATEGORIES
        } else {
            MoneyFormat.EXPENSE_CATEGORIES
        }

        AlertDialog(
            onDismissRequest = { addEntryOpen = false },
            title = { Text("记一笔") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND).forEach { t ->
                            FilterChip(
                                selected = entryType == t,
                                onClick = {
                                    entryType = t
                                    category = if (t == EntryType.REFUND) "退款"
                                    else if (t == EntryType.INCOME) "生活费" else "餐饮"
                                },
                                label = { Text(t.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("金额（元，例如 18.50）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories) { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(accounts, key = { it.id }) { acc ->
                            FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("商户 / 摘要（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { attachmentPicker.launch("image/*") }) {
                            Text("添加票据附件（${selectedAttachments.size}/${LedgerEntry.MAX_ATTACHMENTS}）")
                        }
                    }
                }
            },
            confirmButton = {
                val cents = MoneyFormat.parseYuanToCents(amountText)
                Button(
                    enabled = cents != null,
                    onClick = {
                        val validCents = cents ?: return@Button
                        val newEntry = LedgerEntry(
                            type = entryType,
                            amountCents = validCents,
                            category = category,
                            accountId = accountId,
                            merchant = merchant.trim(),
                            note = note.trim(),
                            attachmentUris = selectedAttachments
                        )
                        addEntryOpen = false
                        pulse(heavy = true)
                        scope.launch {
                            withContext(Dispatchers.IO) { store.addEntry(newEntry) }
                            reload()
                            onShowUndoNotice("已记录 ${entryType.label} ${MoneyFormat.formatYuan(validCents)}") {
                                scope.launch {
                                    withContext(Dispatchers.IO) { store.deleteEntry(newEntry.id) }
                                    reload()
                                }
                            }
                        }
                    }
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { addEntryOpen = false }) { Text("取消") } }
        )
    }

    if (budgetDialogOpen) {
        var budgetInput by remember {
            mutableStateOf(((summary?.budgetCents ?: 200_000L) / 100L).toString())
        }
        AlertDialog(
            onDismissRequest = { budgetDialogOpen = false },
            title = { Text("设置 ${currentMonth.monthValue} 月预算") },
            text = {
                OutlinedTextField(
                    value = budgetInput,
                    onValueChange = { budgetInput = it },
                    label = { Text("月度预算金额（元）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cents = MoneyFormat.parseYuanToCents(budgetInput)
                    if (cents != null) {
                        budgetDialogOpen = false
                        scope.launch {
                            withContext(Dispatchers.IO) { store.setMonthlyBudget(currentMonth, cents) }
                            reload()
                            onShowUndoNotice("本月预算已设为 ${MoneyFormat.formatYuan(cents)}", null)
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { budgetDialogOpen = false }) { Text("取消") } }
        )
    }

    if (quickDraftDialogOpen) {
        var rawText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { quickDraftDialogOpen = false },
            title = { Text("支付通知文本 / 校园卡截图识别") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            quickDraftDialogOpen = false
                            receiptOcrPicker.launch("image/*")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("选择校园卡 / 支付截图（本地离线 OCR）") }
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        label = { Text("或粘贴支付通知文本，如：微信支付 ¥18.50 东区食堂") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = rawText.isNotBlank(),
                    onClick = {
                        val draft = BillCsvImporter.extractPaymentDraft(rawText, "文本提取")
                        quickDraftDialogOpen = false
                        if (draft == null) {
                            onShowUndoNotice("未提取到有效金额，请检查文本", null)
                        } else {
                            scope.launch {
                                withContext(Dispatchers.IO) { store.addPaymentDraft(draft) }
                                reload()
                                onShowUndoNotice("已生成支付草稿：${draft.merchant} ${MoneyFormat.formatYuan(draft.amountCents)}", null)
                            }
                        }
                    }
                ) { Text("生成草稿") }
            },
            dismissButton = { TextButton(onClick = { quickDraftDialogOpen = false }) { Text("取消") } }
        )
    }
}
