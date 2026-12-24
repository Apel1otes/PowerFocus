package dev.powerfocus.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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

class TodayTimelineWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = runCatching { WidgetSnapshots.loadTodayTimeline(context) }
            .getOrElse { TodayTimelineSnapshot("今日时间轴", emptyList(), 0) }
        provideContent { TodayTimelineContent(context, snapshot) }
    }
}

@Composable
private fun TodayTimelineContent(context: Context, snapshot: TodayTimelineSnapshot) {
    val openApp = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    )
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF101929)))
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(openApp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PowerFocus · ${snapshot.dateLabel}",
                style = TextStyle(
                    color = ColorProvider(Color(0xFF93C5FD)),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = "${snapshot.totalTodayCount} 项",
                style = TextStyle(color = ColorProvider(Color(0xFFCBD5E1)), fontSize = 12.sp)
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        if (snapshot.rows.isEmpty()) {
            Text(
                text = "今日暂无未完成日程，适合来一段 5 分钟侦查专注。",
                style = TextStyle(color = ColorProvider(Color(0xFF94A3B8)), fontSize = 12.sp)
            )
        } else {
            snapshot.rows.forEach { row ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.timeLabel,
                        style = TextStyle(
                            color = ColorProvider(Color(0xFF7DD3FC)),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        text = row.title,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp)
                    )
                }
            }
        }
    }
}

class TodayTimelineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayTimelineWidget()
}
