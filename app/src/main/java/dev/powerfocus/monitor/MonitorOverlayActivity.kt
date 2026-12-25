package dev.powerfocus.monitor

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.powerfulcalendar.MainActivity
import dev.powerfulcalendar.ui.v2.PowerCalTheme

/**
 * Full-screen ergonomic guard overlay displayed after grace period expires on a monitored app.
 * Offers single-hand thumb-zone actions to return immediately to a 5-min Focus Scout or snooze 3 min.
 */
class MonitorOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val appLabel = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "当前应用" }
        val stayMinutes = intent.getIntExtra(EXTRA_STAY_MIN, 0)
        val reason = intent.getStringExtra(EXTRA_REASON).orEmpty().ifBlank { "已达到停留提醒阈值" }
        val courseTitle = intent.getStringExtra(EXTRA_COURSE).orEmpty()

        setContent {
            PowerCalTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 36.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        if (courseTitle.isNotBlank()) "上课监控提醒 · $courseTitle" else "PowerFocus 专注守护",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                "在「$appLabel」停留已到提醒点",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (stayMinutes > 0) {
                                Text(
                                    "当前连续停留约 $stayMinutes 分钟 · 先做 5 分钟低门槛侦查，帮大脑切回主线。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Single-hand thumb-zone actions at bottom
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (pkg.isNotBlank()) {
                                        MonitorStore.get(applicationContext).logEvent(
                                            MonitorEventLog(
                                                packageName = pkg,
                                                appLabel = appLabel,
                                                occurredAtMillis = System.currentTimeMillis(),
                                                stayMinutes = stayMinutes,
                                                action = "RETURNED_FOCUS",
                                                courseTitle = courseTitle.ifBlank { null }
                                            )
                                        )
                                    }
                                    val launchFocus = Intent(this@MonitorOverlayActivity, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                        putExtra(MainActivity.EXTRA_LAUNCH_FOCUS_TITLE, courseTitle.ifBlank { "回到当下任务" })
                                    }
                                    startActivity(launchFocus)
                                    finish()
                                },
                                modifier = Modifier.fillMaxWidth().height(54.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Default.Bolt, null)
                                Spacer(Modifier.width(6.dp))
                                Text("回到专注 · 5 分钟侦查", fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (pkg.isNotBlank()) {
                                        val store = MonitorStore.get(applicationContext)
                                        store.recordSnooze(pkg, durationMinutes = 3)
                                        store.logEvent(
                                            MonitorEventLog(
                                                packageName = pkg,
                                                appLabel = appLabel,
                                                occurredAtMillis = System.currentTimeMillis(),
                                                stayMinutes = stayMinutes,
                                                action = "SNOOZED",
                                                courseTitle = courseTitle.ifBlank { null }
                                            )
                                        )
                                    }
                                    finish()
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("宽限 3 分钟后再提醒") }
                            TextButton(
                                onClick = {
                                    val home = Intent(Intent.ACTION_MAIN).apply {
                                        addCategory(Intent.CATEGORY_HOME)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching { startActivity(home) }
                                    finish()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("返回手机桌面") }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_PACKAGE = "extra_pkg"
        private const val EXTRA_LABEL = "extra_label"
        private const val EXTRA_STAY_MIN = "extra_stay_min"
        private const val EXTRA_REASON = "extra_reason"
        private const val EXTRA_COURSE = "extra_course"

        fun createIntent(
            context: Context,
            packageName: String,
            appLabel: String,
            stayMinutes: Int,
            reason: String,
            courseTitle: String? = null
        ): Intent = Intent(context, MonitorOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_PACKAGE, packageName)
            putExtra(EXTRA_LABEL, appLabel)
            putExtra(EXTRA_STAY_MIN, stayMinutes)
            putExtra(EXTRA_REASON, reason)
            if (!courseTitle.isNullOrBlank()) putExtra(EXTRA_COURSE, courseTitle)
        }
    }
}
