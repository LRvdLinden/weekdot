package nl.lrvdlinden.weekdot.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.ViewMode
import nl.lrvdlinden.weekdot.core.WeekLayout
import nl.lrvdlinden.weekdot.core.t
import java.time.LocalDate
import java.time.YearMonth

/** The calendar: title bar, the chosen view (swipe for the next or previous period) and the floating bottom bar. */
@Composable
fun MainScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    var anchor by Nav.anchor
    val view = settings.lastView ?: settings.defaultView
    val revision by App.repo.revision.collectAsState()
    val weather by App.weather.days.collectAsState()
    LaunchedEffect(settings.showWeather, settings.weatherCity, settings.temperatureUnit) { runCatching { App.weather.refresh() } }

    fun step(dir: Int) {
        anchor = when (view) {
            ViewMode.DAY -> anchor.plusDays(dir.toLong())
            ViewMode.DAYS -> anchor.plusDays(dir.toLong() * settings.multiDayCount)
            ViewMode.WEEK -> anchor.plusWeeks(dir.toLong())
            ViewMode.WEEKS -> anchor.plusWeeks(dir.toLong() * settings.multiWeekCount)
            ViewMode.MONTH, ViewMode.MONTH_LIST -> anchor.plusMonths(dir.toLong())
            ViewMode.QUARTER -> if (settings.quarterFromThisWeek) anchor.plusWeeks(13L * dir) else anchor.plusMonths(3L * dir)
            ViewMode.YEAR -> anchor.plusYears(dir.toLong())
            ViewMode.LIST -> anchor.plusWeeks(dir.toLong() * 2)
        }
    }

    val title = periodTitle(view, anchor, settings)
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        // title bar
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable {
                DatePickerDialog(context, { _, y, m, d -> anchor = LocalDate.of(y, m + 1, d) }, anchor.year, anchor.monthValue - 1, anchor.dayOfMonth).show()
            }) {
                Text(title.first, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1)
                if (title.second.isNotEmpty()) Text(title.second, fontSize = 13.sp, color = c.accent, fontWeight = FontWeight.SemiBold)
            }
            val isToday = when (view) {
                ViewMode.DAY -> anchor == Dates.today()
                ViewMode.YEAR -> anchor.year == Dates.today().year
                ViewMode.QUARTER -> quarterRange(anchor, settings).let { r -> !Dates.today().isBefore(r.first) && Dates.today().isBefore(r.second) }
                ViewMode.MONTH, ViewMode.MONTH_LIST -> YearMonth.from(anchor) == YearMonth.now()
                else -> Dates.startOfWeek(anchor, settings.weekStart) == Dates.startOfWeek(Dates.today(), settings.weekStart)
            }
            if (!isToday) Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.14f)).clickable { anchor = Dates.today() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(t("Today"), color = c.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
            IconButton({ Nav.push(Screen.Calendars) }) { Icon(Icons.Filled.CalendarMonth, t("Calendars"), tint = c.accent) }
            IconButton({ Nav.push(Screen.Settings) }) { Icon(Icons.Filled.Settings, t("Settings"), tint = c.accent) }
        }

        var drag by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(view) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -120) step(1) else if (drag > 120) step(-1); drag = 0f },
                    onHorizontalDrag = { _, d -> drag += d },
                )
            },
        ) {
            val open: (nl.lrvdlinden.weekdot.core.EventItem) -> Unit = { Nav.push(Screen.Detail(it)) }
            val add: (java.time.LocalDateTime, Boolean) -> Unit = { start, allDay -> Nav.push(Screen.Editor(start = start, allDay = allDay)) }
            when (view) {
                ViewMode.WEEK -> if (settings.weekLayout == WeekLayout.GRID) WeekGrid(anchor, settings, revision, weather, open, add)
                    else TimeGrid(Dates.startOfWeek(anchor, settings.weekStart), settings.weekDayCount.coerceIn(5, 7), settings, revision, weather, open, add)
                ViewMode.DAY -> TimeGrid(anchor, 1, settings, revision, weather, open, add)
                ViewMode.DAYS -> TimeGrid(anchor, settings.multiDayCount, settings, revision, weather, open, add)
                ViewMode.WEEKS -> WeeksView(anchor, settings, revision, open) { anchor = it; setView(ViewMode.DAY) }
                ViewMode.MONTH -> MonthView(anchor, settings, revision, weather, mini = true, open = open, onDay = { anchor = it })
                ViewMode.MONTH_LIST -> MonthView(anchor, settings, revision, weather, mini = false, open = open, onDay = { anchor = it })
                ViewMode.QUARTER -> QuarterView(anchor, settings, revision)
                ViewMode.YEAR -> YearView(anchor.year, settings, revision) { anchor = it; setView(ViewMode.MONTH) }
                ViewMode.LIST -> ListView(anchor, settings, revision, weather, open)
            }
        }
    }
    BottomBar(view, Modifier.fillMaxSize())
}

