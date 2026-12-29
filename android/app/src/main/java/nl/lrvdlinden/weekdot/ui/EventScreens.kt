package nl.lrvdlinden.weekdot.ui

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Conference
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventDraft
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.EventTemplate
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.HiddenEvent
import nl.lrvdlinden.weekdot.core.RecurrenceSpec
import nl.lrvdlinden.weekdot.core.Span
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.sync.SyncWorker
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------- detail

@Composable
fun EventDetailScreen(e: EventItem, settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra by produceState<Triple<List<Int>, List<nl.lrvdlinden.weekdot.data.CalendarRepo.Attendee>, RecurrenceSpec?>?>(null, e) {
        value = withContext(Dispatchers.IO) {
            val d = App.repo.draft(e)
            Triple(d.alarms, App.repo.attendees(e.originalId ?: e.eventId), d.recurrence)
        }
    }
    var askDelete by remember { mutableStateOf(false) }
    val cal = App.repo.calendar(e.calendarId)

    Page(title = "", onBack = { Nav.pop() }, actions = {
        IconButton({ shareIcs(context, e) }) { Icon(Icons.Filled.Share, t("Share"), tint = c.accent) }
        if (e.writable) IconButton({ Nav.pop(); Nav.push(Screen.Editor(existing = e)) }) { Icon(Icons.Filled.Edit, t("Edit"), tint = c.accent) }
    }) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 8.dp).width(5.dp).height(30.dp).clip(RoundedCornerShape(3.dp)).background(Color(e.color)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(e.displayTitle, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.text)
                    e.location?.takeIf { it.isNotBlank() && e.conference?.url != it }?.let {
                        Text(it, color = c.accent, fontSize = 16.sp, modifier = Modifier.clickable { context.openUrl("geo:0,0?q=" + Uri.encode(it)) })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (e.isAllDay) (if (e.startDay() == e.endDay()) Fmt.dateLong(e.startDay()) else Fmt.dateMedium(e.startDay()) + " – " + Fmt.dateMedium(e.endDay())) + " · " + t("All-day")
                        else with(Fmt) { Fmt.dateLong(e.startDay()).cap() } + "\n" + Fmt.span(e),
                        color = c.text, fontSize = 16.sp,
                    )
                    extra?.third?.let { Text(it.summary(settings.weekStart), color = c.secondary, fontSize = 14.sp) }
                }
            }
        }
        e.conference?.let { conf ->
            item {
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(conf.service.color)).clickable { context.openUrl(conf.url) }.padding(14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(t("Join %@", conf.service.displayName), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                conf.dialIn?.let { d ->
                    Text(t("Dial In") + ": " + d, color = c.accent, modifier = Modifier.padding(top = 8.dp, start = 4.dp).clickable {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(d))))
                    })
                }
                if (!Conference.isJoinable(e.start, e.end)) Text(t("Video Call") + " · " + conf.service.displayName, color = c.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }
        }
        item {
            SectionHeader(t("Details"))
            Card {
                Row(t("Calendar"), value = e.calendarTitle, leading = { Dot(Color(e.color)) })
                Divider()
                Row(t("Show As"), value = if (e.availabilityFree) t("Free") else t("Busy"))
                extra?.first?.takeIf { it.isNotEmpty() }?.let { al -> Divider(); Row(t("Alerts"), value = al.joinToString(", ") { alarmLabel(it) }) }
                cal?.let { if (!it.writable) { Divider(); Row(t("Read only"), value = it.sourceTitle) } }
                // 1.1.5 (121): ring as an alarm
                if (!e.isAllDay) {
                    Divider()
                    val byCalendar = e.calendarId in settings.alarmCalendarIds
                    ToggleRow(t("Ring as Alarm"), settings.ringsAsAlarm(e),
                        if (byCalendar) t("All events in this calendar ring as an alarm. Change this in Settings › Notifications › Alarms.") else null) { on ->
                        if (!byCalendar) {
                            App.settings.update { s -> s.copy(alarmEventIds = if (on) s.alarmEventIds + e.eventId else s.alarmEventIds - e.eventId) }
                            nl.lrvdlinden.weekdot.sync.EventAlarms.schedule(context)
                        }
                    }
                }
            }
        }
        // 1.1.5 (121): accept, decline or answer maybe
        extra?.second?.takeIf { it.isNotEmpty() && App.repo.isInvitation(e, it) }?.let { _ ->
            item {
                var status by remember(e.id) { mutableStateOf(e.selfStatus) }
                SectionHeader(t("Respond to Invitation"))
                Card {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED to t("Accept"),
                            android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE to t("Maybe"),
                            android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED to t("Decline"),
                        ).forEach { (value, label) ->
                            val on = status == value
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                    .background(if (on) c.accent else c.accent.copy(alpha = 0.12f))
                                    .clickable {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) { App.repo.respond(e, value) }
                                            if (ok) { status = value; Nav.show(t("Answer sent")); SyncWorker.soon(context) } else Nav.show(t("Something went wrong"))
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(label, color = if (on) Color.White else c.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                        }
                    }
                }
                SectionFooter(t("Your answer goes to the organiser through your calendar account."))
            }
        }
        extra?.second?.takeIf { it.isNotEmpty() }?.let { people ->
            item {
                SectionHeader(t("Invitees"))
                Card {
                    people.forEachIndexed { i, p ->
                        if (i > 0) Divider()
                        Row(p.name.ifBlank { p.email }, subtitle = if (p.name.isNotBlank()) p.email else null, value = when (p.status) { 1 -> "✓"; 2 -> "✕"; 4 -> "?"; else -> "" })
                    }
                }
            }
        }
        e.notes?.takeIf { it.isNotBlank() }?.let { n ->
            item {
                SectionHeader(t("Notes"))
                Card { Text(n.trim(), color = c.text, fontSize = 15.sp, modifier = Modifier.padding(14.dp)) }
            }
        }
        item { AttachmentsCard(e) }
        item {
            Spacer(Modifier.height(20.dp))
            Card {
                Row(t("Duplicate"), titleColor = c.accent, onClick = { Nav.pop(); Nav.push(Screen.Editor(existing = e, duplicate = true)) })
                Divider()
                Row(t("Hide Event"), titleColor = c.accent, onClick = {
                    App.settings.update { s -> s.copy(hidden = s.hidden + HiddenEvent(e.key, if (e.isRecurring) e.start else null, e.title, e.calendarTitle)) }
                    App.repo.invalidate(); Nav.pop(); Nav.show(t("Hidden Events"))
                })
                if (e.writable) {
                    Divider()
                    Row(t("Delete Event"), titleColor = Color(0xFFFF3B30), onClick = { askDelete = true })
                }
            }
        }
    }
    if (askDelete) SpanDialog(
        title = t("Delete this event?"), recurring = e.isRecurring, destructive = true,
        onDismiss = { askDelete = false },
    ) { span ->
        askDelete = false
        scope.launch {
            val ok = withContext(Dispatchers.IO) { App.repo.delete(e, span) }
            if (ok) { Nav.pop(); Nav.show(t("Event deleted")); SyncWorker.soon(context) } else Nav.show(t("Something went wrong"))
        }
    }
}

