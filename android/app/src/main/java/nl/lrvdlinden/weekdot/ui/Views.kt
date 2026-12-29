package nl.lrvdlinden.weekdot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.data.WeatherService
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

typealias Weather = Map<LocalDate, WeatherService.Day>
typealias Open = (EventItem) -> Unit
typealias Add = (LocalDateTime, Boolean) -> Unit

/** Loads the events of a range off the main thread; reloads when the calendar changes. */
@Composable
fun eventsFor(from: LocalDate, days: Int, revision: Int, settings: AppSettings): Map<LocalDate, List<EventItem>> {
    val state = produceState(initialValue = emptyMap<LocalDate, List<EventItem>>(), from, days, revision, settings) {
        value = withContext(Dispatchers.IO) { App.repo.eventsByDay(from, days) }
    }
    return state.value
}

@Composable
private fun WeatherBadge(day: LocalDate, weather: Weather, settings: AppSettings) {
    if (!settings.showWeather) return
    val w = weather[day] ?: return
    Text("${w.symbol} ${w.maxText}", fontSize = 11.sp, color = LocalWeekdot.current.secondary, maxLines = 1)
}

// ---------------------------------------------------------------- Week (grid)

/** WeekCal-style week: three days on the left, two on the right and the weekend sharing the last box (or per row, see WeekGridOrder). */
@Composable
fun WeekGrid(anchor: LocalDate, settings: AppSettings, revision: Int, weather: Weather, open: Open, add: Add) {
    val start = Dates.startOfWeek(anchor, settings.weekStart)
    val map = eventsFor(start, 7, revision, settings)
    val days = (0 until 7).map { start.plusDays(it.toLong()) }
    Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 84.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // the five weekdays in order, the weekend (Saturday and Sunday) shares the last box, whatever the first day of the week
        val work = days.filterNot { Dates.isWeekend(it) }
        val weekend = days.filter { Dates.isWeekend(it) }
        // 1.1.1 "Left to Right": the weekdays run per row (Mon Tue / Wed Thu / Fri Sat-Sun) instead of per column
        val across = settings.weekGridOrder == nl.lrvdlinden.weekdot.core.WeekGridOrder.ROWS
        val left = if (across) work.filterIndexed { i, _ -> i % 2 == 0 } else work.take(3)
        val right = if (across) work.filterIndexed { i, _ -> i % 2 == 1 } else work.drop(3)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in left) DayBox(d, map[d].orEmpty(), settings, weather, open, add, Modifier.weight(1f))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in right) DayBox(d, map[d].orEmpty(), settings, weather, open, add, Modifier.weight(1f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in weekend) DayBox(d, map[d].orEmpty(), settings, weather, open, add, Modifier.weight(1f), compact = true)
            }
        }
    }
}

@Composable
private fun DayBox(day: LocalDate, events: List<EventItem>, settings: AppSettings, weather: Weather, open: Open, add: Add, modifier: Modifier, compact: Boolean = false) {
    val c = LocalWeekdot.current
    val today = day == Dates.today()
    val bg = when {
        today && settings.highlightToday -> c.accent.copy(alpha = 0.10f).compositeOver(c.card)   // 1.1.5
        settings.shadeWeekends && Dates.isWeekend(day) -> c.weekend.let { if (c.dark) c.card.copy(alpha = 0.7f) else it }
        else -> c.card
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
            .let { if (today) it.border(1.5.dp, c.accent, RoundedCornerShape(12.dp)) else it }
            .pointerInput(day) { detectTapGestures(onDoubleTap = { add(defaultStart(day), false) }, onLongPress = { add(defaultStart(day), false) }, onTap = { Nav.anchor.value = day; setView(nl.lrvdlinden.weekdot.core.ViewMode.DAY) }) }
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Fmt.weekdayShort(day).uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = if (today) c.accent else c.secondary,
            )
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.clip(CircleShape).background(if (today) c.accent else Color.Transparent).padding(horizontal = 5.dp, vertical = 0.dp),
            ) { Text(day.dayOfMonth.toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (today) Color.White else c.text) }
            Spacer(Modifier.weight(1f))
            WeatherBadge(day, weather, settings)
        }
        Spacer(Modifier.height(3.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            events.forEach { e -> EventChip(e, settings.eventStyle, showTime = !compact, onClick = { open(e) }) }
            if (events.isEmpty() && !compact) Text("", fontSize = 11.sp)
        }
    }
}

