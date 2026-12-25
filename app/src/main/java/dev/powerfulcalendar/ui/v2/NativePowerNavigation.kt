package dev.powerfulcalendar.ui.v2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavModuleSlot
import dev.powerfocus.ergonomics.NavVisibility

/**
 * First-party fallback. All tabs retain their original host routes.
 * The profile-specific Memo page remains reachable from the timeline header.
 */
@Composable
internal fun NativePowerNavigation(selected: VisualTab?, onSelect: (VisualTab) -> Unit) {
    NavigationBar(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        NavigationBarItem(
            selected = selected == VisualTab.TIMELINE,
            onClick = { onSelect(VisualTab.TIMELINE) },
            icon = { Icon(Icons.Default.Timeline, contentDescription = null) },
            label = { Text("时间轴") }
        )
        NavigationBarItem(
            selected = selected == VisualTab.FOCUS,
            onClick = { onSelect(VisualTab.FOCUS) },
            icon = { Icon(Icons.Default.Bolt, contentDescription = null) },
            label = { Text("专注", maxLines = 1, softWrap = false) }
        )
        NavigationBarItem(
            selected = selected == VisualTab.LEDGER,
            onClick = { onSelect(VisualTab.LEDGER) },
            icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
            label = { Text("记账", maxLines = 1, softWrap = false) }
        )
        NavigationBarItem(
            selected = selected == VisualTab.AI,
            onClick = { onSelect(VisualTab.AI) },
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
            label = { Text("AI 助手", maxLines = 1, softWrap = false) }
        )
        NavigationBarItem(
            selected = selected == VisualTab.TOOLS,
            onClick = { onSelect(VisualTab.TOOLS) },
            icon = {
                if (skinPainter(SkinSlot.SETTINGS_ICON) != null)
                    SkinImage(SkinSlot.SETTINGS_ICON, Modifier.size(24.dp))
                else Icon(Icons.Default.Settings, contentDescription = null)
            },
            label = { Text("设置") }
        )
    }
}

/**
 * Ergonomic customizable bottom navigation bar driven by [NavModuleSlot] visibility & ordering.
 * Defaults to the exact 6 standard PowerFocus tabs while allowing users to promote Stats, Monitor,
 * or Memo onto the bottom bar or hide unused modules.
 */
@Composable
internal fun CustomizablePowerNavigation(
    slots: List<NavModuleSlot>,
    selectedModule: NavModuleId?,
    onSelectModule: (NavModuleId) -> Unit
) {
    val barItems = slots.filter { it.visibility == NavVisibility.BAR }
    val glassPalette = LocalAxisPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = glassPalette.glassFill,
            border = BorderStroke(0.8.dp, glassPalette.glassBorder),
            shadowElevation = 4.dp
        ) {
            NavigationBar(
                modifier = Modifier.fillMaxWidth().height(68.dp),
                containerColor = Color.Transparent,
                tonalElevation = 0.dp
            ) {
                barItems.forEach { slot ->
                    val mod = slot.id
                    NavigationBarItem(
                        selected = selectedModule == mod,
                        onClick = { onSelectModule(mod) },
                        icon = {
                            when (mod) {
                                NavModuleId.TIMELINE -> Icon(Icons.Default.Timeline, contentDescription = null)
                                NavModuleId.FOCUS -> Icon(Icons.Default.Bolt, contentDescription = null)
                                NavModuleId.LEDGER -> Icon(Icons.Default.AccountBalanceWallet, contentDescription = null)
                                NavModuleId.STATS -> Icon(Icons.Default.Insights, contentDescription = null)
                                NavModuleId.MONITOR -> Icon(Icons.Default.Shield, contentDescription = null)
                                NavModuleId.MEMO -> Icon(Icons.Default.Checklist, contentDescription = null)
                                NavModuleId.AI -> Icon(Icons.Default.AutoAwesome, contentDescription = null)
                                NavModuleId.TOOLS -> {
                                    if (skinPainter(SkinSlot.SETTINGS_ICON) != null)
                                        SkinImage(SkinSlot.SETTINGS_ICON, Modifier.size(24.dp))
                                    else Icon(Icons.Default.Settings, contentDescription = null)
                                }
                            }
                        },
                        label = { Text(mod.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
    }
}
