package dev.powerfocus.monitor

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfocus.course.CourseScheduleCommitter

/**
 * Privacy-minimal AccessibilityService for opt-in app stay-time monitoring & class-linked guard.
 * Only inspects foreground window package name (`TYPE_WINDOW_STATE_CHANGED`); never reads window
 * contents or keystrokes. Inactive unless explicitly enabled in Monitor settings AND Android settings.
 */
class AppMonitorAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var activePackage: String = ""
    private var activeSinceMillis: Long = 0L
    private var graceStartedMillis: Long = 0L
    private var lastOverlayShownMillis: Long = 0L

    private val ticker = object : Runnable {
        override fun run() {
            evaluateActivePackage()
            handler.postDelayed(this, CHECK_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, CHECK_INTERVAL_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isBlank() || pkg == activePackage) return
        activePackage = pkg
        activeSinceMillis = System.currentTimeMillis()
        graceStartedMillis = 0L
        evaluateActivePackage()
    }

    override fun onInterrupt() {
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    private fun evaluateActivePackage() {
        val pkg = activePackage
        if (pkg.isBlank() || pkg == packageName) return
        val store = MonitorStore.get(applicationContext)
        val settings = store.loadSettings()
        if (!settings.enabled) return
        val rule = store.listRules().firstOrNull { it.enabled && it.packageName == pkg } ?: return

        val now = System.currentTimeMillis()
        val stayMinutes = ((now - activeSinceMillis).coerceAtLeast(0L) / 60_000L).toInt()
        val todayMinutes = store.queryTodayUsageMinutes()[pkg] ?: stayMinutes
        val activeCourse = if (settings.courseGuardEnabled) findActiveCourseTitle(now) else null
        val graceElapsedSec = if (graceStartedMillis > 0L) ((now - graceStartedMillis) / 1000L).toInt() else 0

        val decision = AppMonitorEngine.evaluate(
            settings = settings,
            rule = rule,
            continuousMinutes = stayMinutes,
            todayMinutes = todayMinutes,
            graceElapsedSeconds = graceElapsedSec,
            activeCourseTitle = activeCourse,
            snoozedUntilMillis = store.snoozedUntil(pkg),
            nowMillis = now
        )
        when (decision.action) {
            MonitorAction.NONE -> {
                graceStartedMillis = 0L
            }
            MonitorAction.WARN_GRACE -> {
                if (graceStartedMillis == 0L) {
                    graceStartedMillis = now
                    store.logEvent(
                        MonitorEventLog(
                            packageName = pkg,
                            appLabel = rule.appLabel,
                            occurredAtMillis = now,
                            stayMinutes = stayMinutes,
                            action = "REMINDED",
                            courseTitle = decision.courseTitle
                        )
                    )
                }
            }
            MonitorAction.INTERCEPT_OVERLAY -> {
                if (now - lastOverlayShownMillis >= OVERLAY_COOLDOWN_MS) {
                    lastOverlayShownMillis = now
                    store.logEvent(
                        MonitorEventLog(
                            packageName = pkg,
                            appLabel = rule.appLabel,
                            occurredAtMillis = now,
                            stayMinutes = stayMinutes,
                            action = "INTERCEPTED",
                            courseTitle = decision.courseTitle
                        )
                    )
                    runCatching {
                        startActivity(
                            MonitorOverlayActivity.createIntent(
                                context = applicationContext,
                                packageName = pkg,
                                appLabel = rule.appLabel,
                                stayMinutes = stayMinutes,
                                reason = decision.reason,
                                courseTitle = decision.courseTitle
                            )
                        )
                    }
                }
            }
        }
    }

    private fun findActiveCourseTitle(nowMillis: Long): String? = runCatching {
        val powerStore = PowerStore(applicationContext)
        try {
            val records = powerStore.all()
            records.firstOrNull { rec ->
                if (!rec.enabled) return@firstOrNull false
                val isCourse = CourseScheduleCommitter.isCourseSource(rec.source) ||
                    rec.notes.contains("课程", ignoreCase = true)
                if (!isCourse) return@firstOrNull false
                RecurrenceEngine.occurrences(
                    rec,
                    nowMillis - 4 * 3_600_000L,
                    nowMillis + 3_600_000L,
                    limit = 8
                ).any { occ ->
                    val start = occ.startMillis ?: return@any false
                    val end = occ.endMillis ?: (start + 45 * 60_000L)
                    nowMillis in start..end
                }
            }?.title
        } finally {
            powerStore.close()
        }
    }.getOrNull()

    companion object {
        private const val CHECK_INTERVAL_MS = 10_000L
        private const val OVERLAY_COOLDOWN_MS = 90_000L
    }
}
