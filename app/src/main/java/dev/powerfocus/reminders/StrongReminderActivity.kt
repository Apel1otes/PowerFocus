package dev.powerfocus.reminders

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.powerfulcalendar.MainActivity
import dev.powerfulcalendar.reminders.AlarmContract
import dev.powerfulcalendar.reminders.NotificationHelper
import dev.powerfulcalendar.reminders.ReminderReceiver
import dev.powerfocus.ergonomics.ErgonomicsPrefs
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Wakeup-style full-screen high-contrast Alarm Big Card.
 * Features:
 *  - Large tabular time hero + left accent border card
 *  - Customizable accent color swatch persisted in [StrongReminderPrefs]
 *  - TTS script preview + immediate alarm-stream audition / stop
 *  - Thumb-zone primary Dismiss, Focus launch (synced with [ErgonomicsPrefs]), and 5/10/15m Snooze
 */
class StrongReminderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        val eventSeq = intent.getLongExtra(AlarmContract.EXTRA_EVENT_SEQ, -1L)
        val revision = intent.getLongExtra(AlarmContract.EXTRA_REVISION, -1L)
        val occurrenceKey = intent.getStringExtra(AlarmContract.EXTRA_OCCURRENCE_KEY).orEmpty()
        val triggerId = intent.getStringExtra(AlarmContract.EXTRA_TRIGGER_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "时间提醒" }
        val summary = intent.getStringExtra(EXTRA_SUMMARY).orEmpty()
        val location = intent.getStringExtra(EXTRA_LOCATION).orEmpty()
        val notes = intent.getStringExtra(EXTRA_NOTES).orEmpty()
        val kindLabel = intent.getStringExtra(EXTRA_KIND_LABEL).orEmpty().ifBlank { "闹钟强提醒大卡" }
        val clockHero = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

        setContent {
            val initialSettings = remember { StrongReminderPrefs.load(applicationContext) }
            val ergo = remember { ErgonomicsPrefs.load(applicationContext) }
            var accentHex by remember { mutableLongStateOf(initialSettings.accentColorHex) }
            val accentColor = Color(accentHex)
            val ttsScript = remember(title, location, summary) {
                StrongReminderPrefs.renderTtsScript(initialSettings.ttsTemplate, title, location, summary)
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF181A18))
                        .systemBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Alarm,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    "PowerFocus · $kindLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFB4B7AE)
                                )
                            }
                            Text(
                                clockHero,
                                style = MaterialTheme.typography.displayMedium.copy(
                                    fontSize = 48.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = Color(0xFFF8F8F5)
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        // High-contrast flat card with selectable left accent spine
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF232623),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                Box(
                                    Modifier
                                        .width(5.dp)
                                        .fillMaxHeight()
                                        .background(accentColor)
                                )
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFF8F8F5)
                                    )
                                    if (summary.isNotBlank()) {
                                        Text(
                                            summary,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accentColor
                                        )
                                    }
                                    if (location.isNotBlank()) {
                                        Text(
                                            "地点：$location",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = Color(0xFFD5D8D0)
                                        )
                                    }
                                    if (notes.isNotBlank()) {
                                        Text(
                                            notes.take(240),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color(0xFFB4B7AE)
                                        )
                                    }

                                    // TTS script preview + replay button
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF1C1F1C),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "闹钟流语音播报",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF9CA397)
                                                )
                                                Text(
                                                    ttsScript,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color(0xFFD5D8D0)
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { AlarmTtsService.speak(this@StrongReminderActivity, ttsScript) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) { Text("播报") }
                                        }
                                    }

                                    // Accent color swatch selector
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "卡片强调色",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFFB4B7AE)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            StrongReminderPrefs.ACCENT_PALETTE.forEach { (_, hex) ->
                                                val selected = accentHex == hex
                                                Box(
                                                    Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(hex))
                                                        .border(
                                                            width = if (selected) 2.5.dp else 1.dp,
                                                            color = if (selected) Color.White else Color.Transparent,
                                                            shape = CircleShape
                                                        )
                                                        .clickable {
                                                            accentHex = hex
                                                            StrongReminderPrefs.save(
                                                                applicationContext,
                                                                StrongReminderPrefs.load(applicationContext)
                                                                    .copy(accentColorHex = hex)
                                                            )
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // Ergonomic thumb-zone controls
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    AlarmTtsService.stop(this@StrongReminderActivity)
                                    if (eventSeq > 0L) {
                                        NotificationHelper.cancelReminder(this@StrongReminderActivity, eventSeq)
                                    }
                                    finish()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.Check, null)
                                Spacer(Modifier.width(8.dp))
                                Text("知道了 · 停止播报", style = MaterialTheme.typography.titleMedium)
                            }

                            FilledTonalButton(
                                onClick = {
                                    AlarmTtsService.stop(this@StrongReminderActivity)
                                    if (eventSeq > 0L) {
                                        NotificationHelper.cancelReminder(this@StrongReminderActivity, eventSeq)
                                    }
                                    startActivity(
                                        Intent(this@StrongReminderActivity, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                            putExtra(MainActivity.EXTRA_LAUNCH_FOCUS_TITLE, title)
                                            if (eventSeq > 0L) putExtra(MainActivity.EXTRA_LAUNCH_FOCUS_SEQ, eventSeq)
                                        }
                                    )
                                    finish()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("专注 ${ergo.defaultScoutMinutes} 分钟")
                            }

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(5, 10, 15).forEach { mins ->
                                    OutlinedButton(
                                        onClick = {
                                            AlarmTtsService.stop(this@StrongReminderActivity)
                                            if (eventSeq > 0L && occurrenceKey.isNotBlank()) {
                                                sendBroadcast(
                                                    Intent(this@StrongReminderActivity, ReminderReceiver::class.java).apply {
                                                        action = AlarmContract.ACTION_SNOOZE
                                                        putExtra(AlarmContract.EXTRA_EVENT_SEQ, eventSeq)
                                                        putExtra(AlarmContract.EXTRA_REVISION, revision)
                                                        putExtra(AlarmContract.EXTRA_OCCURRENCE_KEY, occurrenceKey)
                                                        putExtra(AlarmContract.EXTRA_TRIGGER_ID, triggerId)
                                                        putExtra(AlarmContract.EXTRA_INSTANT, System.currentTimeMillis())
                                                    }
                                                )
                                            }
                                            finish()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        Text("${mins} 分钟后", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "pf_title"
        const val EXTRA_SUMMARY = "pf_summary"
        const val EXTRA_LOCATION = "pf_location"
        const val EXTRA_NOTES = "pf_notes"
        const val EXTRA_KIND_LABEL = "pf_kind_label"

        fun createIntent(
            context: Context,
            eventSeq: Long,
            revision: Long,
            occurrenceKey: String,
            triggerId: String,
            title: String,
            summary: String,
            location: String,
            notes: String,
            kindLabel: String
        ): Intent = Intent(context, StrongReminderActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AlarmContract.EXTRA_EVENT_SEQ, eventSeq)
            putExtra(AlarmContract.EXTRA_REVISION, revision)
            putExtra(AlarmContract.EXTRA_OCCURRENCE_KEY, occurrenceKey)
            putExtra(AlarmContract.EXTRA_TRIGGER_ID, triggerId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_SUMMARY, summary)
            putExtra(EXTRA_LOCATION, location)
            putExtra(EXTRA_NOTES, notes)
            putExtra(EXTRA_KIND_LABEL, kindLabel)
        }
    }
}
