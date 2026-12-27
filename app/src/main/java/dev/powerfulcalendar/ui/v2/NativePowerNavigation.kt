package dev.powerfulcalendar.ui.v2

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.powerfocus.ergonomics.ErgonomicsPrefs
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavModuleSlot
import dev.powerfocus.ergonomics.NavVisibility
import kotlin.math.roundToInt

private data class LiquidTabSpec<T>(
    val key: T,
    val label: String,
    val moduleId: NavModuleId
)

/**
 * Clear Liquid Glass floating bottom tab bar with iOS-grade physics:
 * - Single continuous sliding glass indicator capsule (spring 0.72 / 420)
 * - Horizontal scrubbing drag with jelly morph (scaleX 1.08, scaleY 0.93) + haptic boundary ticks
 * - Press scale feedback (0.94f) + icon spring bounce (1.0 -> 1.15 -> 1.0) on selection
 */
@Composable
internal fun NativePowerNavigation(selected: VisualTab?, onSelect: (VisualTab) -> Unit) {
    val tabs = remember {
        listOf(
            LiquidTabSpec(VisualTab.TIMELINE, "时间轴", NavModuleId.TIMELINE),
            LiquidTabSpec(VisualTab.FOCUS, "专注", NavModuleId.FOCUS),
            LiquidTabSpec(VisualTab.LEDGER, "记账", NavModuleId.LEDGER),
            LiquidTabSpec(VisualTab.AI, "AI 助手", NavModuleId.AI),
            LiquidTabSpec(VisualTab.TOOLS, "设置", NavModuleId.TOOLS)
        )
    }
    LiquidGlassTabBar(
        tabs = tabs,
        selectedKey = selected,
        onSelect = onSelect
    )
}

/**
 * Ergonomic customizable bottom navigation bar driven by [NavModuleSlot] visibility & ordering.
 */
@Composable
internal fun CustomizablePowerNavigation(
    slots: List<NavModuleSlot>,
    selectedModule: NavModuleId?,
    onSelectModule: (NavModuleId) -> Unit
) {
    val barItems = remember(slots) {
        slots.filter { it.visibility == NavVisibility.BAR }
            .map { LiquidTabSpec(it.id, it.id.label, it.id) }
    }
    LiquidGlassTabBar(
        tabs = barItems,
        selectedKey = selectedModule,
        onSelect = onSelectModule
    )
}

