package dev.powerfulcalendar.ui.v2

import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.powerfulcalendar.core.*
import dev.powerfocus.theme.Handedness
import dev.powerfocus.theme.PowerFocusThemeController
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
internal val TIMELINE_ZOOM_PRESETS_HOURS = listOf(6.0, 8.0, 12.0, 24.0)

internal fun stepZoomOutHours(currentHours: Double): Double =
    TIMELINE_ZOOM_PRESETS_HOURS.firstOrNull { it > currentHours + 0.05 }
        ?: TIMELINE_ZOOM_PRESETS_HOURS.last()

internal fun stepZoomInHours(currentHours: Double): Double =
    TIMELINE_ZOOM_PRESETS_HOURS.lastOrNull { it < currentHours - 0.05 }
        ?: TIMELINE_ZOOM_PRESETS_HOURS.first()

internal fun isCourseRecord(record: TemporalRecord): Boolean =
    record.source == "course" || record.source.startsWith("course:")

internal fun isFocusRecord(record: TemporalRecord): Boolean =
    record.source == "focus" || record.source.startsWith("focus:")

/**
 * Three unmistakable geometric shapes for the three temporal primitives:
 * 1. ALARM (start-only, left): smooth capsule/pill anchored below its start instant.
 * 2. EVENT (start..end period, right — incl. courses & focus): structured vertical interval block.
 * 3. DDL (end-only, left): pointed flag-chevron ribbon anchored above its cutoff instant.
 */
internal val AlarmPillShape = RoundedCornerShape(
    topStart = 18.dp,
    bottomStart = 18.dp,
    topEnd = 5.dp,
    bottomEnd = 18.dp
)

internal val EventIntervalShape = RoundedCornerShape(6.dp)

internal val DeadlineFlagShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val tip = (h * 0.30f).coerceAtMost(w * 0.22f)
    val notch = (h * 0.18f).coerceAtMost(w * 0.14f)
    moveTo(0f, 0f)
    lineTo(w - tip, 0f)
    lineTo(w, h * 0.5f)
    lineTo(w - tip, h)
    lineTo(0f, h)
    lineTo(notch, h * 0.5f)
    close()
}

private class ViewportGestureState {
    var active: Boolean = false
    var suppressClickAfterDrag: Boolean = false
}

private data class MeasuredTimelineTitle(
    val candidate: TimelineTitleCandidate,
    val layout: TextLayoutResult,
    val drawWidthPx: Int,
    val offset: IntOffset,
    val testTag: String,
    val sourceRecord: TemporalRecord,
    val sourceKey: String,
    val anchorMillis: Long
)

internal fun Modifier.timeAxisResetSemantics(onReset: () -> Unit): Modifier = semantics {
    contentDescription = "双击当前时间刻度尺返回24小时视图"
    onClick(label = "复位为24小时视图") {
        onReset()
        true
    }
}

internal fun findUnblockedLabelTopLeft(
    preferred: Offset,
    labelSize: Size,
    canvasSize: Size,
    obstacles: List<Rect>,
    stepPx: Float,
    gapPx: Float
): Offset {
    fun fits(point: Offset): Boolean {
        if (point.x < 0f || point.y < 0f ||
            point.x + labelSize.width > canvasSize.width ||
            point.y + labelSize.height > canvasSize.height
        ) return false
        return obstacles.none { obstacle ->
            point.x < obstacle.right + gapPx && point.x + labelSize.width > obstacle.left - gapPx &&
                point.y < obstacle.bottom + gapPx && point.y + labelSize.height > obstacle.top - gapPx
        }
    }

    if (fits(preferred) || stepPx <= 0f) return preferred
    val directions = listOf(
        Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, -1f), Offset(0f, 1f),
        Offset(1f, -1f), Offset(1f, 1f), Offset(-1f, -1f), Offset(-1f, 1f)
    )
    val maxSteps = ceil(maxOf(canvasSize.width, canvasSize.height) / stepPx).toInt()
    for (step in 1..maxSteps) {
        val distance = step * stepPx
        for (direction in directions) {
            val candidate = preferred + direction * distance
            if (fits(candidate)) return candidate
        }
    }
    return preferred
}
private val DAY_FORMAT = DateTimeFormatter.ofPattern("M月d日 EEE", java.util.Locale.SIMPLIFIED_CHINESE)
private val HERO_DAY_FORMAT = DateTimeFormatter.ofPattern("M月d日", java.util.Locale.SIMPLIFIED_CHINESE)
private val HERO_SUB_FORMAT = DateTimeFormatter.ofPattern("yyyy年 EEEE", java.util.Locale.SIMPLIFIED_CHINESE)

