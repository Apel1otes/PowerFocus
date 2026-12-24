package dev.powerfocus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Debounced widget refresh coordinator triggered by PowerStore & FocusStore mutations. */
object WidgetRefresher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var pendingJob: Job? = null

    fun refreshAllDebounced(context: Context, debounceMs: Long = 600L) {
        val appContext = context.applicationContext
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(debounceMs)
            refreshAll(appContext)
        }
    }

    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        runCatching { TodayTimelineWidget().updateAll(appContext) }
        runCatching { QuickFocusCheckInWidget().updateAll(appContext) }
        runCatching { TodaySummaryWidget().updateAll(appContext) }
    }
}