fun setView(v: ViewMode) = App.settings.update { it.copy(lastView = v) }

private fun periodTitle(view: ViewMode, anchor: LocalDate, s: AppSettings): Pair<String, String> {
    val week = { d: LocalDate -> t("Week %lld", Dates.weekNumber(d)) }
    return when (view) {
        ViewMode.DAY -> Fmt.weekdayLong(anchor).let { with(Fmt) { it.cap() } } + " " + Fmt.dayMonth(anchor) to (if (s.showWeekNumbers) week(anchor) else "")
        ViewMode.YEAR -> anchor.year.toString() to ""
        ViewMode.QUARTER -> {
            val r = quarterRange(anchor, s)
            if (s.quarterFromThisWeek) Fmt.dayMonth(r.first) + " – " + Fmt.dayMonth(r.second.minusDays(1)) to (if (s.showWeekNumbers) t("Week %lld", Dates.weekNumber(r.first)) else "")
            else t("Quarter %lld", (r.first.monthValue - 1) / 3 + 1) + " " + r.first.year to ""
        }
        ViewMode.MONTH, ViewMode.MONTH_LIST -> Fmt.monthYear(YearMonth.from(anchor)) to ""
        ViewMode.DAYS -> {
            val end = anchor.plusDays(s.multiDayCount - 1L)
            Fmt.dayMonth(anchor) + " – " + Fmt.dayMonth(end) to (if (s.showWeekNumbers) week(anchor) else "")
        }
        ViewMode.WEEKS -> {
            val st = Dates.startOfWeek(anchor, s.weekStart)
            Fmt.monthYear(YearMonth.from(st.plusDays(3))) to (if (s.showWeekNumbers) week(st) + " – " + Dates.weekNumber(st.plusWeeks(s.multiWeekCount - 1L)) else "")
        }
        ViewMode.LIST -> Fmt.monthYear(YearMonth.from(anchor)) to ""
        ViewMode.WEEK -> {
            val st = Dates.startOfWeek(anchor, s.weekStart)
            Fmt.monthYear(YearMonth.from(st.plusDays(3))) to (if (s.showWeekNumbers) week(st.plusDays(3)) else "")
        }
    }
}

/** Floating bar: Views menu, Add, Search. */
@Composable
private fun BottomBar(view: ViewMode, modifier: Modifier) {
    val c = LocalWeekdot.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier.navigationBarsPadding().padding(bottom = 12.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.shadow(10.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(c.bar).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).clickable { menu = true }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ViewAgenda, null, tint = c.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t(view.titleKey), color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                DropdownMenu(menu, { menu = false }) {
                    ViewMode.entries.forEach { v ->
                        DropdownMenuItem(
                            text = { Text(t(v.titleKey)) },
                            trailingIcon = { if (v == view) Icon(Icons.Filled.Check, null, tint = c.accent) },
                            onClick = { menu = false; setView(v) },
                        )
                    }
                    androidx.compose.material3.HorizontalDivider()
                    // 1.1.2: insights in the week, month or year
                    DropdownMenuItem(
                        text = { Text(t("Insights")) },
                        leadingIcon = { Icon(Icons.Filled.Insights, null, tint = c.accent) },
                        onClick = { menu = false; Nav.push(Screen.Insights) },
                    )
                    // 1.1.0: print the week or month, or save it as a PDF
                    val activity = LocalContext.current as? android.app.Activity
                    DropdownMenuItem(
                        text = { Text(t("Print or Save as PDF…") + " · " + t("Week")) },
                        onClick = { menu = false; activity?.let { nl.lrvdlinden.weekdot.sync.Printing.print(it, false, Nav.anchor.value) } },
                    )
                    DropdownMenuItem(
                        text = { Text(t("Print or Save as PDF…") + " · " + t("Month")) },
                        onClick = { menu = false; activity?.let { nl.lrvdlinden.weekdot.sync.Printing.print(it, true, Nav.anchor.value) } },
                    )
                }
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(c.accent).clickable { Nav.push(Screen.Editor(start = defaultStart(Nav.anchor.value))) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Add, t("New Event"), tint = Color.White, modifier = Modifier.size(28.dp)) }
            // 1.1.2: Quick Add — type a sentence or paste a message
            Box(
                Modifier.clip(RoundedCornerShape(50)).clickable { Nav.push(Screen.QuickAdd) }.padding(12.dp),
            ) { Icon(Icons.Filled.EditNote, t("Quick Add"), tint = c.accent) }
            Box(
                Modifier.clip(RoundedCornerShape(50)).clickable { Nav.push(Screen.Search) }.padding(12.dp),
            ) { Icon(Icons.Filled.Search, t("Search"), tint = c.accent) }
        }
    }
}

/** The next whole hour on [day] (today) or 09:00 on another day. */
fun defaultStart(day: LocalDate): java.time.LocalDateTime =
    if (day == Dates.today()) java.time.LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
    else day.atTime(9, 0)
