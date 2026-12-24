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

class TodaySummaryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = runCatching { WidgetSnapshots.loadTodaySummary(context) }
            .getOrElse { TodaySummarySnapshot("今日摘要", 0, 0, 0, 0, "未设置专注链") }
        provideContent { TodaySummaryContent(context, snapshot) }
    }
}

@Composable
private fun TodaySummaryContent(context: Context, s: TodaySummarySnapshot) {
    val openApp = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    )
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF0F172A)))
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(openApp)
    ) {
        Text(
            text = "今日摘要 · ${s.dateLabel}",
            style = TextStyle(
                color = ColorProvider(Color(0xFF93C5FD)),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            StatTile("日程", "${s.todayEventCount}", GlanceModifier.defaultWeight())
            StatTile("待处理", "${s.pendingDraftCount}", GlanceModifier.defaultWeight())
            StatTile("专注", "${s.todayFocusMinutes}m", GlanceModifier.defaultWeight())
            StatTile("连胜", "${s.bestStreakDays}天", GlanceModifier.defaultWeight())
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            text = "活跃链：${s.activeChainTitle}",
            maxLines = 1,
            style = TextStyle(color = ColorProvider(Color(0xFFCBD5E1)), fontSize = 11.sp)
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: GlanceModifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = TextStyle(
                color = ColorProvider(Color.White),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = label,
            style = TextStyle(color = ColorProvider(Color(0xFF94A3B8)), fontSize = 11.sp)
        )
    }
}

class TodaySummaryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodaySummaryWidget()
}
