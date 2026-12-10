package nl.lrvdlinden.weekdot.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as DayNight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.MainActivity
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.t
import java.time.LocalDate
import java.time.YearMonth

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun updateAll(context: Context) {
        App.init(context)
        L.init(context)
        TodayWidget().updateAll(context)
        UpNextWidget().updateAll(context)
        MonthWidget().updateAll(context)
        ClockWidget.updateAll(context)
    }

    fun requestUpdate(context: Context) {
        scope.launch { runCatching { updateAll(context) } }
    }

    val red = ColorProvider(Color(0xFFE8352F))
    val text = DayNight(day = Color(0xFF141418), night = Color(0xFFF4F4F6))
    val secondary = DayNight(day = Color(0xFF6E6E78), night = Color(0xFFA3A3AD))
    val background = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
    val soft = DayNight(day = Color(0x0D000000), night = Color(0x14FFFFFF))
}

@Composable
private fun EventLine(e: EventItem, showDay: Boolean = false) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = GlanceModifier.width(4.dp).height(26.dp).background(ColorProvider(Color(e.color))).cornerRadius(2.dp)) {}
        Spacer(GlanceModifier.width(7.dp))
        Column {
            Text(e.displayTitle, maxLines = 1, style = TextStyle(color = Widgets.text, fontSize = 13.sp, fontWeight = FontWeight.Medium))
            val whenText = (if (showDay) Fmt.weekdayDayMonth(e.startDay()) + " · " else "") + if (e.isAllDay) t("All-day") else Fmt.span(e)
            Text(whenText, maxLines = 1, style = TextStyle(color = Widgets.secondary, fontSize = 11.sp))
        }
    }
}

private val openApp = actionStartActivity<MainActivity>()

/** "+" in the widget: a new event in Weekdot (1.1.0). */
@Composable
private fun AddButton(context: Context) {
    val intent = Intent(context, MainActivity::class.java).setAction(nl.lrvdlinden.weekdot.sync.Shortcuts.ACTION_NEW)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    Box(
        GlanceModifier.size(26.dp).cornerRadius(13.dp).background(Widgets.red).clickable(androidx.glance.appwidget.action.actionStartActivity(intent)),
        contentAlignment = Alignment.Center,
    ) {
        Text("+", style = TextStyle(color = ColorProvider(Color.White), fontSize = 18.sp, fontWeight = FontWeight.Bold))
    }
}

/** Today (and tomorrow when there is room). */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        App.init(context)
        val today = LocalDate.now()
        val byDay = if (App.repo.hasPermission()) App.repo.eventsByDay(today, 2) else emptyMap()
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(Widgets.background).padding(12.dp).clickable(openApp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Today").uppercase(L.locale), style = TextStyle(color = Widgets.red, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    Text("  " + Fmt.weekdayDayMonth(today), style = TextStyle(color = Widgets.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                    Spacer(GlanceModifier.defaultWeight())
                    AddButton(context)
                }
                Spacer(GlanceModifier.height(6.dp))
                val list = byDay[today].orEmpty()
                if (list.isEmpty()) Text(t("No events"), style = TextStyle(color = Widgets.secondary, fontSize = 13.sp))
                list.take(6).forEach { EventLine(it) }
                val tomorrow = byDay[today.plusDays(1)].orEmpty()
                if (list.size < 4 && tomorrow.isNotEmpty()) {
                    Spacer(GlanceModifier.height(6.dp))
                    Text(t("Tomorrow").uppercase(L.locale), style = TextStyle(color = Widgets.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                    tomorrow.take(3).forEach { EventLine(it) }
                }
            }
        }
    }
}

/** The next event, with the ones after it. */
class UpNextWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        App.init(context)
        val list = if (App.repo.hasPermission()) App.repo.upcoming(5) else emptyList()
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(Widgets.background).padding(12.dp).clickable(openApp)) {
                Text(t("Up Next").uppercase(L.locale), style = TextStyle(color = Widgets.red, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(6.dp))
                val first = list.firstOrNull()
                if (first == null) {
                    Text(t("No events"), style = TextStyle(color = Widgets.secondary, fontSize = 13.sp))
                } else {
                    Text(first.displayTitle, maxLines = 2, style = TextStyle(color = Widgets.text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
                    val day = first.startDay()
                    val label = when (day) {
                        LocalDate.now() -> t("Today")
                        LocalDate.now().plusDays(1) -> t("Tomorrow")
                        else -> Fmt.weekdayDayMonth(day)
                    }
                    Text(label + " · " + Fmt.span(first), style = TextStyle(color = Widgets.secondary, fontSize = 12.sp))
                    first.location?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 1, style = TextStyle(color = Widgets.secondary, fontSize = 12.sp)) }
                    Spacer(GlanceModifier.height(8.dp))
                    list.drop(1).take(3).forEach { EventLine(it, showDay = true) }
                }
            }
        }
    }
}