// ---------------------------------------------------------------- Time grid (Day, Multiple Days, Week timeline)

@Composable
fun TimeGrid(start: LocalDate, count: Int, settings: AppSettings, revision: Int, weather: Weather, open: Open, add: Add) {
    val c = LocalWeekdot.current
    val map = eventsFor(start, count, revision, settings)
    val days = (0 until count).map { start.plusDays(it.toLong()) }
    val hour = settings.hourHeight.coerceIn(30, 120).dp
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(start, count) { scroll.scrollTo(with(density) { (hour * settings.dayStartHour.coerceIn(0, 20)).roundToPx() }) }
    var now by remember { mutableStateOf(LocalTime.now()) }
    // 1.1.5 (121): live time, updated at the start of every minute
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(60_000L - (System.currentTimeMillis() % 60_000L) + 50)
        }
    }
    // 1.1.5 (121): a second hour column of its own for the second time zone, so the times never overlap
    val second = settings.secondTimeZone?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
    val primaryGutter = 46.dp
    val secondGutter = 42.dp
    val gutter = if (second != null) primaryGutter + secondGutter else primaryGutter
    val nowVisible = settings.nowLineAllDays && days.contains(Dates.today())
    fun nearNow(h: Int) = nowVisible && kotlin.math.abs(now.hour * 60 + now.minute - h * 60) < 14
    fun secondLabel(h: Int): String {
        val z = second ?: return ""
        val t = start.atTime(h, 0).atZone(java.time.ZoneId.systemDefault()).withZoneSameInstant(z).toLocalTime()
        return if (t.minute == 0) Fmt.hourLabel(t.hour) else Fmt.time(t)
    }

    Column(Modifier.fillMaxSize()) {
        // day headers + all-day events
        Row(Modifier.fillMaxWidth().padding(end = 6.dp)) {
            if (second != null) {
                Row(Modifier.width(gutter).padding(top = 4.dp)) {
                    Text(java.time.ZoneId.systemDefault().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                        Modifier.width(primaryGutter - 4.dp), fontSize = 9.sp, color = c.secondary, textAlign = TextAlign.End, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    Text(settings.secondZoneLabel, Modifier.width(secondGutter - 4.dp), fontSize = 9.sp, color = c.secondary, textAlign = TextAlign.End, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
            } else Spacer(Modifier.width(gutter))
            days.forEach { d ->
                val today = d == Dates.today()
                val lit = today && settings.highlightToday && count > 1   // 1.1.5
                Column(
                    Modifier.weight(1f).padding(horizontal = 1.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (lit) c.accent.copy(alpha = 0.12f) else Color.Transparent).padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (count > 1) {
                        Text(Fmt.weekdayShort(d).uppercase(), fontSize = 11.sp, color = if (today) c.accent else c.secondary, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.size(28.dp).clip(CircleShape).background(if (today) c.accent else Color.Transparent).clickable { Nav.anchor.value = d; setView(nl.lrvdlinden.weekdot.core.ViewMode.DAY) }, contentAlignment = Alignment.Center) {
                            Text(d.dayOfMonth.toString(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (today) Color.White else c.text)
                        }
                    }
                    WeatherBadge(d, weather, settings)
                    map[d].orEmpty().filter { it.isAllDay }.take(3).forEach { e ->
                        EventChip(e, settings.eventStyle, Modifier.padding(top = 2.dp)) { open(e) }
                    }
                    val more = map[d].orEmpty().count { it.isAllDay } - 3
                    if (more > 0) Text(t("+%lld more", more), fontSize = 10.sp, color = c.secondary)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(hour * 24 + 90.dp)) {
                // hour lines and labels
                for (h in 0..24) {
                    Row(Modifier.offset(y = hour * h).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            if (h in 1..23 && !nearNow(h)) Fmt.hourLabel(h) else "", fontSize = 10.sp, color = c.secondary, textAlign = TextAlign.End,
                            maxLines = 1, modifier = Modifier.width(primaryGutter - 6.dp).offset(y = (-7).dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        if (second != null) {
                            Text(
                                if (h in 1..23 && !nearNow(h)) secondLabel(h) else "", fontSize = 10.sp, color = c.secondary.copy(alpha = 0.7f), textAlign = TextAlign.End,
                                maxLines = 1, modifier = Modifier.width(secondGutter - 6.dp).offset(y = (-7).dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Box(Modifier.weight(1f).height(0.5.dp).background(c.separator))
                    }
                }
                // 1.1.5: thin dashed line at every half hour
                if (settings.halfHourLines) {
                    val dash = with(density) { 3.dp.toPx() }
                    val line = c.separator.copy(alpha = 0.6f)
                    for (h in 0 until 24) {
                        Canvas(Modifier.offset(y = hour * h + hour / 2).padding(start = gutter, end = 6.dp).fillMaxWidth().height(1.dp)) {
                            drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
                                strokeWidth = 0.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().height(hour * 24).padding(start = gutter, end = 6.dp)) {
                    days.forEach { d ->
                        val weekend = settings.shadeWeekends && Dates.isWeekend(d) && count > 1
                        val todayTint = settings.highlightToday && d == Dates.today()   // 1.1.5
                        BoxWithConstraints(
                            Modifier.weight(1f).fillMaxHeight().background(
                                when {
                                    todayTint -> c.accent.copy(alpha = if (count > 1) 0.07f else 0.04f)
                                    weekend -> c.weekend.copy(alpha = if (c.dark) 0.35f else 1f)
                                    else -> Color.Transparent
                                }
                            )
                                .pointerInput(d, hour) {
                                    detectTapGestures(onLongPress = { off -> add(d.atTime(slot(off.y, hour.toPx())), false) }, onDoubleTap = { off -> add(d.atTime(slot(off.y, hour.toPx())), false) })
                                },
                        ) {
                            val width = maxWidth
                            val timed = map[d].orEmpty().filter { !it.isAllDay }
                            layout(timed, d).forEach { (e, col, cols) ->
                                val s = e.startLocal(); val en = e.endLocal()
                                val top = if (s.toLocalDate().isBefore(d)) 0f else s.hour + s.minute / 60f
                                val bottom = if (en.toLocalDate().isAfter(d)) 24f else maxOf(en.hour + en.minute / 60f, top + 0.4f)
                                val look = eventLook(e, settings.eventStyle)
                                val w = width / cols
                                Column(
                                    Modifier.offset(x = w * col, y = hour * top).width(w - 2.dp).height(hour * (bottom - top) - 1.dp)
                                        .clip(RoundedCornerShape(6.dp)).background(look.fill)
                                        .let { m -> look.border?.let { m.border(1.dp, it, RoundedCornerShape(6.dp)) } ?: m }
                                        .clickable { open(e) }.padding(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    Text(e.displayTitle, color = look.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
                                    if (bottom - top >= 0.9f) Text(Fmt.time(e.start), color = look.text.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1)
                                    if (bottom - top >= 1.4f && !e.location.isNullOrBlank()) Text(e.location!!, color = look.text.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (d == Dates.today()) {
                                val y = hour * (now.hour + now.minute / 60f)
                                Box(Modifier.offset(y = y - 4.dp, x = (-4).dp).size(8.dp).clip(CircleShape).background(c.accent))
                                Box(Modifier.offset(y = y - 1.dp).fillMaxWidth().height(2.dp).background(c.accent))
                            }
                        }
                    }
                }
                // 1.1.5: the time line also runs, thinner, over the other days, with the time in the gutter
                if (settings.nowLineAllDays && days.contains(Dates.today())) {
                    val y = hour * (now.hour + now.minute / 60f)
                    if (count > 1) {
                        Box(Modifier.offset(y = y - 0.5.dp).padding(start = gutter, end = 6.dp).fillMaxWidth().height(1.dp)
                            .background(c.accent.copy(alpha = 0.45f)))
                    }
                    Box(Modifier.offset(y = y - 8.dp).width(primaryGutter - 2.dp), contentAlignment = Alignment.CenterEnd) {
                        Text(
                            Fmt.time(now), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accent).padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                    }
                    if (second != null) {
                        val t2 = java.time.ZonedDateTime.now().withZoneSameInstant(second).toLocalTime()
                        Box(Modifier.offset(x = primaryGutter, y = y - 8.dp).width(secondGutter - 2.dp), contentAlignment = Alignment.CenterEnd) {
                            Text(
                                Fmt.time(t2), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = c.accent, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, c.accent, RoundedCornerShape(50)).padding(horizontal = 3.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun slot(y: Float, hourPx: Float): LocalTime {
    val minutes = ((y / hourPx) * 60).toInt().coerceIn(0, 23 * 60 + 30)
    return LocalTime.of(minutes / 60, (minutes % 60) / 30 * 30)
}

/** Side-by-side columns for overlapping events: (event, column, columns in its group). */
private fun layout(events: List<EventItem>, day: LocalDate): List<Triple<EventItem, Int, Int>> {
    val sorted = events.sortedWith(compareBy({ it.start }, { -it.end }))
    val out = mutableListOf<Triple<EventItem, Int, Int>>()
    var group = mutableListOf<Pair<EventItem, Int>>()
    var groupEnd = Long.MIN_VALUE
    val colEnds = mutableListOf<Long>()
    fun flush() {
        val n = (group.maxOfOrNull { it.second } ?: 0) + 1
        group.forEach { out += Triple(it.first, it.second, n) }
        group = mutableListOf(); colEnds.clear()
    }
    for (e in sorted) {
        val end = maxOf(e.end, e.start + 20 * 60_000)
        if (group.isNotEmpty() && e.start >= groupEnd) flush()
        var col = colEnds.indexOfFirst { it <= e.start }
        if (col == -1) { colEnds += end; col = colEnds.lastIndex } else colEnds[col] = end
        group += e to col
        groupEnd = if (group.size == 1) end else maxOf(groupEnd, end)
    }
    if (group.isNotEmpty()) flush()
    @Suppress("UNUSED_EXPRESSION") day
    return out
}

// ---------------------------------------------------------------- Multiple weeks

@Composable
fun WeeksView(anchor: LocalDate, settings: AppSettings, revision: Int, open: Open, openDay: (LocalDate) -> Unit) {
    val c = LocalWeekdot.current
    val weeks = settings.multiWeekCount.coerceIn(2, 6)
    val start = Dates.startOfWeek(anchor, settings.weekStart)
    val map = eventsFor(start, weeks * 7, revision, settings)
    Column(Modifier.fillMaxSize().padding(start = 6.dp, end = 6.dp, bottom = 84.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Dates.weekdays(settings.weekStart).forEach { Text(Fmt.weekdayNarrow(it), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = c.secondary) }
        }
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth().weight(1f).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 0 until 7) {
                    val d = start.plusDays(w * 7L + i)
                    val today = d == Dates.today()
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp))
                            .background(if (settings.highlightToday && d == Dates.today()) c.accent.copy(alpha = 0.10f).compositeOver(c.card) else if (settings.shadeWeekends && Dates.isWeekend(d)) c.weekend else c.card)
                            .let { if (today) it.border(1.5.dp, c.accent, RoundedCornerShape(8.dp)) else it }
                            .clickable { openDay(d) }.padding(2.dp),
                    ) {
                        Text(d.dayOfMonth.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (today) c.accent else c.text, modifier = Modifier.padding(start = 2.dp))
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            map[d].orEmpty().forEach { e -> EventChip(e, settings.eventStyle) { open(e) } }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Month (mini month + list, or full month + list)

@Composable
fun MonthView(anchor: LocalDate, settings: AppSettings, revision: Int, weather: Weather, mini: Boolean, open: Open, onDay: (LocalDate) -> Unit) {
    val c = LocalWeekdot.current
    val ym = YearMonth.from(anchor)
    val gridStart = Dates.startOfWeek(ym.atDay(1), settings.weekStart)
    val weeks = ((ym.atEndOfMonth().toEpochDay() - gridStart.toEpochDay()) / 7 + 1).toInt()
    val map = eventsFor(gridStart, weeks * 7, revision, settings)
    val selected = if (YearMonth.from(anchor) == ym) anchor else ym.atDay(1)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 96.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).padding(6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    if (settings.showWeekNumbers) Spacer(Modifier.width(22.dp))
                    Dates.weekdays(settings.weekStart).forEach { Text(Fmt.weekdayNarrow(it), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = c.secondary, fontWeight = FontWeight.SemiBold) }
                }
                for (w in 0 until weeks) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        if (settings.showWeekNumbers) Text(Dates.weekNumber(gridStart.plusDays(w * 7L)).toString(), Modifier.width(22.dp).padding(top = 8.dp), fontSize = 10.sp, color = c.tertiary)
                        for (i in 0 until 7) {
                            val d = gridStart.plusDays(w * 7L + i)
                            val inMonth = YearMonth.from(d) == ym
                            val today = d == Dates.today()
                            val isSel = d == selected
                            val ev = map[d].orEmpty()
                            Column(
                                Modifier.weight(1f).let { if (mini) it.height(46.dp) else it.heightIn(min = 76.dp) }.clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) c.accent.copy(alpha = 0.12f) else Color.Transparent).clickable { onDay(d) }.padding(1.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(26.dp).clip(CircleShape).background(if (today) c.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                                    Text(d.dayOfMonth.toString(), fontSize = 14.sp, fontWeight = if (today || isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = when { today -> Color.White; !inMonth -> c.tertiary; else -> c.text })
                                }
                                if (mini) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { ev.take(4).forEach { Dot(Color(it.color), 5.dp) } }
                                } else {
                                    ev.take(3).forEach { e -> Text(e.displayTitle, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color(e.color), fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth()) }
                                    if (ev.size > 3) Text("+${ev.size - 3}", fontSize = 9.sp, color = c.secondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(with(Fmt) { Fmt.weekdayLong(selected).cap() } + " " + Fmt.dayMonth(selected), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                WeatherBadge(selected, weather, settings)
            }
        }
        val list = map[selected].orEmpty()
        if (list.isEmpty()) item { Text(t("Nothing planned for this day."), color = c.secondary, modifier = Modifier.padding(8.dp)) }
        items(list, key = { it.id }) { e -> ListRow(e, settings, open) }
    }
}

// ---------------------------------------------------------------- Year

@Composable
fun YearView(year: Int, settings: AppSettings, revision: Int, onMonth: (LocalDate) -> Unit) {
    val c = LocalWeekdot.current
    val start = LocalDate.of(year, 1, 1)
    val map = eventsFor(start, start.lengthOfYear(), revision, settings)
    val max = (map.values.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 96.dp)) {
        items((1..12).chunked(3)) { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m ->
                    val ym = YearMonth.of(year, m)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { onMonth(ym.atDay(1)) }.padding(4.dp)) {
                        Text(Fmt.month(ym), color = if (ym == YearMonth.now()) c.accent else c.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val gs = Dates.startOfWeek(ym.atDay(1), settings.weekStart)
                        for (w in 0 until 6) {
                            Row {
                                for (i in 0 until 7) {
                                    val d = gs.plusDays(w * 7L + i)
                                    val inM = YearMonth.from(d) == ym
                                    val n = if (inM) map[d]?.size ?: 0 else 0
                                    val today = d == Dates.today() && inM
                                    Box(
                                        Modifier.weight(1f).aspectRatio(1f).padding(0.5.dp).clip(RoundedCornerShape(3.dp))
                                            .background(
                                                when {
                                                    today -> c.accent
                                                    inM && settings.showYearHeatmap && n > 0 -> c.accent.copy(alpha = 0.12f + 0.5f * n / max)
                                                    else -> Color.Transparent
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (inM) Text(d.dayOfMonth.toString(), fontSize = 8.sp, color = if (today) Color.White else c.text, lineHeight = 8.sp)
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

// ---------------------------------------------------------------- Quarter (1.1.5, build 121)

/** The quarter of [anchor] (first day, day after the last), or 13 weeks from its week. */
fun quarterRange(anchor: LocalDate, s: AppSettings): Pair<LocalDate, LocalDate> {
    if (s.quarterFromThisWeek) {
        val st = Dates.startOfWeek(anchor, s.weekStart)
        return st to st.plusWeeks(13)
    }
    val first = LocalDate.of(anchor.year, ((anchor.monthValue - 1) / 3) * 3 + 1, 1)
    return first to first.plusMonths(3)
}

/** Three months at a glance with week numbers and a coloured dot per calendar on busy days. */
@Composable
fun QuarterView(anchor: LocalDate, settings: AppSettings, revision: Int) {
    val c = LocalWeekdot.current
    val (from, to) = quarterRange(anchor, settings)
    val gridStart = Dates.startOfWeek(from, settings.weekStart)
    val dayCount = (to.toEpochDay() - gridStart.toEpochDay()).toInt() + 7
    val map = eventsFor(gridStart, dayCount, revision, settings)
    val openDay: (LocalDate) -> Unit = { d -> Nav.anchor.value = d; setView(nl.lrvdlinden.weekdot.core.ViewMode.DAY) }

    @Composable
    fun header() = Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(26.dp))
        Dates.weekdays(settings.weekStart).forEach { Text(Fmt.weekdayNarrow(it), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = c.secondary, fontWeight = FontWeight.SemiBold) }
    }

    @Composable
    fun week(first: LocalDate, month: YearMonth?) = Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Dates.weekNumber(first).toString(), Modifier.width(26.dp).clickable { Nav.anchor.value = first; setView(nl.lrvdlinden.weekdot.core.ViewMode.WEEK) },
            fontSize = 10.sp, color = c.secondary.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        for (i in 0 until 7) {
            val d = first.plusDays(i.toLong())
            val inMonth = month == null || YearMonth.from(d) == month
            if (!inMonth) { Spacer(Modifier.weight(1f)); continue }
            val today = d == Dates.today()
            val colors = map[d].orEmpty().filter { !it.isDeclined }.map { it.color }.distinct().take(3)
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                    .background(if (today && settings.highlightToday) c.accent.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { openDay(d) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(if (today) c.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
                        color = if (today) Color.White else if (Dates.isWeekend(d)) c.secondary else c.text)
                }
                Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    colors.forEach { col -> Box(Modifier.size(4.dp).clip(CircleShape).background(Color(col or 0xFF000000.toInt()))) }
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 96.dp)) {
        if (settings.quarterFromThisWeek) {
            item { header() }
            items((0 until 13).toList()) { w ->
                val first = gridStart.plusWeeks(w.toLong())
                val startsMonth = (0 until 7).firstOrNull { first.plusDays(it.toLong()).dayOfMonth == 1 }
                if (w == 0 || startsMonth != null) {
                    val m = YearMonth.from(first.plusDays((startsMonth ?: 0).toLong()))
                    Text(Fmt.monthYear(m), color = if (m == YearMonth.now()) c.accent else c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        modifier = Modifier.padding(top = if (w == 0) 4.dp else 10.dp, bottom = 2.dp))
                }
                week(first, null)
            }
        } else {
            items((0 until 3).toList()) { i ->
                val ym = YearMonth.from(from.plusMonths(i.toLong()))
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(Fmt.month(ym), color = if (ym == YearMonth.now()) c.accent else c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        modifier = Modifier.clickable { Nav.anchor.value = ym.atDay(1); setView(nl.lrvdlinden.weekdot.core.ViewMode.MONTH) }.padding(bottom = 2.dp))
                    header()
                    var w = Dates.startOfWeek(ym.atDay(1), settings.weekStart)
                    while (!w.isAfter(ym.atEndOfMonth())) { week(w, ym); w = w.plusWeeks(1) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- List

@Composable
fun ListView(anchor: LocalDate, settings: AppSettings, revision: Int, weather: Weather, open: Open) {
    val c = LocalWeekdot.current
    val days = 60
    val map = eventsFor(anchor, days, revision, settings)
    val state = rememberLazyListState()
    LaunchedEffect(anchor) { state.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)) {
        val filled = (0 until days).map { anchor.plusDays(it.toLong()) }.filter { map[it].orEmpty().isNotEmpty() }
        if (filled.isEmpty()) item { Text(t("Nothing planned in the next 60 days."), color = c.secondary, modifier = Modifier.padding(16.dp)) }
        filled.forEach { d ->
            item(key = "h$d") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val label = when (d) { Dates.today() -> t("Today"); Dates.today().plusDays(1) -> t("Tomorrow"); else -> with(Fmt) { Fmt.weekdayLong(d).cap() } }
                    Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (d == Dates.today()) c.accent else c.text)
                    Spacer(Modifier.width(8.dp))
                    Text(Fmt.dayMonth(d), color = c.secondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    WeatherBadge(d, weather, settings)
                }
            }
            items(map[d].orEmpty(), key = { "$d${it.id}" }) { e -> ListRow(e, settings, open) }
        }
    }
}

@Composable
fun ListRow(e: EventItem, settings: AppSettings, open: Open, showDate: Boolean = false) {
    val c = LocalWeekdot.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(c.card).clickable { open(e) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(Color(e.color)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.displayTitle, fontWeight = FontWeight.SemiBold, color = if (e.isDeclined) c.secondary else c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                (if (showDate) Fmt.weekdayDayMonth(e.startDay()) + " · " else "") + Fmt.span(e),
                e.location?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            Text(sub, color = c.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        e.conference?.let { conf ->
            if (nl.lrvdlinden.weekdot.core.Conference.isJoinable(e.start, e.end)) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                Pill(t("Join"), Color(conf.service.color)) { ctx.openUrl(conf.url) }
            }
        }
    }
}

