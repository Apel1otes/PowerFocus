package dev.powerfocus.monitor

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.UUID

/**
 * Clean-room app usage monitor & distraction guard models for PowerFocus (GPL-2.0).
 * Opt-in only; stores rules and violation counts strictly in local SQLite/SharedPreferences.
 */
enum class MonitorPreset(
    val label: String,
    val defaultSessionLimitMin: Int,
    val defaultDailyLimitMin: Int,
    val defaultGraceSec: Int,
    val summary: String
) {
    BALANCED(
        label = "日常克制",
        defaultSessionLimitMin = 20,
        defaultDailyLimitMin = 90,
        defaultGraceSec = 30,
        summary = "单次停留超 20 分钟提醒，宽限 30 秒后弹出专注提醒遮罩"
    ),
    SPRINT(
        label = "考前冲刺",
        defaultSessionLimitMin = 10,
        defaultDailyLimitMin = 40,
        defaultGraceSec = 15,
        summary = "严苛模式：单次超 10 分钟提醒，15 秒宽限即拦截"
    ),
    RELAXED(
        label = "轻松休息",
        defaultSessionLimitMin = 45,
        defaultDailyLimitMin = 180,
        defaultGraceSec = 60,
        summary = "温和提醒：单次超 45 分钟轻提示，保留充足放松空间"
    )
}

data class MonitoredAppRule(
    val packageName: String,
    val appLabel: String,
    val sessionLimitMinutes: Int,
    val dailyLimitMinutes: Int,
    val graceSeconds: Int,
    val enabled: Boolean = true
)

data class MonitorEventLog(
    val id: String = UUID.randomUUID().toString(),
    val packageName: String,
    val appLabel: String,
    val occurredAtMillis: Long,
    val stayMinutes: Int,
    val action: String, // REMINDED | INTERCEPTED | SNOOZED | RETURNED_FOCUS
    val courseTitle: String? = null
)

data class MonitorSettings(
    val enabled: Boolean = false,
    val preset: MonitorPreset = MonitorPreset.BALANCED,
    val courseGuardEnabled: Boolean = true,
    val courseSessionLimitMinutes: Int = 5,
    val focusAutoPauseEnabled: Boolean = false,
    val focusAutoPauseGraceSeconds: Int = 15,
    val focusWhitelistPackages: Set<String> = emptySet()
)

enum class MonitorAction { NONE, WARN_GRACE, INTERCEPT_OVERLAY }

data class MonitorDecision(
    val action: MonitorAction,
    val effectiveLimitMinutes: Int,
    val graceSeconds: Int,
    val courseTitle: String? = null,
    val reason: String = ""
)

/** Deterministic evaluation engine unit-tested without requiring Android accessibility bindings. */
object AppMonitorEngine {
    val COMMON_APPS: List<Pair<String, String>> = listOf(
        "com.ss.android.ugc.aweme" to "抖音",
        "tv.danmaku.bili" to "哔哩哔哩",
        "com.xingin.xhs" to "小红书",
        "com.sina.weibo" to "微博",
        "com.smile.gifmaker" to "快手",
        "com.zhihu.android" to "知乎",
        "com.tencent.tmgp.sgame" to "王者荣耀",
        "com.tencent.tmgp.pubgmhd" to "和平精英"
    )

    fun evaluate(
        settings: MonitorSettings,
        rule: MonitoredAppRule,
        continuousMinutes: Int,
        todayMinutes: Int,
        graceElapsedSeconds: Int,
        activeCourseTitle: String? = null,
        snoozedUntilMillis: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): MonitorDecision {
        if (!settings.enabled || !rule.enabled) {
            return MonitorDecision(MonitorAction.NONE, rule.sessionLimitMinutes, rule.graceSeconds)
        }
        if (snoozedUntilMillis > nowMillis) {
            return MonitorDecision(MonitorAction.NONE, rule.sessionLimitMinutes, rule.graceSeconds)
        }

        val courseActive = settings.courseGuardEnabled && !activeCourseTitle.isNullOrBlank()
        val effectiveSessionLimit = if (courseActive) {
            minOf(rule.sessionLimitMinutes, settings.courseSessionLimitMinutes.coerceAtLeast(1))
        } else {
            rule.sessionLimitMinutes.coerceAtLeast(1)
        }
        val effectiveDailyLimit = rule.dailyLimitMinutes.coerceAtLeast(effectiveSessionLimit)
        val grace = rule.graceSeconds.coerceAtLeast(5)

        val exceededSession = continuousMinutes >= effectiveSessionLimit
        val exceededDaily = todayMinutes >= effectiveDailyLimit
        if (!exceededSession && !exceededDaily) {
            return MonitorDecision(MonitorAction.NONE, effectiveSessionLimit, grace, activeCourseTitle.takeIf { courseActive })
        }

        val reason = when {
            courseActive && exceededSession -> "正在上课「$activeCourseTitle」，已连续停留 ${continuousMinutes} 分钟"
            exceededDaily -> "今日累计停留 ${todayMinutes} 分钟（上限 ${effectiveDailyLimit} 分钟）"
            else -> "本次已连续停留 ${continuousMinutes} 分钟（阈值 ${effectiveSessionLimit} 分钟）"
        }

        val action = if (graceElapsedSeconds >= grace) {
            MonitorAction.INTERCEPT_OVERLAY
        } else {
            MonitorAction.WARN_GRACE
        }
        return MonitorDecision(
            action = action,
            effectiveLimitMinutes = effectiveSessionLimit,
            graceSeconds = grace,
            courseTitle = activeCourseTitle.takeIf { courseActive },
            reason = reason
        )
    }

    /** Returns true when switching to [foregroundPackage] during active Focus should pause timer after grace. */
    fun shouldAutoPauseFocus(
        settings: MonitorSettings,
        foregroundPackage: String,
        hostPackageName: String,
        monitoredRules: List<MonitoredAppRule>
    ): Boolean {
        if (!settings.focusAutoPauseEnabled) return false
        if (foregroundPackage.isBlank() || foregroundPackage == hostPackageName) return false
        if (foregroundPackage in settings.focusWhitelistPackages) return false
        if (settings.focusWhitelistPackages.isNotEmpty()) return true
        return monitoredRules.any { it.enabled && it.packageName == foregroundPackage }
    }
}

object MonitorPermissionHelper {
    fun hasUsageStatsAccess(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun isAccessibilityEnabled(context: Context): Boolean = runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val expected = ComponentName(context, AppMonitorAccessibilityService::class.java).flattenToString()
        val shortName = ComponentName(context, AppMonitorAccessibilityService::class.java).flattenToShortString()
        enabled.split(':').any { it.equals(expected, ignoreCase = true) || it.equals(shortName, ignoreCase = true) }
    }.getOrDefault(false)

    fun buildUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun buildAccessibilityIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
