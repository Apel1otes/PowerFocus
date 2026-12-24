package dev.powerfocus.canvas

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.powerfulcalendar.reminders.ReminderScheduler
import dev.powerfulcalendar.ui.v2.PowerCalStores
import dev.powerfocus.widget.WidgetRefresher
import java.util.concurrent.TimeUnit

/**
 * Daytime-only hourly WorkManager sync for Canvas LMS assignments.
 * Automatically skips overnight (23:00-07:59) and does nothing unless explicitly enabled.
 */
class CanvasSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val config = CanvasConfigStore.load(applicationContext)
        if (!config.configured || !config.autoSyncDaytime) return Result.success()
        if (!CanvasDaytimePolicy.isNowWithinDaytimeWindow()) return Result.success()

        return runCatching {
            val client = CanvasApiClient(config.baseUrl, config.apiToken)
            val courses = client.fetchActiveCourses()
            val assignments = client.fetchUpcomingAssignments(courses)
            val store = PowerCalStores.get(applicationContext)
            val report = CanvasSyncEngine.importAssignments(store, courses.size, assignments)
            if (report.imported > 0) {
                ReminderScheduler.reconcile(applicationContext, store)
                WidgetRefresher.refreshAll(applicationContext)
            }
            CanvasConfigStore.recordSyncResult(
                applicationContext,
                "扫描 ${report.coursesScanned} 门课 · 新增 ${report.imported} 项 · 跳过 ${report.skipped} 项"
            )
            Result.success()
        }.getOrElse { err ->
            CanvasConfigStore.recordSyncResult(
                applicationContext,
                "同步失败：${err.message?.take(80) ?: "网络错误"}"
            )
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "powerfocus_canvas_daytime_sync"

        fun scheduleOrCancel(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<CanvasSyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
