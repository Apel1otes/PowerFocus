package dev.powerfulcalendar.ui.v2

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil

internal data class TimelineTitleTextMeasurement(
    val layout: TextLayoutResult,
    val drawWidthPx: Int,
    val fontSizeSp: Float,
    val displayText: String
)

/**
 * Measures timeline titles at the SAME design font size on both wings and all event kinds.
 * Supports 1-line (default for legacy callers) or 2-line wrapping (`maxLines = 2`, allowing one
 * line break so Chinese event titles reliably display at least 8 CJK characters).
 */
internal fun measureTimelineTitleText(
    textMeasurer: TextMeasurer,
    text: String,
    baseStyle: TextStyle,
    availableWidthPx: Int,
    maxLines: Int = 1
): TimelineTitleTextMeasurement? {
    if (availableWidthPx <= 0 || maxLines <= 0) return null

    val normalized = text.replace('\n', ' ').replace('\r', ' ').trim()
    if (normalized.isEmpty()) return null
    val fontSizeSp = baseStyle.fontSize.value
    val titleStyle = baseStyle

    fun measureCandidate(candidate: String): TextLayoutResult = if (maxLines == 1) {
        textMeasurer.measure(
            text = candidate,
            style = titleStyle,
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1,
            constraints = Constraints()
        )
    } else {
        textMeasurer.measure(
            text = candidate,
            style = titleStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = maxLines,
            constraints = Constraints(maxWidth = availableWidthPx)
        )
    }

    fun fits(result: TextLayoutResult): Boolean = if (maxLines == 1) {
        result.size.width <= availableWidthPx
    } else {
        !result.hasVisualOverflow &&
            result.lineCount <= maxLines &&
            result.size.width <= availableWidthPx
    }

    val fullLayout = measureCandidate(normalized)
    val displayText: String
    val layout: TextLayoutResult
    if (fits(fullLayout)) {
        displayText = normalized
        layout = fullLayout
    } else {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(normalized)
        val boundaries = mutableListOf(0)
        var boundary = iterator.first()
        while (boundary != BreakIterator.DONE) {
            if (boundary > 0) boundaries += boundary
            boundary = iterator.next()
        }

        var low = 0
        var high = boundaries.lastIndex
        var bestText: String? = null
        var bestLayout: TextLayoutResult? = null
        while (low <= high) {
            val middle = (low + high) ushr 1
            val candidate = normalized.substring(0, boundaries[middle]) + ELLIPSIS
            val candidateLayout = measureCandidate(candidate)
            if (fits(candidateLayout)) {
                bestText = candidate
                bestLayout = candidateLayout
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        displayText = bestText ?: return null
        layout = bestLayout ?: return null
    }

    val tightLineWidth = (0 until layout.lineCount)
        .maxOfOrNull { line -> ceil(layout.getLineRight(line) - layout.getLineLeft(line)).toInt() }
        ?: layout.size.width
    val drawWidthPx = minOf(availableWidthPx, maxOf(tightLineWidth, 1))
    if (drawWidthPx <= 0 || layout.size.height <= 0) return null
    return TimelineTitleTextMeasurement(layout, drawWidthPx, fontSizeSp, displayText)
}

private const val ELLIPSIS = "…"
