package dev.powerfocus.focus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import dev.powerfulcalendar.ui.v2.ClearGlassSurface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfulcalendar.ui.v2.ClearCard
import dev.powerfulcalendar.ui.v2.ClearSegmentedBar
import dev.powerfulcalendar.ui.v2.clearGroupedBackground
import dev.powerfocus.ergonomics.ErgonomicsPrefs
import dev.powerfocus.theme.Handedness
import dev.powerfocus.theme.PowerFocusThemeController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class FocusSubTab(val label: String) {
    CHAIN("专注链"),
    CHECKIN("每日打卡"),
    LOG("记录")
}

private data class PendingCompletion(
    val title: String,
    val mode: FocusTimerMode,
    val startedAtMillis: Long,
    val elapsedMinutes: Int,
    val nodeId: String?,
    val checkInId: String?,
    val linkedEventSeq: Long?
)

/**
 * Ergonomic dual-track Focus screen:
 *  - Bottom thumb-zone quick launch dock (5-min Scout / 25m Pomodoro / Stopwatch)
 *  - 4-level hierarchical Focus Chain with inline leaf checklist & timeline event links
 *  - Daily Check-Ins with streak flame, 7-day dot matrix, and 5-minute segmented bars
 */
@Composable
fun FocusScreen(
    store: FocusStore,
    timelineRecords: List<TemporalRecord>,
    launchRequest: FocusLaunchTarget?,
    onLaunchHandled: () -> Unit,
    onJumpToEvent: (Long) -> Unit,
    onShowUndoNotice: (message: String, undoAction: (() -> Unit)?) -> Unit,
    onDataChanged: () -> Unit,
    onOpenStats: (() -> Unit)? = null,
    onOpenMonitor: (() -> Unit)? = null,
    onSessionRecorded: (FocusSessionRecord) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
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

    var subTab by rememberSaveable { mutableStateOf(FocusSubTab.CHAIN.name) }
    var activeChain by remember { mutableStateOf<FocusChain?>(null) }
    var archivedChains by remember { mutableStateOf<List<FocusChain>>(emptyList()) }
    var nodes by remember { mutableStateOf<List<FocusNode>>(emptyList()) }
    var checkIns by remember { mutableStateOf<List<DailyCheckIn>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<FocusSessionRecord>>(emptyList()) }
    var todayMinutes by remember { mutableIntStateOf(0) }
    var hideCompleted by rememberSaveable { mutableStateOf(false) }
    var collapsedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var scoutMinutes by rememberSaveable { mutableIntStateOf(ergo.defaultScoutMinutes) }
    var focusPresetMins by rememberSaveable { mutableIntStateOf(25) } // 5, 25, 50, 0 (stopwatch)
    var focusTopicInput by rememberSaveable { mutableStateOf("") }
    var nudgeDismissedTopic by rememberSaveable { mutableStateOf<String?>(null) }

    var timer by remember { mutableStateOf(ActiveTimerState()) }
    var fullscreenCollapsed by rememberSaveable { mutableStateOf(false) }
    var chainViewMode by rememberSaveable { mutableStateOf("MAP") } // MAP | LIST
    var pendingCompletion by remember { mutableStateOf<PendingCompletion?>(null) }

    // Dialog states
    var createChainOpen by remember { mutableStateOf(false) }
    var renameChainOpen by remember { mutableStateOf(false) }
    var deleteChainOpen by remember { mutableStateOf(false) }
    var archivedDialogOpen by remember { mutableStateOf(false) }
    var manualBackfillOpen by remember { mutableStateOf(false) }
    var addNodeParent by remember { mutableStateOf<FocusNode?>(null) }
    var addRootNodeOpen by remember { mutableStateOf(false) }
    var addStepNode by remember { mutableStateOf<FocusNode?>(null) }
    var createCheckInOpen by remember { mutableStateOf(false) }
    var quickGuideOpen by remember { mutableStateOf(false) }

    suspend fun reload() {
        val today = LocalDate.now(zone)
        val loaded = withContext(Dispatchers.IO) {
            val chain = store.activeChain()
            val archived = store.archivedChains()
            val chainNodes = chain?.let { store.nodesForChain(it.id) }.orEmpty()
            val ci = store.listCheckIns(today)
            val sess = store.recentSessions(30)
            val mins = store.todayFocusMinutes(today, zone)
            listOf(chain, archived, chainNodes, ci, sess, mins)
        }
        activeChain = loaded[0] as FocusChain?
        @Suppress("UNCHECKED_CAST")
        archivedChains = loaded[1] as List<FocusChain>
        @Suppress("UNCHECKED_CAST")
        nodes = loaded[2] as List<FocusNode>
        @Suppress("UNCHECKED_CAST")
        checkIns = loaded[3] as List<DailyCheckIn>
        @Suppress("UNCHECKED_CAST")
        sessions = loaded[4] as List<FocusSessionRecord>
        todayMinutes = loaded[5] as Int
    }

    LaunchedEffect(Unit) { reload() }

    // Mirror active focus timer onto Timeline right wing in real time
    LaunchedEffect(timer) {
        FocusTimelineBridge.activeTimer = timer.takeIf { it.active }
    }

    fun startTimer(target: FocusLaunchTarget) {
        val mins = target.customMinutes ?: when (target.mode) {
            FocusTimerMode.SCOUT -> scoutMinutes
            else -> target.mode.defaultMinutes
        }
        pulse(heavy = true)
        fullscreenCollapsed = false
        timer = ActiveTimerState(
            running = true,
            paused = false,
            mode = target.mode,
            targetSeconds = if (target.mode.isCountUp) 0 else mins.coerceAtLeast(1) * 60,
            elapsedSeconds = 0,
            startedAtMillis = System.currentTimeMillis(),
            boundTitle = target.title.ifBlank { "自由专注" },
            boundNodeId = target.nodeId,
            boundCheckInId = target.checkInId,
            boundEventSeq = target.linkedEventSeq
        )
    }

    // Consume external launch requests (e.g., from Timeline event card or Home Widget)
    LaunchedEffect(launchRequest) {
        if (launchRequest != null) {
            startTimer(launchRequest)
            onLaunchHandled()
        }
    }

    // Ticker loop while timer is running
    LaunchedEffect(timer.running) {
        while (timer.running) {
            delay(1_000L)
            val next = timer.copy(elapsedSeconds = timer.elapsedSeconds + 1)
            timer = next
            if (FocusTimerEngine.isTargetReached(next)) {
                pulse(heavy = true)
                timer = ActiveTimerState()
                pendingCompletion = PendingCompletion(
                    title = next.boundTitle,
                    mode = next.mode,
                    startedAtMillis = next.startedAtMillis,
                    elapsedMinutes = (next.elapsedSeconds / 60).coerceAtLeast(1),
                    nodeId = next.boundNodeId,
                    checkInId = next.boundCheckInId,
                    linkedEventSeq = next.boundEventSeq
                )
            }
        }
    }

    val selectedNode = remember(nodes, selectedNodeId) { nodes.firstOrNull { it.id == selectedNodeId } }
    val activeTimerNode = remember(nodes, timer.boundNodeId) {
        timer.boundNodeId?.let { id -> nodes.firstOrNull { it.id == id } }
    }
    val treeRows = remember(nodes, collapsedIds, hideCompleted) {
        FocusTimerEngine.buildTreeRows(nodes, collapsedIds, hideCompleted)
    }
    val bestStreak = remember(checkIns) { checkIns.maxOfOrNull { it.streakDays } ?: 0 }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(clearGroupedBackground())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Clear Editorial Header (tap title for quick guide)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .clickable { quickGuideOpen = true }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        "专注",
                        fontSize = 28.sp,
                        lineHeight = 33.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = "专注速查",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                }
            }
            if (onOpenStats != null) {
                Surface(
                    onClick = { pulse(); onOpenStats() },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                        Text("统计", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            if (onOpenMonitor != null) {
                Surface(
                    onClick = { pulse(); onOpenMonitor() },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                        Text("监控", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            if (subTab == FocusSubTab.CHAIN.name) {
                if (archivedChains.isNotEmpty()) {
                    Surface(
                        onClick = { archivedDialogOpen = true },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.height(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                            Text("归档(${archivedChains.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                Surface(
                    onClick = { pulse(); hideCompleted = !hideCompleted },
                    shape = RoundedCornerShape(16.dp),
                    color = if (hideCompleted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = if (hideCompleted) null else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                        Text(
                            if (hideCompleted) "已藏完成" else "藏完成",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hideCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            } else if (subTab == FocusSubTab.CHECKIN.name) {
                Surface(
                    onClick = { createCheckInOpen = true },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text("＋ 新打卡", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            } else if (subTab == FocusSubTab.LOG.name) {
                Surface(
                    onClick = { manualBackfillOpen = true },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.height(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text("＋ 补录", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            }
        }

        // 1:1 Clear Demo Hero Focus Clock Card (Topic Input + 4 Duration Chips + 54sp Clock + Sync Hint + Controls)
        ClearCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val effectiveTopic = when {
                    timer.active -> timer.boundTitle
                    focusTopicInput.isNotBlank() -> focusTopicInput
                    selectedNode != null -> selectedNode.title
                    else -> ""
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (timer.active) {
                        Text(
                            text = timer.boundTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        BasicTextField(
                            value = focusTopicInput,
                            onValueChange = { focusTopicInput = it },
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (focusTopicInput.isEmpty()) {
                                        Text(
                                            text = selectedNode?.title ?: "输入专注主题（如：高等数学 · 级数收敛证明）",
                                            fontSize = 13.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 4 Duration Chips matching Demo: 5分侦查 / 25分番茄 / 50分深度 / 正计时
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val presets = listOf(
                        5 to "5分侦查",
                        25 to "25分番茄",
                        50 to "50分深度",
                        0 to "正计时"
                    )
                    presets.forEach { (mins, label) ->
                        val active = if (timer.active) {
                            when (timer.mode) {
                                FocusTimerMode.STOPWATCH -> mins == 0
                                FocusTimerMode.POMODORO -> mins == 25
                                FocusTimerMode.DEEP -> mins == 50
                                FocusTimerMode.SCOUT -> (timer.targetSeconds / 60) == mins
                                FocusTimerMode.MANUAL -> false
                            }
                        } else {
                            focusPresetMins == mins
                        }
                        val bg by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                            animationSpec = tween(180),
                            label = "focus_preset_bg"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "focus_preset_fg"
                        )
                        Surface(
                            onClick = {
                                if (!timer.active) {
                                    pulse()
                                    focusPresetMins = mins
                                    if (mins == 5) {
                                        scoutMinutes = 5
                                        ErgonomicsPrefs.save(context, ergo.copy(defaultScoutMinutes = 5))
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = bg,
                            modifier = Modifier.height(32.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // 54sp Bold Tabular Clock Digits matching Demo
                val displaySeconds = if (timer.active) {
                    if (timer.mode.isCountUp) timer.elapsedSeconds
                    else (timer.targetSeconds - timer.elapsedSeconds).coerceAtLeast(0)
                } else {
                    focusPresetMins * 60
                }
                val mm = displaySeconds / 60
                val ss = displaySeconds % 60
                Text(
                    text = String.format("%02d:%02d", mm, ss),
                    fontSize = 54.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp)
                )

                // Primary Action Row matching Demo
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!timer.active) {
                        val ctaInteraction = remember { MutableInteractionSource() }
                        val ctaPressed by ctaInteraction.collectIsPressedAsState()
                        val ctaScale by animateFloatAsState(
                            targetValue = if (ctaPressed) 0.97f else 1f,
                            animationSpec = spring(stiffness = 500f),
                            label = "focus_hero_cta_scale"
                        )
                        val primaryLabel = when (focusPresetMins) {
                            0 -> "开始正计时"
                            else -> "专注 $focusPresetMins 分钟"
                        }
                        Button(
                            onClick = {
                                val title = effectiveTopic.ifBlank {
                                    when (focusPresetMins) {
                                        0 -> "自由正计时"
                                        25 -> "25 分钟番茄"
                                        else -> "专注 $focusPresetMins 分钟"
                                    }
                                }
                                val target = when (focusPresetMins) {
                                    0 -> FocusLaunchTarget(
                                        title = title,
                                        nodeId = selectedNode?.id,
                                        linkedEventSeq = selectedNode?.linkedEventSeq,
                                        mode = FocusTimerMode.STOPWATCH
                                    )
                                    25 -> FocusLaunchTarget(
                                        title = title,
                                        nodeId = selectedNode?.id,
                                        linkedEventSeq = selectedNode?.linkedEventSeq,
                                        mode = FocusTimerMode.POMODORO
                                    )
                                    else -> FocusLaunchTarget(
                                        title = title,
                                        nodeId = selectedNode?.id,
                                        linkedEventSeq = selectedNode?.linkedEventSeq,
                                        mode = FocusTimerMode.SCOUT,
                                        customMinutes = focusPresetMins
                                    )
                                }
                                startTimer(target)
                            },
                            interactionSource = ctaInteraction,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .widthIn(min = 168.dp)
                                .height(42.dp)
                                .graphicsLayer { scaleX = ctaScale; scaleY = ctaScale }
                        ) {
                            Text(primaryLabel, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = {
                                pulse()
                                val nextRunning = !timer.running
                                timer = timer.copy(running = nextRunning, paused = !nextRunning)
                                if (nextRunning) fullscreenCollapsed = false
                            },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text(if (timer.paused) "继续" else "暂停", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (timer.paused) {
                            FilledTonalButton(
                                onClick = { fullscreenCollapsed = false },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("全屏", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                pulse(heavy = true)
                                val mins = (timer.elapsedSeconds / 60).coerceAtLeast(1)
                                pendingCompletion = PendingCompletion(
                                    title = timer.boundTitle,
                                    mode = timer.mode,
                                    startedAtMillis = timer.startedAtMillis,
                                    elapsedMinutes = mins,
                                    nodeId = timer.boundNodeId,
                                    checkInId = timer.boundCheckInId,
                                    linkedEventSeq = timer.boundEventSeq
                                )
                                timer = ActiveTimerState()
                            },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("结束并记录", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                pulse()
                                timer = ActiveTimerState()
                                onShowUndoNotice("已结束本次计时（未记入时长）", null)
                            },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("取消", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Compact 1-line summary meta (今日已专注 / 最长连胜)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "今日已专注 ${todayMinutes} 分钟",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            )
            Text(
                "最长连胜 ${bestStreak} 天",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE8970C),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            )
        }

        // Consecutive same-topic gentle switch nudge (2+ sessions & >= 45m on same subject)
        val consecutiveTopicNudge = remember(sessions) {
            if (sessions.size < 2) null else {
                val head = sessions.first().title.trim()
                if (head.isBlank()) null else {
                    val streak = sessions.takeWhile { it.title.trim().equals(head, ignoreCase = true) }
                    val mins = streak.sumOf { it.durationMinutes }
                    if (streak.size >= 2 && mins >= 45) head to mins else null
                }
            }
        }
        if (consecutiveTopicNudge != null && nudgeDismissedTopic != consecutiveTopicNudge.first && !timer.active) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "已连续专注「${consecutiveTopicNudge.first}」${consecutiveTopicNudge.second} 分钟，建议切科或起身休息 5 分钟。",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { nudgeDismissedTopic = consecutiveTopicNudge.first },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("知道了") }
                }
            }
        }

        // Clear Apple-style segmented switcher
        ClearSegmentedBar(
            items = FocusSubTab.entries,
            selected = FocusSubTab.entries.firstOrNull { it.name == subTab } ?: FocusSubTab.CHAIN,
            labelOf = { it.label },
            onSelect = { tab -> pulse(); subTab = tab.name },
            modifier = Modifier.padding(vertical = 6.dp)
        )

        // Main Scrollable Content
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (subTab) {
                FocusSubTab.CHAIN.name -> {
                    FocusChainPane(
                        chain = activeChain,
                        allNodes = nodes,
                        rows = treeRows,
                        chainViewMode = chainViewMode,
                        onChainViewModeChange = { chainViewMode = it },
                        selectedNodeId = selectedNodeId,
                        collapsedIds = collapsedIds,
                        onCreateChain = { createChainOpen = true },
                        onEditChain = { renameChainOpen = true },
                        onDeleteChain = { deleteChainOpen = true },
                        onArchiveChain = { status ->
                            val current = activeChain ?: return@FocusChainPane
                            pulse(heavy = true)
                            scope.launch {
                                withContext(Dispatchers.IO) { store.archiveChain(current.id, status) }
                                selectedNodeId = null
                                reload()
                                onDataChanged()
                                onShowUndoNotice("专注链「${current.title}」已归档", null)
                            }
                        },
                        onAddRootNode = { addRootNodeOpen = true },
                        onSelectNode = { id ->
                            pulse()
                            selectedNodeId = if (selectedNodeId == id) null else id
                        },
                        onToggleCollapse = { id ->
                            collapsedIds = if (id in collapsedIds) collapsedIds - id else collapsedIds + id
                        },
                        onToggleNodeDone = { node ->
                            pulse()
                            val nextDone = !node.completed
                            scope.launch {
                                withContext(Dispatchers.IO) { store.setNodeCompleted(node.id, nextDone) }
                                reload()
                                onDataChanged()
                                onShowUndoNotice(
                                    if (nextDone) "已完成「${node.title}」" else "已恢复「${node.title}」"
                                ) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.setNodeCompleted(node.id, !nextDone) }
                                        reload()
                                        onDataChanged()
                                    }
                                }
                            }
                        },
                        onAddChild = { parent -> addNodeParent = parent },
                        onAddStep = { node -> addStepNode = node },
                        onToggleStep = { node, step ->
                            pulse()
                            scope.launch {
                                val updated = withContext(Dispatchers.IO) { store.toggleStep(node.id, step.id) }
                                reload()
                                if (updated != null && updated.allStepsDone && !updated.completed) {
                                    onShowUndoNotice(
                                        "「${updated.title}」步骤已全勾，点右侧直接完结节点"
                                    ) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                store.setNodeCompleted(updated.id, true)
                                            }
                                            reload()
                                            onDataChanged()
                                        }
                                    }
                                }
                            }
                        },
                        onQuickScout = { node ->
                            startTimer(
                                FocusLaunchTarget(
                                    title = node.title,
                                    nodeId = node.id,
                                    linkedEventSeq = node.linkedEventSeq,
                                    mode = FocusTimerMode.SCOUT,
                                    customMinutes = scoutMinutes
                                )
                            )
                        },
                        onJumpEvent = onJumpToEvent,
                        onDeleteNode = { node ->
                            pulse(heavy = true)
                            scope.launch {
                                withContext(Dispatchers.IO) { store.deleteNodeSubtree(node.id) }
                                if (selectedNodeId == node.id) selectedNodeId = null
                                reload()
                                onDataChanged()
                            }
                        }
                    )
                }

                FocusSubTab.CHECKIN.name -> {
                    DailyCheckInPane(
                        checkIns = checkIns,
                        onAddMinutes = { item, delta ->
                            pulse()
                            val today = LocalDate.now(zone)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    store.adjustCheckInMinutes(item.id, today, delta)
                                }
                                reload()
                                onDataChanged()
                                onShowUndoNotice(
                                    "「${item.title}」已记录 +${delta} 分钟"
                                ) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            store.adjustCheckInMinutes(item.id, today, -delta)
                                        }
                                        reload()
                                        onDataChanged()
                                    }
                                }
                            }
                        },
                        onStartFocusForCheckIn = { item ->
                            startTimer(
                                FocusLaunchTarget(
                                    title = item.title,
                                    checkInId = item.id,
                                    mode = FocusTimerMode.SCOUT,
                                    customMinutes = scoutMinutes
                                )
                            )
                        },
                        onCreateCheckIn = { createCheckInOpen = true },
                        onDeleteCheckIn = { item ->
                            scope.launch {
                                withContext(Dispatchers.IO) { store.deleteCheckIn(item.id) }
                                reload()
                                onDataChanged()
                            }
                        }
                    )
                }

                FocusSubTab.LOG.name -> {
                    FocusSessionLogPane(
                        sessions = sessions,
                        zone = zone,
                        onOpenBackfill = { manualBackfillOpen = true }
                    )
                }
            }
        }
    }

    // --- Immersive Fullscreen Focus Mode (auto-rotates with sensor, locked while running) ------
    if (timer.active && !fullscreenCollapsed) {
        FullscreenFocusDialog(
            timer = timer,
            activeChain = activeChain,
            nodes = nodes,
            onCollapseWhenPaused = {
                if (timer.paused) fullscreenCollapsed = true
            },
            onTogglePause = {
                pulse()
                timer = timer.copy(running = !timer.running, paused = timer.running)
            },
            onFinishNow = {
                pulse(heavy = true)
                val mins = (timer.elapsedSeconds / 60).coerceAtLeast(1)
                pendingCompletion = PendingCompletion(
                    title = timer.boundTitle,
                    mode = timer.mode,
                    startedAtMillis = timer.startedAtMillis,
                    elapsedMinutes = mins,
                    nodeId = timer.boundNodeId,
                    checkInId = timer.boundCheckInId,
                    linkedEventSeq = timer.boundEventSeq
                )
                timer = ActiveTimerState()
                fullscreenCollapsed = false
            },
            onCancel = {
                pulse()
                timer = ActiveTimerState()
                fullscreenCollapsed = false
                onShowUndoNotice("已结束本次计时（未记入时长）", null)
            }
        )
    }

    // --- Dialogs --------------------------------------------------------------------------------

    if (createChainOpen) {
        SimpleInputDialog(
            title = "新建专注链",
            label = "目标主题（例如：期末复习 / 毕业论文）",
            confirmLabel = "创建",
            onDismiss = { createChainOpen = false },
            onConfirm = { text ->
                createChainOpen = false
                scope.launch {
                    withContext(Dispatchers.IO) { store.createChain(text) }
                    selectedNodeId = null
                    reload()
                    onDataChanged()
                    onShowUndoNotice("已创建专注链「$text」", null)
                }
            }
        )
    }

    if (renameChainOpen && activeChain != null) {
        val current = activeChain!!
        var editTitle by remember(current.id) { mutableStateOf(current.title) }
        AlertDialog(
            onDismissRequest = { renameChainOpen = false },
            title = { Text("编辑专注链") },
            text = {
                OutlinedTextField(
                    value = editTitle,
                    onValueChange = { editTitle = it },
                    label = { Text("专注链名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editTitle.isNotBlank(),
                    onClick = {
                        val trimmed = editTitle.trim()
                        renameChainOpen = false
                        scope.launch {
                            withContext(Dispatchers.IO) { store.renameChain(current.id, trimmed) }
                            reload()
                            onDataChanged()
                            onShowUndoNotice("已更新专注链「$trimmed」", null)
                        }
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameChainOpen = false }) { Text("取消") }
            }
        )
    }

    if (deleteChainOpen && activeChain != null) {
        val current = activeChain!!
        AlertDialog(
            onDismissRequest = { deleteChainOpen = false },
            title = { Text("删除专注链？") },
            text = { Text("将永久删除「${current.title}」及其下全部任务节点与步骤，历史专注记录会保留。") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        deleteChainOpen = false
                        pulse(heavy = true)
                        scope.launch {
                            withContext(Dispatchers.IO) { store.deleteChain(current.id) }
                            selectedNodeId = null
                            reload()
                            onDataChanged()
                            onShowUndoNotice("已删除专注链「${current.title}」", null)
                        }
                    }
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteChainOpen = false }) { Text("取消") }
            }
        )
    }

    if (addRootNodeOpen || addNodeParent != null) {
        val parent = addNodeParent
        val chain = activeChain
        var title by remember { mutableStateOf("") }
        var linkedSeq by remember { mutableStateOf<Long?>(null) }
        val upcomingRecords = remember(timelineRecords) {
            timelineRecords.filter { "single" !in it.completedKeys }.take(8)
        }
        AlertDialog(
            onDismissRequest = { addRootNodeOpen = false; addNodeParent = null },
            title = { Text(if (parent == null) "添加主节点" else "为「${parent.title}」拆分子任务") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("任务名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (upcomingRecords.isNotEmpty()) {
                        Text(
                            "可选：绑定时间轴日程 / 作业",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            upcomingRecords.take(4).forEach { rec ->
                                FilterChip(
                                    selected = linkedSeq == rec.eventSeq,
                                    onClick = {
                                        linkedSeq = if (linkedSeq == rec.eventSeq) null else rec.eventSeq
                                        if (title.isBlank()) title = rec.title
                                    },
                                    label = { Text("${rec.displaySeq()} ${rec.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank() && chain != null,
                    onClick = {
                        val linkedTitle = upcomingRecords.firstOrNull { it.eventSeq == linkedSeq }?.title
                        val targetChain = chain!!
                        val targetParentId = parent?.id
                        val cleanTitle = title.trim()
                        addRootNodeOpen = false
                        addNodeParent = null
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    store.addNode(
                                        chainId = targetChain.id,
                                        parentId = targetParentId,
                                        title = cleanTitle,
                                        linkedEventSeq = linkedSeq,
                                        linkedEventTitle = linkedTitle
                                    )
                                }
                            }.onSuccess {
                                reload()
                                onDataChanged()
                            }.onFailure { err ->
                                onShowUndoNotice(err.message ?: "无法添加节点", null)
                            }
                        }
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { addRootNodeOpen = false; addNodeParent = null }) { Text("取消") }
            }
        )
    }

    addStepNode?.let { node ->
        SimpleInputDialog(
            title = "添加步骤 · ${node.title}",
            label = "具体可执行的一小步",
            confirmLabel = "加入步骤",
            onDismiss = { addStepNode = null },
            onConfirm = { text ->
                addStepNode = null
                scope.launch {
                    withContext(Dispatchers.IO) { store.addStep(node.id, text) }
                    reload()
                }
            }
        )
    }

    if (createCheckInOpen) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableIntStateOf(25) }
        AlertDialog(
            onDismissRequest = { createCheckInOpen = false },
            title = { Text("新建每日打卡项") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("习惯名称（例如：英语阅读 / 刷算法题）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("每日目标（按 5 分钟分格）：${target} 分钟", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 15, 25, 45, 60).forEach { m ->
                            FilterChip(
                                selected = target == m,
                                onClick = { target = m },
                                label = { Text("${m}m") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val clean = name.trim()
                        val mins = target
                        createCheckInOpen = false
                        scope.launch {
                            withContext(Dispatchers.IO) { store.createCheckIn(clean, mins) }
                            reload()
                            onDataChanged()
                        }
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { createCheckInOpen = false }) { Text("取消") }
            }
        )
    }

    pendingCompletion?.let { done ->
        var reflection by remember(done) { mutableStateOf("") }
        val boundNode = done.nodeId?.let { id -> nodes.firstOrNull { it.id == id } }
        AlertDialog(
            onDismissRequest = { pendingCompletion = null },
            title = { Text("完成 ${done.elapsedMinutes} 分钟 · ${done.mode.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("目标：${done.title}", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = reflection,
                        onValueChange = { if (it.length <= 200) reflection = it },
                        label = { Text("一句话回想（可选：刚刚卡在哪 / 下一步做什么）") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    if (done.mode == FocusTimerMode.SCOUT && boundNode != null) {
                        Text(
                            "侦查已完成！趁思路清晰，可直接为「${boundNode.title}」拆子或加步骤：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (boundNode.depth < FocusNode.MAX_DEPTH) {
                                OutlinedButton(onClick = { addNodeParent = boundNode }) {
                                    Text("+ 拆子任务")
                                }
                            }
                            OutlinedButton(onClick = { addStepNode = boundNode }) {
                                Text("+ 加步骤")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val note = reflection.trim()
                    pendingCompletion = null
                    scope.launch {
                        val session = FocusSessionRecord(
                            startedAtMillis = done.startedAtMillis,
                            endedAtMillis = System.currentTimeMillis(),
                            durationMinutes = done.elapsedMinutes,
                            mode = done.mode,
                            title = done.title,
                            nodeId = done.nodeId,
                            checkInId = done.checkInId,
                            linkedEventSeq = done.linkedEventSeq,
                            completed = true,
                            reflection = note
                        )
                        withContext(Dispatchers.IO) {
                            store.recordSession(session, zone)
                        }
                        onSessionRecorded(session)
                        reload()
                        onDataChanged()
                        onShowUndoNotice("已记录 ${done.elapsedMinutes} 分钟专注（已同步至时间轴）", null)
                    }
                }) { Text("保存记录") }
            }
        )
    }

    if (archivedDialogOpen) {
        var inspectedChain by remember { mutableStateOf<FocusChain?>(null) }
        var inspectedNodes by remember { mutableStateOf<List<FocusNode>>(emptyList()) }
        LaunchedEffect(inspectedChain?.id) {
            val c = inspectedChain
            inspectedNodes = if (c != null) withContext(Dispatchers.IO) { store.nodesForChain(c.id) } else emptyList()
        }
        AlertDialog(
            onDismissRequest = { archivedDialogOpen = false },
            title = { Text(inspectedChain?.let { "归档只读 · ${it.title}" } ?: "已归档专注链（${archivedChains.size}）") },
            text = {
                val selected = inspectedChain
                if (selected == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        archivedChains.take(12).forEach { c ->
                            Surface(
                                onClick = { inspectedChain = c },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(c.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(
                                        if (c.status == ChainStatus.COMPLETED) "已结链" else "已放弃",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (inspectedNodes.isEmpty()) {
                            Text("该归档链暂无节点。", style = MaterialTheme.typography.bodySmall)
                        } else {
                            inspectedNodes.forEach { n ->
                                val prefix = "  ".repeat(n.depth) + if (n.completed) "✓ " else "• "
                                Text(
                                    "$prefix${n.title}（${n.elapsedMinutes}m）",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (inspectedChain != null) {
                    TextButton(onClick = { inspectedChain = null }) { Text("返回列表") }
                } else {
                    TextButton(onClick = { archivedDialogOpen = false }) { Text("关闭") }
                }
            }
        )
    }

    if (manualBackfillOpen) {
        var title by remember { mutableStateOf(selectedNode?.title ?: "") }
        var minsText by remember { mutableStateOf("25") }
        var reflection by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { manualBackfillOpen = false },
            title = { Text("手动补录专注记录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("专注主题（如：英语阅读）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = minsText,
                        onValueChange = { minsText = it.filter(Char::isDigit) },
                        label = { Text("时长（分钟，1–360）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reflection,
                        onValueChange = { reflection = it },
                        label = { Text("一句话回想（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && (minsText.toIntOrNull() ?: 0) in 1..360,
                    onClick = {
                        val mins = (minsText.toIntOrNull() ?: 25).coerceIn(1, 360)
                        val now = System.currentTimeMillis()
                        val rec = FocusSessionRecord(
                            startedAtMillis = now - mins * 60_000L,
                            endedAtMillis = now,
                            durationMinutes = mins,
                            mode = FocusTimerMode.MANUAL,
                            title = title.trim(),
                            nodeId = selectedNode?.id,
                            linkedEventSeq = selectedNode?.linkedEventSeq,
                            completed = true,
                            reflection = reflection.trim()
                        )
                        scope.launch {
                            withContext(Dispatchers.IO) { store.recordSession(rec, zone) }
                            onSessionRecorded(rec)
                            manualBackfillOpen = false
                            reload()
                            onDataChanged()
                            onShowUndoNotice("已补录「${rec.title}」${mins} 分钟（已同步至时间轴）", null)
                        }
                    }
                ) { Text("保存补录") }
            },
            dismissButton = {
                TextButton(onClick = { manualBackfillOpen = false }) { Text("取消") }
            }
        )
    }

    if (quickGuideOpen) {
        AlertDialog(
            onDismissRequest = { quickGuideOpen = false },
            title = { Text("专注人机工效速查") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("1. 低门槛 5 分钟侦查：不想开工时先点底部「5分侦查」，无惩罚、不中断连胜，完成后一键拆子任务或加步骤。")
                    Text("2. 4 层专注链：大目标逐层拆解到可执行叶子步骤，计时中可直接勾选步骤。")
                    Text("3. 每日打卡：每 5 分钟亮一格，支持 +5m 轻量推进和 4 秒撤销。")
                    Text("4. 时间轴联动：在时间轴或日历事件卡片中，可直接一键发起专注并与事件绑定。")
                }
            },
            confirmButton = {
                TextButton(onClick = { quickGuideOpen = false }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun ActiveTimerCard(
    timer: ActiveTimerState,
    boundNode: FocusNode?,
    onTogglePause: () -> Unit,
    onFinishEarly: () -> Unit,
    onCancel: () -> Unit,
    onToggleStep: (nodeId: String, stepId: String) -> Unit,
    onAddStep: (FocusNode) -> Unit
) {
    val displayed = FocusTimerEngine.displayedSeconds(timer)
    val progress = FocusTimerEngine.progressFraction(timer)
    val ringTrack = MaterialTheme.colorScheme.surfaceVariant
    val ringActive = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${timer.mode.label} · ${if (timer.paused) "已暂停" else "进行中"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    timer.boundTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Centered geometric circular progress halo around single-line tabular clock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(156.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 7.dp.toPx()
                        drawArc(
                            color = ringTrack,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringActive,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        FocusTimerEngine.formatClock(displayed),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 36.sp,
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            // Inline step checklist during focus!
            if (boundNode != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    boundNode.steps.take(5).forEach { step ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleStep(boundNode.id, step.id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = step.done,
                                onCheckedChange = { onToggleStep(boundNode.id, step.id) },
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                step.title,
                                style = MaterialTheme.typography.bodySmall,
                                textDecoration = if (step.done) TextDecoration.LineThrough else null
                            )
                        }
                    }
                    TextButton(
                        onClick = { onAddStep(boundNode) },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("计时中随手加一步", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(if (timer.paused) Icons.Default.PlayArrow else Icons.Default.Pause, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (timer.paused) "继续" else "暂停")
                }
                OutlinedButton(
                    onClick = onFinishEarly,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Check, null)
                    Spacer(Modifier.width(4.dp))
                    Text("结束并记录")
                }
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
            ) {
                Text("取消本次", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun FocusChainPane(
    chain: FocusChain?,
    allNodes: List<FocusNode>,
    rows: List<TreeDisplayRow>,
    chainViewMode: String,
    onChainViewModeChange: (String) -> Unit,
    selectedNodeId: String?,
    collapsedIds: Set<String>,
    onCreateChain: () -> Unit,
    onEditChain: () -> Unit,
    onDeleteChain: () -> Unit,
    onArchiveChain: (ChainStatus) -> Unit,
    onAddRootNode: () -> Unit,
    onSelectNode: (String) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onToggleNodeDone: (FocusNode) -> Unit,
    onAddChild: (FocusNode) -> Unit,
    onAddStep: (FocusNode) -> Unit,
    onToggleStep: (FocusNode, FocusStep) -> Unit,
    onQuickScout: (FocusNode) -> Unit,
    onJumpEvent: (Long) -> Unit,
    onDeleteNode: (FocusNode) -> Unit
) {
    if (chain == null) {
        Box(Modifier.fillMaxSize().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            ClearCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.04f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AccountTree,
                            null,
                            modifier = Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        "还没有活跃的专注链",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "把复杂目标拆成 4 层树状任务与微步骤，配合 5 分钟侦查轻松开工。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Button(
                        onClick = onCreateChain,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("创建第一条专注链", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item(key = "chain_header") {
            ClearCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "当前专注链",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                chain.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onEditChain, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "编辑专注链", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDeleteChain, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "删除专注链",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { onChainViewModeChange("MAP") },
                            shape = RoundedCornerShape(12.dp),
                            color = if (chainViewMode == "MAP") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    "专注链",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (chainViewMode == "MAP") MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            onClick = { onChainViewModeChange("LIST") },
                            shape = RoundedCornerShape(12.dp),
                            color = if (chainViewMode == "LIST") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    "清单",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (chainViewMode == "LIST") MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        FilledTonalButton(
                            onClick = onAddRootNode,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) { Text("+ 主节点", fontSize = 11.5.sp) }
                        OutlinedButton(
                            onClick = onCreateChain,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) { Text("+ 新建链", fontSize = 11.5.sp) }
                    }
                }
            }
        }

        if (chainViewMode == "MAP") {
            item(key = "chain_graph") {
                FocusChainGraphCard(
                    chain = chain,
                    allNodes = allNodes,
                    selectedNodeId = selectedNodeId,
                    onSelectNode = { id ->
                        if (id != null) onSelectNode(id) else if (selectedNodeId != null) onSelectNode(selectedNodeId)
                    },
                    onStartFocus = onQuickScout,
                    onAddRootNode = onAddRootNode,
                    onAddChild = onAddChild,
                    onToggleDone = onToggleNodeDone,
                    onDeleteNode = onDeleteNode
                )
            }
        } else if (rows.isEmpty()) {
            item(key = "chain_empty") {
                OutlinedButton(
                    onClick = onAddRootNode,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("添加第一个主任务节点")
                }
            }
        } else {
            items(rows, key = { it.node.id }) { row ->
                val node = row.node
                val selected = node.id == selectedNodeId
                val indent = (node.depth * 14).dp
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = indent)
                        .clickable { onSelectNode(node.id) }
                ) {
                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (row.hasChildren) {
                                IconButton(
                                    onClick = { onToggleCollapse(node.id) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        if (node.id in collapsedIds) Icons.Default.ChevronRight
                                        else Icons.Default.ExpandMore,
                                        contentDescription = "展开/折叠"
                                    )
                                }
                            }
                            Checkbox(
                                checked = node.completed,
                                onCheckedChange = { onToggleNodeDone(node) },
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    node.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (node.completed) TextDecoration.LineThrough else null,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (node.elapsedMinutes > 0) {
                                        Text(
                                            "已专注 ${node.elapsedMinutes}m",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (row.hasChildren) {
                                        Text(
                                            "子任务 ${row.completedChildCount}/${row.childCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (node.linkedEventSeq != null) {
                                        Text(
                                            "🔗 ${TemporalRecord.formatSeq(node.linkedEventSeq)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.clickable { onJumpEvent(node.linkedEventSeq) }
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onQuickScout(node) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.PlayCircleFilled, "侦查专注",
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }

                        // Inline leaf checklist steps
                        if (node.steps.isNotEmpty()) {
                            Column(
                                Modifier.padding(start = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                node.steps.forEach { step ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onToggleStep(node, step) }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (step.done) Icons.Default.CheckBox
                                            else Icons.Default.CheckBoxOutlineBlank,
                                            null,
                                            modifier = Modifier.size(18.dp),
                                            tint = if (step.done) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            step.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            textDecoration = if (step.done) TextDecoration.LineThrough else null
                                        )
                                    }
                                }
                            }
                        }

                        // Progressive disclosure: action buttons appear cleanly when node is selected
                        AnimatedVisibility(visible = selected) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (node.depth < FocusNode.MAX_DEPTH) {
                                    AssistChip(
                                        onClick = { onAddChild(node) },
                                        label = { Text("+ 子任务") }
                                    )
                                }
                                AssistChip(
                                    onClick = { onAddStep(node) },
                                    label = { Text("+ 步骤") }
                                )
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = { onDeleteNode(node) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, "删除节点",
                                        tint = MaterialTheme.colorScheme.error)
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
private fun DailyCheckInPane(
    checkIns: List<DailyCheckIn>,
    onAddMinutes: (DailyCheckIn, Int) -> Unit,
    onStartFocusForCheckIn: (DailyCheckIn) -> Unit,
    onCreateCheckIn: () -> Unit,
    onDeleteCheckIn: (DailyCheckIn) -> Unit
) {
    if (checkIns.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(Icons.Default.LocalFireDepartment, null,
                    modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Text("还没有每日打卡项", style = MaterialTheme.typography.titleMedium)
                Text(
                    "按每 5 分钟拆分的进度格，哪怕今天只做 5 分钟也能看见积累。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onCreateCheckIn) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("创建打卡项")
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        items(checkIns, key = { it.id }) { item ->
            val segments = FocusTimerEngine.segmentCount(item.targetMinutes)
            val filled = FocusTimerEngine.filledSegments(item.todayMinutes, item.targetMinutes)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text(
                                "今日 ${item.todayMinutes} / ${item.targetMinutes} 分钟",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.completedToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                "🔥 ${item.streakDays} 天",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(onClick = { onDeleteCheckIn(item) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.DeleteOutline, "删除打卡", modifier = Modifier.size(18.dp))
                        }
                    }

                    // 5-minute segmented progress bar
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        repeat(segments) { idx ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (idx < filled) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                            )
                        }
                    }

                    // 7-day dot matrix + ergonomic +5m & focus buttons
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("近7日", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            item.last7Days.forEach { hit ->
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hit) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .border(
                                            0.5.dp,
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                            CircleShape
                                        )
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(
                                onClick = { onAddMinutes(item, 5) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) { Text("+5分", fontSize = 13.sp) }
                            OutlinedButton(
                                onClick = { onStartFocusForCheckIn(item) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) { Text("计时", fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusSessionLogPane(
    sessions: List<FocusSessionRecord>,
    zone: ZoneId,
    onOpenBackfill: () -> Unit = {}
) {
    val fmt = remember { DateTimeFormatter.ofPattern("M/d HH:mm") }
    if (sessions.isEmpty()) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "完成一次专注后，这里会记录你的时长与一句话回想。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onOpenBackfill) { Text("手动补录一条记录") }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        items(sessions, key = { it.id }) { s ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(s.title, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium)
                        Text("${s.durationMinutes} 分钟 · ${s.mode.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        Instant.ofEpochMilli(s.endedAtMillis).atZone(zone).format(fmt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (s.reflection.isNotBlank()) {
                        Text(
                            "回想：${s.reflection}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) }
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
