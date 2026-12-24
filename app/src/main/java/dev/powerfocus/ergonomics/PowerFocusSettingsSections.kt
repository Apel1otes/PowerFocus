package dev.powerfocus.ergonomics

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.reminders.ReminderScheduler
import dev.powerfocus.canvas.CanvasApiClient
import dev.powerfocus.canvas.CanvasConfigStore
import dev.powerfocus.canvas.CanvasSyncEngine
import dev.powerfocus.canvas.CanvasSyncWorker
import dev.powerfocus.reminders.AlarmTtsService
import dev.powerfocus.reminders.StrongReminderActivity
import dev.powerfocus.reminders.StrongReminderPrefs
import dev.powerfocus.theme.SkinGalleryCard
import dev.powerfocus.widget.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Clean-room PowerFocus configuration panels embedded inside Tools/Settings:
 *  1. Canvas LMS Assignment Sync (manual + daytime hourly WorkManager)
 *  2. Wakeup-style Strong Reminder Card & Alarm-Stream TTS
 *  3. Ergonomics & Haptics preferences
 */
@Composable
fun PowerFocusSettingsSections(
    store: PowerStore,
    onRecordsMutated: () -> Unit,
    onNotice: (String) -> Unit,
    onReplayOnboarding: () -> Unit = {},
    onOpenManual: () -> Unit = {},
    onOpenAgreement: () -> Unit = {}
) {
    SkinGalleryCard(onSkinChanged = onNotice)
    CanvasSettingsCard(store = store, onRecordsMutated = onRecordsMutated, onNotice = onNotice)
    StrongReminderSettingsCard(onNotice = onNotice)
    ErgonomicsSettingsCard(onNotice = onNotice)
    HelpAndAgreementCard(
        onReplayOnboarding = onReplayOnboarding,
        onOpenManual = onOpenManual,
        onOpenAgreement = onOpenAgreement
    )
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
