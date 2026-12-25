package dev.powerfulcalendar.ui.v2

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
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

        val reduceMotion = LocalGlassEffects.current.reduceMotion
        AnimatedContent(
            targetState = messages.isEmpty() && streamingReply.isNullOrEmpty(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 28 }) togetherWith fadeOut(tween(140))
            },
            label = "ai_empty_to_chat"
        ) { isEmpty ->
            if (isEmpty) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    ) {
                        val haloScale = if (reduceMotion) 1f else {
                            val inf = rememberInfiniteTransition(label = "ai_halo")
                            inf.animateFloat(
                                initialValue = 0.97f,
                                targetValue = 1.03f,
                                animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
                                label = "ai_halo_scale"
                            ).value
                        }
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .graphicsLayer { scaleX = haloScale; scaleY = haloScale }
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                            Color(0xFF6E57E6).copy(alpha = 0.10f),
                                            Color.Transparent
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            ClearGlassSurface(
                                modifier = Modifier.size(54.dp),
                                shape = CircleShape,
                                shadowElevation = 4.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "PowerFocus AI 全板块助手",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "日程提案 · 快捷记账 · 启动专注 · 监控与统计",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                        // 2x2 ClearCard quick prompt grid
                        val cards = listOf(
                            Triple(Icons.Default.Insights to Color(0xFF2A62E0), "今日状态" to "总结日程与专注", "总结今日状态"),
                            Triple(Icons.Default.AccountBalanceWallet to Color(0xFF1E9E62), "快捷记账" to "午饭花了 25 元", "午饭花了 25 元"),
                            Triple(Icons.Default.Bolt to Color(0xFF0E8A9E), "启动专注" to "开启 25 分钟番茄", "帮我专注高数 25 分钟"),
                            Triple(Icons.Default.Shield to Color(0xFF6E57E6), "应用监控" to "切换考前冲刺模式", "开启考前冲刺")
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            cards.chunked(2).forEach { rowCards ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowCards.forEach { (iconPair, textPair, prompt) ->
                                        val (ic, tint) = iconPair
                                        val (title, sub) = textPair
                                        Surface(
                                            onClick = { if (!busy) onSend(prompt) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(18.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                            shadowElevation = 1.dp
                                        ) {
                                            Column(
                                                Modifier.padding(13.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(tint.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(ic, null, tint = tint, modifier = Modifier.size(16.dp))
                                                }
                                                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                                Text(
                                                    sub,
                                                    fontSize = 11.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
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
            } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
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
        }
        } // end AnimatedContent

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

        if (busy && streamingReply.isNullOrEmpty()) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("PowerFocus AI 思考中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                val dotAlpha = if (reduceMotion) 0.7f else {
                    val inf = rememberInfiniteTransition(label = "ai_dots")
                    inf.animateFloat(
                        initialValue = 0.25f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                        label = "dot_a"
                    ).value
                }
                repeat(3) { i ->
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = (dotAlpha - i * 0.15f).coerceIn(0.25f, 1f)))
                    )
                }
            }
        }

        // Clear Liquid Glass floating rounded composer capsule (retains "发送消息…" semantic placeholder)
        val canSend = !busy && composer.isNotBlank()
        val sendScale by animateFloatAsState(
            targetValue = if (canSend) 1f else 0.94f,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = 460f),
            label = "send_scale"
        )
        val sendBg by animateColorAsState(
            targetValue = if (canSend) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
            animationSpec = tween(180),
            label = "send_bg"
        )
        val sendFg by animateColorAsState(
            targetValue = if (canSend) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            animationSpec = tween(180),
            label = "send_fg"
        )
        ClearGlassSurface(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 5.dp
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
                Surface(
                    onClick = {
                        if (composer.isNotBlank()) {
                            onSend(composer.trim())
                            composer = ""
                        }
                    },
                    enabled = canSend,
                    shape = RoundedCornerShape(21.dp),
                    color = sendBg,
                    modifier = Modifier
                        .height(42.dp)
                        .graphicsLayer { scaleX = sendScale; scaleY = sendScale }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text("发送", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = sendFg)
                    }
                }
            }
        }
    }
}
