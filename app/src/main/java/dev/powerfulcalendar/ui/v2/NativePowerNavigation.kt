package dev.powerfulcalendar.ui.v2

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavModuleSlot
import dev.powerfocus.ergonomics.NavVisibility

/**
 * Clear Liquid Glass floating bottom tab bar matching powerfocus-clear-demo.html:
 * - Outer frosted capsule (`62.dp` height, `31.dp` radius, 150° specular glass rim)
 * - Full-cell rounded pill highlight wrapping BOTH icon & label (replaces M3 small pill indicator)
 */
@Composable
internal fun NativePowerNavigation(selected: VisualTab?, onSelect: (VisualTab) -> Unit) {
    val defaultTabs = listOf(
        Triple(VisualTab.TIMELINE, "时间轴", NavModuleId.TIMELINE),
        Triple(VisualTab.FOCUS, "专注", NavModuleId.FOCUS),
        Triple(VisualTab.LEDGER, "记账", NavModuleId.LEDGER),
        Triple(VisualTab.AI, "AI 助手", NavModuleId.AI),
        Triple(VisualTab.TOOLS, "设置", NavModuleId.TOOLS)
    )
    ClearFloatingTabBarContainer {
        defaultTabs.forEach { (tab, label, mod) ->
            ClearTabBarItem(
                selected = selected == tab,
                label = label,
                onClick = { onSelect(tab) },
                modifier = Modifier.weight(1f),
                icon = { tint -> ModuleNavIcon(mod, tint) }
            )
        }
    }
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
    val barItems = slots.filter { it.visibility == NavVisibility.BAR }
    ClearFloatingTabBarContainer {
        barItems.forEach { slot ->
            val mod = slot.id
            ClearTabBarItem(
                selected = selectedModule == mod,
                label = mod.label,
                onClick = { onSelectModule(mod) },
                modifier = Modifier.weight(1f),
                icon = { tint -> ModuleNavIcon(mod, tint) }
            )
        }
    }
}

@Composable
private fun ClearFloatingTabBarContainer(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        ClearGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            shape = RoundedCornerShape(31.dp),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
private fun ClearTabBarItem(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val activeBg = if (isDark) Color(0x22FFFFFF) else Color(0x24767680)
    val pillBg by animateColorAsState(
        targetValue = if (selected) activeBg else Color.Transparent,
        label = "tab_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "tab_fg"
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(27.dp))
            .background(pillBg)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            icon(contentColor)
            Text(
                text = label,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModuleNavIcon(mod: NavModuleId, tint: Color) {
    val sizeMod = Modifier.size(21.dp)
    when (mod) {
        NavModuleId.TIMELINE -> Icon(Icons.Default.Timeline, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.FOCUS -> Icon(Icons.Default.Bolt, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.LEDGER -> Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.STATS -> Icon(Icons.Default.Insights, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.MONITOR -> Icon(Icons.Default.Shield, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.MEMO -> Icon(Icons.Default.Checklist, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.AI -> Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tint, modifier = sizeMod)
        NavModuleId.TOOLS -> {
            if (skinPainter(SkinSlot.SETTINGS_ICON) != null) {
                SkinImage(SkinSlot.SETTINGS_ICON, Modifier.size(21.dp))
            } else {
                Icon(Icons.Default.Settings, contentDescription = null, tint = tint, modifier = sizeMod)
            }
        }
    }
}
