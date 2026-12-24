package dev.powerfocus.focus

import java.time.LocalDate
import kotlin.math.ceil

data class TreeDisplayRow(
    val node: FocusNode,
    val hasChildren: Boolean,
    val childCount: Int,
    val completedChildCount: Int
)

/** Pure deterministic timer, streak, segment, and focus-tree layout logic. */
object FocusTimerEngine {
    const val SEGMENT_MINUTES = 5

    fun formatClock(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%02d:%02d".format(minutes, seconds)
    }

    fun displayedSeconds(state: ActiveTimerState): Int =
        if (state.mode.isCountUp) state.elapsedSeconds
        else (state.targetSeconds - state.elapsedSeconds).coerceAtLeast(0)

    fun progressFraction(state: ActiveTimerState): Float {
        if (state.mode.isCountUp) {
            val cycle = 30 * 60
            return ((state.elapsedSeconds % cycle).toFloat() / cycle.toFloat()).coerceIn(0f, 1f)
        }
        val target = state.targetSeconds.coerceAtLeast(1)
        return (state.elapsedSeconds.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    }

    fun isTargetReached(state: ActiveTimerState): Boolean =
        !state.mode.isCountUp && state.targetSeconds > 0 && state.elapsedSeconds >= state.targetSeconds

    fun segmentCount(targetMinutes: Int): Int =
        ceil(targetMinutes.coerceAtLeast(SEGMENT_MINUTES).toDouble() / SEGMENT_MINUTES).toInt()
            .coerceIn(1, 24)

    fun filledSegments(todayMinutes: Int, targetMinutes: Int): Int {
        val total = segmentCount(targetMinutes)
        return (todayMinutes.coerceAtLeast(0) / SEGMENT_MINUTES).coerceIn(0, total)
    }

    /**
     * Computes an encouraging streak: if today is already logged, counts backward from today;
     * otherwise counts backward from yesterday so an uncompleted current day doesn't look broken.
     */
    fun computeStreak(loggedDates: Set<LocalDate>, today: LocalDate): Int {
        var cursor = when {
            today in loggedDates -> today
            today.minusDays(1) in loggedDates -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor in loggedDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun last7DaysMask(loggedDates: Set<LocalDate>, today: LocalDate): List<Boolean> =
        (6 downTo 0).map { offset -> today.minusDays(offset.toLong()) in loggedDates }

    /**
     * Flattens a 4-level focus tree in depth-first order. When [hideCompleted] is true,
     * any subtree whose root and all descendants are completed is collapsed away.
     */
    fun buildTreeRows(
        nodes: List<FocusNode>,
        collapsedIds: Set<String> = emptySet(),
        hideCompleted: Boolean = false
    ): List<TreeDisplayRow> {
        val childrenByParent = nodes.groupBy { it.parentId }
            .mapValues { (_, list) -> list.sortedWith(compareBy<FocusNode> { it.orderIndex }.thenBy { it.createdAtMillis }) }

        val subtreeCompletedMemo = mutableMapOf<String, Boolean>()
        fun isSubtreeCompleted(node: FocusNode): Boolean = subtreeCompletedMemo.getOrPut(node.id) {
            val kids = childrenByParent[node.id].orEmpty()
            node.completed && kids.all { isSubtreeCompleted(it) }
        }

        val out = mutableListOf<TreeDisplayRow>()
        fun visit(parentId: String?) {
            val siblings = childrenByParent[parentId].orEmpty()
            for (node in siblings) {
                if (hideCompleted && isSubtreeCompleted(node)) continue
                val kids = childrenByParent[node.id].orEmpty()
                out += TreeDisplayRow(
                    node = node,
                    hasChildren = kids.isNotEmpty(),
                    childCount = kids.size,
                    completedChildCount = kids.count { it.completed }
                )
                if (node.id !in collapsedIds) {
                    visit(node.id)
                }
            }
        }
        visit(null)
        return out
    }
}
