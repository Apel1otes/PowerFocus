package dev.powerfocus.bookkeeping

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import dev.powerfulcalendar.ui.v2.ClearGlassSurface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import dev.powerfulcalendar.ui.v2.ClearCard
import dev.powerfulcalendar.ui.v2.clearGroupedBackground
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
    onOpenStats: (() -> Unit)? = null,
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
    var notifSettingsOpen by remember { mutableStateOf(false) }
    var editingDraft by remember { mutableStateOf<PaymentDraft?>(null) }
    var selectedAttachments by remember { mutableStateOf<List<String>>(emptyList()) }
    var notifConfig by remember { mutableStateOf(PaymentNotificationPrefs.load(appContext)) }
    var notifPermissionGranted by remember {
        mutableStateOf(PaymentNotificationPrefs.isNotificationAccessGranted(appContext))
    }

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

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifPermissionGranted = PaymentNotificationPrefs.isNotificationAccessGranted(appContext)
                notifConfig = PaymentNotificationPrefs.load(appContext)
                scope.launch { reload() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                        val parsed = BillCsvImporter.parseBillFile(bytes, zone)
                        require(parsed.rows.isNotEmpty()) { "未解析到有效账单记录，请确认为微信或支付宝导出的 CSV 或 XLSX 文件" }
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
            .background(clearGroupedBackground())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Clear Editorial Header: crisp single-line title + compact month pill + stats/settings
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "记账",
                fontSize = 28.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                softWrap = false
            )
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.height(34.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    IconButton(
                        onClick = { pulse(); currentMonth = currentMonth.minusMonths(1) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上个月", modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "${currentMonth.year}年${currentMonth.monthValue}月",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    IconButton(
                        onClick = { pulse(); currentMonth = currentMonth.plusMonths(1) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下个月", modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (onOpenStats != null) {
                Surface(
                    onClick = { pulse(); onOpenStats() },
                    shape = RoundedCornerShape(17.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Insights, "全局统计", modifier = Modifier.size(18.dp))
                    }
                }
            }
            Surface(
                onClick = {
                    pulse()
                    notifPermissionGranted = PaymentNotificationPrefs.isNotificationAccessGranted(appContext)
                    notifConfig = PaymentNotificationPrefs.load(appContext)
                    notifSettingsOpen = true
                },
                shape = RoundedCornerShape(17.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    BadgedBox(badge = {
                        if (notifConfig.enabled && notifPermissionGranted) {
                            Badge()
                        }
                    }) {
                        Icon(Icons.Default.Settings, "记账设置", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            // 1. Hero Monthly Financial Card with subtle radial glow & animated budget progress
            item(key = "monthly_summary") {
                val sum = summary ?: MonthlyBudgetSummary(currentMonth.toString(), 200_000L, 0L, 0L, 0L, emptyList())
                val ratio = sum.budgetUsageRatio
                val animatedProgress by animateFloatAsState(
                    targetValue = ratio.coerceIn(0f, 1f),
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
                    label = "budget_progress"
                )
                val barColor = when {
                    ratio > 1f -> MaterialTheme.colorScheme.error
                    ratio >= 0.8f -> Color(0xFFE8970C)
                    else -> MaterialTheme.colorScheme.primary
                }
                val glowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    shadowElevation = 1.5.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(glowColor, Color.Transparent),
                                    center = androidx.compose.ui.geometry.Offset(80f, 40f),
                                    radius = 520f
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Column {
                                    Text("本月净支出", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        MoneyFormat.formatYuan(sum.netExpenseCents),
                                        style = MaterialTheme.typography.headlineLarge.copy(
                                            fontSize = 34.sp,
                                            lineHeight = 40.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.8).sp,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF1E9E62).copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            "收入 ${MoneyFormat.formatYuan(sum.incomeCents)}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF1E9E62),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (sum.refundCents > 0L) {
                                        Text("已扣退款 ${MoneyFormat.formatYuan(sum.refundCents)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        "结余 ${MoneyFormat.formatYuan(sum.balanceCents, showSign = true)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Animated 8dp rounded budget progress bar
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { budgetDialogOpen = true }
                                    .padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "月度预算 ${MoneyFormat.formatYuan(sum.budgetCents)}（点击调整）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "${(ratio * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = barColor
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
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
            }

            // 2. 2x2 Brand-Tinted Accounts Grid
            item(key = "accounts_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    accounts.chunked(2).forEach { rowAccs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowAccs.forEach { acc ->
                                val (brandColor, brandIcon) = when {
                                    acc.name.contains("微信") -> Color(0xFF07C160) to Icons.Default.ChatBubbleOutline
                                    acc.name.contains("支付") -> Color(0xFF1677FF) to Icons.Default.AccountBalanceWallet
                                    acc.name.contains("校园") -> Color(0xFFFF9500) to Icons.Default.School
                                    else -> Color(0xFF5856D6) to Icons.Default.CreditCard
                                }
                                ClearCard(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 11.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(brandColor.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(brandIcon, null, tint = brandColor, modifier = Modifier.size(15.dp))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                acc.name,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                MoneyFormat.formatYuan(acc.balanceCents),
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowAccs.size == 1) Spacer(Modifier.weight(1f))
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
                            drafts.take(5).forEach { dr ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "${dr.merchant} · ${dr.suggestedCategory}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (dr.type == EntryType.REFUND) {
                                                Text(
                                                    "退款",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Text(
                                            "${dr.sourceApp} · ${dr.type.label} ${MoneyFormat.formatYuan(dr.amountCents)}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    TextButton(
                                        onClick = { editingDraft = dr },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                    ) { Text("编辑", fontSize = 12.sp) }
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
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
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

            // 5. Transaction Feed (ClearCard Empty State + Brand-Colored Category Rows)
            if (entries.isEmpty()) {
                item(key = "empty_ledger") {
                    ClearCard(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 26.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.ReceiptLong,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text("本月暂无记账流水", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "点底部「记一笔」快速入账，或导入微信/支付宝账单自动去重。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            FilledTonalButton(
                                onClick = {
                                    pulse()
                                    selectedAttachments = emptyList()
                                    addEntryOpen = true
                                },
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("记第一笔", fontWeight = FontWeight.SemiBold)
                            }
                        }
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

        // Lightweight Clear Liquid Glass Floating Action Bar (Handedness-aware)
        val addInteraction = remember { MutableInteractionSource() }
        val addPressed by addInteraction.collectIsPressedAsState()
        val addScale by animateFloatAsState(
            targetValue = if (addPressed) 0.96f else 1f,
            animationSpec = spring(stiffness = 500f),
            label = "ledger_add_scale"
        )
        ClearGlassSurface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 6.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryAdd: @Composable RowScope.() -> Unit = {
                    Button(
                        onClick = {
                            pulse()
                            selectedAttachments = emptyList()
                            addEntryOpen = true
                        },
                        interactionSource = addInteraction,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(44.dp)
                            .graphicsLayer { scaleX = addScale; scaleY = addScale },
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("记一笔", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
                val csvBtn: @Composable RowScope.() -> Unit = {
                    Surface(
                        onClick = {
                            pulse()
                            csvPicker.launch(
                                arrayOf(
                                    "text/csv",
                                    "text/comma-separated-values",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/*",
                                    "*/*"
                                )
                            )
                        },
                        modifier = Modifier.weight(0.95f).height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.FileUpload, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导入", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
                val ocrBtn: @Composable RowScope.() -> Unit = {
                    Surface(
                        onClick = { pulse(); quickDraftDialogOpen = true },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.DocumentScanner, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("识图/文", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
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

    if (notifSettingsOpen) {
        AlertDialog(
            onDismissRequest = { notifSettingsOpen = false },
            title = { Text("记账设置 · 从支付通知记账") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PaymentNotificationSettingsBody(
                        config = notifConfig,
                        permissionGranted = notifPermissionGranted,
                        onConfigChange = { updated ->
                            notifConfig = updated
                            PaymentNotificationPrefs.save(appContext, updated)
                        },
                        onRequestPermission = {
                            runCatching {
                                context.startActivity(PaymentNotificationPrefs.buildNotificationAccessIntent())
                            }.onFailure {
                                onShowUndoNotice("无法打开系统通知访问设置页", null)
                            }
                        }
                    )
                }
            },
            confirmButton = {
                Button(onClick = { notifSettingsOpen = false }) { Text("完成") }
            }
        )
    }

    editingDraft?.let { target ->
        var editType by remember(target.id) { mutableStateOf(target.type) }
        var editAmount by remember(target.id) {
            mutableStateOf("%.2f".format(target.amountCents / 100.0))
        }
        var editMerchant by remember(target.id) { mutableStateOf(target.merchant) }
        var editCategory by remember(target.id) { mutableStateOf(target.suggestedCategory) }
        var editAccountId by remember(target.id) { mutableStateOf(target.accountId) }
        val cats = if (editType == EntryType.INCOME || editType == EntryType.REFUND) {
            MoneyFormat.INCOME_CATEGORIES
        } else {
            MoneyFormat.EXPENSE_CATEGORIES
        }
        AlertDialog(
            onDismissRequest = { editingDraft = null },
            title = { Text("编辑待确认账目（${target.sourceApp}）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND).forEach { t ->
                            FilterChip(
                                selected = editType == t,
                                onClick = {
                                    editType = t
                                    if (t == EntryType.REFUND) editCategory = "退款"
                                },
                                label = { Text(t.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = editAmount,
                        onValueChange = { editAmount = it },
                        label = { Text("金额（元）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editMerchant,
                        onValueChange = { editMerchant = it },
                        label = { Text("商户 / 对方") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(cats) { cat ->
                            FilterChip(selected = editCategory == cat, onClick = { editCategory = cat }, label = { Text(cat) })
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(accounts, key = { it.id }) { acc ->
                            FilterChip(selected = editAccountId == acc.id, onClick = { editAccountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                }
            },
            confirmButton = {
                val cents = MoneyFormat.parseYuanToCents(editAmount)
                Button(
                    enabled = cents != null && editMerchant.isNotBlank(),
                    onClick = {
                        val validCents = cents ?: return@Button
                        val updated = target.copy(
                            type = editType,
                            amountCents = validCents,
                            merchant = editMerchant.trim(),
                            suggestedCategory = editCategory,
                            accountId = editAccountId
                        )
                        editingDraft = null
                        scope.launch {
                            val entry = withContext(Dispatchers.IO) {
                                store.updatePaymentDraft(updated)
                                store.confirmPaymentDraft(updated.id)
                            }
                            reload()
                            if (entry != null) {
                                onShowUndoNotice("已入账 ${entry.merchant} ${MoneyFormat.formatYuan(entry.amountCents)}") {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.deleteEntry(entry.id) }
                                        reload()
                                    }
                                }
                            }
                        }
                    }
                ) { Text("保存并入账") }
            },
            dismissButton = {
                val cents = MoneyFormat.parseYuanToCents(editAmount)
                Row {
                    TextButton(
                        enabled = cents != null && editMerchant.isNotBlank(),
                        onClick = {
                            val validCents = cents ?: return@TextButton
                            val updated = target.copy(
                                type = editType,
                                amountCents = validCents,
                                merchant = editMerchant.trim(),
                                suggestedCategory = editCategory,
                                accountId = editAccountId
                            )
                            editingDraft = null
                            scope.launch {
                                withContext(Dispatchers.IO) { store.updatePaymentDraft(updated) }
                                reload()
                                onShowUndoNotice("已更新待确认账目", null)
                            }
                        }
                    ) { Text("仅保存草稿") }
                    TextButton(onClick = { editingDraft = null }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
fun PaymentNotificationSettingsBody(
    config: PaymentNotificationConfig,
    permissionGranted: Boolean,
    onConfigChange: (PaymentNotificationConfig) -> Unit,
    onRequestPermission: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("从支付通知记账", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "仅本地识别用户选定来源的支付通知；忽略营销、验证码和无关消息，不保存无关正文。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = config.enabled,
            onCheckedChange = { checked ->
                onConfigChange(config.copy(enabled = checked))
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (permissionGranted) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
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
                    if (permissionGranted) "通知访问权限：已授权" else "通知访问权限：未授权",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    if (permissionGranted) {
                        "开启开关后可监听选定渠道的支付通知；随时可在系统设置中撤销。"
                    } else {
                        "需要授予 Android 通知访问权限后才能自动识别支付通知；未授权时手动记账不受影响。"
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
            OutlinedButton(onClick = onRequestPermission) {
                Text(if (permissionGranted) "管理权限" else "去授权")
            }
        }
    }

    Text("监听的支付通知来源", style = MaterialTheme.typography.labelMedium)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaymentSourceChannel.entries.forEach { channel ->
            val selected = channel in config.enabledSources
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = if (selected) config.enabledSources - channel else config.enabledSources + channel
                        onConfigChange(config.copy(enabledSources = next))
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { checked ->
                        val next = if (checked) config.enabledSources + channel else config.enabledSources - channel
                        onConfigChange(config.copy(enabledSources = next))
                    }
                )
                Text(channel.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    HorizontalDivider()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("明确交易自动入账", style = MaterialTheme.typography.bodyMedium)
            Text(
                "默认关闭（先进入可编辑的待确认列表）。开启后，金额、方向与商户均明确的交易将直接记入账本；退款单独标记，模糊通知仍不猜测。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = config.autoCommitClearTransactions,
            enabled = config.enabled,
            onCheckedChange = { checked ->
                onConfigChange(config.copy(autoCommitClearTransactions = checked))
            }
        )
    }
}
