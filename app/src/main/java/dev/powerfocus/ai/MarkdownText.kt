package dev.powerfocus.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val marker: String, val text: String) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
}

/**
 * Lightweight Compose Markdown renderer tailored for streaming AI chat bubbles.
 * Supports headings, bold/italic/inline-code, fenced code blocks, and bullet/numbered lists.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val blocks = remember(markdown) { parseBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    }
                    Text(
                        text = parseInline(block.text, inlineCodeBg),
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }

                is MdBlock.Bullet -> {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = block.marker + " ",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = parseInline(block.text, inlineCodeBg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.CodeBlock -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(codeBg)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp
                            ),
                            color = textColor
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInline(block.text, inlineCodeBg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                }
            }
        }
    }
}

private fun parseBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val out = mutableListOf<MdBlock>()
    var inCode = false
    val codeBuf = StringBuilder()
    val paraBuf = StringBuilder()

    fun flushPara() {
        val text = paraBuf.toString().trim()
        if (text.isNotEmpty()) out += MdBlock.Paragraph(text)
        paraBuf.clear()
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            flushPara()
            if (inCode) {
                out += MdBlock.CodeBlock(codeBuf.toString().trimEnd())
                codeBuf.clear()
                inCode = false
            } else {
                inCode = true
            }
            continue
        }
        if (inCode) {
            codeBuf.appendLine(line)
            continue
        }
        if (trimmed.isEmpty()) {
            flushPara()
            continue
        }
        val headingMatch = Regex("^(#{1,3})\\s+(.+)$").matchEntire(trimmed)
        if (headingMatch != null) {
            flushPara()
            out += MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2])
            continue
        }
        val bulletMatch = Regex("^([-*•]|\\d+\\.)\\s+(.+)$").matchEntire(trimmed)
        if (bulletMatch != null) {
            flushPara()
            val marker = if (bulletMatch.groupValues[1] in setOf("-", "*")) "•" else bulletMatch.groupValues[1]
            out += MdBlock.Bullet(marker, bulletMatch.groupValues[2])
            continue
        }
        if (paraBuf.isNotEmpty()) paraBuf.append('\n')
        paraBuf.append(line)
    }
    if (inCode && codeBuf.isNotEmpty()) {
        out += MdBlock.CodeBlock(codeBuf.toString().trimEnd())
    }
    flushPara()
    return out
}

internal fun parseInline(text: String, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i++])
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i++])
                }
            }
            text[i] == '*' && !text.startsWith("**", i) -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i++])
                }
            }
            else -> append(text[i++])
        }
    }
}