/** Mini month with dots for the events. */
class MonthWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        App.init(context)
        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val first = App.settings.value.weekStart
        val gridStart = Dates.startOfWeek(ym.atDay(1), first)
        val weeks = ((java.time.temporal.ChronoUnit.DAYS.between(gridStart, ym.atEndOfMonth()) / 7) + 1).toInt()
        val byDay = if (App.repo.hasPermission()) App.repo.eventsByDay(gridStart, weeks * 7) else emptyMap()
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(Widgets.background).padding(10.dp).clickable(openApp)) {
                Text(Fmt.monthYear(ym), style = TextStyle(color = Widgets.red, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(4.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    Dates.weekdays(first).forEach { d ->
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                            Text(Fmt.weekdayNarrow(d), style = TextStyle(color = Widgets.secondary, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
                for (w in 0 until weeks) {
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (i in 0 until 7) {
                            val day = gridStart.plusDays((w * 7 + i).toLong())
                            val inMonth = day.month == ym.month
                            val events = byDay[day].orEmpty()
                            Column(GlanceModifier.defaultWeight().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                val isToday = day == today
                                Box(
                                    GlanceModifier.size(22.dp).then(if (isToday) GlanceModifier.background(Widgets.red).cornerRadius(11.dp) else GlanceModifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(day.dayOfMonth.toString(), style = TextStyle(
                                        color = if (isToday) ColorProvider(Color.White) else if (inMonth) Widgets.text else Widgets.secondary,
                                        fontSize = 12.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal))
                                }
                                Row {
                                    events.map { it.color }.distinct().take(3).forEach { c ->
                                        Box(GlanceModifier.size(4.dp).background(ColorProvider(Color(c))).cornerRadius(2.dp)) {}
                                        Spacer(GlanceModifier.width(1.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class UpNextWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = UpNextWidget() }
class MonthWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MonthWidget() }

/**
 * Date & Clock: today's date and a live clock with seconds (Android's TextClock keeps ticking in the widget by itself),
 * with the next events. Follows Settings › Time (24-hour or AM/PM).
 */
class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        App.init(context)
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        fun updateAll(context: Context) {
            val m = AppWidgetManager.getInstance(context)
            val ids = m.getAppWidgetIds(ComponentName(context, ClockWidget::class.java))
            for (id in ids) m.updateAppWidget(id, views(context))
        }

        private val rows = listOf(
            Triple(R.id.ev1, R.id.ev1_bar, R.id.ev1_time), Triple(R.id.ev2, R.id.ev2_bar, R.id.ev2_time),
            Triple(R.id.ev3, R.id.ev3_bar, R.id.ev3_time), Triple(R.id.ev4, R.id.ev4_bar, R.id.ev4_time),
        )

        fun views(context: Context): RemoteViews {
            App.init(context)
            val today = LocalDate.now()
            val v = RemoteViews(context.packageName, R.layout.widget_clock)
            v.setTextViewText(R.id.weekday, Fmt.weekdayLong(today).uppercase(L.locale))
            v.setTextViewText(R.id.day, today.dayOfMonth.toString())
            v.setTextViewText(R.id.month, Fmt.month(YearMonth.from(today)))
            val h24 = Fmt.uses24
            val fmt: CharSequence = if (h24) "HH:mm:ss" else "h:mm:ss a"
            v.setCharSequence(R.id.clock, "setFormat24Hour", fmt)
            v.setCharSequence(R.id.clock, "setFormat12Hour", fmt)
            val list = if (App.repo.hasPermission()) App.repo.upcoming(4, 7) else emptyList()
            rows.forEachIndexed { i, (title, bar, time) ->
                val e = list.getOrNull(i)
                if (e == null) {
                    v.setViewVisibility(title, android.view.View.GONE); v.setViewVisibility(bar, android.view.View.GONE); v.setViewVisibility(time, android.view.View.GONE)
                } else {
                    v.setViewVisibility(title, android.view.View.VISIBLE); v.setViewVisibility(bar, android.view.View.VISIBLE); v.setViewVisibility(time, android.view.View.VISIBLE)
                    v.setTextViewText(title, e.displayTitle)
                    v.setInt(bar, "setBackgroundColor", e.color)
                    val d = e.startDay()
                    val day = if (d == today) "" else Fmt.weekdayShort(d) + " "
                    v.setTextViewText(time, day + if (e.isAllDay) t("All-day") else Fmt.time(e.start))
                }
            }
            v.setViewVisibility(R.id.empty, if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE)
            v.setTextViewText(R.id.empty, t("No events"))
            val open = PendingIntent.getActivity(context, 7, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.root, open)
            return v
        }
    }
}
