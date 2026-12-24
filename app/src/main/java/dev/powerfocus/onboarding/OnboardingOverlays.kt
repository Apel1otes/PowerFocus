package dev.powerfocus.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.powerfocus.ergonomics.ErgonomicsPrefs

/**
 * First-launch User Agreement & Privacy Notice gate.
 * Layout guarantees Title -> Summary -> Scrollable Terms -> Fixed Bottom Consent Actions
 * so confirmation buttons stay reachable even on compact 360dp screens.
 */
@Composable
fun UserAgreementDialog(
    readOnly: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCloseReadOnly: () -> Unit
) {
    var agreed by rememberSaveable(readOnly) { mutableStateOf(readOnly) }

    Dialog(
        onDismissRequest = { if (readOnly) onCloseReadOnly() },
        properties = DialogProperties(
            dismissOnBackPress = readOnly,
            dismissOnClickOutside = readOnly,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "用户协议与隐私保护声明",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        "摘要：PowerFocus 本地优先运行，无自有云端服务器、无需账号；仅在你主动填写并启用 AI 或 Canvas 接口时向你指定的地址联网。本软件基于 GNU GPL v2.0 开源。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AgreementSection(
                        "1. 本地优先与零云端收集",
                        "你的日程、重复规则、草稿、专注链、打卡与回想记录全部保存在本机 SQLite 数据库中，不会向开发者上传。"
                    )
                    AgreementSection(
                        "2. 按需联网边界",
                        "仅当你自行填写并启用 OpenAI 兼容 AI 接口或校园 Canvas LMS Access Token 时，应用才直连对应地址。使用离线中文 OCR 时图片完全在本机识别。"
                    )
                    AgreementSection(
                        "3. 系统权限按需申请",
                        "通知与精确闹钟用于准点提醒；前台媒体播放权限仅用于闹钟流 TTS 语音播报且播完自动停止；读取系统日历仅在你点击一次性导入时申请。"
                    )
                    AgreementSection(
                        "4. 开源协议与提醒免责",
                        "本软件遵循 GNU GPL v2.0 开源（时间轴与日程内核源自 ShakeCrane/Powerful-Calendar）。受各设备厂商节电与后台限制影响，重要事务建议保留双重确认；导出的明文备份请妥善保管。"
                    )
                }

                HorizontalDivider()

                if (!readOnly) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(checked = agreed, onCheckedChange = { agreed = it })
                        Text(
                            "我已阅读并同意上述用户协议与隐私声明",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDecline,
                            modifier = Modifier.weight(0.85f).heightIn(min = 46.dp)
                        ) { Text("暂不同意") }
                        Button(
                            onClick = onAccept,
                            enabled = agreed,
                            modifier = Modifier.weight(1.35f).heightIn(min = 46.dp)
                        ) { Text("同意并继续") }
                    }
                } else {
                    Button(
                        onClick = onCloseReadOnly,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                    ) { Text("关闭") }
                }
            }
        }
    }
}

@Composable
private fun AgreementSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private data class OnboardingSlide(
    val title: String,
    val description: String,
    val pickDuration: Boolean = false
)

private val ONBOARDING_SLIDES = listOf(
    OnboardingSlide(
        title = "在时间轴上下拖动浏览全天",
        description = "中央纵向标尺将左侧闹钟/定时截止与右侧活动区间清晰分开。单指上下滑动浏览全天，双指纵向缩放调整每屏小时数，双击中央标尺一键复位为 24 小时视图。"
    ),
    OnboardingSlide(
        title = "点开一个事件，立刻起步专注",
        description = "在时间轴或月历点击任意日程/作业，编辑页顶部可直接点「5分侦查」一键绑定该事件开工；专注页支持 4 层树状专注链与按 5 分钟分格的每日打卡。"
    ),
    OnboardingSlide(
        title = "AI 提案先审核，再写入日历",
        description = "在 AI 助手发送自然语言或 1–3 张图片（支持视觉直传与离线中文 OCR），生成的所有日程变更都会先进入「待处理」审核中心，经你勾选授权后才正式发布。"
    ),
    OnboardingSlide(
        title = "选择你的默认起步专注时长",
        description = "搭配 Canvas 昼间作业同步、Wakeup 闹钟大卡（含闹钟流 TTS）与 3 款 Glance 桌面小组件。现在先选一个你觉得最无压力的起步时长：",
        pickDuration = true
    )
)

