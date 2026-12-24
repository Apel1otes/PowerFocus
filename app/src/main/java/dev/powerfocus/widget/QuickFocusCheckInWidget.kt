package dev.powerfocus.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.powerfulcalendar.MainActivity
import dev.powerfocus.focus.FocusStore
import java.time.LocalDate
import java.time.ZoneId

private val CHECKIN_ID_KEY = ActionParameters.Key<String>("checkin_id")

class IncrementCheckInAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val id = parameters[CHECKIN_ID_KEY] ?: return
        FocusStore.get(context).adjustCheckInMinutes(id, LocalDate.now(ZoneId.systemDefault()), 5)
        WidgetRefresher.refreshAll(context)
    }
}

class QuickFocusCheckInWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = runCatching { WidgetSnapshots.loadQuickFocus(context) }
            .getOrElse { QuickFocusSnapshot(0, emptyList()) }
        provideContent { QuickFocusContent(context, snapshot) }
    }
}

@Composable
private fun QuickFocusContent(context: Context, snapshot: QuickFocusSnapshot) {
    val startScout = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_LAUNCH_FOCUS_TITLE, "快捷 5 分钟侦查")
        }
    )
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF141D2E)))
            .cornerRadius(20.dp)
            .padding(14.dp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "今日专注 ${snapshot.todayFocusMinutes}m",
                style = TextStyle(
                    color = ColorProvider(Color(0xFFBAE6FD)),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .background(ColorProvider(Color(0xFF2563EB)))
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .clickable(startScout)
            ) {
                Text(
                    text = "⚡ 5分侦查",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        if (snapshot.checkIns.isEmpty()) {
            Text(
                text = "在专注页添加每日打卡项后，可在此一键 +5 分钟。",
                style = TextStyle(color = ColorProvider(Color(0xFF94A3B8)), fontSize = 12.sp)
            )
        } else {
            snapshot.checkIns.take(2).forEach { item ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.title} (${item.todayMinutes}/${item.targetMinutes}m)",
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp)
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .background(ColorProvider(Color(0xFF1E3A5F)))
                            .cornerRadius(10.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clickable(
                                actionRunCallback<IncrementCheckInAction>(
                                    actionParametersOf(CHECKIN_ID_KEY to item.id)
                                )
                            )
                    ) {
                        Text(
                            text = "+5m",
                            style = TextStyle(
                                color = ColorProvider(Color(0xFF7DD3FC)),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}

class QuickFocusCheckInWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickFocusCheckInWidget()
}
