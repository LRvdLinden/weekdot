package nl.lrvdlinden.weekdot.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventDraft
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.QuickParse
import nl.lrvdlinden.weekdot.core.t
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields

// ---------------------------------------------------------------- Quick Add (1.1.2)

/** Quick Add: type a sentence or paste a message; Weekdot finds the date, time, place and notes (same rules as iOS). */
@Composable
fun QuickAddScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    val blank = text.isBlank()
    // 1.1.5 (121): an event from a photo or screenshot; the text is read on the phone (ML Kit), nothing is sent
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        reading = true
        runCatching {
            val image = com.google.mlkit.vision.common.InputImage.fromFilePath(context, uri)
            com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
                .process(image)
                .addOnSuccessListener { r -> reading = false; if (r.text.isBlank()) Nav.show(t("No text found in this image.")) else text = r.text.trim() }
                .addOnFailureListener { reading = false; Nav.show(t("No text found in this image.")) }
        }.onFailure { reading = false; Nav.show(t("Something went wrong")) }
    }
    val r = remember(text) {
        QuickParse.parse(text.trim(), LocalDateTime.now(), settings.defaultDurationMinutes, L.locale.country == "US")
    }
    fun draft(): EventDraft {
        val start = r.start ?: defaultStart(Nav.anchor.value)
        val cal = App.repo.defaultCalendar()
        return EventDraft(
            title = r.title.ifBlank { t("New Event") },
            location = r.location,
            notes = r.notes,
            allDay = r.allDay,
            start = start,
            end = if (r.allDay) start else (r.end ?: start.plusMinutes(settings.defaultDurationMinutes.toLong())),
            calendarId = cal?.id ?: -1,
            alarms = (if (r.allDay) listOfNotNull(settings.defaultAllDayAlarmMinutes) else listOf(settings.defaultAlarmMinutes)).filter { it >= 0 },
            emoji = r.emoji.ifBlank { null },
        )
    }
    Page(t("Quick Add"), onBack = { Nav.pop() }, actions = {
        TextButton(
            onClick = {
                val d = draft()
                scope.launch {
                    val overlaps = if (settings.conflictWarning && !d.allDay) withContext(Dispatchers.IO) { App.repo.conflicts(d.start, d.end, null) } else emptyList()
                    val ok = withContext(Dispatchers.IO) { App.repo.save(d, null) }
                    if (ok) {
                        Nav.anchor.value = d.start.toLocalDate()
                        Nav.pop()
                        Nav.show(if (overlaps.isEmpty()) t("Event added") else t("Event added") + " " + conflictMessage(overlaps))
                    } else Nav.show(t("Weekdot could not add the event."))
                }
            },
            enabled = !blank,
        ) { Text(t("Add"), color = if (blank) c.tertiary else c.accent, fontWeight = FontWeight.SemiBold) }
    }) {
        item {
            OutlinedTextField(
                text, { text = it }, placeholder = { Text(t("Lunch with Sam tomorrow at 1 pm")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, cursorColor = c.accent, unfocusedContainerColor = c.card, focusedContainerColor = c.card),
            )
            Row(t("From Photo or Screenshot"), titleColor = c.accent, onClick = {
                if (!reading) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            SectionFooter(if (reading) t("Reading the text in the image…") else t("Type what and when, or paste a message. Weekdot recognises dates, times and places."))
        }
        if (!blank) {
            item {
                Spacer(Modifier.height(16.dp))
                Card {
                    val start = r.start ?: defaultStart(Nav.anchor.value)
                    val whenText = if (r.allDay) Fmt.dateLong(start.toLocalDate()) + " · " + t("All-day")
                    else Fmt.dateLong(start.toLocalDate()) + " " + Fmt.time(start.toLocalTime()) + (r.end?.let { " – " + Fmt.time(it.toLocalTime()) } ?: "")
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text((if (r.emoji.isBlank()) "" else r.emoji + " ") + r.title.ifBlank { t("New Event") }, color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(whenText, color = c.secondary, fontSize = 14.sp)
                        if (r.location.isNotBlank()) Text("📍 " + r.location, color = c.secondary, fontSize = 14.sp)
                        if (r.notes.isNotBlank()) Text(r.notes, color = c.secondary, fontSize = 14.sp, maxLines = 3)
                        Text(App.repo.defaultCalendar()?.title ?: "", color = c.tertiary, fontSize = 12.sp)
                    }
                    Divider()
                    Row(t("More Options…"), titleColor = c.accent, onClick = {
                        val d = draft()
                        Nav.pop()
                        Nav.push(Screen.Editor(start = d.start, allDay = d.allDay, draft = d))
                    })
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Insights (1.1.2)

enum class InsightsPeriod { WEEK, MONTH, YEAR }

data class CalendarShare(val title: String, val color: Int, val minutes: Int)

data class Insights(
    val period: InsightsPeriod,
    val start: LocalDate,
    val end: LocalDate,
    val busyMinutes: Int,
    val previousBusyMinutes: Int,
    val eventCount: Int,
    val allDayCount: Int,
    val perCalendar: List<CalendarShare>,
    val busiestDay: LocalDate?,
    val busiestMinutes: Int,
    val freeStart: LocalDateTime?,
    val freeEnd: LocalDateTime?,
    val videoCalls: Int,
    val videoMinutes: Int,
) {
    val isEmpty: Boolean get() = eventCount == 0
}

object InsightsEngine {
    /** First day and the day after the last day of the period around [day]. */
    fun range(period: InsightsPeriod, day: LocalDate, settings: AppSettings): Pair<LocalDate, LocalDate> = when (period) {
        InsightsPeriod.WEEK -> Dates.startOfWeek(day, settings.weekStart).let { it to it.plusDays(7) }
        InsightsPeriod.MONTH -> YearMonth.from(day).atDay(1).let { it to it.plusMonths(1) }
        InsightsPeriod.YEAR -> LocalDate.of(day.year, 1, 1).let { it to it.plusYears(1) }
    }

    private fun counted(items: List<EventItem>) = items.filter { !it.isDeclined && !it.availabilityFree }

    /** Busy intervals per day (overlaps merged), clipped to the day. */
    private fun busyByDay(timed: List<EventItem>, from: LocalDate, until: LocalDate): Map<LocalDate, List<Pair<LocalDateTime, LocalDateTime>>> {
        val map = HashMap<LocalDate, MutableList<Pair<LocalDateTime, LocalDateTime>>>()
        for (e in timed) {
            val s = e.startLocal(); val en = e.endLocal()
            var day = maxOf(s.toLocalDate(), from)
            while (day.isBefore(until) && day.atStartOfDay().isBefore(en)) {
                val a = maxOf(s, day.atStartOfDay()); val b = minOf(en, day.plusDays(1).atStartOfDay())
                if (b.isAfter(a)) map.getOrPut(day) { mutableListOf() }.add(a to b)
                day = day.plusDays(1)
            }
        }
        return map.mapValues { (_, v) ->
            val merged = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            for (iv in v.sortedBy { it.first }) {
                val last = merged.lastOrNull()
                if (last != null && !iv.first.isAfter(last.second)) merged[merged.lastIndex] = last.first to maxOf(last.second, iv.second)
                else merged.add(iv)
            }
            merged
        }
    }

    private fun minutes(ivs: List<Pair<LocalDateTime, LocalDateTime>>): Int =
        ivs.sumOf { java.time.Duration.between(it.first, it.second).toMinutes().toInt() }

    fun compute(period: InsightsPeriod, day: LocalDate, settings: AppSettings, now: LocalDateTime = LocalDateTime.now()): Insights {
        val (from, until) = range(period, day, settings)
        val items = counted(App.repo.events(from, until))
        val timed = items.filter { !it.isAllDay }
        val byDay = busyByDay(timed, from, until)
        val top = byDay.maxByOrNull { minutes(it.value) }
        val shares = timed.groupBy { it.calendarId }.map { (_, list) ->
            val m = list.sumOf { e ->
                val a = maxOf(e.startLocal(), from.atStartOfDay()); val b = minOf(e.endLocal(), until.atStartOfDay())
                maxOf(0L, java.time.Duration.between(a, b).toMinutes()).toInt()
            }
            CalendarShare(list.first().calendarTitle, list.first().color, m)
        }.filter { it.minutes > 0 }.sortedByDescending { it.minutes }
        val calls = timed.filter { it.conference != null }
        // longest free block from now on, 08:00–20:00, of an hour or more
        var bestLen = 59L
        var freeStart: LocalDateTime? = null
        var freeEnd: LocalDateTime? = null
        var d = maxOf(from, now.toLocalDate())
        while (d.isBefore(until)) {
            val open = d.atTime(8, 0); val close = d.atTime(20, 0)
            var cursor = maxOf(open, now)
            for (b in (byDay[d] ?: emptyList()) + listOf(close to close)) {
                val gapEnd = minOf(b.first, close)
                val len = java.time.Duration.between(cursor, gapEnd).toMinutes()
                if (len > bestLen) { bestLen = len; freeStart = cursor; freeEnd = gapEnd }
                cursor = maxOf(cursor, b.second)
                if (!cursor.isBefore(close)) break
            }
            d = d.plusDays(1)
        }
        val (pf, pu) = range(period, from.minusDays(1), settings)
        val before = counted(App.repo.events(pf, pu)).filter { !it.isAllDay }
        return Insights(
            period = period, start = from, end = until,
            busyMinutes = byDay.values.sumOf { minutes(it) },
            previousBusyMinutes = busyByDay(before, pf, pu).values.sumOf { minutes(it) },
            eventCount = items.size, allDayCount = items.count { it.isAllDay },
            perCalendar = shares,
            busiestDay = top?.takeIf { minutes(it.value) > 0 }?.key,
            busiestMinutes = top?.let { minutes(it.value) } ?: 0,
            freeStart = freeStart, freeEnd = freeEnd,
            videoCalls = calls.size, videoMinutes = calls.sumOf { ((it.end - it.start) / 60000).toInt() },
        )
    }

    /** "31 hours", "45 minutes"; whole hours from ten hours on. */
    fun longDuration(minutes: Int): String {
        val m = if (minutes >= 600) Math.round(minutes / 60.0).toInt() * 60 else minutes
        val f = MeasureFormat.getInstance(L.locale, MeasureFormat.FormatWidth.WIDE)
        val parts = mutableListOf<Measure>()
        if (m >= 60) parts += Measure(m / 60, MeasureUnit.HOUR)
        if (m % 60 != 0 || m == 0) parts += Measure(m % 60, MeasureUnit.MINUTE)
        return f.formatMeasures(*parts.toTypedArray())
    }

    fun dayName(d: LocalDate, period: InsightsPeriod): String =
        if (period == InsightsPeriod.WEEK) Fmt.weekdayLong(d) else Fmt.weekdayLong(d) + " " + Fmt.dayMonth(d)

    fun freeText(i: Insights): String? {
        val s = i.freeStart ?: return null
        val e = i.freeEnd ?: return null
        return dayName(s.toLocalDate(), i.period) + " " + Fmt.time(s.toLocalTime()) + "–" + Fmt.time(e.toLocalTime())
    }

    fun previousText(i: Insights): String {
        val d = longDuration(i.previousBusyMinutes)
        return when (i.period) {
            InsightsPeriod.WEEK -> t("Last week: %@.", d)
            InsightsPeriod.MONTH -> t("Last month: %@.", d)
            InsightsPeriod.YEAR -> t("Last year: %@.", d)
        }
    }

    fun summary(i: Insights): String {
        if (i.isEmpty) return t("No events in this period.")
        val parts = mutableListOf<String>()
        i.busiestDay?.let { parts += t("%@ of events, busiest on %@.", longDuration(i.busyMinutes), dayName(it, i.period)) }
        freeText(i)?.let { parts += t("Your longest free block is %@.", it) }
        parts += previousText(i)
        return parts.joinToString(" ")
    }
}

@Composable
fun InsightsScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    var period by remember { mutableStateOf(InsightsPeriod.WEEK) }
    var anchor by remember { mutableStateOf(Nav.anchor.value) }
    val revision by App.repo.revision.collectAsState()
    val i by produceState<Insights?>(null, period, anchor, revision) {
        value = withContext(Dispatchers.IO) { InsightsEngine.compute(period, anchor, settings) }
    }
    Page(t("Insights"), onBack = { Nav.pop() }) {
        item {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.card).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                listOf(InsightsPeriod.WEEK to "Week", InsightsPeriod.MONTH to "Month", InsightsPeriod.YEAR to "Year").forEach { (p, key) ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (p == period) c.accent else c.card)
                            .clickable { period = p }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(t(key), color = if (p == period) androidx.compose.ui.graphics.Color.White else c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                }
            }
            val ins = i
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ anchor = step(period, anchor, -1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, t("Previous"), tint = c.accent) }
                Text(ins?.let { title(it, settings) } ?: "", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton({ anchor = step(period, anchor, 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, t("Next"), tint = c.accent) }
            }
        }
        val ins = i ?: return@Page
        item {
            SectionHeader(t("Summary"))
            Card { Text(InsightsEngine.summary(ins), color = c.text, fontSize = 16.sp, modifier = Modifier.padding(16.dp)) }
        }
        if (ins.perCalendar.isNotEmpty()) item {
            SectionHeader(t("Time per Calendar"))
            Card {
                val maxM = maxOf(1, ins.perCalendar.first().minutes)
                ins.perCalendar.take(8).forEachIndexed { idx, share ->
                    if (idx > 0) Divider()
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(share.color.compose())
                        Spacer(Modifier.width(10.dp))
                        Text(share.title, color = c.text, fontSize = 15.sp, maxLines = 1, modifier = Modifier.width(110.dp))
                        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.separator)) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(maxOf(0.04f, share.minutes.toFloat() / maxM)).clip(RoundedCornerShape(4.dp)).background(share.color.compose()))
                        }
                        Text(Fmt.duration(share.minutes), color = c.secondary, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        item {
            SectionHeader(t("Overview"))
            Card {
                Row(t("Time in Events"), value = Fmt.duration(ins.busyMinutes))
                Divider()
                Row(t("Events"), value = ins.eventCount.toString())
                if (ins.allDayCount > 0) { Divider(); Row(t("All-day Events"), value = ins.allDayCount.toString()) }
                ins.busiestDay?.let { Divider(); Row(t("Busiest Day"), value = InsightsEngine.dayName(it, ins.period) + " · " + Fmt.duration(ins.busiestMinutes)) }
                Divider()
                Row(t("Longest Free Block"), value = InsightsEngine.freeText(ins) ?: t("None"))
                if (ins.videoCalls > 0) { Divider(); Row(t("Video Calls"), value = "${ins.videoCalls} · " + Fmt.duration(ins.videoMinutes)) }
                Divider()
                Row(t(when (ins.period) { InsightsPeriod.WEEK -> "Last Week"; InsightsPeriod.MONTH -> "Last Month"; InsightsPeriod.YEAR -> "Last Year" }),
                    value = Fmt.duration(ins.previousBusyMinutes))
            }
            SectionFooter(t("Calculated on your device. Your calendar never leaves it."))
            BottomSpacer()
        }
    }
}

private fun step(period: InsightsPeriod, d: LocalDate, dir: Int): LocalDate = when (period) {
    InsightsPeriod.WEEK -> d.plusWeeks(dir.toLong())
    InsightsPeriod.MONTH -> d.plusMonths(dir.toLong())
    InsightsPeriod.YEAR -> d.plusYears(dir.toLong())
}

private fun title(i: Insights, settings: AppSettings): String = when (i.period) {
    InsightsPeriod.WEEK -> {
        val week = i.start.get(WeekFields.of(settings.weekStart, 4).weekOfWeekBasedYear())
        t("Week %lld", week) + " · " + Fmt.dayMonth(i.start) + " – " + Fmt.dayMonth(i.end.minusDays(1))
    }
    InsightsPeriod.MONTH -> Fmt.monthYear(YearMonth.from(i.start))
    InsightsPeriod.YEAR -> i.start.year.toString()
}
