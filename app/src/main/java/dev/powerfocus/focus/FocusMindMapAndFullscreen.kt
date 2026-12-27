package dev.powerfocus.focus

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.powerfulcalendar.ui.v2.ClearCard

private data class ChainGraphNode(
    val id: String,
    val title: String,
    val elapsedMinutes: Int,
    val completed: Boolean,
    val isRoot: Boolean,
    val focusNode: FocusNode?,
    val children: List<ChainGraphNode>
)

private data class PositionedGraphNode(
    val node: ChainGraphNode,
    val xDp: Float,
    val yDp: Float,
    val wDp: Float
)

/**
 * 1:1 Apple Liquid Glass Bezier Focus Chain graph matching powerfocus-clear-demo.html:
 * - Compact 2-line glass node boxes (full title on line 1, duration on line 2, 3dp left status stripe)
 * - Smooth cubic Bezier connectors (green for completed branches, blue for active)
 * - Horizontal scroll + bottom selected-node action bar
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusChainGraphCard(
    chain: FocusChain,
    allNodes: List<FocusNode>,
    selectedNodeId: String?,
    onSelectNode: (String?) -> Unit,
    onStartFocus: (FocusNode) -> Unit,
    onAddRootNode: () -> Unit,
    onAddChild: (FocusNode) -> Unit,
    onToggleDone: (FocusNode) -> Unit,
    onDeleteNode: (FocusNode) -> Unit
) {
    val rootGraph = remember(chain, allNodes) {
        val byParent = allNodes.groupBy { it.parentId }
        fun build(n: FocusNode): ChainGraphNode = ChainGraphNode(
            id = n.id,
            title = n.title,
            elapsedMinutes = n.elapsedMinutes,
            completed = n.completed,
            isRoot = false,
            focusNode = n,
            children = byParent[n.id].orEmpty().map { build(it) }
        )
        val totalMins = allNodes.sumOf { it.elapsedMinutes }
        ChainGraphNode(
            id = "root:${chain.id}",
            title = chain.title,
            elapsedMinutes = totalMins,
            completed = false,
            isRoot = true,
            focusNode = null,
            children = byParent[null].orEmpty().map { build(it) }
        )
    }

    val rowHDp = 54f
    val colWDp = 166f
    val nodeHDp = 42f
    val layoutResult = remember(rootGraph) {
        val positions = mutableListOf<PositionedGraphNode>()
        val edges = mutableListOf<Pair<PositionedGraphNode, PositionedGraphNode>>()
        var leafCursor = 0

        fun place(n: ChainGraphNode, depth: Int): Float {
            val y = if (n.children.isEmpty()) {
                (leafCursor++ * rowHDp) + 10f
            } else {
                val ys = n.children.map { place(it, depth + 1) }
                (ys.first() + ys.last()) / 2f
            }
            val x = depth * colWDp + 8f
            val w = (n.title.length * 13f + 26f).coerceIn(104f, 158f)
            val pos = PositionedGraphNode(n, x, y, w)
            positions += pos
            n.children.forEach { child ->
                positions.firstOrNull { it.node.id == child.id }?.let { cp ->
                    edges += pos to cp
                }
            }
            return y
        }
        place(rootGraph, 0)
        val maxX = (positions.maxOfOrNull { it.xDp + it.wDp } ?: 180f) + 20f
        val maxY = maxOf(140f, leafCursor * rowHDp + 18f)
        Triple(positions, edges, maxX to maxY)
    }

    val (positions, edges, canvasSize) = layoutResult
    val accent = MaterialTheme.colorScheme.primary
    val success = Color(0xFF34C759)
    val density = LocalDensity.current

    ClearCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(canvasSize.first.dp)
                    .height(canvasSize.second.dp)
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    edges.forEach { (from, to) ->
                        val x1 = with(density) { (from.xDp + from.wDp).dp.toPx() }
                        val y1 = with(density) { (from.yDp + nodeHDp / 2f).dp.toPx() }
                        val x2 = with(density) { to.xDp.dp.toPx() }
                        val y2 = with(density) { (to.yDp + nodeHDp / 2f).dp.toPx() }
                        val cx = (x1 + x2) / 2f
                        val path = Path().apply {
                            moveTo(x1, y1)
                            cubicTo(cx, y1, cx, y2, x2, y2)
                        }
                        val lineColor = if (to.node.completed) success else accent
                        drawPath(
                            path = path,
                            color = lineColor.copy(alpha = 0.50f),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                positions.forEach { pos ->
                    val n = pos.node
                    val isSelected = if (n.isRoot) selectedNodeId == null else n.id == selectedNodeId
                    val stripeColor = when {
                        n.isRoot -> Color.White.copy(alpha = 0.85f)
                        n.completed -> success
                        else -> accent
                    }
                    val bgColor = when {
                        n.isRoot -> accent
                        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    }
                    val borderColor = when {
                        isSelected -> accent
                        n.isRoot -> Color.White.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    }
                    val titleColor = when {
                        n.isRoot -> Color.White
                        n.completed -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val subColor = if (n.isRoot) Color.White.copy(alpha = 0.82f)
                    else MaterialTheme.colorScheme.onSurfaceVariant

                    val timeTxt = when {
                        n.elapsedMinutes > 0 -> "已专注 ${n.elapsedMinutes} 分钟"
                        n.completed -> "已完成"
                        else -> "0 分钟"
                    }

                    Box(
                        modifier = Modifier
                            .offset(x = pos.xDp.dp, y = pos.yDp.dp)
                            .width(pos.wDp.dp)
                            .height(nodeHDp.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor)
                            .border(
                                width = if (isSelected) 1.5.dp else 0.9.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSelectNode(if (n.isRoot) null else n.id)
                            }
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(stripeColor)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 9.dp, end = 7.dp, top = 4.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = n.title,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = titleColor,
                                textDecoration = if (n.completed) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = timeTxt,
                                fontSize = 9.5.sp,
                                lineHeight = 11.5.sp,
                                color = subColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }

        // Selected-node quick action bar
        val selectedFocusNode = allNodes.firstOrNull { it.id == selectedNodeId }
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "已选：${selectedFocusNode?.title ?: chain.title}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                if (selectedFocusNode != null) {
                    Button(
                        onClick = { onStartFocus(selectedFocusNode) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) { Text("▶ 专注", fontSize = 11.5.sp) }
                    if (selectedFocusNode.depth < 3) {
                        FilledTonalButton(
                            onClick = { onAddChild(selectedFocusNode) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) { Text("＋ 拆分支", fontSize = 11.5.sp) }
                    }
                    OutlinedButton(
                        onClick = { onToggleDone(selectedFocusNode) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) { Text(if (selectedFocusNode.completed) "取消完成" else "✓ 完成", fontSize = 11.5.sp) }
                    OutlinedButton(
                        onClick = { onDeleteNode(selectedFocusNode) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("删除", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onAddRootNode,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) { Text("＋ 添加主分支", fontSize = 11.5.sp) }
                }
            }
        }
    }
}

/**
 * Immersive Fullscreen Focus Mode:
 * - Follows device gravity sensor automatically (ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR)
 *   without any manual orientation button in UI.
 * - For hierarchical Focus Chain tasks, displays the branch path (Root -> Parent -> [Current])
 *   with the active node highlighted and full untruncated wrapping title.
 * - Locked while running: "↓ 收起" is completely hidden and back press is blocked until paused or finished.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FullscreenFocusDialog(
    timer: ActiveTimerState,
    activeChain: FocusChain?,
    nodes: List<FocusNode>,
    onCollapseWhenPaused: () -> Unit,
    onTogglePause: () -> Unit,
    onFinishNow: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Enable sensor-based portrait/landscape auto-rotation while fullscreen focus is open
    DisposableEffect(context) {
        val activity = context.findHostActivity()
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        onDispose {
            activity?.requestedOrientation = prevOrientation
        }
    }

    val chainPath = remember(timer.boundNodeId, timer.boundTitle, activeChain, nodes) {
        val byId = nodes.associateBy { it.id }
        val targetNode = timer.boundNodeId?.let { byId[it] }
            ?: nodes.firstOrNull {
                timer.boundTitle.isNotBlank() &&
                    (it.title == timer.boundTitle || timer.boundTitle.contains(it.title))
            }
        if (targetNode != null) {
            val rev = mutableListOf<String>()
            var cur: FocusNode? = targetNode
            while (cur != null) {
                rev += cur.title
                cur = cur.parentId?.let { byId[it] }
            }
            if (activeChain != null) rev += activeChain.title
            rev.reversed()
        } else {
            listOf(timer.boundTitle.ifBlank { "自由专注" })
        }
    }

    val displaySeconds = if (timer.mode.isCountUp) timer.elapsedSeconds
    else (timer.targetSeconds - timer.elapsedSeconds).coerceAtLeast(0)
    val mm = displaySeconds / 60
    val ss = displaySeconds % 60
    val digitsText = String.format("%02d:%02d", mm, ss)

    Dialog(
        onDismissRequest = {
            if (!timer.running) onCollapseWhenPaused()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !timer.running,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF132242), Color(0xFF0A0C14)),
                        center = Offset(300f, 300f),
                        radius = 1200f
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = if (isLandscape) 40.dp else 24.dp, vertical = if (isLandscape) 16.dp else 28.dp)
        ) {
            // Top bar: collapse pill is ONLY rendered when paused (completely absent while running)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
            ) {
                if (timer.paused) {
                    Surface(
                        onClick = onCollapseWhenPaused,
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .height(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                            Text("↓ 收起", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .height(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            if (timer.running) "专注进行中" else "已暂停",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Center: Focus chain path with active node highlighted + giant tabular clock
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 10.dp else 16.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    chainPath.forEachIndexed { idx, label ->
                        val isActive = idx == chainPath.lastIndex
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = if (isActive) Color(0x4D0A84FF) else Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) Color(0xFF409CFF) else Color.White.copy(alpha = 0.18f)
                            )
                        ) {
                            Text(
                                text = label,
                                color = if (isActive) Color.White else Color.White.copy(alpha = 0.74f),
                                fontSize = if (isActive) 14.sp else 13.sp,
                                lineHeight = 19.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        if (!isActive) {
                            Text(
                                "→",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }

                Text(
                    text = digitsText,
                    fontSize = if (isLandscape) 110.sp else 84.sp,
                    lineHeight = if (isLandscape) 114.sp else 90.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-3).sp,
                    color = Color.White,
                    style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum")
                )
            }

            // Bottom controls
            Row(
                modifier = Modifier.align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                    modifier = Modifier
                        .widthIn(min = 116.dp)
                        .height(42.dp)
                ) {
                    Text(
                        if (timer.running) "暂停" else "继续",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Surface(
                    onClick = onFinishNow,
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier.height(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("结束并记录", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    onClick = onCancel,
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier.height(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text("取消", color = Color(0xFFFF6961), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
