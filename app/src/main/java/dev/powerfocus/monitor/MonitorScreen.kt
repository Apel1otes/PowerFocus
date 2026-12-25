package dev.powerfocus.monitor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Clean-room App Usage Monitor & Class-Linked Guard screen for PowerFocus (GPL-2.0).
 * Opt-in only; preserves FocusReminder's preset switching, per-app rules, daily violation count,
 * course-linked class guard, and focus auto-pause preferences.
 */
@Composable
fun MonitorScreen(
    onShowNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val store = remember { MonitorStore.get(appContext) }
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val timeFmt = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm") }

    var settings by remember { mutableStateOf(store.loadSettings()) }
    var rules by remember { mutableStateOf<List<MonitoredAppRule>>(emptyList()) }
    var logs by remember { mutableStateOf<List<MonitorEventLog>>(emptyList()) }
    var todayViolations by remember { mutableIntStateOf(0) }
    var todayUsage by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var usageGranted by remember { mutableStateOf(MonitorPermissionHelper.hasUsageStatsAccess(appContext)) }
    var a11yGranted by remember { mutableStateOf(MonitorPermissionHelper.isAccessibilityEnabled(appContext)) }
    var addDialogOpen by remember { mutableStateOf(false) }

    suspend fun reload() = withContext(Dispatchers.IO) {
        val s = store.loadSettings()
        val r = store.listRules()
        val l = store.recentLogs(limit = 30)
        val v = store.todayViolations(zone = zone)
        val u = store.queryTodayUsageMinutes(zone = zone)
        withContext(Dispatchers.Main) {
            settings = s
            rules = r
            logs = l
            todayViolations = v
            todayUsage = u
        }
    }

    LaunchedEffect(Unit) { reload() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                usageGranted = MonitorPermissionHelper.hasUsageStatsAccess(appContext)
                a11yGranted = MonitorPermissionHelper.isAccessibilityEnabled(appContext)
                scope.launch { reload() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("monitor-screen")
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
                    Text("应用监控与防沉迷", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "今日提醒/拦截 $todayViolations 次 · 当前预设：${settings.preset.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { checked ->
                        settings = settings.copy(enabled = checked)
                        store.saveSettings(settings)
                        onShowNotice(if (checked) "已开启应用停留监控（仅读取前台包名）" else "已关闭应用监控")
                    }
                )
            }
        }

        // Permission status card (transparent, zero dark patterns)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("系统权限状态（默认关闭，按需授权）", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "无障碍服务仅监听前台应用切换事件，不读取任何屏幕文字或输入内容。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(MonitorPermissionHelper.buildAccessibilityIntent()) }
                                    .onFailure { onShowNotice("无法打开系统无障碍设置") }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (a11yGranted) "无障碍：已授权" else "授权无障碍服务", maxLines = 1) }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(MonitorPermissionHelper.buildUsageAccessIntent()) }
                                    .onFailure { onShowNotice("无法打开使用情况访问设置") }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (usageGranted) "使用统计：已授权" else "授权使用统计", maxLines = 1) }
                    }
                }
            }
        }

        // Preset selector + Class guard + Focus auto-pause
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("一键切换监控预设", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MonitorPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.preset == preset,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.applyPreset(preset) }
                                        reload()
                                        onShowNotice("已切换预设：${preset.label}（单次 ${preset.defaultSessionLimitMin} 分钟）")
                                    }
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    Text(
                        settings.preset.summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("课表联动上课监控", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "当前处于已导入课程时段时，自动将单次停留阈值收紧至 ${settings.courseSessionLimitMinutes} 分钟。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.courseGuardEnabled,
                            onCheckedChange = { checked ->
                                settings = settings.copy(courseGuardEnabled = checked)
                                store.saveSettings(settings)
                            }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("专注时切出自动暂停（${settings.focusAutoPauseGraceSeconds} 秒宽限）", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "专注期间切到受控应用超出宽限时记录离屏提醒，减少假专注。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.focusAutoPauseEnabled,
                            onCheckedChange = { checked ->
                                settings = settings.copy(focusAutoPauseEnabled = checked)
                                store.saveSettings(settings)
                            }
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(
                                MonitorOverlayActivity.createIntent(
                                    context = appContext,
                                    packageName = "",
                                    appLabel = "示例娱乐应用",
                                    stayMinutes = settings.preset.defaultSessionLimitMin,
                                    reason = "这是专注守护全屏大卡预览，点击即可回到专注。",
                                    courseTitle = if (settings.courseGuardEnabled) "高等数学课" else null
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Shield, null)
                        Spacer(Modifier.width(6.dp))
                        Text("预览专注守护遮罩")
                    }
                }
            }
        }

        // Per-app rules header
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("受控应用规则（${rules.size}）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { addDialogOpen = true }) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(4.dp))
                    Text("添加应用")
                }
            }
        }

        items(rules, key = { it.packageName }) { rule ->
            val usedMin = todayUsage[rule.packageName]
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            buildString {
                                append("单次 ${rule.sessionLimitMinutes}m · 日上限 ${rule.dailyLimitMinutes}m · 宽限 ${rule.graceSeconds}s")
                                if (usedMin != null) append(" · 今日已用 ${usedMin}m")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                withContext(Dispatchers.IO) { store.upsertRule(rule.copy(enabled = checked)) }
                                reload()
                            }
                        }
                    )
                    IconButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.deleteRule(rule.packageName) }
                            reload()
                            onShowNotice("已移除「${rule.appLabel}」规则")
                        }
                    }) {
                        Icon(Icons.Default.Delete, "删除规则")
                    }
                }
            }
        }

        // Recent violation / guard logs
        if (logs.isNotEmpty()) {
            item {
                Text("近期守护记录（${logs.size}）", style = MaterialTheme.typography.titleMedium)
            }
            items(logs.take(15), key = { it.id }) { log ->
                val ts = Instant.ofEpochMilli(log.occurredAtMillis).atZone(zone).format(timeFmt)
                val actionLabel = when (log.action) {
                    "INTERCEPTED" -> "已拦截提醒"
                    "RETURNED_FOCUS" -> "已切回专注"
                    "SNOOZED" -> "宽限 3 分钟"
                    else -> "轻提醒"
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${log.appLabel} · $actionLabel" + (log.courseTitle?.let { "（上课：$it）" } ?: ""),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "$ts · 停留 ${log.stayMinutes} 分钟",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (addDialogOpen) {
        var pkg by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("") }
        var sessionLimit by remember { mutableStateOf(settings.preset.defaultSessionLimitMin.toString()) }
        var dailyLimit by remember { mutableStateOf(settings.preset.defaultDailyLimitMin.toString()) }

        AlertDialog(
            onDismissRequest = { addDialogOpen = false },
            title = { Text("添加受控应用规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("快捷选择常见应用：", style = MaterialTheme.typography.labelSmall)
                    val existingPkgs = rules.map { it.packageName }.toSet()
                    val suggestions = AppMonitorEngine.COMMON_APPS.filter { it.first !in existingPkgs }.take(6)
                    if (suggestions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            suggestions.chunked(3).forEach { rowApps ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowApps.forEach { (p, name) ->
                                        AssistChip(
                                            onClick = { pkg = p; label = name },
                                            label = { Text(name, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("应用名称（如：哔哩哔哩）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pkg,
                        onValueChange = { pkg = it },
                        label = { Text("Android 包名（如：tv.danmaku.bili）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sessionLimit,
                            onValueChange = { sessionLimit = it.filter(Char::isDigit) },
                            label = { Text("单次上限(分)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dailyLimit,
                            onValueChange = { dailyLimit = it.filter(Char::isDigit) },
                            label = { Text("每日上限(分)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pkg.isNotBlank(),
                    onClick = {
                        val rule = MonitoredAppRule(
                            packageName = pkg.trim(),
                            appLabel = label.trim().ifBlank { pkg.trim() },
                            sessionLimitMinutes = (sessionLimit.toIntOrNull() ?: settings.preset.defaultSessionLimitMin).coerceIn(1, 360),
                            dailyLimitMinutes = (dailyLimit.toIntOrNull() ?: settings.preset.defaultDailyLimitMin).coerceIn(1, 720),
                            graceSeconds = settings.preset.defaultGraceSec,
                            enabled = true
                        )
                        scope.launch {
                            withContext(Dispatchers.IO) { store.upsertRule(rule) }
                            addDialogOpen = false
                            reload()
                            onShowNotice("已添加「${rule.appLabel}」监控规则")
                        }
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { addDialogOpen = false }) { Text("取消") }
            }
        )
    }
}
