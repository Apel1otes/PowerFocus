package dev.powerfocus.ergonomics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.hypot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.powerfulcalendar.BuildConfig
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.reminders.ReminderScheduler
import dev.powerfocus.backup.UnifiedBackupCodec
import dev.powerfocus.bookkeeping.PaymentNotificationPrefs
import dev.powerfocus.bookkeeping.PaymentNotificationSettingsBody
import dev.powerfocus.canvas.CanvasApiClient
import dev.powerfocus.canvas.CanvasConfigStore
import dev.powerfocus.canvas.CanvasSyncEngine
import dev.powerfocus.canvas.CanvasSyncWorker
import dev.powerfocus.course.CourseImportDialog
import dev.powerfocus.reminders.AlarmTtsService
import dev.powerfocus.reminders.StrongReminderActivity
import dev.powerfocus.reminders.StrongReminderPrefs
import dev.powerfocus.theme.SkinGalleryCard
import dev.powerfocus.update.ApkVerifierAndInstaller
import dev.powerfocus.update.GitHubReleaseUpdateClient
import dev.powerfocus.update.ReleaseInfo
import dev.powerfocus.update.ReleaseUpdateDialog
import dev.powerfocus.update.UpdateCheckResult
import dev.powerfocus.update.UpdateConfig
import dev.powerfocus.update.UpdatePrefs
import dev.powerfocus.widget.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modular PowerFocus settings panels organized by phone-settings category.
 * Each category composable can be rendered inside its own drill-down sub-page in [NativeToolsPage].
 */
@Composable
fun PowerFocusAppearanceSettings(onNotice: (String) -> Unit) {
    SkinGalleryCard(onSkinChanged = onNotice)
    NavigationDragCustomizationCard(onNotice = onNotice)
    ErgonomicsSettingsCard(onNotice = onNotice)
}

@Composable
fun PowerFocusScheduleReminderSettings(
    store: PowerStore,
    onRecordsMutated: () -> Unit,
    onNotice: (String) -> Unit
) {
    CourseScheduleImportSettingsCard(store = store, onRecordsMutated = onRecordsMutated, onNotice = onNotice)
    StrongReminderSettingsCard(onNotice = onNotice)
    CanvasSettingsCard(store = store, onRecordsMutated = onRecordsMutated, onNotice = onNotice)
}

@Composable
fun PowerFocusBookkeepingSettings(onNotice: (String) -> Unit) {
    BookkeepingNotificationSettingsCard(onNotice = onNotice)
}

@Composable
fun PowerFocusUnifiedBackupSettings(onNotice: (String) -> Unit) {
    UnifiedBackupSettingsCard(onNotice = onNotice)
}

@Composable
fun PowerFocusUpdateAndHelpSettings(
    onNotice: (String) -> Unit,
    onReplayOnboarding: () -> Unit,
    onOpenManual: () -> Unit,
    onOpenAgreement: () -> Unit
) {
    AutoUpdateSettingsCard(onNotice = onNotice)
    HelpAndAgreementCard(
        onReplayOnboarding = onReplayOnboarding,
        onOpenManual = onOpenManual,
        onOpenAgreement = onOpenAgreement
    )
}

@Composable
fun PowerFocusSettingsSections(
    store: PowerStore,
    onRecordsMutated: () -> Unit,
    onNotice: (String) -> Unit,
    onReplayOnboarding: () -> Unit = {},
    onOpenManual: () -> Unit = {},
    onOpenAgreement: () -> Unit = {},
    onOpenModule: (NavModuleId) -> Unit = {}
) {
    PowerFocusAppearanceSettings(onNotice = onNotice)
    PowerFocusScheduleReminderSettings(store = store, onRecordsMutated = onRecordsMutated, onNotice = onNotice)
    PowerFocusBookkeepingSettings(onNotice = onNotice)
    PowerFocusUnifiedBackupSettings(onNotice = onNotice)
    PowerFocusUpdateAndHelpSettings(
        onNotice = onNotice,
        onReplayOnboarding = onReplayOnboarding,
        onOpenManual = onOpenManual,
        onOpenAgreement = onOpenAgreement
    )
}