/** 4-Step interactive guided walkthrough shown once after accepting the agreement (and replayable). */
@Composable
fun GuidedOnboardingDialog(
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    var ergo by remember { mutableStateOf(ErgonomicsPrefs.load(context)) }
    val slide = ONBOARDING_SLIDES[stepIndex]

    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${stepIndex + 1} / ${ONBOARDING_SLIDES.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onFinish) { Text("跳过") }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(22.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            slide.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            slide.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (slide.pickDuration) {
                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(3, 5, 10, 15).forEach { mins ->
                                    FilterChip(
                                        selected = ergo.defaultScoutMinutes == mins,
                                        onClick = {
                                            ergo = ergo.copy(defaultScoutMinutes = mins)
                                            ErgonomicsPrefs.save(context, ergo)
                                        },
                                        modifier = Modifier.weight(1f),
                                        label = {
                                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                Text("${mins}分")
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(
                            onClick = { stepIndex-- },
                            modifier = Modifier.weight(0.85f).heightIn(min = 48.dp)
                        ) { Text("上一步") }
                    }
                    Button(
                        onClick = {
                            if (stepIndex < ONBOARDING_SLIDES.lastIndex) stepIndex++
                            else onFinish()
                        },
                        modifier = Modifier.weight(1.35f).heightIn(min = 48.dp)
                    ) {
                        Text(if (stepIndex == ONBOARDING_SLIDES.lastIndex) "开始使用" else "下一步")
                    }
                }
            }
        }
    }
}

/** Structured Usage Manual reachable anytime from Settings or Timeline top bar. */
@Composable
fun UsageManualDialog(
    onDismiss: () -> Unit,
    onReplayOnboarding: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("PowerFocus 使用说明", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AgreementSection(
                        "时间轴与日历",
                        "• 中央标尺左侧展示点状闹钟与定时截止，右侧展示按真实起止时长映射的活动区间；无具体时刻的截止单列在上方，不伪造 23:59。\n" +
                            "• 支持上下滑动跨日、双指纵向缩放每屏小时数、双击中央刻度复位为 24 小时视图。\n" +
                            "• 支持导入 ICS 课表、一次性导入系统日历，以及在设置页配置 Canvas LMS 昼间（08:00–23:00）每小时自动去重同步。"
                    )
                    AgreementSection(
                        "双轨专注系统（「侦查」与打卡）",
                        "• 「侦查」即低门槛短时起步专注（默认 5 分钟，可在 3/5/10/15 分钟间切换），用于降低大任务启动阻力；完成后支持一句话回想与一键拆子任务/加步骤。\n" +
                            "• 专注链支持最多 4 层树状任务与叶子步骤清单，计时中可直接勾选或追加步骤。\n" +
                            "• 每日打卡按每 5 分钟拆分成进度格，支持 +5 分钟快速推进与 4 秒撤销。"
                    )
                    AgreementSection(
                        "流式多模态 AI 与待处理审核中心",
                        "• 支持 SSE 流式 Markdown 对话与最多 3 张图片识别（视觉直传 / 本地离线中文 OCR 双模切换）。\n" +
                            "• 所有日程新增、修改与删除均进入「待处理」草稿审核中心，经你勾选或批量授权后才正式生效。"
                    )
                    AgreementSection(
                        "闹钟强提醒大卡、TTS 与桌面小组件",
                        "• 闹钟级提醒到点可弹出 Wakeup 风格高对比全屏大卡，支持自选卡片强调色、闹钟流 TTS 语音播报、5/10/15 分钟稍后提醒与一键进入专注。\n" +
                            "• 长按手机桌面可添加 3 款 Glance 小组件：今日时间轴、快捷侦查打卡、今日摘要。"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDismiss(); onReplayOnboarding() },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) { Text("重走引导") }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) { Text("知道了") }
                }
            }
        }
    }
}
