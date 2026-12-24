package dev.powerfocus.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Compact quick-switcher dialog reachable directly from the Timeline without leaving context. */
@Composable
fun QuickSkinPickerDialog(
    onDismiss: () -> Unit,
    onSkinChanged: (String) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.padding(bottom = 14.dp)) {
                SkinGalleryCard(onSkinChanged = onSkinChanged)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = onDismiss) { Text("完成") }
                }
            }
        }
    }
}

/**
 * Interactive visual skin gallery & ergonomic appearance controls:
 *  - Horizontal scrollable 6-skin preview cards with 4-dot palette swatches
 *  - Instant Light / Dark / System mode switch
 *  - Ergonomic Text Scale (Compact / Standard / Large Eye-Care)
 *  - Single-hand Handedness toggle (Right / Left thumb ergonomics)
 */
@Composable
fun SkinGalleryCard(
    onSkinChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val activeSkinId = PowerFocusThemeController.curatedSkinId
    val appearance = PowerFocusThemeController.appearanceMode
    val textScale = PowerFocusThemeController.textScale
    val handedness = PowerFocusThemeController.handedness

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text("主题皮肤与视觉手感", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "6 套内置精选皮肤即时切换 · 同时支持下方 .pcskin 外部皮肤包",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 6 Built-in Curated Visual Skin Cards
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(PowerFocusSkins.all, key = { it.id }) { skin ->
                    val selected = skin.id == activeSkinId
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .width(142.dp)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PowerFocusThemeController.selectSkin(context, skin.id)
                                onSkinChanged("已切换皮肤：${skin.name}")
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    skin.previewSwatches.forEach { swatch ->
                                        Box(
                                            Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(
                                                    0.75.dp,
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                                    CircleShape
                                                )
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "已选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    skin.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    skin.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Appearance Mode (System / Light / Dark)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("明暗外观", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppearanceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearance == mode,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PowerFocusThemeController.selectAppearance(context, mode)
                            },
                            modifier = Modifier.weight(1f),
                            label = {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(mode.label, maxLines = 1)
                                }
                            }
                        )
                    }
                }
            }

            // Text Scale Ergonomics
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("字号与阅读舒适度", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UiTextScale.entries.forEach { option ->
                        FilterChip(
                            selected = textScale == option,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PowerFocusThemeController.selectTextScale(context, option)
                            },
                            modifier = Modifier.weight(1f),
                            label = {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(option.label, maxLines = 1)
                                }
                            }
                        )
                    }
                }
            }

            // Single-Hand Ergonomics (Right vs Left Thumb Primary Alignment)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("单手握持拇指热区", style = MaterialTheme.typography.labelLarge)
                Text(
                    "根据左右手习惯，自动将高频主操作（开始专注、快捷启动）放在拇指最顺手的一侧。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Handedness.entries.forEach { hand ->
                        FilterChip(
                            selected = handedness == hand,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PowerFocusThemeController.selectHandedness(context, hand)
                                onSkinChanged("已切换为${hand.label}")
                            },
                            modifier = Modifier.weight(1f),
                            label = {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(hand.label, maxLines = 1)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