@Composable
private fun <T> LiquidGlassTabBar(
    tabs: List<LiquidTabSpec<T>>,
    selectedKey: T?,
    onSelect: (T) -> Unit
) {
    if (tabs.isEmpty()) return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reduceMotion = LocalGlassEffects.current.reduceMotion
    val hapticsEnabled = remember(context) { ErgonomicsPrefs.load(context).hapticsEnabled }
    val selectedIndex = tabs.indexOfFirst { it.key == selectedKey }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragHoverIndex by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    var anyPressed by remember { mutableStateOf(false) }

    val latestTabs by rememberUpdatedState(tabs)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelectedIdx by rememberUpdatedState(selectedIndex)

    val pillScaleX by animateFloatAsState(
        targetValue = when {
            reduceMotion -> 1f
            isDragging -> 1.08f
            anyPressed -> 0.94f
            else -> 1f
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "pill_sx"
    )
    val pillScaleY by animateFloatAsState(
        targetValue = when {
            reduceMotion -> 1f
            isDragging -> 0.93f
            anyPressed -> 0.94f
            else -> 1f
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "pill_sy"
    )

    val activeFill = if (isDark) Color(0x2BFFFFFF) else Color(0xA3FFFFFF)
    val topRim = if (isDark) Color(0x5CFFFFFF) else Color(0xFAFFFFFF)
    val bottomRim = if (isDark) Color(0x1C000000) else Color(0x160F1C40)

    var lastValidIndex by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    if (selectedIndex >= 0) {
        lastValidIndex = selectedIndex
    }

    // Curved-screen & gesture-bar safe margins: generous horizontal inset (18dp) + elevated bottom (14dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 14.dp)
    ) {
        ClearGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            shape = RoundedCornerShape(31.dp),
            shadowElevation = 10.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val tabWidthDp = maxWidth / tabs.size
                val tabWidthPx = with(density) { tabWidthDp.toPx() }.coerceAtLeast(1f)
                val maxOffsetPx = tabWidthPx * (tabs.size - 1).coerceAtLeast(0)

                val animatedOffsetDp by animateDpAsState(
                    targetValue = tabWidthDp * lastValidIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
                    animationSpec = if (reduceMotion) snap()
                    else spring(dampingRatio = 0.72f, stiffness = 420f),
                    label = "tab_slide"
                )

                val scrubModifier = Modifier.pointerInput(tabs.size, tabWidthPx, hapticsEnabled) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            val baseIdx = latestSelectedIdx.coerceIn(0, (latestTabs.size - 1).coerceAtLeast(0))
                            val startIdx = (start.x / tabWidthPx).toInt().coerceIn(0, latestTabs.lastIndex)
                            dragHoverIndex = startIdx
                            dragOffsetPx = (baseIdx * tabWidthPx).coerceIn(0f, maxOffsetPx)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, maxOffsetPx)
                            val hover = ((dragOffsetPx + tabWidthPx * 0.5f) / tabWidthPx)
                                .toInt().coerceIn(0, latestTabs.lastIndex)
                            if (hover != dragHoverIndex) {
                                dragHoverIndex = hover
                                if (hapticsEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        },
                        onDragEnd = {
                            val targetIdx = ((dragOffsetPx + tabWidthPx * 0.5f) / tabWidthPx)
                                .toInt().coerceIn(0, latestTabs.lastIndex)
                            isDragging = false
                            if (targetIdx != latestSelectedIdx) {
                                latestOnSelect(latestTabs[targetIdx].key)
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                        }
                    )
                }

                Box(Modifier.fillMaxSize().then(scrubModifier)) {
                    // Single continuous sliding liquid glass indicator capsule
                    if (selectedIndex >= 0 || isDragging) {
                        val indicatorModifier = if (isDragging) {
                            Modifier.offset { IntOffset(dragOffsetPx.roundToInt(), 0) }
                        } else {
                            Modifier.offset(x = animatedOffsetDp)
                        }
                        Surface(
                            modifier = indicatorModifier
                                .width(tabWidthDp)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    scaleX = pillScaleX
                                    scaleY = pillScaleY
                                },
                            shape = RoundedCornerShape(26.dp),
                            color = activeFill,
                            border = BorderStroke(
                                0.8.dp,
                                Brush.verticalGradient(listOf(topRim, Color.Transparent, bottomRim))
                            ),
                            shadowElevation = if (isDragging) 3.dp else 1.dp
                        ) {}
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { idx, spec ->
                            val isSelected = if (isDragging) idx == dragHoverIndex else spec.key == selectedKey
                            val interactionSource = remember { MutableInteractionSource() }
                            val pressed by interactionSource.collectIsPressedAsState()
                            LaunchedEffect(pressed) {
                                if (pressed && isSelected) anyPressed = true
                                else if (!pressed) anyPressed = false
                            }

                            val itemScale by animateFloatAsState(
                                targetValue = if (!reduceMotion && pressed) 0.94f else 1f,
                                animationSpec = if (reduceMotion) snap() else spring(stiffness = 500f),
                                label = "item_press"
                            )
                            val iconBounce = remember { Animatable(1f) }
                            LaunchedEffect(isSelected) {
                                if (isSelected && !reduceMotion && !isDragging) {
                                    iconBounce.snapTo(0.92f)
                                    iconBounce.animateTo(
                                        targetValue = 1.15f,
                                        animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f)
                                    )
                                    iconBounce.animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
                                    )
                                } else {
                                    iconBounce.snapTo(1f)
                                }
                            }
                            val contentColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = if (reduceMotion) snap() else tween(180),
                                label = "tab_fg"
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(26.dp))
                                    .graphicsLayer {
                                        scaleX = itemScale
                                        scaleY = itemScale
                                    }
                                    .semantics { this.selected = spec.key == selectedKey }
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        role = Role.Tab
                                    ) {
                                        if (hapticsEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelect(spec.key)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = iconBounce.value
                                            scaleY = iconBounce.value
                                        }
                                    ) {
                                        ModuleNavIcon(spec.moduleId, contentColor)
                                    }
                                    Text(
                                        text = spec.label,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = contentColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun ModuleNavIcon(mod: NavModuleId, tint: Color) {
    when (mod) {
        NavModuleId.TIMELINE -> Icon(Icons.Default.Timeline, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.FOCUS -> Icon(Icons.Default.Bolt, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.LEDGER -> Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.STATS -> Icon(Icons.Default.Insights, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.MONITOR -> Icon(Icons.Default.Shield, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.MEMO -> Icon(Icons.Default.Checklist, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.AI -> Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        NavModuleId.TOOLS -> {
            if (skinPainter(SkinSlot.SETTINGS_ICON) != null)
                SkinImage(SkinSlot.SETTINGS_ICON, Modifier.size(21.dp))
            else Icon(Icons.Default.Settings, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        }
    }
}
