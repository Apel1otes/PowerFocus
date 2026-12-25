package dev.powerfulcalendar.ui.v2

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.powerfulcalendar.ai.AiBatchRunner
import dev.powerfulcalendar.ai.AiChatMessage
import dev.powerfulcalendar.ai.AiInterpretation
import dev.powerfocus.ai.MarkdownText

/**
 * Compact messenger-style shell. Text is ordinary chat; no ordinary message authorizes writes.
 * Explicit long-press on one message is the current scoped calendar-proposal entry.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NativeAiChatScreen(
    messages: List<AiChatMessage>,
    busy: Boolean,
    pendingCount: Int,
    onSend: (String) -> Unit,
    onPropose: (String) -> Unit,
    onClear: () -> Unit,
    onClearCache: () -> Unit,
    proposalReview: AiInterpretation? = null,
    onApplyProposals: (Set<Int>, Boolean) -> Unit = { _, _ -> },
    onDiscardProposals: (Set<Int>) -> Unit = {},
    onSupplementProposals: () -> Unit = {},
    onSettings: () -> Unit,
    onOpenDeck: () -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPrepareBatch: (AiBatchRunner.Mode) -> Unit,
    onRewind: (Int) -> Unit,
    streamingReply: String? = null,
    attachedImageCount: Int = 0,
    visionDirectMode: Boolean = true,
    onToggleVisionMode: () -> Unit = {},
    onClearAttachedImages: () -> Unit = {}
) {
    var composer by rememberSaveable { mutableStateOf("") }
    var attachmentMenu by remember { mutableStateOf(false) }
    var pendingMenu by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    val context = LocalContext.current

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (lastVisible < 0 || lastVisible >= messages.lastIndex - 2) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "AI 助手",
                    fontSize = 28.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    "全板块协作 · 日程 / 专注 / 记账 / 监控 / 统计",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onSettings,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.height(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("配置", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Box {
                Surface(
                    onClick = { pendingMenu = true },
                    shape = RoundedCornerShape(16.dp),
                    color = if (pendingCount > 0) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        Modifier.padding(start = 11.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "待处理 $pendingCount",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (pendingCount > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Icon(Icons.Default.MoreVert, null, modifier = Modifier.size(16.dp))
                    }
                }
                DropdownMenu(expanded = pendingMenu, onDismissRequest = { pendingMenu = false }) {
                    DropdownMenuItem(text = { Text("处理事件") }, onClick = {
                        pendingMenu = false
                        onOpenDeck()
                    })
                    DropdownMenuItem(text = { Text("AI 批量发布 · 先选择范围") }, onClick = {
                        pendingMenu = false
                        onPrepareBatch(AiBatchRunner.Mode.PUBLISH)
                    }, enabled = !busy && pendingCount > 0)
                    DropdownMenuItem(text = { Text("AI 批量丢弃 · 先选择范围") }, onClick = {
                        pendingMenu = false
                        onPrepareBatch(AiBatchRunner.Mode.DISCARD)
                    }, enabled = !busy && pendingCount > 0)
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("清理 AI 临时缓存（保留聊天与事件）") }, onClick = {
                        pendingMenu = false
                        onClearCache()
                    }, enabled = !busy)
                    DropdownMenuItem(text = { Text("清空聊天（不改变事件）") }, onClick = {
                        pendingMenu = false
                        onClear()
                    }, enabled = !busy && messages.isNotEmpty())
                }
            }
        }

        // Clear pill quick prompts row
        val quickPrompts = remember {
            listOf(
                "总结今日状态",
                "午饭花了 25 元",
                "帮我专注高数 25 分钟",
                "开启考前冲刺",
                "时间轴三种事件怎么看"
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quickPrompts) { prompt ->
                Surface(
                    onClick = { if (!busy) onSend(prompt) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
                    modifier = Modifier.height(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(
                            prompt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (messages.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f).padding(top = 4.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 5.dp)
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "PowerFocus AI",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "你好！我可以帮你处理时间轴（闹钟 / 事件 / DDL）、启动或补录专注、快捷记账、切换应用监控、总结全局统计，也支持上传图片和课表文件。点上方快捷胶囊或直接输入试试吧！",
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(messages) { index, msg ->
                val mine = msg.role == "user"
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
                ) {
                    Box(Modifier.fillMaxWidth(0.9f)) {
                        Surface(
                            modifier = Modifier.combinedClickable(
                                onClick = {},
                                onLongClick = { selectedIndex = index }
                            ),
                            color = if (mine) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                                bottomEnd = if (mine) 4.dp else 16.dp,
                                bottomStart = if (mine) 16.dp else 4.dp
                            )
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (!mine && skinPainter(SkinSlot.AI_AVATAR) != null) {
                                        SkinImage(SkinSlot.AI_AVATAR, Modifier.size(19.dp))
                                    }
                                    Text(if (mine) "我" else "PowerFocus AI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (mine) {
                                    Text(msg.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 75,
                                        overflow = TextOverflow.Ellipsis)
                                } else {
                                    MarkdownText(
                                        markdown = msg.content,
                                        textColor = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (!mine && msg.proposalSource != null) {
                                    TextButton(onClick = {
                                        onPropose(msg.proposalSource)
                                    }, enabled = !busy) {
                                        Text("从此消息创建事件草稿")
                                    }
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = selectedIndex == index,
                            onDismissRequest = { selectedIndex = -1 }
                        ) {
                            DropdownMenuItem(
                                text = { Text("从此消息创建事件草稿") },
                                onClick = {
                                    selectedIndex = -1
                                    onPropose(msg.content)
                                }, enabled = !busy
                            )
                            if (mine) DropdownMenuItem(
                                text = { Text("编辑并重新发送") },
                                onClick = {
                                    selectedIndex = -1
                                    composer = msg.content
                                    onRewind(index - 1)
                                }, enabled = !busy
                            )
                            DropdownMenuItem(
                                text = { Text(if (mine) "撤回此消息及后续对话" else "回退到此消息") },
                                onClick = {
                                    selectedIndex = -1
                                    onRewind(if (mine) index - 1 else index)
                                }, enabled = !busy
                            )
                            DropdownMenuItem(text = { Text("复制文字") }, onClick = {
                                selectedIndex = -1
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("PowerCal 消息", msg.content))
                            })
                        }
                    }
                }
            }
            if (!streamingReply.isNullOrEmpty()) {
                item(key = "streaming-live-bubble") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.9f),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                                bottomEnd = 16.dp, bottomStart = 4.dp
                            )
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    "PowerFocus AI · 生成中…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                MarkdownText(
                                    markdown = streamingReply,
                                    textColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        proposalReview?.takeIf { it.proposals.isNotEmpty() }?.let { preview ->
            AiProposalReview(preview, busy, onApplyProposals, onDiscardProposals,
                onSupplementProposals)
        }

        if (attachedImageCount > 0) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onToggleVisionMode,
                    label = {
                        Text(
                            if (visionDirectMode) "已选 ${attachedImageCount} 图 · 视觉直传"
                            else "已选 ${attachedImageCount} 图 · 离线 OCR"
                        )
                    }
                )
                TextButton(onClick = onClearAttachedImages, enabled = !busy) { Text("清除图片") }
            }
        }

        if (busy && streamingReply.isNullOrEmpty()) Text("正在处理…", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        // Clear sunken rounded composer pill matching powerfocus-clear-demo.html
        Surface(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    Surface(
                        onClick = { attachmentMenu = true },
                        enabled = !busy,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, "添加图片或文件", modifier = Modifier.size(20.dp))
                        }
                    }
                    DropdownMenu(expanded = attachmentMenu, onDismissRequest = { attachmentMenu = false }) {
                        DropdownMenuItem(text = { Text("添加图片 · 智能识别") }, onClick = {
                            attachmentMenu = false
                            onPickImage()
                        })
                        DropdownMenuItem(text = { Text("添加 ICS / 文档 / 表格") }, onClick = {
                            attachmentMenu = false
                            onPickFile()
                        })
                    }
                }
                BasicTextField(
                    value = composer,
                    onValueChange = { if (it.length <= 6000) composer = it },
                    enabled = !busy,
                    maxLines = 4,
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (composer.isEmpty()) {
                                Text(
                                    "发送消息…",
                                    fontSize = 14.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                Button(
                    onClick = {
                        if (composer.isNotBlank()) {
                            onSend(composer.trim())
                            composer = ""
                        }
                    },
                    enabled = !busy && composer.isNotBlank(),
                    shape = RoundedCornerShape(21.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(42.dp)
                ) {
                    Text("发送", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