fun alarmLabel(m: Int): String = when {
    m == 0 -> t("At time of event")
    m < 60 -> t("%@ before", Fmt.duration(m))
    m % 1440 == 0 -> if (m == 1440) t("1 day before (%@)", "09:00").substringBefore(" (") else t("%@ days", m / 1440) + " " + t("%@ before", "").trim()
    else -> t("%@ before", Fmt.duration(m))
}

@Composable
fun SpanDialog(title: String, recurring: Boolean, destructive: Boolean = false, onDismiss: () -> Unit, onPick: (Span) -> Unit) {
    val red = Color(0xFFFF3B30)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { if (recurring) Text(t("This is a repeating event.")) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (recurring) {
                    TextButton({ onPick(Span.THIS) }) { Text(if (destructive) t("Delete This Event Only") else t("Save for This Event Only"), color = if (destructive) red else Color.Unspecified) }
                    TextButton({ onPick(Span.FUTURE) }) { Text(if (destructive) t("Delete All Future Events") else t("Save for Future Events"), color = if (destructive) red else Color.Unspecified) }
                    TextButton({ onPick(Span.ALL) }) { Text(t("All events in this series"), color = if (destructive) red else Color.Unspecified) }
                } else TextButton({ onPick(Span.THIS) }) { Text(if (destructive) t("Delete") else t("Save"), color = if (destructive) red else Color.Unspecified) }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(t("Cancel")) } },
    )
}

