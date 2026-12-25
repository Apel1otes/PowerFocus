package dev.powerfocus.focus

import java.time.LocalDate
import java.util.UUID

/**
 * Clean-room dual-track Focus domain models for PowerFocus (GPL-2.0).
 * Combines 4-level hierarchical Focus Chains (with inline leaf steps and 5-minute scout starts)
 * and Daily Check-Ins (streaks, 7-day dot matrix, 5-minute segmented progress).
 */
enum class ChainStatus { ACTIVE, COMPLETED, ABANDONED }

data class FocusChain(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val status: ChainStatus = ChainStatus.ACTIVE,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis
)

data class FocusStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val done: Boolean = false
)

data class FocusNode(
    val id: String = UUID.randomUUID().toString(),
    val chainId: String,
    val parentId: String? = null,
    /** 0..3 (at most 4 levels deep). */
    val depth: Int = 0,
    val title: String,
    val steps: List<FocusStep> = emptyList(),
    val completed: Boolean = false,
    val elapsedMinutes: Int = 0,
    /** Optional bridge to a formal PowerCal event/deadline. */
    val linkedEventSeq: Long? = null,
    val linkedEventTitle: String? = null,
    val orderIndex: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    init {
        require(depth in 0..MAX_DEPTH) { "Focus tree supports at most ${MAX_DEPTH + 1} levels" }
    }

    val allStepsDone: Boolean
        get() = steps.isNotEmpty() && steps.all { it.done }

    companion object {
        const val MAX_DEPTH = 3
    }
}

data class DailyCheckIn(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    /** Target minutes per day; progress bar splits cleanly into 5-minute segments. */
    val targetMinutes: Int = 25,
    val todayMinutes: Int = 0,
    val streakDays: Int = 0,
    /** Ordered oldest -> today (length 7). */
    val last7Days: List<Boolean> = List(7) { false },
    val archived: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val completedToday: Boolean get() = todayMinutes >= targetMinutes.coerceAtLeast(5)
}

enum class FocusTimerMode(val label: String, val defaultMinutes: Int, val isCountUp: Boolean = false) {
    SCOUT("5分侦查", 5, false),
    POMODORO("番茄钟", 25, false),
    DEEP("深度专注", 50, false),
    STOPWATCH("自由正计时", 0, true),
    MANUAL("手动补录", 25, false)
}

data class FocusLaunchTarget(
    val title: String,
    val nodeId: String? = null,
    val checkInId: String? = null,
    val linkedEventSeq: Long? = null,
    val mode: FocusTimerMode = FocusTimerMode.SCOUT,
    val customMinutes: Int? = null
)

data class ActiveTimerState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val mode: FocusTimerMode = FocusTimerMode.SCOUT,
    val targetSeconds: Int = 5 * 60,
    val elapsedSeconds: Int = 0,
    val startedAtMillis: Long = 0L,
    val boundTitle: String = "",
    val boundNodeId: String? = null,
    val boundCheckInId: String? = null,
    val boundEventSeq: Long? = null
) {
    val active: Boolean get() = running || paused
}

data class FocusSessionRecord(
    val id: String = UUID.randomUUID().toString(),
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val durationMinutes: Int,
    val mode: FocusTimerMode,
    val title: String,
    val nodeId: String? = null,
    val checkInId: String? = null,
    val linkedEventSeq: Long? = null,
    val completed: Boolean = true,
    val reflection: String = ""
)

data class FocusOverviewSnapshot(
    val todayMinutes: Int,
    val bestStreak: Int,
    val activeChainTitle: String?,
    val completedCheckInsToday: Int,
    val totalCheckIns: Int,
    val today: LocalDate
)
