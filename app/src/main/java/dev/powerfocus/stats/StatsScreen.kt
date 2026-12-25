package dev.powerfocus.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.powerfulcalendar.core.PowerStore
import dev.powerfocus.bookkeeping.BookkeepingStore
import dev.powerfocus.bookkeeping.MoneyFormat
import dev.powerfocus.focus.FocusStore
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Clean-room collapsible cross-module Stats & Insights dashboard (Focus + Bookkeeping + Schedule + Monitor).
 */
@Composable
fun StatsScreen(
    powerStore: PowerStore,
    onJumpFocus: () -> Unit,
    onJumpLedger: () -> Unit,
    onJumpMonitor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appContext = LocalContext.current.applicationContext
    val focusStore = remember { FocusStore.get(appContext) }
    val bookkeepingStore = remember { BookkeepingStore.get(appContext) }
    val monitorStore = remember { MonitorStore.get(appContext) }

    var range by rememberSaveable { mutableStateOf(StatsRange.DAYS_7) }
    var snapshot by remember { mutableStateOf<UnifiedStatsSnapshot?>(null) }

    var focusExpanded by rememberSaveable { mutableStateOf(true) }
    var ledgerExpanded by rememberSaveable { mutableStateOf(true) }
    var scheduleExpanded by rememberSaveable { mutableStateOf(false) }
    var monitorExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(range) {
        snapshot = withContext(Dispatchers.IO) {
            StatsAggregator.buildSnapshot(
                range = range,
                focusStore = focusStore,
                bookkeepingStore = bookkeepingStore,
                powerStore = powerStore,
                monitorStore = monitorStore
            )
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("stats-screen")
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("全局统计中心", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "专注 · 记账 · 日程课表 · 应用监控 可折叠摘要",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatsRange.entries.forEach { r ->
                        FilterChip(
                            selected = range == r,
                            onClick = { range = r },
                            label = { Text(r.label) }
                        )
                    }
                }
            }
        }

        val data = snapshot
        if (data == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            return@LazyColumn
        }

        // Top 3 KPI summary strip
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiTile("专注总计", "${data.focus.totalMinutes} 分", "${data.focus.sessionCount} 次", Modifier.weight(1f))
                KpiTile("本月净支出", MoneyFormat.formatYuan(data.bookkeeping.netExpenseCents), "收入 ${MoneyFormat.formatYuan(data.bookkeeping.incomeCents)}", Modifier.weight(1f))
                KpiTile("监控提醒", "${data.monitor.violationsInRange} 次", "切回专注 ${data.monitor.returnedToFocusCount} 次", Modifier.weight(1f))
            }
        }

        // 1. Focus collapsible stats card
        item {
            CollapsibleStatsCard(
                title = "专注统计",
                summary = "${data.focus.totalMinutes} 分钟 · 日均 ${data.focus.averageDailyMinutes} 分 · 最长连胜 ${data.focus.bestStreakDays} 天",
                expanded = focusExpanded,
                onToggle = { focusExpanded = !focusExpanded }
            ) {
                val maxBar = (data.focus.dailySeries.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
                Text("每日专注时长分布", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.fillMaxWidth().height(88.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    data.focus.dailySeries.forEach { pt ->
                        val frac = (pt.minutes.toFloat() / maxBar.toFloat()).coerceIn(0.05f, 1f)
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(0.7f)
                                    .height((62f * frac).dp)
                                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    .background(
                                        if (pt.minutes > 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                            )
                            Text(
                                "${pt.date.dayOfMonth}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (data.focus.modeMinutes.isNotEmpty()) {
                    Text(
                        "模式分布：" + data.focus.modeMinutes.entries.joinToString(" · ") { (mode, m) ->
                            val label = when (mode) {
                                FocusTimerMode.SCOUT -> "侦查"
                                FocusTimerMode.POMODORO -> "番茄"
                                FocusTimerMode.DEEP -> "深度"
                                FocusTimerMode.STOPWATCH -> "正计时"
                                FocusTimerMode.MANUAL -> "补录"
                            }
                            "$label ${m}m"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (data.focus.topTopics.isNotEmpty()) {
                    Text("高频主题", style = MaterialTheme.typography.labelMedium)
                    data.focus.topTopics.forEach { (topic, min) ->
                        val ratio = if (data.focus.totalMinutes > 0) min.toFloat() / data.focus.totalMinutes else 0f
                        MetricProgressRow(topic, "${min} 分钟", ratio)
                    }
                }
                TextButton(onClick = onJumpFocus) { Text("前往专注页 →") }
            }
        }

        // 2. Bookkeeping collapsible stats card
        item {
            val budgetRatio = data.bookkeeping.budgetCents?.takeIf { it > 0 }?.let {
                (data.bookkeeping.netExpenseCents.toFloat() / it.toFloat()).coerceIn(0f, 1.2f)
            }
            CollapsibleStatsCard(
                title = "记账收支与分类",
                summary = "本月净支 ${MoneyFormat.formatYuan(data.bookkeeping.netExpenseCents)} · 账户总余额 ${MoneyFormat.formatYuan(data.bookkeeping.totalBalanceCents)}",
                expanded = ledgerExpanded,
                onToggle = { ledgerExpanded = !ledgerExpanded }
            ) {
                Text(
                    "收入 ${MoneyFormat.formatYuan(data.bookkeeping.incomeCents)} · 退款抵扣 ${MoneyFormat.formatYuan(data.bookkeeping.refundCents)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val budgetCents = data.bookkeeping.budgetCents
                if (budgetRatio != null && budgetCents != null) {
                    MetricProgressRow(
                        label = "月度预算使用（${(budgetRatio * 100).toInt()}%）",
                        valueText = "${MoneyFormat.formatYuan(data.bookkeeping.netExpenseCents)} / ${MoneyFormat.formatYuan(budgetCents)}",
                        progress = budgetRatio.coerceIn(0f, 1f)
                    )
                }
                if (data.bookkeeping.topCategories.isEmpty()) {
                    Text("本月暂无支出分类记录", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val totalCat = data.bookkeeping.topCategories.sumOf { it.second }.coerceAtLeast(1L)
                    data.bookkeeping.topCategories.forEach { (cat, cents) ->
                        MetricProgressRow(cat, MoneyFormat.formatYuan(cents), cents.toFloat() / totalCat.toFloat())
                    }
                }
                TextButton(onClick = onJumpLedger) { Text("前往记账页 →") }
            }
        }

        // 3. Schedule & Course collapsible stats card
        item {
            CollapsibleStatsCard(
                title = "日程、课表与待办",
                summary = "共 ${data.schedule.totalEvents} 条有效日程 · 课程 ${data.schedule.courseCount} 门 · 待审草稿 ${data.schedule.pendingDraftCount}",
                expanded = scheduleExpanded,
                onToggle = { scheduleExpanded = !scheduleExpanded }
            ) {
                Text("截止事项：${data.schedule.deadlineCount} 项", style = MaterialTheme.typography.bodySmall)
                Text("累计完成打卡/待办实例：${data.schedule.completedTrackingCount} 次", style = MaterialTheme.typography.bodySmall)
                Text("待处理审核草稿：${data.schedule.pendingDraftCount} 条", style = MaterialTheme.typography.bodySmall)
            }
        }

        // 4. App Monitor collapsible stats card
        item {
            CollapsibleStatsCard(
                title = "应用监控与自律",
                summary = "${if (data.monitor.enabled) "运行中（${data.monitor.presetLabel}）" else "未开启"} · 今日提醒 ${data.monitor.violationsToday} 次",
                expanded = monitorExpanded,
                onToggle = { monitorExpanded = !monitorExpanded }
            ) {
                Text(
                    "${data.range.label}提醒/拦截 ${data.monitor.violationsInRange} 次 · 主动切回专注 ${data.monitor.returnedToFocusCount} 次",
                    style = MaterialTheme.typography.bodySmall
                )
                if (data.monitor.topTriggeredApps.isEmpty()) {
                    Text("暂无监控触发记录", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val maxHits = data.monitor.topTriggeredApps.maxOf { it.second }.coerceAtLeast(1)
                    data.monitor.topTriggeredApps.forEach { (app, hits) ->
                        MetricProgressRow(app, "${hits} 次", hits.toFloat() / maxHits.toFloat())
                    }
                }
                TextButton(onClick = onJumpMonitor) { Text("前往应用监控 →") }
            }
        }
    }
}

@Composable
private fun KpiTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun CollapsibleStatsCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开"
                )
            }
            if (expanded) {
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
private fun MetricProgressRow(label: String, valueText: String, progress: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
        )
    }
}