private fun shareIcs(context: android.content.Context, e: EventItem) {
    val f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    val fd = DateTimeFormatter.ofPattern("yyyyMMdd")
    fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
    val ics = buildString {
        appendLine("BEGIN:VCALENDAR"); appendLine("VERSION:2.0"); appendLine("PRODID:-//Weekdot//Android//EN"); appendLine("BEGIN:VEVENT")
        appendLine("UID:${e.eventId}-${e.start}@weekdot.com")
        appendLine("DTSTAMP:" + java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).format(f))
        if (e.isAllDay) { appendLine("DTSTART;VALUE=DATE:" + e.startDay().format(fd)); appendLine("DTEND;VALUE=DATE:" + e.endDay().plusDays(1).format(fd)) }
        else {
            appendLine("DTSTART:" + java.time.Instant.ofEpochMilli(e.start).atZone(java.time.ZoneOffset.UTC).format(f))
            appendLine("DTEND:" + java.time.Instant.ofEpochMilli(e.end).atZone(java.time.ZoneOffset.UTC).format(f))
        }
        appendLine("SUMMARY:" + esc(e.title))
        e.location?.takeIf { it.isNotBlank() }?.let { appendLine("LOCATION:" + esc(it)) }
        e.notes?.takeIf { it.isNotBlank() }?.let { appendLine("DESCRIPTION:" + esc(it)) }
        appendLine("END:VEVENT"); appendLine("END:VCALENDAR")
    }
    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
    val file = java.io.File(dir, "event.ics").apply { writeText(ics) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val text = e.displayTitle + "\n" + Fmt.dateLong(e.startDay()) + " · " + Fmt.span(e) + (e.location?.let { "\n$it" } ?: "")
    val send = Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, t("Share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// ---------------------------------------------------------------- editor

private val alarmChoices = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)

@Composable
fun EditorScreen(s: Screen.Editor, settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = if (s.duplicate) null else s.existing
    var d by remember(s) {
        mutableStateOf(
            when {
                s.existing != null -> App.repo.draft(s.existing)
                s.draft != null -> s.draft
                else -> {
                    val start = s.start ?: defaultStart(Nav.anchor.value)
                    val cal = App.repo.defaultCalendar()
                    EventDraft(
                        title = s.title ?: "", allDay = s.allDay, start = start,
                        end = if (s.allDay) start else start.plusMinutes(settings.defaultDurationMinutes.toLong()),
                        calendarId = cal?.id ?: -1,
                        alarms = (if (s.allDay) listOfNotNull(settings.defaultAllDayAlarmMinutes) else listOf(settings.defaultAlarmMinutes)).filter { it >= 0 },
                    )
                }
            },
        )
    }
    fun change(f: EventDraft.() -> EventDraft) { d = d.f() }
    var askSpan by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf<String?>(null) }
    val calendars = remember { App.repo.writableCalendars() }
    // 1.1.5 (121): overlap warning, once per save
    var conflict by remember { mutableStateOf<String?>(null) }
    var conflictChecked by remember { mutableStateOf(false) }
    val original = remember(s) { if (existing != null) d.start to d.end else null }

    fun doSave(span: Span) {
        if (saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { App.repo.save(d.copy(title = d.title.trim()), existing, span) }
            saving = false
            if (ok) {
                Nav.anchor.value = d.start.toLocalDate(); Nav.pop(); Nav.show(if (existing == null) t("Event added") else t("Save"))
                SyncWorker.soon(context)
            } else Nav.show(App.repo.lastError ?: t("Something went wrong"))
        }
    }

    Page(
        title = when { existing != null -> t("Edit Event"); else -> t("New Event") },
        onBack = { Nav.pop() },
        actions = {
            TextButton(onClick = {
                if (calendars.isEmpty()) { Nav.show(t("Something went wrong")); return@TextButton }
                val changed = original == null || original.first != d.start || original.second != d.end
                if (settings.conflictWarning && !conflictChecked && !d.allDay && !d.free && changed) {
                    val list = App.repo.conflicts(d.start, d.end, existing)
                    if (list.isNotEmpty()) { conflict = conflictMessage(list); return@TextButton }
                }
                if (existing?.isRecurring == true) askSpan = true else doSave(Span.ALL)
            }, enabled = !saving) { Text(t("Save"), color = c.accent, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        },
    ) {
        item {
            Card {
                Field(d.title, t("Title")) { v ->
                    change { copy(title = v) }
                }
                Divider()
                Field(d.location, t("Location")) { v -> change { copy(location = v) } }
            }
            // suggestions from templates and earlier events
            if (existing == null && d.title.length >= 2) {
                val sugg = remember(d.title) { suggestions(d.title, settings) }
                if (sugg.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sugg.take(3).forEach { tpl ->
                        Box(Modifier.clip(RoundedCornerShape(50)).background(c.card).clickable { d = applyTemplate(d, tpl) }.padding(horizontal = 12.dp, vertical = 7.dp)) {
                            Text(tpl.title, color = c.accent, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(t("Time"))
            Card {
                ToggleRow(t("All-day"), d.allDay) { v -> change { copy(allDay = v, end = if (v) start else start.plusMinutes(settings.defaultDurationMinutes.toLong())) } }
                Divider()
                DateTimeRow(t("Starts"), d.start, d.allDay) { v ->
                    val dur = java.time.Duration.between(d.start, d.end)
                    change { copy(start = v, end = v.plus(dur)) }
                }
                Divider()
                DateTimeRow(t("Ends"), d.end, d.allDay) { v -> change { copy(end = if (v.isBefore(start)) start else v) } }
            }
        }
        item {
            SectionHeader(t("Repeat"))
            Card { RepeatEditor(d.recurrence, d.start, settings) { r -> change { copy(recurrence = r) } } }
        }
        item {
            SectionHeader(t("Alerts"))
            Card {
                d.alarms.sorted().forEach { m ->
                    Row(alarmLabel(m), trailing = {
                        IconButton({ change { copy(alarms = alarms - m) } }) { Icon(Icons.Filled.Close, t("Remove"), tint = c.secondary) }
                    })
                    Divider()
                }
                var open by remember { mutableStateOf(false) }
                Box {
                    Row(t("Add Alert"), titleColor = c.accent, onClick = { open = true })
                    androidx.compose.material3.DropdownMenu(open, { open = false }) {
                        alarmChoices.filter { it !in d.alarms }.forEach { m ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text(alarmLabel(m)) }, onClick = { open = false; change { copy(alarms = (alarms + m).distinct()) } })
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(t("Calendar"))
            Card {
                val cal = calendars.firstOrNull { it.id == d.calendarId }
                PickerRow(t("Calendar"), calendars, cal ?: calendars.firstOrNull(), { it?.let { x -> x.title + " · " + x.sourceTitle } ?: "-" }) { v -> v?.let { change { copy(calendarId = it.id) } } }
                Divider()
                PickerRow(t("Show As"), listOf(false, true), d.free, { if (it) t("Free") else t("Busy") }) { v -> change { copy(free = v) } }
                Divider()
                Field(d.emoji ?: "", t("Emoji")) { v -> change { copy(emoji = v.trim().take(8).ifBlank { null }) } }
            }
        }
        item {
            SectionHeader(t("Notes"))
            Card { Field(d.notes, t("Notes"), single = false) { v -> change { copy(notes = v) } } }
        }
        item {
            Spacer(Modifier.height(18.dp))
            Card {
                Row(t("Save as Template"), titleColor = c.accent, onClick = { templateName = d.title })
            }
        }
    }
    conflict?.let { msg ->
        AlertDialog(
            onDismissRequest = { conflict = null },
            title = { Text(t("Overlapping Event")) },
            text = { Text(msg) },
            confirmButton = {
                TextButton({
                    conflict = null; conflictChecked = true
                    if (existing?.isRecurring == true) askSpan = true else doSave(Span.ALL)
                }) { Text(t("Save Anyway"), color = c.accent) }
            },
            dismissButton = { TextButton({ conflict = null }) { Text(t("Cancel"), color = c.accent) } },
        )
    }
    if (askSpan) SpanDialog(t("Edit Event"), recurring = true, onDismiss = { askSpan = false }) { span -> askSpan = false; doSave(span) }
    templateName?.let { name ->
        var n by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { templateName = null },
            title = { Text(t("Template Name")) },
            text = { OutlinedTextField(n, { n = it }, singleLine = true) },
            confirmButton = {
                TextButton({
                    val minutes = java.time.Duration.between(d.start, d.end).toMinutes().toInt().coerceAtLeast(0)
                    val tpl = EventTemplate(
                        name = n.ifBlank { d.title }, title = d.title, location = d.location, notes = d.notes,
                        durationMinutes = if (d.allDay) settings.defaultDurationMinutes else minutes, isAllDay = d.allDay, alarmMinutes = d.alarms,
                        calendarId = d.calendarId, startMinutes = if (d.allDay) null else d.start.hour * 60 + d.start.minute,
                    )
                    App.settings.update { it.copy(templates = it.templates + tpl) }
                    templateName = null; Nav.show(t("Template saved"))
                }) { Text(t("Save")) }
            },
            dismissButton = { TextButton({ templateName = null }) { Text(t("Cancel")) } },
        )
    }
}

private fun suggestions(text: String, settings: AppSettings): List<EventTemplate> {
    val q = text.trim()
    val fromTemplates = settings.templates.filter { it.name.contains(q, true) || it.title.contains(q, true) }
    val fromHistory = if (!settings.autofillFromHistory) emptyList() else
        App.repo.events(Dates.today().minusMonths(6), Dates.today().plusMonths(1))
            .filter { it.title.startsWith(q, true) && !it.title.equals(q, true) }
            .distinctBy { it.title.lowercase() }.take(3)
            .map { e ->
                EventTemplate(name = e.title, title = e.title, location = e.location ?: "", durationMinutes = ((e.end - e.start) / 60000).toInt().coerceAtLeast(15),
                    isAllDay = e.isAllDay, calendarId = e.calendarId, startMinutes = if (e.isAllDay) null else e.startLocal().let { it.hour * 60 + it.minute })
            }
    return (fromTemplates + fromHistory).distinctBy { it.title.lowercase() }
}

fun applyTemplate(d: EventDraft, t: EventTemplate): EventDraft {
    val start = t.startMinutes?.let { d.start.toLocalDate().atTime(it / 60, it % 60) } ?: d.start
    return d.copy(
        title = t.title, location = t.location.ifBlank { d.location }, notes = t.notes.ifBlank { d.notes }, allDay = t.isAllDay,
        start = start, end = if (t.isAllDay) start else start.plusMinutes(t.durationMinutes.toLong()),
        alarms = t.alarmMinutes.ifEmpty { d.alarms }, calendarId = t.calendarId?.takeIf { App.repo.calendar(it)?.writable == true } ?: d.calendarId,
    )
}

@Composable
fun Field(value: String, placeholder: String, single: Boolean = true, onChange: (String) -> Unit) {
    val c = LocalWeekdot.current
    TextField(
        value, onChange, placeholder = { Text(placeholder, color = c.tertiary) }, singleLine = single, minLines = if (single) 1 else 4,
        modifier = Modifier.fillMaxWidth(),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = c.accent,
            focusedTextColor = c.text, unfocusedTextColor = c.text,
        ),
    )
}

@Composable
private fun DateTimeRow(title: String, value: LocalDateTime, allDay: Boolean, onChange: (LocalDateTime) -> Unit) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = c.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Chip(Fmt.dateMedium(value.toLocalDate())) {
            DatePickerDialog(context, { _, y, m, dd -> onChange(value.withYear(y).withMonth(m + 1).withDayOfMonth(dd)) }, value.year, value.monthValue - 1, value.dayOfMonth).show()
        }
        if (!allDay) {
            Spacer(Modifier.width(6.dp))
            Chip(Fmt.time(value.toLocalTime())) {
                TimePickerDialog(context, { _, h, m -> onChange(value.withHour(h).withMinute(m)) }, value.hour, value.minute, Fmt.uses24).show()
            }
        }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val c = LocalWeekdot.current
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(c.cardAlt).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text(text, color = c.text, fontSize = 15.sp)
    }
}

@Composable
private fun RepeatEditor(r: RecurrenceSpec?, start: LocalDateTime, settings: AppSettings, onChange: (RecurrenceSpec?) -> Unit) {
    val c = LocalWeekdot.current
    val presets = listOf<RecurrenceSpec?>(null, RecurrenceSpec.DAILY, RecurrenceSpec.WEEKDAYS, RecurrenceSpec.WEEKLY, RecurrenceSpec.BIWEEKLY, RecurrenceSpec.MONTHLY, RecurrenceSpec.YEARLY)
    PickerRow(
        t("Repeat"), (presets + listOfNotNull(r?.takeIf { it !in presets })).distinct(), r,
        { it?.summary(settings.weekStart) ?: t("Never") },
    ) { onChange(it) }
    if (r == null) return
    Divider()
    PickerRow(t("Frequency"), RecurrenceSpec.Frequency.entries, r.frequency, { t(it.titleKey) }) { onChange(r.copy(frequency = it, weekdays = emptySet(), nthWeekday = false)) }
    Divider()
    PickerRow(t("Every"), (1..30).toList(), r.interval, { it.toString() }) { onChange(r.copy(interval = it)) }
    if (r.frequency == RecurrenceSpec.Frequency.WEEKLY) {
        Divider()
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Dates.weekdays(settings.weekStart).forEach { day ->
                val on = day in r.weekdays || (r.weekdays.isEmpty() && day == start.dayOfWeek)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(if (on) c.accent else c.cardAlt).clickable {
                        val cur = r.weekdays.ifEmpty { setOf(start.dayOfWeek) }
                        val next = if (day in cur) cur - day else cur + day
                        onChange(r.copy(weekdays = next.ifEmpty { setOf(start.dayOfWeek) }))
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(Fmt.weekdayNarrow(day), color = if (on) Color.White else c.text, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
    if (r.frequency == RecurrenceSpec.Frequency.MONTHLY) {
        Divider()
        PickerRow(t("Repeat"), listOf(false, true), r.nthWeekday, { if (it) t("Same weekday (e.g. 2nd Tuesday)") else t("Same day of the month") }) { onChange(r.copy(nthWeekday = it)) }
    }
    Divider()
    val context = LocalContext.current
    Row(t("End Repeat"), value = r.until?.let { Fmt.dateMedium(it) } ?: r.count?.let { t("%lld times", it) } ?: t("Never"), onClick = {
        val base = r.until ?: start.toLocalDate().plusMonths(3)
        DatePickerDialog(context, { _, y, m, dd -> onChange(r.copy(until = java.time.LocalDate.of(y, m + 1, dd), count = null)) }, base.year, base.monthValue - 1, base.dayOfMonth).show()
    }, trailing = {
        if (r.until != null || r.count != null) IconButton({ onChange(r.copy(until = null, count = null)) }) { Icon(Icons.Filled.Close, t("Never"), tint = c.secondary) }
    })

}

// ---------------------------------------------------------------- search

@Composable
fun SearchScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    var q by remember { mutableStateOf("") }
    val results by produceState(emptyList<EventItem>(), q) {
        value = if (q.trim().length < 2) emptyList() else withContext(Dispatchers.IO) { App.repo.search(q) }
    }
    // 1.1.5: focus the field right away, so the keyboard is open after one tap on Search.
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus(); keyboard?.show() } }
    Page(t("Search"), onBack = { Nav.pop() }) {
        item {
            OutlinedTextField(
                q, { q = it }, placeholder = { Text(t("Search events")) }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, cursorColor = c.accent, unfocusedContainerColor = c.card, focusedContainerColor = c.card),
            )
            Spacer(Modifier.height(8.dp))
            if (q.trim().length >= 2 && results.isEmpty()) Text(t("No events"), color = c.secondary, modifier = Modifier.padding(8.dp))
        }
        items(results.sortedBy { kotlin.math.abs(it.start - System.currentTimeMillis()) }.take(150), key = { it.id }) { e ->
            ListRow(e, settings, { Nav.anchor.value = e.startDay(); Nav.push(Screen.Detail(e)) }, showDate = true)
        }
    }

}

/** 1.1.5 (121): "Overlaps with Lunch (12:00 – 13:00)." or "… and 2 more." */
fun conflictMessage(list: List<EventItem>): String {
    val f = list.first()
    val one = f.displayTitle + " (" + Fmt.time(f.start) + " – " + Fmt.time(f.end) + ")"
    return if (list.size == 1) t("Overlaps with %@.", one) else t("Overlaps with %@ and %@ more.", one, (list.size - 1).toString())
}