@Composable
private fun NavigationDragCustomizationCard(
    onNotice: (String) -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val navRev = NavigationLayoutController.revision
    var slots by remember(navRev) { mutableStateOf(NavigationLayoutPrefs.load(appContext)) }
    var expanded by rememberSaveable { mutableStateOf(true) }

    PowerFocusCard(
        title = "底栏自定义与拖动排序",
        subtitle = "按住右侧 ≡ 跨区拖动，调整底栏顺序及显示 / 收纳 / 隐藏"
    ) {
        TextButton(onClick = { expanded = !expanded }) {
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Text(if (expanded) "收起底栏拖动面板" else "展开底栏拖动面板")
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        slots = NavigationLayoutPrefs.defaultSlots()
                        NavigationLayoutPrefs.save(appContext, slots)
                        onNotice("已恢复默认 6 栏导航")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) { Text("默认6栏", maxLines = 1) }
                OutlinedButton(
                    onClick = {
                        val preset = listOf(
                            NavModuleSlot(NavModuleId.TIMELINE, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.FOCUS, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.LEDGER, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.MONITOR, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.STATS, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.TOOLS, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.MONTH, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.AI, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.MEMO, NavVisibility.DRAWER)
                        )
                        slots = NavigationLayoutPrefs.normalize(preset)
                        NavigationLayoutPrefs.save(appContext, slots)
                        onNotice("已切换「自律统计 6 栏」底栏布局")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) { Text("自律统计", maxLines = 1) }
                OutlinedButton(
                    onClick = {
                        val minimal = listOf(
                            NavModuleSlot(NavModuleId.TIMELINE, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.FOCUS, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.LEDGER, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.TOOLS, NavVisibility.BAR),
                            NavModuleSlot(NavModuleId.MONTH, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.STATS, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.MONITOR, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.AI, NavVisibility.DRAWER),
                            NavModuleSlot(NavModuleId.MEMO, NavVisibility.DRAWER)
                        )
                        slots = NavigationLayoutPrefs.normalize(minimal)
                        NavigationLayoutPrefs.save(appContext, slots)
                        onNotice("已切换「清爽 4 栏」底栏布局")
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) { Text("清爽4栏", maxLines = 1) }
            }
            Text(
                "按住右侧 ≡ 把手直接上下拖动（或长按整行 0.25 秒后拖动）即可调序；跨过「底栏显示 / 更多收纳 / 静默隐藏」分隔线即自动切换状态。「时间轴」与「设置」固定在底栏。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val haptics = LocalHapticFeedback.current
            val density = LocalDensity.current
            val handleHitWidthPx = with(density) { 88.dp.toPx() }
            val itemHeightDp = 58.dp
            val headerHeightDp = 32.dp
            val spacingDp = 6.dp
            val itemHeightPx = with(density) { itemHeightDp.toPx() }
            val headerHeightPx = with(density) { headerHeightDp.toPx() }
            val spacingPx = with(density) { spacingDp.toPx() }

            fun computeLayoutTops(rows: List<NavEditorRow>): Map<String, Pair<Float, Float>> {
                val map = LinkedHashMap<String, Pair<Float, Float>>(rows.size)
                var y = 0f
                rows.forEachIndexed { idx, r ->
                    val h = if (r is NavEditorRow.SectionHeader) headerHeightPx else itemHeightPx
                    map[r.key] = y to h
                    y += h + if (idx < rows.lastIndex) spacingPx else 0f
                }
                return map
            }

            // Stationary container coordinates + synchronous deterministic slot math (zero jitter, zero stale bounds)
            var containerWidthPx by remember { mutableIntStateOf(0) }
            var draggingId by remember { mutableStateOf<NavModuleId?>(null) }
            var dragDesiredTopPx by remember { mutableFloatStateOf(0f) }
            var dragLayoutTopPx by remember { mutableFloatStateOf(0f) }
            val latestSlots by rememberUpdatedState(slots)
            val editorRows = remember(slots) { NavigationLayoutPrefs.buildEditorRows(slots) }

            Column(
                verticalArrangement = Arrangement.spacedBy(spacingDp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("nav-drag-list")
                    .onSizeChanged { containerWidthPx = it.width }
                    .pointerInput(itemHeightPx, headerHeightPx, spacingPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            val w = containerWidthPx.toFloat()
                            if (w <= 0f) return@awaitEachGesture

                            var workingSlots = latestSlots
                            val startRows = NavigationLayoutPrefs.buildEditorRows(workingSlots)
                            var curTops = computeLayoutTops(startRows)
                            val hitRow = startRows.firstOrNull { row ->
                                if (row !is NavEditorRow.ModuleRow) return@firstOrNull false
                                val b = curTops[row.key] ?: return@firstOrNull false
                                down.position.y >= b.first - spacingPx && down.position.y <= b.first + b.second + spacingPx
                            } as? NavEditorRow.ModuleRow ?: return@awaitEachGesture

                            val onHandle = down.position.x >= w - handleHitWidthPx
                            if (onHandle) {
                                // Immediate drag from right-side handle: claim on Initial so verticalScroll never steals
                                down.consume()
                            } else {
                                // Outside handle: allow normal scroll; activate drag only if held stationary for 260ms
                                val touchSlop = viewConfiguration.touchSlop
                                val holdCancelled = withTimeoutOrNull(260L) {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                                        if (!ch.pressed) return@withTimeoutOrNull true
                                        val movedDist = hypot(
                                            (ch.position.x - down.position.x).toDouble(),
                                            (ch.position.y - down.position.y).toDouble()
                                        ).toFloat()
                                        if (movedDist > touchSlop) return@withTimeoutOrNull true
                                    }
                                }
                                if (holdCancelled == true) return@awaitEachGesture
                            }

                            val startBounds = curTops[hitRow.key] ?: return@awaitEachGesture
                            val grabOffsetY = down.position.y - startBounds.first
                            val activeModId = hitRow.slot.id
                            val activeKey = hitRow.key

                            draggingId = activeModId
                            dragLayoutTopPx = startBounds.first
                            dragDesiredTopPx = startBounds.first
                            haptics.performHapticFeedback(
                                if (onHandle) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress
                            )

                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()

                                    var curRows = NavigationLayoutPrefs.buildEditorRows(workingSlots)
                                    curTops = computeLayoutTops(curRows)
                                    val totalH = curRows.lastOrNull()?.let { r ->
                                        curTops[r.key]?.let { it.first + it.second }
                                    } ?: itemHeightPx
                                    val firstRowTop = curTops[curRows.getOrNull(1)?.key]?.first ?: headerHeightPx
                                    val maxBottom = if (activeModId.protected) {
                                        val drawerHeaderTop = curTops["header_${NavVisibility.DRAWER.name}"]?.first ?: totalH
                                        (drawerHeaderTop - itemHeightPx - spacingPx).coerceAtLeast(firstRowTop)
                                    } else {
                                        (totalH - itemHeightPx).coerceAtLeast(firstRowTop)
                                    }

                                    val desiredTop = (change.position.y - grabOffsetY).coerceIn(firstRowTop, maxBottom)
                                    dragDesiredTopPx = desiredTop
                                    val visualCenterY = desiredTop + itemHeightPx * 0.5f

                                    // Synchronous swap loop (handles fast drags across multiple rows/sections smoothly)
                                    while (true) {
                                        val curIdx = curRows.indexOfFirst {
                                            it is NavEditorRow.ModuleRow && it.slot.id == activeModId
                                        }
                                        if (curIdx < 0) break

                                        var swapped = false
                                        if (curIdx < curRows.lastIndex) {
                                            val nextRow = curRows[curIdx + 1]
                                            val nextBounds = curTops[nextRow.key]
                                            if (nextBounds != null && visualCenterY > nextBounds.first + nextBounds.second * 0.55f) {
                                                val moved = NavigationLayoutPrefs.moveEditorModuleByStep(workingSlots, activeModId, +1)
                                                if (moved != workingSlots) {
                                                    workingSlots = moved
                                                    slots = moved
                                                    curRows = NavigationLayoutPrefs.buildEditorRows(workingSlots)
                                                    curTops = computeLayoutTops(curRows)
                                                    dragLayoutTopPx = curTops[activeKey]?.first ?: dragLayoutTopPx
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    swapped = true
                                                }
                                            }
                                        }
                                        if (!swapped && curIdx > 1) {
                                            val prevRow = curRows[curIdx - 1]
                                            val prevBounds = curTops[prevRow.key]
                                            if (prevBounds != null && visualCenterY < prevBounds.first + prevBounds.second * 0.45f) {
                                                val moved = NavigationLayoutPrefs.moveEditorModuleByStep(workingSlots, activeModId, -1)
                                                if (moved != workingSlots) {
                                                    workingSlots = moved
                                                    slots = moved
                                                    curRows = NavigationLayoutPrefs.buildEditorRows(workingSlots)
                                                    curTops = computeLayoutTops(curRows)
                                                    dragLayoutTopPx = curTops[activeKey]?.first ?: dragLayoutTopPx
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    swapped = true
                                                }
                                            }
                                        }
                                        if (!swapped) break
                                    }
                                }
                            } finally {
                                draggingId = null
                                NavigationLayoutPrefs.save(appContext, workingSlots)
                            }
                        }
                    }
            ) {
                editorRows.forEach { row ->
                    key(row.key) {
                        when (row) {
                            is NavEditorRow.SectionHeader -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(headerHeightDp)
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        row.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (row.visibility) {
                                            NavVisibility.BAR -> MaterialTheme.colorScheme.primary
                                            NavVisibility.DRAWER -> MaterialTheme.colorScheme.onSurfaceVariant
                                            NavVisibility.HIDDEN -> MaterialTheme.colorScheme.outline
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        row.hint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            is NavEditorRow.ModuleRow -> {
                                val slot = row.slot
                                val isDragging = draggingId == slot.id
                                val isDimmed = slot.visibility == NavVisibility.HIDDEN && !isDragging
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isDragging) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else if (slot.visibility == NavVisibility.BAR) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = if (isDragging) {
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else null,
                                    shadowElevation = if (isDragging) 8.dp else 0.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(itemHeightDp)
                                        .zIndex(if (isDragging) 10f else 0f)
                                        .graphicsLayer {
                                            if (isDragging) {
                                                translationY = dragDesiredTopPx - dragLayoutTopPx
                                                scaleX = 1.02f
                                                scaleY = 1.02f
                                            } else {
                                                translationY = 0f
                                                scaleX = 1f
                                                scaleY = 1f
                                            }
                                            alpha = if (isDimmed) 0.62f else 1f
                                        }
                                ) {
                                    Row(
                                        Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (slot.id) {
                                                NavModuleId.TIMELINE -> Icons.Default.Timeline
                                                NavModuleId.MONTH -> Icons.Default.CalendarMonth
                                                NavModuleId.FOCUS -> Icons.Default.Bolt
                                                NavModuleId.LEDGER -> Icons.Default.AccountBalanceWallet
                                                NavModuleId.STATS -> Icons.Default.Insights
                                                NavModuleId.MONITOR -> Icons.Default.Shield
                                                NavModuleId.MEMO -> Icons.Default.Checklist
                                                NavModuleId.AI -> Icons.Default.AutoAwesome
                                                NavModuleId.TOOLS -> Icons.Default.Settings
                                            },
                                            contentDescription = null,
                                            tint = if (slot.visibility == NavVisibility.BAR) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    slot.id.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (slot.visibility == NavVisibility.BAR) FontWeight.Medium else FontWeight.Normal
                                                )
                                                if (slot.id.protected) {
                                                    Text(
                                                        "固定底栏",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Text(
                                                slot.id.shortDesc,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        // Right-hand 48x48dp drag handle (hit-tested in stationary outer container)
                                        Box(
                                            modifier = Modifier.size(48.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.DragHandle,
                                                contentDescription = "按住上下拖动${slot.id.label}",
                                                tint = if (isDragging) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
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
    }
}

@Composable
private fun UnifiedBackupSettingsCard(onNotice: (String) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val payload = withContext(Dispatchers.IO) { UnifiedBackupCodec.exportJson(appContext) }
                    withContext(Dispatchers.IO) {
                        appContext.contentResolver.openOutputStream(uri)?.use {
                            it.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入备份文件")
                    }
                }.onSuccess {
                    val msg = "已导出专注、记账、监控与偏好统一备份 JSON"
                    statusText = msg
                    onNotice(msg)
                }.onFailure { err ->
                    val msg = "导出失败：${err.message ?: "请检查存储权限"}"
                    statusText = msg
                    onNotice(msg)
                }
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val raw = withContext(Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)?.use {
                            it.readBytes().toString(Charsets.UTF_8)
                        } ?: error("无法读取备份文件")
                    }
                    withContext(Dispatchers.IO) { UnifiedBackupCodec.restoreJson(appContext, raw) }
                }.onSuccess { report ->
                    val msg = "已合并恢复：专注 ${report.focusSessions} 条、打卡 ${report.checkIns} 项、账目 ${report.ledgerEntries} 笔、监控规则 ${report.monitorRules} 条"
                    statusText = msg
                    onNotice(msg)
                }.onFailure { err ->
                    val msg = "恢复失败：${err.message ?: "文件格式无效"}"
                    statusText = msg
                    onNotice(msg)
                }
            }
        }
    }

    PowerFocusCard(
        title = "统一扩展数据备份（专注 · 记账 · 监控 · 偏好）",
        subtitle = "与上方日程 Envelope 备份互补；支持导出完整 JSON 并去重合并恢复"
    ) {
        statusText?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { exportLauncher.launch("powerfocus-modules-backup.json") },
                modifier = Modifier.weight(1f)
            ) { Text("导出模块备份") }
            OutlinedButton(
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                modifier = Modifier.weight(1f)
            ) { Text("导入恢复") }
        }
    }
}

@Composable
private fun CourseScheduleImportSettingsCard(
    store: PowerStore,
    onRecordsMutated: () -> Unit,
    onNotice: (String) -> Unit
) {
    var dialogOpen by remember { mutableStateOf(false) }
    var lastSummary by remember { mutableStateOf<String?>(null) }

    PowerFocusCard(
        title = "导入课表（五种格式）",
        subtitle = "支持 ICS / DOCX / XLSX / PNG / JPG · 课程独立展示在时间轴最左侧专栏"
    ) {
        lastSummary?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Button(
            onClick = { dialogOpen = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text("导入课表") }
    }

    if (dialogOpen) {
        CourseImportDialog(
            store = store,
            onDismiss = { dialogOpen = false },
            onImported = { report ->
                dialogOpen = false
                onRecordsMutated()
                val msg = buildString {
                    append("课表导入完成：新增 ${report.importedCount} 门")
                    if (report.skippedDuplicates > 0) append("，跳过重复 ${report.skippedDuplicates} 门")
                    if (report.errors.isNotEmpty()) append("（${report.errors.first()}）")
                }
                lastSummary = msg
                onNotice(msg)
            }
        )
    }
}

@Composable
private fun BookkeepingNotificationSettingsCard(onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    var config by remember { mutableStateOf(PaymentNotificationPrefs.load(appContext)) }
    var granted by remember { mutableStateOf(PaymentNotificationPrefs.isNotificationAccessGranted(appContext)) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                granted = PaymentNotificationPrefs.isNotificationAccessGranted(appContext)
                config = PaymentNotificationPrefs.load(appContext)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    PowerFocusCard(
        title = "记账设置 · 从支付通知记账",
        subtitle = buildString {
            append(if (config.enabled) "已开启" else "未开启")
            append(" · ")
            append(if (granted) "通知权限已授权" else "通知权限未授权")
            if (config.autoCommitClearTransactions) append(" · 明确交易自动入账")
        }
    ) {
        TextButton(onClick = { expanded = !expanded }) {
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Text(if (expanded) "收起支付通知记账设置" else "配置支付通知来源与权限")
        }
        if (expanded) {
            PaymentNotificationSettingsBody(
                config = config,
                permissionGranted = granted,
                onConfigChange = { updated ->
                    config = updated
                    PaymentNotificationPrefs.save(appContext, updated)
                },
                onRequestPermission = {
                    runCatching {
                        context.startActivity(PaymentNotificationPrefs.buildNotificationAccessIntent())
                    }.onFailure {
                        onNotice("无法打开系统通知访问权限页面")
                    }
                }
            )
        }
    }
}

@Composable
private fun AutoUpdateSettingsCard(onNotice: (String) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(UpdatePrefs.load(appContext)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf(config.lastStatusSummary) }
    var foundRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    val installedCert = remember { ApkVerifierAndInstaller.installedAppSignerSha256s(appContext).firstOrNull().orEmpty() }
    val pinnedCert = BuildConfig.EXPECTED_SIGNING_SHA256.trim().lowercase()
    val certBadge = when {
        pinnedCert.isBlank() -> "未锁定正式证书（调试预览构建）"
        installedCert.isNotBlank() && installedCert.equals(pinnedCert, ignoreCase = true) ->
            "官方正式签名 · SHA-256 ${pinnedCert.take(12)}…"
        installedCert.isNotBlank() ->
            "调试签名（与正式证书 ${pinnedCert.take(8)}… 不同，升级正式版需先导出备份再重装）"
        else -> "官方正式指纹 ${pinnedCert.take(12)}…"
    }

    PowerFocusCard(
        title = "自动更新（GitHub 正式版本）",
        subtitle = "当前 v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) · 更新源 ${config.repoSpec}\n$certBadge"
    ) {
        if (statusText.isNotBlank()) {
            Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !checking,
                onClick = {
                    UpdatePrefs.save(appContext, config)
                    checking = true
                    statusText = "正在检查 ${config.repoSpec} 最新正式版本…"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            GitHubReleaseUpdateClient.checkLatestOfficialRelease(
                                config = config,
                                currentVersionCode = BuildConfig.VERSION_CODE
                            )
                        }
                        checking = false
                        when (result) {
                            is UpdateCheckResult.UpdateAvailable -> {
                                val msg = "发现正式新版 v${result.release.versionName} (versionCode ${result.release.versionCode})"
                                statusText = msg
                                UpdatePrefs.recordCheckStatus(appContext, msg)
                                foundRelease = result.release
                            }
                            is UpdateCheckResult.UpToDate -> {
                                val msg = "当前已是最新正式版本（versionCode ${BuildConfig.VERSION_CODE}）"
                                statusText = msg
                                UpdatePrefs.recordCheckStatus(appContext, msg)
                                onNotice(msg)
                            }
                            is UpdateCheckResult.OfflineOrFailed -> {
                                val msg = if (result.isNetworkError) {
                                    "更新检查失败：${result.message}"
                                } else {
                                    "检查未完成：${result.message}"
                                }
                                statusText = msg
                                UpdatePrefs.recordCheckStatus(appContext, msg)
                                onNotice(msg)
                            }
                        }
                    }
                }
            ) { Text(if (checking) "检查中…" else "检查更新") }
            TextButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                Text(if (expanded) "收起配置" else "配置更新源与自动下载")
            }
        }
        if (expanded) {
            OutlinedTextField(
                value = config.repoSpec,
                onValueChange = { config = config.copy(repoSpec = it) },
                label = { Text("GitHub 仓库（owner/repo，默认 ${UpdateConfig.DEFAULT_REPO}）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("冷启动时后台检查正式版本", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "仅检查官方正式 Release，不阻塞首页，已是最新版或断网时不打扰。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.autoCheckOnLaunch,
                    onCheckedChange = { checked ->
                        config = config.copy(autoCheckOnLaunch = checked)
                        UpdatePrefs.save(appContext, config)
                    }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("发现新版自动下载", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "下载后严格校验包名、签名证书与 versionCode，再调起系统升级保留数据。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.autoDownload,
                    onCheckedChange = { checked ->
                        config = config.copy(autoDownload = checked)
                        UpdatePrefs.save(appContext, config)
                    }
                )
            }
            OutlinedButton(onClick = {
                config = config.copy(repoSpec = UpdateConfig.sanitizeRepoSpec(config.repoSpec))
                UpdatePrefs.save(appContext, config)
                onNotice("更新源已保存为 ${config.repoSpec}")
            }) { Text("保存更新源") }
        }
    }

    foundRelease?.let { rel ->
        ReleaseUpdateDialog(
            release = rel,
            currentVersionCode = BuildConfig.VERSION_CODE,
            autoStartDownload = config.autoDownload,
            onDismiss = { foundRelease = null },
            onNotice = onNotice
        )
    }
}

@Composable
private fun CanvasSettingsCard(
    store: PowerStore,
    onRecordsMutated: () -> Unit,
    onNotice: (String) -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(CanvasConfigStore.load(appContext)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }

    PowerFocusCard(
        title = "Canvas 课程作业同步",
        subtitle = if (config.configured) {
            config.lastSyncSummary.ifBlank { "已配置 · 支持手动与昼间每小时自动导入" }
        } else {
            "未配置 · 仅直连用户自填的 Canvas 地址"
        }
    ) {
        TextButton(onClick = { expanded = !expanded }) {
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Text(if (expanded) "收起 Canvas 配置" else "配置 Canvas 地址与 Access Token")
        }
        if (expanded) {
            OutlinedTextField(
                value = config.baseUrl,
                onValueChange = { config = config.copy(baseUrl = it) },
                label = { Text("Canvas 域名 · 例如 https://oc.sjtu.edu.cn") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = config.apiToken,
                onValueChange = { config = config.copy(apiToken = it) },
                label = { Text("Personal Access Token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("昼间每小时自动同步", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "仅在 08:00–23:00 执行，夜间自动跳过以省电；自动按作业 ID 去重。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.autoSyncDaytime,
                    onCheckedChange = { checked ->
                        config = config.copy(autoSyncDaytime = checked)
                        CanvasConfigStore.save(appContext, config)
                        CanvasSyncWorker.scheduleOrCancel(appContext, checked && config.configured)
                    }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        CanvasConfigStore.save(appContext, config)
                        config = CanvasConfigStore.load(appContext)
                        CanvasSyncWorker.scheduleOrCancel(appContext, config.autoSyncDaytime && config.configured)
                        onNotice("Canvas 配置已保存")
                    }
                ) { Text("保存配置") }
                Button(
                    enabled = config.configured && !syncing,
                    onClick = {
                        CanvasConfigStore.save(appContext, config)
                        syncing = true
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    val client = CanvasApiClient(config.baseUrl, config.apiToken)
                                    val courses = client.fetchActiveCourses()
                                    val assignments = client.fetchUpcomingAssignments(courses)
                                    val report = CanvasSyncEngine.importAssignments(store, courses.size, assignments)
                                    if (report.imported > 0) {
                                        ReminderScheduler.reconcile(appContext, store)
                                        WidgetRefresher.refreshAll(appContext)
                                    }
                                    report
                                }
                            }
                            syncing = false
                            result.onSuccess { report ->
                                val summary = "扫描 ${report.coursesScanned} 门课 · 新增 ${report.imported} 项 · 跳过 ${report.skipped} 项"
                                CanvasConfigStore.recordSyncResult(appContext, summary)
                                config = CanvasConfigStore.load(appContext)
                                onRecordsMutated()
                                onNotice("Canvas 同步完成：$summary")
                            }.onFailure { err ->
                                val msg = "Canvas 同步失败：${err.message ?: "请检查网络或 Token"}"
                                CanvasConfigStore.recordSyncResult(appContext, msg.take(90))
                                config = CanvasConfigStore.load(appContext)
                                onNotice(msg)
                            }
                        }
                    }
                ) { Text(if (syncing) "同步中…" else "立即同步作业") }
            }
        }
    }
}

@Composable
private fun StrongReminderSettingsCard(onNotice: (String) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    var settings by remember { mutableStateOf(StrongReminderPrefs.load(appContext)) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    PowerFocusCard(
        title = "强提醒大卡与 TTS 语音播报",
        subtitle = buildString {
            append(if (settings.fullScreenCardEnabled) "Wakeup 全屏强提醒已开启" else "全屏强提醒已关闭")
            append(" · ")
            append(if (settings.ttsEnabled) "闹钟流 TTS 已开启" else "TTS 已关闭")
        }
    ) {
        TextButton(onClick = { expanded = !expanded }) {
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Text(if (expanded) "收起强提醒设置" else "展开强提醒与语音模板")
        }
        if (expanded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Wakeup 风格全屏强提醒大卡", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "闹钟类提醒到点时弹出高对比大卡，可直接点「5分侦查」进入专注。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.fullScreenCardEnabled,
                    onCheckedChange = {
                        settings = settings.copy(fullScreenCardEnabled = it)
                        StrongReminderPrefs.save(appContext, settings)
                    }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("闹钟流 TTS 语音播报", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "通过系统闹钟音频流朗读事件标题与地点，播完自动停止前台服务。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.ttsEnabled,
                    onCheckedChange = {
                        settings = settings.copy(ttsEnabled = it)
                        StrongReminderPrefs.save(appContext, settings)
                    }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("夜间免打扰（23:00–07:00 静音 TTS）", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(
                    checked = settings.quietHoursEnabled,
                    onCheckedChange = {
                        settings = settings.copy(quietHoursEnabled = it)
                        StrongReminderPrefs.save(appContext, settings)
                    }
                )
            }
            OutlinedTextField(
                value = settings.ttsTemplate,
                onValueChange = {
                    settings = settings.copy(ttsTemplate = it)
                    StrongReminderPrefs.save(appContext, settings)
                },
                label = { Text("播报模板（支持 {title} {location} {summary}）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val sample = StrongReminderPrefs.renderTtsScript(
                            settings.ttsTemplate,
                            title = "高等数学课",
                            location = "东中院 1-203",
                            summary = "10:00 开始"
                        )
                        AlarmTtsService.speak(appContext, sample)
                        onNotice("正在试听：$sample")
                    }
                ) { Text("试听语音") }
                FilledTonalButton(
                    onClick = {
                        val previewIntent = StrongReminderActivity.createIntent(
                            context = appContext,
                            eventSeq = -1L,
                            revision = 0L,
                            occurrenceKey = "",
                            triggerId = "",
                            title = "高等数学课",
                            summary = "10:00 – 11:40",
                            location = "东中院 1-203",
                            notes = "闹钟强提醒大卡预览",
                            kindLabel = "闹钟大卡"
                        )
                        appContext.startActivity(previewIntent)
                    }
                ) { Text("预览闹钟大卡") }
            }
        }
    }
}

@Composable
private fun ErgonomicsSettingsCard(onNotice: (String) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    var ergo by remember { mutableStateOf(ErgonomicsPrefs.load(appContext)) }

    PowerFocusCard(
        title = "人机工效与交互手感",
        subtitle = "单手拇指热区 · 触觉反馈 · 低门槛侦查默认 ${ergo.defaultScoutMinutes} 分钟"
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("触觉反馈（Haptics）", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "启动专注、勾选步骤、+5 分钟打卡时提供轻微震动确认。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = ergo.hapticsEnabled,
                onCheckedChange = {
                    ergo = ergo.copy(hapticsEnabled = it)
                    ErgonomicsPrefs.save(appContext, ergo)
                }
            )
        }
        Text("默认侦查启动时长", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 5, 10, 15).forEach { mins ->
                FilterChip(
                    selected = ergo.defaultScoutMinutes == mins,
                    onClick = {
                        ergo = ergo.copy(defaultScoutMinutes = mins)
                        ErgonomicsPrefs.save(appContext, ergo)
                        onNotice("默认侦查时长已设为 $mins 分钟")
                    },
                    label = { Text("${mins} 分钟") }
                )
            }
        }
    }
}

@Composable
private fun HelpAndAgreementCard(
    onReplayOnboarding: () -> Unit,
    onOpenManual: () -> Unit,
    onOpenAgreement: () -> Unit
) {
    PowerFocusCard(
        title = "帮助、使用指南与协议",
        subtitle = "随时重走 4 步引导、查看使用说明或重读用户协议（GPL-2.0）"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onReplayOnboarding,
                modifier = Modifier.fillMaxWidth()
            ) { Text("重走 4 步引导式使用指南") }
            OutlinedButton(
                onClick = onOpenManual,
                modifier = Modifier.fillMaxWidth()
            ) { Text("查看完整使用说明手册") }
            OutlinedButton(
                onClick = onOpenAgreement,
                modifier = Modifier.fillMaxWidth()
            ) { Text("查看用户协议与隐私声明") }
        }
    }
}

@Composable
private fun PowerFocusCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            content()
        }
    }
}