/** Every UI projection retains its formal owner; moving a repeating slot is never a series edit. */
@Composable
fun TimelineScreen(
    records: List<TemporalRecord>, camera: TimelineCoordinate.Camera, nowMillis: Long, zone: ZoneId,
    pendingCount: Int, aiLocked: Boolean, onCameraChange: (TimelineCoordinate.Camera) -> Unit,
    onOpenEvent: (TemporalRecord) -> Unit, onMoveEvent: (TemporalRecord, Long) -> Unit,
    onCreate: (TemporalKind, Long) -> Unit, onToday: () -> Unit, onOpenDeck: () -> Unit,
    onOpenTools: () -> Unit, onOpenMonth: () -> Unit = {},
    onOpenMemo: () -> Unit = {}, memoCount: Int = 0,
    titlesOutside: Boolean = false, onTitlesOutsideChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier, blockedReminders: Int = 0,
    onOpenOccurrence: (TemporalRecord, String?) -> Unit = { record, _ -> onOpenEvent(record) },
    onImportCourse: () -> Unit = {},
    onJumpNow: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val effects = LocalGlassEffects.current
    val motion = glassMotion()
    val latestCamera by rememberUpdatedState(camera)
    var inertia by remember { mutableStateOf<Job?>(null) }
    var inspected by remember { mutableStateOf<TemporalRecord?>(null) }
    val owners = remember(records) { records.associateBy { it.eventSeq } }
    val day = Instant.ofEpochMilli(camera.anchorMillis).atZone(zone).toLocalDate()
    val projection = remember(records, day, zone) {
        // Cache an overscan window independently from pixel scroll. Repeating slots and one-off
        // overrides/exceptions share the same read-only occurrence projection.
        val from = day.minusDays(8).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(9).atStartOfDay(zone).toInstant().toEpochMilli()
        records.filter { !it.recurrence.isRepeating }.mapNotNull(::singleDisplayOccurrence) +
            displayOccurrences(records.filter { it.recurrence.isRepeating }, from, to)
    }
    val slotKeys = remember(projection) {
        java.util.IdentityHashMap<TemporalRecord, String>().apply {
            projection.forEach { put(it.record, it.key) }
        }
    }
    val occurrenceKeys = remember(projection) {
        java.util.IdentityHashMap<TemporalRecord, String>().apply {
            projection.forEach { put(it.record, it.occurrenceKey) }
        }
    }
    val gestureState = remember { ViewportGestureState() }
    fun open(record: TemporalRecord) {
        if (gestureState.active || gestureState.suppressClickAfterDrag) return
        inertia?.cancel()
        val owner = owners[record.eventSeq] ?: record
        val occurrenceKey = occurrenceKeys[record]?.takeIf { owner.recurrence.isRepeating }
        if (aiLocked) inspected = record else onOpenOccurrence(owner, occurrenceKey)
    }
    fun changeCamera(updated: TimelineCoordinate.Camera) { inertia?.cancel(); onCameraChange(updated) }
    fun jumpToNow() {
        inertia?.cancel()
        if (onJumpNow != null) onJumpNow()
        else onCameraChange(latestCamera.copy(anchorMillis = nowMillis))
    }

    Column(modifier.fillMaxSize().background(axisBackground()).skinBackdrop(SkinSlot.TIMELINE_BACKGROUND)) {
        // Clear Liquid Glass editorial date header + floating pill toolbar (今日 · 日历 · 待办 · ＋)
        var createMenu by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    day.format(HERO_DAY_FORMAT),
                    fontSize = 28.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    day.format(HERO_SUB_FORMAT),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            ClearGlassSurface(
                shape = RoundedCornerShape(22.dp),
                shadowElevation = 5.dp
            ) {
                Row(
                    Modifier.height(44.dp).padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    TextButton(
                        onClick = { inertia?.cancel(); onToday() },
                        modifier = Modifier.height(36.dp).semantics { contentDescription = "今日 · 复位为全天" },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp)
                    ) {
                        Text(
                            "今日",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    TextButton(
                        onClick = { inertia?.cancel(); onOpenMonth() },
                        modifier = Modifier.height(36.dp).testTag("timeline-open-calendar")
                            .semantics { contentDescription = "日历" },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp)
                    ) {
                        Text(
                            "日历",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    val totalTodo = pendingCount + memoCount
                    TextButton(
                        onClick = {
                            inertia?.cancel()
                            if (pendingCount > 0) onOpenDeck() else onOpenMemo()
                        },
                        modifier = Modifier.height(36.dp).testTag("timeline-open-todo")
                            .semantics { contentDescription = "待办 $totalTodo" },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (aiLocked) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                "待办",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (totalTodo > 0) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                        .padding(horizontal = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (totalTodo > 99) "99+" else totalTodo.toString(),
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { createMenu = true },
                            enabled = !aiLocked,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                "新建事件",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(expanded = createMenu, onDismissRequest = { createMenu = false }) {
                            val menuLabels = mapOf(
                                TemporalKind.ALARM to "闹钟（仅开始 · 左侧）",
                                TemporalKind.ACTIVITY to "事件（起止时段 · 右侧）",
                                TemporalKind.DEADLINE to "DDL（仅截止 · 左侧）",
                                TemporalKind.MEMO to "待办（无时刻事项）"
                            )
                            TemporalKind.entries.forEach { kind ->
                                DropdownMenuItem(text = { Text(menuLabels[kind] ?: kind.label) }, onClick = {
                                    createMenu = false
                                    onCreate(kind, TimelineCoordinate.snap(camera.anchorMillis, camera.hours, zone))
                                })
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("导入课表（ICS/Word/Excel/图片）") },
                                leadingIcon = { Icon(Icons.Default.School, null, Modifier.size(18.dp)) },
                                onClick = {
                                    createMenu = false
                                    onImportCourse()
                                }
                            )
                        }
                    }
                }
            }
        }
        // Clear sub-bar: restrained left caption + 3 outlined pill zoom buttons (− / ＋ / 12h)
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (aiLocked) "AI 处理中" else "时间轴",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(Modifier.weight(1f))
            val hoursLabel = if (camera.hours % 1.0 == 0.0) {
                "${camera.hours.toInt()}h"
            } else {
                String.format(java.util.Locale.US, "%.1fh", camera.hours)
            }
            val pillBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = { changeCamera(camera.copy(hours = stepZoomOutHours(camera.hours))) },
                    enabled = camera.hours < TIMELINE_ZOOM_PRESETS_HOURS.last() - 0.05,
                    shape = RoundedCornerShape(17.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = pillBorder,
                    modifier = Modifier.height(34.dp).widthIn(min = 38.dp)
                        .semantics { contentDescription = "缩小，显示更长时间" }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                            "−",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (camera.hours < TIMELINE_ZOOM_PRESETS_HOURS.last() - 0.05)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        )
                    }
                }
                Surface(
                    onClick = { changeCamera(camera.copy(hours = stepZoomInHours(camera.hours))) },
                    enabled = camera.hours > TIMELINE_ZOOM_PRESETS_HOURS.first() + 0.05,
                    shape = RoundedCornerShape(17.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = pillBorder,
                    modifier = Modifier.height(34.dp).widthIn(min = 38.dp)
                        .semantics { contentDescription = "放大，显示更短时间" }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                            "＋",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (camera.hours > TIMELINE_ZOOM_PRESETS_HOURS.first() + 0.05)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        )
                    }
                }
                Surface(
                    onClick = {
                        val nextHours = if (camera.hours >= 23.5) 12.0 else 24.0
                        changeCamera(camera.copy(hours = nextHours))
                    },
                    shape = RoundedCornerShape(17.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = pillBorder,
                    modifier = Modifier.height(34.dp).widthIn(min = 48.dp)
                        .semantics { stateDescription = "时间轴缩放 ${camera.hours} 小时" }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            hoursLabel,
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        if (blockedReminders > 0) Surface(onClick = onOpenTools, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            shape = GlassShapes.chip, color = MaterialTheme.colorScheme.errorContainer) {
            Row(Modifier.heightIn(min = 48.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ErrorOutline, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text("$blockedReminders 项提醒受阻 · 查看权限与状态", style = MaterialTheme.typography.bodyMedium)
            }
        }
        val halfSpan = (TimelineCoordinate.spanMillis(camera.hours) / 2).toLong()
        val visibleDates = projection.filter { entry ->
            val record = entry.record
            if (!record.isDateOnlyDeadline()) false else {
                val start = LocalDate.parse(record.deadlineDate).atStartOfDay(record.zone).toInstant().toEpochMilli()
                val end = LocalDate.parse(record.deadlineDate).plusDays(1).atStartOfDay(record.zone).toInstant().toEpochMilli()
                start < camera.anchorMillis + halfSpan && end > camera.anchorMillis - halfSpan
            }
        }
        if (records.any { it.isDateOnlyDeadline() }) Box(Modifier.fillMaxWidth().height(64.dp * LocalDensity.current.fontScale), contentAlignment = Alignment.Center) {
        if (visibleDates.isEmpty()) Text("可见日期内没有日期级截止", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(visibleDates, key = { it.key }) { entry ->
                Surface(onClick = { open(entry.record) }, shape = GlassShapes.chip, color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Flag, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Column(Modifier.widthIn(max = 240.dp)) {
                            Text(entry.record.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            Text("${entry.record.deadlineDate} · 截止，无具体时刻", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(0.dp))) {
            val density = LocalDensity.current
            val height = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            val width = with(density) { viewportWidth.toPx() }
            val heightNow by rememberUpdatedState(height)
            val unlocked by rememberUpdatedState(!aiLocked)
            // All true overlapping events get independent lanes. Excess columns scroll sideways;
            // event boxes are never compressed into 8dp stripes or replaced by an overflow band.
            // Left wing: ALARM (start-only) & DEADLINE/DDL (end-only).
            // Right wing: ACTIVITY / Events (start..end period), including Courses and Focus sessions.
            // MEMO is date-only and does not occupy a minute-scale lane.
            val layout = remember(projection) {
                val projected = projection.map { it.record }
                    .filterNot { it.kind == TemporalKind.MEMO }
                TimelineLayout.layout(projected)
            }
            val axisAreaWidth = viewportWidth.coerceAtLeast(120.dp)
            val axisCenterXDp = axisAreaWidth / 2
            val axisCenterXPx = with(density) { axisCenterXDp.toPx() }
            val textMeasurer = rememberTextMeasurer()
            val nowBadgeObstacles = mutableListOf<Rect>()
            var dragKey by remember { mutableStateOf<String?>(null) }
            var dragTarget by remember { mutableStateOf<Long?>(null) }
            var dragTravel by remember { mutableFloatStateOf(0f) }
            val cameraChange by rememberUpdatedState(onCameraChange)

            Box(Modifier.fillMaxSize().testTag("timeline-viewport")
                .pointerInput(Unit) {
                    // Consume pointer-up in Initial pass when a viewport vertical pan or pinch was active
                    // so dragging starting on an event card never accidentally triggers its onClick.
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (gestureState.active && ev.changes.none { it.pressed }) {
                                ev.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                timelineGestures(gestureState, { latestCamera }, { heightNow }, { inertia?.cancel() }, { cameraChange(it) },
                    { velocity, releasedCamera ->
                    inertia?.cancel()
                    inertia = scope.launch {
                        var cam = releasedCamera
                        var speed = velocity
                        var last = withFrameNanos { it }
                        while (abs(speed) > 24f) {
                            val frame = withFrameNanos { it }
                            val dt = ((frame - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            last = frame
                            cam = cam.copy(anchorMillis = cam.anchorMillis - (speed * dt * TimelineCoordinate.spanMillis(cam.hours) / heightNow).toLong())
                            cameraChange(cam)
                            speed *= exp(-4.2f * dt)
                        }
                    }
                })
            }.semantics {
                contentDescription = "中央时间轴，左侧闹钟与DDL，右侧事件（含课表与专注）"
                customActions = listOf(
                    CustomAccessibilityAction("向后浏览半屏") { changeCamera(camera.copy(anchorMillis = camera.anchorMillis + halfSpan)); true },
                    CustomAccessibilityAction("向前浏览半屏") { changeCamera(camera.copy(anchorMillis = camera.anchorMillis - halfSpan)); true }
                )
            }) {
                TimelineCanvas(camera.anchorMillis, camera.hours, height, width, nowMillis, zone, centerXPx = axisCenterXPx)

                val gutter = 20.dp
                val wingMargin = 10.dp
                val leftSide = (axisAreaWidth / 2 - gutter - wingMargin).coerceAtLeast(24.dp)
                val rightSide = (axisAreaWidth / 2 - gutter - wingMargin).coerceAtLeast(24.dp)
                // Keep each wing's scroll independent of the vertical time camera.
                // Left starts nearest the centre (scroll at end); right starts at scroll zero.
                for (side in AxisSide.entries) {
                    key(side) {
                        val sideWidth = if (side == AxisSide.LEFT) leftSide else rightSide
                        val lanes = (layout.items.filter { it.side == side }
                            .maxOfOrNull { it.lane + 1 } ?: 1)
                        // Each wing keeps stable lane widths wide enough for >= 8 CJK chars across 2 lines
                        // and scrolls independently when overlapping lanes exceed the wing width.
                        val spacing = 4.dp
                        val laneWidth = when (lanes) {
                            1 -> sideWidth
                            2 -> ((sideWidth - spacing) / 2f).coerceAtLeast(78.dp)
                            else -> minOf(108.dp, sideWidth).coerceAtLeast(100.dp)
                        }
                        val contentWidth = maxOf(sideWidth, (laneWidth + spacing) * lanes - spacing)
                        val wingX = if (side == AxisSide.LEFT)
                            axisCenterXDp - gutter - sideWidth
                            else axisCenterXDp + gutter
                        val horizontalState = rememberScrollState(
                            if (side == AxisSide.LEFT) Int.MAX_VALUE else 0
                        )
                        Box(
                            Modifier.offset(x = wingX).width(sideWidth).fillMaxHeight()
                                .clipToBounds()
                                .horizontalScroll(horizontalState)
                                .testTag(if (side == AxisSide.LEFT)
                                    "timeline-left-lanes" else "timeline-right-lanes")
                        ) {
                            Box(Modifier.width(contentWidth).fillMaxHeight()) {
                    val titleCandidates = mutableListOf<MeasuredTimelineTitle>()
                    layout.items.filter { it.side == side }.forEach { item ->
                    val y = TimelineCoordinate.yOf(item.anchorMillis, camera.anchorMillis, height, camera.hours)
                    val endY = TimelineCoordinate.yOf(item.record.spanEndMillis() ?: item.anchorMillis, camera.anchorMillis, height, camera.hours)
                    if (endY < -80 || y > height + 80) return@forEach
                    val key = slotKeys[item.record] ?: "${item.record.eventSeq}:${item.anchorMillis}"
                    // Activities use real start/end projected onto the same ruler.
                    // Never inflate a short interval to fit typography or the touch target.
                    val activitySpan = if (item.record.kind == TemporalKind.ACTIVITY) {
                        ActivityGeometry.visible(item.anchorMillis,
                            item.record.endMillis ?: item.anchorMillis,
                            camera.anchorMillis, height, camera.hours)
                    } else null
                    if (item.record.kind == TemporalKind.ACTIVITY && activitySpan == null) return@forEach
                    val cardHeight = with(density) {
                        (activitySpan?.heightPx ?: 0f).toDp()
                    }
                    // The time axis stays fixed while only the event wing scrolls.
                    val x = if (side == AxisSide.LEFT)
                        contentWidth - (laneWidth + spacing) * (item.lane + 1) + spacing
                        else (laneWidth + spacing) * item.lane
                    val point = item.record.kind != TemporalKind.ACTIVITY
                    val pointHeight = 56.dp
                    // A sub-pixel Activity keeps its exact visual height below; retain a
                    // separate 1dp interaction surface so rounding cannot erase its click target.
                    val isFocusCard = isFocusRecord(item.record)
                    val visualCardHeight = if (!point && isFocusCard) maxOf(cardHeight, 26.dp) else cardHeight
                    val hitHeight = if (point) pointHeight else maxOf(visualCardHeight, 1.dp)
                    val topPx = if (item.record.kind == TemporalKind.DEADLINE) {
                        y - with(density) { pointHeight.toPx() }
                    } else if (item.record.kind == TemporalKind.ALARM) y else activitySpan!!.topPx
                    val cardLeftPx = with(density) {
                        (wingX.roundToPx() + x.roundToPx() - horizontalState.value).toFloat()
                    }
                    val cardWidthPx = with(density) { laneWidth.roundToPx().toFloat() }
                    val cardHeightPx = with(density) {
                        if (point) pointHeight.toPx() else visualCardHeight.toPx()
                    }
                    val showTitleInsideBox = !point && (visualCardHeight >= 40.dp || isFocusCard)
                    // Point events (ALARM & DEADLINE) render their time + 2-line title cleanly INSIDE
                    // their dedicated capsule / pointed-flag shapes (1:1 with Clear Demo).
                    // Only ultra-short right-wing activities use the outside title pipeline.
                    if (!point && activitySpan != null && !showTitleInsideBox) {
                        val baseStyle = LocalTextStyle.current.copy(
                            fontSize = 12.5.sp, lineHeight = 15.sp, color = kindColor(item.record.kind)
                        )
                        val laneWidthPx = with(density) { laneWidth.roundToPx() }
                        val startPadding = 3.dp
                        val endPadding = 3.dp
                        val startPaddingPx = with(density) { startPadding.roundToPx() }
                        val endPaddingPx = with(density) { endPadding.roundToPx() }
                        val availablePx = laneWidthPx - startPaddingPx - endPaddingPx
                        val measuredTitle = run {
                            if (availablePx <= 0 || startPaddingPx >= laneWidthPx) return@run null
                            val titleText = if (point) {
                                Instant.ofEpochMilli(item.anchorMillis).atZone(zone)
                                    .format(CLOCK_FORMAT) + " \u00b7 " + item.record.title
                            } else item.record.title
                            val measuredText = measureTimelineTitleText(
                                textMeasurer, titleText, baseStyle, availablePx, maxLines = 2
                            ) ?: return@run null
                            val textLayout = measuredText.layout
                            val drawWidthPx = measuredText.drawWidthPx
                            val insetPx = with(density) { 2.dp.toPx() }
                            // Left ALARM markers put the line at y and its outside
                            // label immediately BELOW that line. Using the 56dp hit-box
                            // top for all point kinds displaced the left wing upward.
                            // DEADLINE has its line at y and label immediately ABOVE it.
                            // Leave the approved right ACTIVITY placement untouched.
                            val titleTopPx = when (item.record.kind) {
                                TemporalKind.ALARM -> y + insetPx
                                TemporalKind.DEADLINE -> y - textLayout.size.height - insetPx
                                else -> topPx - textLayout.size.height - insetPx
                            }
                            val titleX = x + startPadding
                            val localLeftPx = with(density) { titleX.roundToPx() }
                            val localTopPx = with(density) { titleTopPx.toDp().roundToPx() }
                            val wingLeftPx = with(density) { wingX.roundToPx() }
                            val sideWidthPx = with(density) { sideWidth.roundToPx() }
                            val screenLeft = wingLeftPx + localLeftPx - horizontalState.value
                            val unclipped = Rect(
                                left = screenLeft.toFloat(),
                                top = localTopPx.toFloat(),
                                right = (screenLeft + drawWidthPx).toFloat(),
                                bottom = (localTopPx + textLayout.size.height).toFloat()
                            )
                            val screenRect = unclipped.intersect(
                                Rect(wingLeftPx.toFloat(), 0f,
                                    (wingLeftPx + sideWidthPx).toFloat(), height)
                            )
                            if (screenRect.width <= 0f || screenRect.height <= 0f) return@run null
                            val stableId = "${item.record.eventSeq}:$key"
                            MeasuredTimelineTitle(
                                candidate = TimelineTitleCandidate(
                                    stableId = stableId,
                                    eventSeq = item.record.eventSeq,
                                    regionId = "${item.side.name}:${item.lane}",
                                    screenRect = screenRect
                                ),
                                layout = textLayout,
                                drawWidthPx = drawWidthPx,
                                offset = IntOffset(localLeftPx, localTopPx),
                                testTag = "timeline-title-${item.record.eventSeq}-" +
                                    stableId.hashCode().toUInt().toString(16),
                                sourceRecord = item.record,
                                sourceKey = key,
                                anchorMillis = item.anchorMillis
                            )
                        }
                        if (measuredTitle != null) titleCandidates += measuredTitle
                    }
                    nowBadgeObstacles += Rect(
                        left = cardLeftPx,
                        top = topPx,
                        right = cardLeftPx + cardWidthPx,
                        bottom = topPx + cardHeightPx
                    )
                    key(key) {
                        Surface(
                            onClick = { if (dragKey == null) open(item.record) },
                            modifier = Modifier.offset(x, with(density) { topPx.toDp() }).width(laneWidth)
                                .testTag("timeline-event-${item.record.eventSeq}-" +
                                    key.hashCode().toUInt().toString(16))
                                .height(hitHeight)
                                .pointerInput(key, item.record.revision, item.anchorMillis, aiLocked) {
                                    if (!unlocked) return@pointerInput
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { inertia?.cancel(); dragKey = key; dragTarget = item.anchorMillis; dragTravel = 0f },
                                        onDrag = { change, amount ->
                                            change.consume(); dragTravel += amount.y
                                            dragTarget = TimelineCoordinate.snap(item.anchorMillis + (dragTravel * TimelineCoordinate.spanMillis(latestCamera.hours) / heightNow).toLong(), latestCamera.hours, zone)
                                        },
                                        onDragEnd = {
                                            val target = dragTarget
                                            dragKey = null; dragTarget = null
                                            if (target != null && target != item.anchorMillis) onMoveEvent(owners[item.record.eventSeq] ?: item.record, target)
                                        }, onDragCancel = { dragKey = null; dragTarget = null })
                                }
                                .semantics { contentDescription = "${item.record.kind.label}，${item.record.title}，${TemporalText.summarize(item.record)}，${item.record.displaySeq()}" },
                            shape = RoundedCornerShape(0.dp),
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            border = null
                        ) {
                            if (point) {
                                AxisPointMarker(item.record, item.anchorMillis, zone)
                            } else {
                            val isCourse = isCourseRecord(item.record)
                            val isFocus = isFocusRecord(item.record)
                            val accentColor = when {
                                isCourse -> MaterialTheme.colorScheme.secondary
                                isFocus -> MaterialTheme.colorScheme.tertiary
                                else -> kindColor(item.record.kind)
                            }
                            val cardBgColor = when {
                                dragKey == key -> MaterialTheme.colorScheme.surfaceContainerHighest
                                isCourse -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
                                isFocus -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.86f)
                                else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                            }
                            val titleColor = when {
                                isCourse -> MaterialTheme.colorScheme.onSecondaryContainer
                                isFocus -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            val subTextColor = when {
                                isCourse -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                                isFocus -> MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val categoryTag = when {
                                isCourse -> "课表"
                                item.record.source == "focus:live" -> "专注中"
                                isFocus -> "专注"
                                else -> null
                            }
                            Box(Modifier.fillMaxSize()) {
                                Box(
                                    Modifier.align(Alignment.TopStart)
                                        .width(laneWidth)
                                        .height(visualCardHeight)
                                        .testTag("timeline-event-geometry-${item.record.eventSeq}-" +
                                            key.hashCode().toUInt().toString(16))
                                        .clip(EventIntervalShape)
                                        .background(cardBgColor)
                                        .border(
                                            1.dp,
                                            accentColor.copy(alpha = 0.78f),
                                            EventIntervalShape
                                        )
                                ) {
                                    Box(Modifier.align(Alignment.CenterStart).width(3.5.dp).fillMaxHeight()
                                        .background(accentColor))
                                    if (showTitleInsideBox && visualCardHeight < 42.dp) {
                                        Row(
                                            Modifier
                                                .fillMaxSize()
                                                .padding(start = 7.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (categoryTag != null) {
                                                Text(
                                                    categoryTag,
                                                    fontSize = 9.sp,
                                                    lineHeight = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = accentColor,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            Text(
                                                item.record.title,
                                                fontSize = 11.5.sp,
                                                lineHeight = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = titleColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else if (showTitleInsideBox) {
                                        Column(
                                            Modifier
                                                .fillMaxSize()
                                                .padding(start = 7.dp, end = 4.dp, top = 3.dp, bottom = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            if (cardHeight >= 56.dp || categoryTag != null) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    if (categoryTag != null) {
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = accentColor.copy(alpha = 0.14f)
                                                        ) {
                                                            Text(
                                                                categoryTag,
                                                                fontSize = 9.sp,
                                                                lineHeight = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = accentColor,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                    if (cardHeight >= 56.dp) {
                                                        Text(
                                                            Instant.ofEpochMilli(item.anchorMillis).atZone(zone).format(CLOCK_FORMAT),
                                                            fontSize = 10.sp,
                                                            lineHeight = 11.sp,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            color = subTextColor,
                                                            overflow = TextOverflow.Clip
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                item.record.title,
                                                fontSize = 12.sp,
                                                lineHeight = 14.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = titleColor,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.testTag(
                                                    "timeline-inside-title-${item.record.eventSeq}-${key.hashCode().toUInt().toString(16)}"
                                                )
                                            )
                                            if (isCourse && cardHeight >= 68.dp && item.record.location.isNotBlank()) {
                                                Text(
                                                    item.record.location,
                                                    fontSize = 9.5.sp,
                                                    lineHeight = 11.sp,
                                                    color = subTextColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (cardHeight >= 80.dp) {
                                            Text(
                                                Instant.ofEpochMilli(item.record.endMillis ?: item.anchorMillis)
                                                    .atZone(zone).format(CLOCK_FORMAT),
                                                Modifier.align(Alignment.BottomStart).padding(start = 7.dp, bottom = 2.dp),
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                color = subTextColor,
                                                overflow = TextOverflow.Clip
                                            )
                                        }
                                    } else if (cardHeight >= 24.dp) {
                                        Text(Instant.ofEpochMilli(item.anchorMillis).atZone(zone).format(CLOCK_FORMAT),
                                            Modifier.align(Alignment.TopStart).padding(start = 7.dp, top = 1.dp),
                                            fontSize = 10.sp, maxLines = 1, softWrap = false,
                                            color = subTextColor,
                                            overflow = TextOverflow.Clip)
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                    val titleFold = GreedyTitleFolding.fold(titleCandidates.map { it.candidate })
                    val visibleTitles = titleFold.visibleIds
                    titleCandidates.filter { it.candidate.stableId in visibleTitles }.forEach { title ->
                        nowBadgeObstacles += title.candidate.screenRect
                        Canvas(
                            Modifier.offset { title.offset }
                                .requiredSize(
                                    with(density) { title.drawWidthPx.toDp() },
                                    with(density) { title.layout.size.height.toDp() }
                                )
                                .clipToBounds()
                                .testTag(title.testTag)
                                .clickable(enabled = !aiLocked) {
                                    if (dragKey == null) open(title.sourceRecord)
                                }
                                .pointerInput(title.sourceKey, title.sourceRecord.revision,
                                    title.anchorMillis, aiLocked) {
                                    if (!unlocked) return@pointerInput
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            inertia?.cancel()
                                            dragKey = title.sourceKey
                                            dragTarget = title.anchorMillis
                                            dragTravel = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragTravel += amount.y
                                            dragTarget = TimelineCoordinate.snap(
                                                title.anchorMillis +
                                                    (dragTravel * TimelineCoordinate.spanMillis(latestCamera.hours) /
                                                        heightNow).toLong(),
                                                latestCamera.hours, zone)
                                        },
                                        onDragEnd = {
                                            val target = dragTarget
                                            dragKey = null
                                            dragTarget = null
                                            if (target != null && target != title.anchorMillis) {
                                                onMoveEvent(owners[title.sourceRecord.eventSeq] ?: title.sourceRecord, target)
                                            }
                                        },
                                        onDragCancel = { dragKey = null; dragTarget = null }
                                    )
                                }
                        ) {
                            drawText(title.layout, topLeft = Offset.Zero)
                        }
                    }
                            }
                        }
                    }
                }
                TimelineCanvas(camera.anchorMillis, camera.hours, height, width, nowMillis, zone,
                    nowOnly = true, eventObstacles = nowBadgeObstacles, centerXPx = axisCenterXPx)
                // Double-tap the *current-time ruler*, not anywhere on an event.
                val resetCameraToDay = {
                    inertia?.cancel()
                    cameraChange(latestCamera.copy(hours = 24.0))
                }
                Box(Modifier.offset(x = axisCenterXDp - 12.5.dp).width(25.dp).fillMaxHeight()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            resetCameraToDay()
                        })
                    }.timeAxisResetSemantics { resetCameraToDay() })
                dragTarget?.let { target ->
                    val y = TimelineCoordinate.yOf(target, camera.anchorMillis, height, camera.hours)
                    Surface(Modifier.align(Alignment.TopCenter).offset(y = with(density) { y.toDp() }), shape = GlassShapes.chip, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text("${Instant.ofEpochMilli(target).atZone(zone).format(CLOCK_FORMAT)} · 松开后确认草稿", Modifier.padding(10.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (records.isEmpty() && viewportHeight >= 480.dp && density.fontScale <= 1.3f) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 20.dp)
                            .zIndex(3f),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        shadowElevation = 2.dp
                    ) {
                        Text(
                            "还没有事件 · 点击右上角 ＋ 开始",
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Floating directional jump-to-now pill when current time is scrolled off-screen
                val nowYViewport = TimelineCoordinate.yOf(nowMillis, camera.anchorMillis, height, camera.hours)
                if (!aiLocked && (nowYViewport < 0f || nowYViewport > height)) {
                    val arrow = if (nowYViewport < 0f) "↑" else "↓"
                    Surface(
                        onClick = { jumpToNow() },
                        modifier = Modifier
                            .align(if (nowYViewport < 0f) Alignment.TopCenter else Alignment.BottomCenter)
                            .padding(
                                top = if (nowYViewport < 0f) 10.dp else 0.dp,
                                bottom = if (nowYViewport < 0f) 0.dp else 58.dp
                            )
                            .zIndex(6f)
                            .testTag("timeline-floating-now"),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 5.dp
                    ) {
                        Text(
                            "$arrow 回到当前",
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                // Clear floating glass quick-pan pill matching demo: 较早 | 回到当前 | 稍后
                if (!aiLocked) {
                    ClearGlassSurface(
                        shape = RoundedCornerShape(19.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .height(38.dp)
                            .zIndex(5f)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { changeCamera(camera.copy(anchorMillis = camera.anchorMillis - 3L * 3_600_000L)) },
                                modifier = Modifier.height(32.dp),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text("较早", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            }
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(14.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                            )
                            TextButton(
                                onClick = { jumpToNow() },
                                modifier = Modifier.height(32.dp).testTag("timeline-jump-now"),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                            ) {
                                Text("回到当前", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            }
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(14.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                            )
                            TextButton(
                                onClick = { changeCamera(camera.copy(anchorMillis = camera.anchorMillis + 3L * 3_600_000L)) },
                                modifier = Modifier.height(32.dp),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text("稍后", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

    }
    inspected?.let { record -> SkinAlertDialog(onDismissRequest = { inspected = null }, title = { Text(record.title) },
        text = { Column { Text(TemporalText.summarize(record)); Text(record.notes); Text("AI 正在处理卡组，暂时只可查看。") } },
        confirmButton = { TextButton(onClick = { inspected = null }) { Text("完成") } }) }

}

/**
 * Three distinct geometric shapes for the three temporal primitives:
 * - ALARM (start-only, left): capsule/pill shape anchored immediately BELOW its exact start-instant line.
 * - DEADLINE / DDL (end-only, left): pointed flag-chevron ribbon anchored immediately ABOVE its cutoff line.
 * - ACTIVITY / Event (start..end, right): structured vertical interval block, rendered in the viewport loop.
 */
@Composable
private fun AxisPointMarker(record: TemporalRecord, occurrenceMillis: Long, zone: ZoneId) {
    val color = kindColor(record.kind)
    val timeLabel = remember(occurrenceMillis, zone) {
        Instant.ofEpochMilli(occurrenceMillis).atZone(zone).format(CLOCK_FORMAT)
    }
    val boxFill = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
    val boxBorder = BorderStroke(1.2.dp, color.copy(alpha = 0.72f))
    Column(Modifier.fillMaxSize()) {
        if (record.kind == TemporalKind.DEADLINE) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("timeline-shape-deadline-${record.eventSeq}"),
                    shape = DeadlineFlagShape,
                    color = color.copy(alpha = 0.11f),
                    border = boxBorder
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(start = 11.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "DDL · $timeLabel",
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = color,
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                            )
                            if (skinPainter(SkinSlot.DEADLINE_MARKER) != null) {
                                SkinImage(SkinSlot.DEADLINE_MARKER, Modifier.size(12.dp))
                            } else {
                                Icon(
                                    Icons.Default.Flag,
                                    contentDescription = null,
                                    tint = color,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                        Text(
                            record.title,
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("timeline-inside-title-${record.eventSeq}")
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = color, thickness = LocalSkinVisual.current.pointLineDp.dp)
        if (record.kind == TemporalKind.ALARM) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("timeline-shape-alarm-${record.eventSeq}"),
                shape = AlarmPillShape,
                color = boxFill,
                border = boxBorder
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "闹钟 · $timeLabel",
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = color,
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                        )
                        if (skinPainter(SkinSlot.ALARM_MARKER) != null) {
                            SkinImage(SkinSlot.ALARM_MARKER, Modifier.size(12.dp))
                        } else {
                            Icon(
                                Icons.Default.Alarm,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                    Text(
                        record.title,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("timeline-inside-title-${record.eventSeq}")
                    )
                }
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.timelineGestures(
    gestureState: ViewportGestureState,
    camera: () -> TimelineCoordinate.Camera, height: () -> Float, onStart: () -> Unit,
    onCamera: (TimelineCoordinate.Camera) -> Unit,
    onFling: (Float, TimelineCoordinate.Camera) -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        gestureState.active = false
        gestureState.suppressClickAfterDrag = false
        onStart()
        var cam = camera()
        var previousY = down.position.y
        var count = 1
        var travelY = 0f
        var travelX = 0f
        var previousX = down.position.x
        var active = false
        var zoomed = false
        var ownedByChild = false
        var gestureCamera = cam
        var gestureStartY = previousY
        var initialDx = 0f
        var initialDy = 0f
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                event.changes.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, it.position) }
                if (active || zoomed) {
                    event.changes.forEach { it.consume() }
                    gestureState.suppressClickAfterDrag = true
                }
                gestureState.active = false
                break
            }
            // Two-finger zoom is a viewport gesture even if the first finger landed on
            // a clickable title or event. A single-finger child drag (horizontal scroll or
            // long-press reschedule) still owns its input once consumed.
            if (pressed.size >= 2) ownedByChild = false
            else if (event.changes.any { it.isConsumed }) { ownedByChild = true; continue }
            if (ownedByChild) continue
            val y = pressed.map { it.position.y }.average().toFloat()
            val x = pressed.map { it.position.x }.average().toFloat()
            if (pressed.size != count) {
                count = pressed.size; previousY = y; previousX = x
                if (count > 1) {
                    zoomed = true
                    gestureState.active = true
                    val a = pressed[0]; val b = pressed[1]
                    initialDx = a.position.x - b.position.x
                    initialDy = a.position.y - b.position.y
                    gestureCamera = cam
                    gestureStartY = y
                }
                tracker.resetTracking()
                continue
            }
            val panY = y - previousY
            val panX = x - previousX
            travelY += abs(panY)
            travelX += abs(panX)
            if (pressed.size >= 2) zoomed = true
            if (!active && !zoomed) {
                // Yield to horizontal wing scrolling when horizontal intent clearly dominates.
                if (travelX >= viewConfiguration.touchSlop && travelX > travelY * 1.2f) {
                    ownedByChild = true
                    previousY = y; previousX = x
                    continue
                }
                if (travelY < viewConfiguration.touchSlop) {
                    previousY = y; previousX = x
                    tracker.addPosition(pressed.first().uptimeMillis, pressed.first().position)
                    continue
                }
            }
            active = true
            gestureState.active = true
            if (pressed.size >= 2) {
                val a = pressed[0]; val b = pressed[1]
                val components = AxisPinch.decompose(
                    initialDx, initialDy,
                    a.position.x - b.position.x, a.position.y - b.position.y,
                    viewConfiguration.touchSlop
                )
                // Absolute gesture baseline: no frame-by-frame multiplying,
                // no sudden snapping to a different lane count.
                cam = transformedCamera(
                    gestureCamera, gestureStartY,
                    gestureStartY + AxisPinch.dampCentroidPan(y - gestureStartY),
                    components.y, height()
                )
            } else {
                cam = transformedCamera(cam, previousY, y, 1f, height())
            }
            if (cam != camera()) {
                onCamera(cam)
            }
            pressed.forEach { it.consume() }
            previousY = y
            previousX = x
            tracker.addPosition(pressed.first().uptimeMillis, pressed.first().position)
        }
        if (active && !zoomed && !ownedByChild) {
            val velocity = tracker.calculateVelocity().y
            if (abs(velocity) > 120f) onFling(velocity.coerceIn(-8000f, 8000f), cam)
        }
    }
}

@Composable
private fun TimelineCanvas(
    anchor: Long,
    hours: Double,
    heightPx: Float,
    widthPx: Float,
    nowMillis: Long,
    zone: ZoneId,
    nowOnly: Boolean = false,
    eventObstacles: List<Rect> = emptyList(),
    centerXPx: Float = widthPx / 2f
) {
    val palette = LocalAxisPalette.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val tickStyle = TextStyle(
        color = scheme.outline,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    )
    val dayStyle = TextStyle(
        color = scheme.onSurfaceVariant,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    )
    val centerX = centerXPx
    val spanMillis = TimelineCoordinate.spanMillis(hours)
    val from = anchor - spanMillis / 2
    val to = anchor + spanMillis / 2
    val tickMinutes = when {
        hours <= 0.75 -> 1L
        hours <= 2 -> 5L
        hours <= 4 -> 10L
        hours <= 6 -> 30L
        hours <= 12 -> 60L
        hours <= 26 -> 120L
        else -> 240L
    }
    val tickLabels = remember(from, to, tickMinutes, zone) {
        timelineTickLabels(from.toLong(), to.toLong(), tickMinutes, zone)
    }

    Canvas(Modifier.fillMaxSize()) {
        val nowY = TimelineCoordinate.yOf(nowMillis, anchor, heightPx, hours)
        val nowAvoidPx = 17.dp.toPx()

        if (!nowOnly) {
            // Subtle 1dp vertical central spine fading cleanly at top & bottom (Clear Design)
            val spineColor = scheme.onBackground.copy(alpha = 0.15f)
            drawLine(
                brush = Brush.verticalGradient(
                    0.0f to spineColor.copy(alpha = 0f),
                    0.10f to spineColor,
                    0.90f to spineColor,
                    1.0f to spineColor.copy(alpha = 0f)
                ),
                start = Offset(centerX, 0f),
                end = Offset(centerX, size.height),
                strokeWidth = 1.dp.toPx()
            )

            // Day separators follow local midnight, so DST days stay honest.
            val startDay = Instant.ofEpochMilli(from.toLong()).atZone(zone).toLocalDate()
            val endDay = Instant.ofEpochMilli(to.toLong()).atZone(zone).toLocalDate()
            var day = startDay
            var guard = 0
            while (!day.isAfter(endDay) && guard < 400) {
                val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val y = TimelineCoordinate.yOf(dayStart, anchor, heightPx, hours)
                if (y > -30f && y < size.height + 30f) {
                    drawLine(
                        color = scheme.outline.copy(alpha = 0.35f),
                        start = Offset(12.dp.toPx(), y),
                        end = Offset(size.width - 12.dp.toPx(), y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                    )
                    val measured = measurer.measure(day.format(DAY_FORMAT), dayStyle)
                    val tagLeft = 14.dp.toPx()
                    val tagTop = y + 4.dp.toPx()
                    drawRoundRect(
                        color = scheme.background,
                        topLeft = Offset(tagLeft - 4.dp.toPx(), tagTop - 1.dp.toPx()),
                        size = Size(measured.size.width + 8.dp.toPx(), measured.size.height + 2.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    drawText(measured, topLeft = Offset(tagLeft, tagTop))
                }
                day = day.plusDays(1)
                guard++
            }

            // Hour ticks: subtle horizontal gradient rule + crisp canvas-masked center label
            val ruleEdgeInset = 20.dp.toPx()
            val labelPadH = 6.dp.toPx()
            val labelPadV = 1.5.dp.toPx()
            val ruleColor = scheme.onBackground.copy(alpha = 0.085f)
            var lastTickLabelBottom = Float.NEGATIVE_INFINITY
            tickLabels.forEach { tick ->
                val y = TimelineCoordinate.yOf(tick.instantMillis, anchor, heightPx, hours)
                if (y > 14.dp.toPx() && y < size.height - 14.dp.toPx()) {
                    // Suppress hour label when too close to the red NOW pill so they never collide
                    if (nowY in -20f..(size.height + 20f) && abs(y - nowY) < nowAvoidPx) {
                        return@forEach
                    }
                    val measured = measurer.measure(tick.text, tickStyle)
                    val labelTop = y - measured.size.height / 2f
                    val labelBottom = y + measured.size.height / 2f
                    if (labelTop >= lastTickLabelBottom + 4.dp.toPx()) {
                        val labelHalfW = measured.size.width / 2f + labelPadH
                        // Left horizontal fading ruler line
                        if (centerX - labelHalfW > ruleEdgeInset) {
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, ruleColor, ruleColor),
                                    startX = ruleEdgeInset,
                                    endX = centerX - labelHalfW
                                ),
                                start = Offset(ruleEdgeInset, y),
                                end = Offset(centerX - labelHalfW, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        // Right horizontal fading ruler line
                        if (centerX + labelHalfW < size.width - ruleEdgeInset) {
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(ruleColor, ruleColor, Color.Transparent),
                                    startX = centerX + labelHalfW,
                                    endX = size.width - ruleEdgeInset
                                ),
                                start = Offset(centerX + labelHalfW, y),
                                end = Offset(size.width - ruleEdgeInset, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        // Opaque canvas mask cleanly breaks the central spine behind the tick text
                        drawRect(
                            color = scheme.background,
                            topLeft = Offset(centerX - labelHalfW, labelTop - labelPadV),
                            size = Size(labelHalfW * 2f, measured.size.height + labelPadV * 2f)
                        )
                        drawText(
                            measured,
                            topLeft = Offset(centerX - measured.size.width / 2f, labelTop)
                        )
                        lastTickLabelBottom = labelBottom
                    }
                }
            }
        }

        // NOW line at its true position: crisp red rule + solid red pill with white text (Clear Design)
        if (nowOnly && nowY in 0f..size.height) {
            val lineInset = 10.dp.toPx()
            drawLine(
                color = palette.nowLine,
                start = Offset(lineInset, nowY),
                end = Offset(size.width - lineInset, nowY),
                strokeWidth = 1.8.dp.toPx()
            )
            val text = "现在 " + Instant.ofEpochMilli(nowMillis).atZone(zone).format(CLOCK_FORMAT)
            val measured = measurer.measure(
                text,
                TextStyle(
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                )
            )
            val padH = 8.dp.toPx()
            val padV = 3.dp.toPx()
            val badgeSize = Size(measured.size.width + padH * 2f, measured.size.height + padV * 2f)
            val pillTopLeft = Offset(
                (centerX - badgeSize.width / 2f).coerceIn(4f, (size.width - badgeSize.width - 4f).coerceAtLeast(4f)),
                (nowY - badgeSize.height / 2f).coerceIn(2f, (size.height - badgeSize.height - 2f).coerceAtLeast(2f))
            )
            // Soft red halo behind the NOW pill
            drawRoundRect(
                color = palette.nowLine.copy(alpha = 0.22f),
                topLeft = pillTopLeft - Offset(2.dp.toPx(), 2.dp.toPx()),
                size = Size(badgeSize.width + 4.dp.toPx(), badgeSize.height + 4.dp.toPx()),
                cornerRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx())
            )
            drawRoundRect(
                color = palette.nowLine,
                topLeft = pillTopLeft,
                size = badgeSize,
                cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
            )
            drawText(
                measured,
                topLeft = pillTopLeft + Offset(padH, padV)
            )
        }
    }
}
