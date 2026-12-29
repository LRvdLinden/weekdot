package nl.lrvdlinden.weekdot.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import android.provider.CalendarContract.Attendees
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.CalendarInfo
import nl.lrvdlinden.weekdot.core.ColorX
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventDraft
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.RecurrenceSpec
import nl.lrvdlinden.weekdot.core.SettingsStore
import nl.lrvdlinden.weekdot.core.Span
import nl.lrvdlinden.weekdot.core.t
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/**
 * All calendars and events, through Android's calendar provider. Weekdot's own calendars and subscriptions are local
 * calendars of the account "Weekdot" in that provider, so the system expands repeats, sends reminders and other
 * calendar apps can show them too.
 */
class CalendarRepo(private val context: Context, private val settings: SettingsStore) {
    private val resolver = context.contentResolver

    /** Changes whenever events or calendars change (here or in another app). */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision
    var lastError: String? = null

    private val cache = object : LinkedHashMap<String, List<EventItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<EventItem>>?) = size > 24
    }
    private var calendarCache: List<CalendarInfo>? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { invalidate() }
    }

    fun start() {
        if (!hasPermission()) return
        runCatching {
            resolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        }
    }

    fun invalidate() {
        synchronized(cache) { cache.clear() }
        calendarCache = null
        _revision.value = _revision.value + 1
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ calendars

    fun calendars(): List<CalendarInfo> {
        calendarCache?.let { return it }
        if (!hasPermission()) return emptyList()
        val list = mutableListOf<CalendarInfo>()
        val proj = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_COLOR, Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.VISIBLE, Calendars.CAL_SYNC1, Calendars.IS_PRIMARY,
        )
        runCatching {
            resolver.query(Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val sync1 = c.getString(7)
                    val isWeekdot = c.getString(4) == CalendarContract.ACCOUNT_TYPE_LOCAL && c.getString(3) == ACCOUNT
                    val overrides = settings.value.calendarColors
                    val id = c.getLong(0)
                    list += CalendarInfo(
                        id = id,
                        title = c.getString(1) ?: "",
                        color = overrides[id.toString()]?.let { ColorX.parse(it) } ?: (c.getInt(2) or 0xFF000000.toInt()),
                        accountName = c.getString(3) ?: "",
                        accountType = c.getString(4) ?: "",
                        writable = c.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR && !(sync1 ?: "").startsWith("feed:"),
                        visibleInSystem = c.getInt(6) == 1,
                        isWeekdot = isWeekdot,
                        feedUrl = sync1?.takeIf { isWeekdot && it.startsWith("feed:") }?.removePrefix("feed:"),
                        isPrimary = c.getInt(8) == 1,
                    )
                }
            }
        }.onFailure { lastError = it.message }
        val sorted = list.sortedWith(compareBy({ !it.isWeekdot }, { it.feedUrl != null }, { it.accountName }, { it.title.lowercase() }))
        calendarCache = sorted
        return sorted
    }

    fun calendar(id: Long?): CalendarInfo? = id?.let { i -> calendars().firstOrNull { it.id == i } }
    fun writableCalendars(): List<CalendarInfo> = calendars().filter { it.writable }

    /** The calendar new events go to: the chosen default, else the first Weekdot calendar, else the primary one. */
    fun defaultCalendar(): CalendarInfo? {
        val w = writableCalendars()
        return w.firstOrNull { it.id == settings.value.defaultCalendarId }
            ?: w.firstOrNull { it.isWeekdot && it.feedUrl == null }
            ?: w.firstOrNull { it.isPrimary } ?: w.firstOrNull()
    }

    private fun syncAdapter(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()

    /** A new Weekdot calendar (or subscription when [feedUrl] is set). Returns its id. */
    fun createCalendar(name: String, colorHex: String, feedUrl: String? = null): Long? {
        val v = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, ACCOUNT)
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, name)
            put(Calendars.CALENDAR_DISPLAY_NAME, name)
            put(Calendars.CALENDAR_COLOR, ColorX.parse(colorHex))
            put(Calendars.CALENDAR_ACCESS_LEVEL, if (feedUrl != null) Calendars.CAL_ACCESS_READ else Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
            put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
            put(Calendars.CAL_SYNC1, feedUrl?.let { "feed:$it" } ?: "weekdot")
            put(Calendars.ALLOWED_REMINDERS, "${Reminders.METHOD_ALERT}")
        }
        return runCatching { resolver.insert(syncAdapter(Calendars.CONTENT_URI), v)?.let { ContentUris.parseId(it) } }
            .onFailure { lastError = it.message }.getOrNull().also { invalidate() }
    }

    fun renameCalendar(id: Long, name: String) {
        val c = calendar(id) ?: return
        if (!c.isWeekdot) return
        val v = ContentValues().apply { put(Calendars.CALENDAR_DISPLAY_NAME, name); put(Calendars.NAME, name) }
        runCatching { resolver.update(syncAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, id)), v, null, null) }
        invalidate()
    }

    /** Weekdot calendars get the colour itself; for other calendars Weekdot keeps its own colour. */
    fun setCalendarColor(id: Long, hex: String) {
        val c = calendar(id) ?: return
        if (c.isWeekdot) {
            val v = ContentValues().apply { put(Calendars.CALENDAR_COLOR, ColorX.parse(hex)) }
            runCatching { resolver.update(syncAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, id)), v, null, null) }
            settings.update { s -> s.copy(calendarColors = s.calendarColors - id.toString()) }
        } else {
            settings.update { s -> s.copy(calendarColors = s.calendarColors + (id.toString() to hex)) }
        }
        invalidate()
    }

    fun deleteCalendar(id: Long): Boolean {
        val c = calendar(id) ?: return false
        if (!c.isWeekdot) return false
        val ok = runCatching { resolver.delete(syncAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, id)), null, null) > 0 }.getOrDefault(false)
        invalidate()
        return ok
    }

    // ------------------------------------------------------------------ events

    private val instanceProjection = arrayOf(
        Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.EVENT_LOCATION, Instances.DESCRIPTION,
        Instances.ALL_DAY, Instances.CALENDAR_ID, Instances.DISPLAY_COLOR, Instances.RRULE, Instances.ORIGINAL_ID,
        Instances.CALENDAR_DISPLAY_NAME, Instances.CALENDAR_ACCESS_LEVEL, Instances.SELF_ATTENDEE_STATUS,
        Instances.AVAILABILITY, Instances.HAS_ALARM, Instances.EVENT_TIMEZONE, Instances.STATUS, Instances.EVENT_COLOR,
        Instances.ORIGINAL_SYNC_ID,
    )

    /** Events on the days [from] until (not including) [until], hidden calendars and events left out. */
    fun events(from: LocalDate, until: LocalDate, includeHidden: Boolean = false): List<EventItem> {
        if (!hasPermission()) return emptyList()
        val s = settings.value
        val key = "$from|$until|$includeHidden|${s.hiddenCalendarIds.hashCode()}|${s.hidden.size}|${s.showDeclined}|${s.rules.hashCode()}|${s.eventEmoji.size}|${s.calendarColors.hashCode()}"
        synchronized(cache) { cache[key]?.let { return it } }
        // all-day instances are in UTC, so look a day wider and filter per day afterwards
        val begin = Dates.millis(from.minusDays(1))
        val end = Dates.millis(until.plusDays(1))
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin); ContentUris.appendId(it, end)
        }.build()
        val cals = calendars().associateBy { it.id }
        val hiddenCals = s.hiddenCalendarIds.toSet()
        val hiddenKeys = s.hidden.map { it.key to it.start }.toSet()
        val out = mutableListOf<EventItem>()
        runCatching {
            resolver.query(uri, instanceProjection, null, null, "${Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(17) == Events.STATUS_CANCELED) continue
                    val calId = c.getLong(7)
                    if (!includeHidden && calId in hiddenCals) continue
                    val eventId = c.getLong(0)
                    val origId = if (c.isNull(10)) null else c.getLong(10)
                    val beginMs = c.getLong(1)
                    val title = c.getString(3) ?: ""
                    val keyId = (origId ?: eventId).toString()
                    if (!includeHidden && ((keyId to null) in hiddenKeys || (keyId to beginMs) in hiddenKeys)) continue
                    val selfStatus = c.getInt(13)
                    if (!s.showDeclined && selfStatus == Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val cal = cals[calId]
                    val baseColor = when {
                        !c.isNull(18) && c.getInt(18) != 0 -> c.getInt(18)
                        cal != null -> cal.color
                        else -> c.getInt(8)
                    } or 0xFF000000.toInt()
                    val id = "$eventId@$beginMs"
                    val rule = s.rules.firstOrNull { r -> r.enabled && r.keyword.isNotBlank() && title.contains(r.keyword, true) }
                    out += EventItem(
                        id = id, eventId = eventId, calendarId = calId, title = title,
                        location = c.getString(4), notes = c.getString(5), start = beginMs, end = c.getLong(2),
                        isAllDay = c.getInt(6) == 1, color = rule?.colorHex?.let { ColorX.parse(it) } ?: baseColor,
                        calendarTitle = cal?.title ?: (c.getString(11) ?: ""), rrule = c.getString(9), originalId = origId,
                        writable = (cal?.writable ?: (c.getInt(12) >= Calendars.CAL_ACCESS_CONTRIBUTOR)),
                        selfStatus = selfStatus, availabilityFree = c.getInt(14) == Events.AVAILABILITY_FREE,
                        hasAlarm = c.getInt(15) == 1, emoji = s.eventEmoji[keyId] ?: rule?.emoji,
                        timeZone = c.getString(16),
                    )
                }
            }
        }.onFailure { lastError = it.message }
        val list = out.filter { e -> !e.endDay().isBefore(from) && e.startDay().isBefore(until) }
            .sortedWith(compareBy({ !it.isAllDay }, { it.start }, { it.title }))
        synchronized(cache) { cache[key] = list }
        return list
    }

    fun eventsByDay(from: LocalDate, days: Int): Map<LocalDate, List<EventItem>> {
        val list = events(from, from.plusDays(days.toLong()))
        return (0 until days).associate { i ->
            val d = from.plusDays(i.toLong())
            d to list.filter { it.isOn(d) }
        }
    }

    fun search(query: String): List<EventItem> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val today = LocalDate.now()
        return events(today.minusYears(2), today.plusYears(2)).filter {
            it.title.contains(q, true) || (it.location ?: "").contains(q, true) || (it.notes ?: "").contains(q, true)
        }.distinctBy { it.id }
    }

    /** The next events from now, for widgets and Up Next. */
    fun upcoming(limit: Int = 8, days: Int = 30): List<EventItem> {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        return events(today, today.plusDays(days.toLong())).filter { it.end > now }
            .sortedWith(compareBy({ if (it.isAllDay) Dates.millis(it.startDay()) else it.start }, { !it.isAllDay }))
            .take(limit)
    }

    fun reminders(eventId: Long): List<Int> {
        val out = mutableListOf<Int>()
        runCatching {
            resolver.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES), "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()), null)?.use { c ->
                while (c.moveToNext()) out += c.getInt(0)
            }
        }
        return out.distinct().sorted()
    }

    data class Attendee(val name: String, val email: String, val status: Int, val organizer: Boolean)

    fun attendees(eventId: Long): List<Attendee> {
        val out = mutableListOf<Attendee>()
        runCatching {
            resolver.query(
                Attendees.CONTENT_URI,
                arrayOf(Attendees.ATTENDEE_NAME, Attendees.ATTENDEE_EMAIL, Attendees.ATTENDEE_STATUS, Attendees.ATTENDEE_RELATIONSHIP),
                "${Attendees.EVENT_ID}=?", arrayOf(eventId.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) out += Attendee(c.getString(0) ?: "", c.getString(1) ?: "", c.getInt(2), c.getInt(3) == Attendees.RELATIONSHIP_ORGANIZER)
            }
        }
        return out
    }

    /**
     * 1.1.5 (121): your own answer to an invitation (Attendees.ATTENDEE_STATUS_ACCEPTED / _TENTATIVE / _DECLINED).
     * The calendar account (Google, Exchange …) sends it to the organiser on its next sync.
     */
    fun respond(item: EventItem, status: Int): Boolean {
        val account = calendar(item.calendarId)?.accountName?.lowercase() ?: return false
        val eventId = item.originalId ?: item.eventId
        return runCatching {
            var id: Long? = null
            resolver.query(Attendees.CONTENT_URI, arrayOf(Attendees._ID, Attendees.ATTENDEE_EMAIL),
                "${Attendees.EVENT_ID}=?", arrayOf(eventId.toString()), null)?.use { c ->
                while (c.moveToNext()) if ((c.getString(1) ?: "").lowercase() == account) { id = c.getLong(0); break }
            }
            val rowId = id ?: return false
            val n = resolver.update(android.content.ContentUris.withAppendedId(Attendees.CONTENT_URI, rowId),
                ContentValues().apply { put(Attendees.ATTENDEE_STATUS, status) }, null, null)
            invalidate()
            n > 0
        }.getOrDefault(false)
    }

    /** 1.1.5 (121): timed events that overlap [start]–[end] (not all-day, Free or declined events, not [except]). */
    fun conflicts(start: java.time.LocalDateTime, end: java.time.LocalDateTime, except: EventItem?): List<EventItem> {
        val zone = java.time.ZoneId.systemDefault()
        val s = start.atZone(zone).toInstant().toEpochMilli(); val e = end.atZone(zone).toInstant().toEpochMilli()
        if (e <= s) return emptyList()
        val skip = except?.let { it.originalId ?: it.eventId }
        return events(start.toLocalDate(), end.toLocalDate().plusDays(1))
            .filter { !it.isAllDay && !it.availabilityFree && !it.isDeclined && it.start < e && it.end > s && (it.originalId ?: it.eventId) != skip && it.eventId != except?.eventId }
            .distinctBy { it.id }.sortedBy { it.start }
    }

    /** Is the user invited to this event by someone else (not the organiser)? */
    fun isInvitation(item: EventItem, people: List<Attendee>): Boolean {
        val account = calendar(item.calendarId)?.accountName?.lowercase() ?: return false
        val me = people.firstOrNull { it.email.lowercase() == account } ?: return false
        return !me.organizer
    }

    /** The editor's draft of an existing occurrence. */
    fun draft(item: EventItem): EventDraft {
        val s = item.startLocal(); val e = item.endLocal()
        return EventDraft(
            title = item.title, location = item.location ?: "", notes = item.notes ?: "", allDay = item.isAllDay,
            start = s, end = if (item.isAllDay) maxOf(s, e.minusDays(1)).toLocalDate().atStartOfDay() else e,
            calendarId = item.calendarId, recurrence = masterRule(item)?.let { RecurrenceSpec.parse(it) },
            alarms = reminders(item.originalId ?: item.eventId).ifEmpty { if (item.hasAlarm) reminders(item.eventId) else emptyList() },
            free = item.availabilityFree, emoji = settings.value.eventEmoji[item.key],
        )
    }

    private fun masterRule(item: EventItem): String? {
        if (!item.rrule.isNullOrBlank()) return item.rrule
        val orig = item.originalId ?: return null
        return eventColumns(orig, arrayOf(Events.RRULE))?.getOrNull(0)
    }

    private fun eventColumns(id: Long, proj: Array<String>): List<String?>? = runCatching {
        resolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), proj, null, null, null)?.use { c ->
            if (c.moveToFirst()) proj.indices.map { c.getString(it) } else null
        }
    }.getOrNull()

    // ------------------------------------------------------------------ saving

    private fun utc(dt: LocalDateTime): Long = dt.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Values for a new or changed event (without the calendar for changes of an exception). */
    private fun values(d: EventDraft, recurring: String?): ContentValues = ContentValues().apply {
        put(Events.TITLE, d.title.trim())
        put(Events.EVENT_LOCATION, d.location.trim())
        put(Events.DESCRIPTION, d.notes.trim())
        put(Events.ALL_DAY, if (d.allDay) 1 else 0)
        put(Events.AVAILABILITY, if (d.free) Events.AVAILABILITY_FREE else Events.AVAILABILITY_BUSY)
        put(Events.HAS_ALARM, if (d.alarms.isNotEmpty()) 1 else 0)
        if (d.allDay) {
            val startDay = d.start.toLocalDate()
            val lastDay = maxOf(startDay, d.end.toLocalDate())
            val days = Duration.between(startDay.atStartOfDay(), lastDay.plusDays(1).atStartOfDay()).toDays()
            put(Events.DTSTART, utc(startDay.atStartOfDay()))
            put(Events.EVENT_TIMEZONE, "UTC")
            if (recurring != null) {
                put(Events.DURATION, "P${days}D"); putNull(Events.DTEND); put(Events.RRULE, recurring)
            } else {
                put(Events.DTEND, utc(lastDay.plusDays(1).atStartOfDay())); putNull(Events.DURATION); putNull(Events.RRULE)
            }
        } else {
            val start = Dates.millis(d.start)
            val end = maxOf(Dates.millis(d.end), start)
            put(Events.DTSTART, start)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            if (recurring != null) {
                put(Events.DURATION, "P${(end - start) / 1000}S"); putNull(Events.DTEND); put(Events.RRULE, recurring)
            } else {
                put(Events.DTEND, end); putNull(Events.DURATION); putNull(Events.RRULE)
            }
        }
    }

    private fun writeReminders(eventId: Long, minutes: List<Int>) {
        runCatching {
            resolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()))
            for (m in minutes.distinct()) {
                resolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId); put(Reminders.MINUTES, m); put(Reminders.METHOD, Reminders.METHOD_ALERT)
                })
            }
        }
    }

    private fun eventUri(cal: CalendarInfo?, id: Long? = null): Uri {
        val base = if (id != null) ContentUris.withAppendedId(Events.CONTENT_URI, id) else Events.CONTENT_URI
        return if (cal?.isWeekdot == true) syncAdapter(base) else base
    }

    /**
     * Saves a new event ([existing] null) or a change. For repeating events [span] says which occurrences change.
     * Returns false with [lastError] set when it did not work.
     */
    fun save(d: EventDraft, existing: EventItem?, span: Span = Span.THIS): Boolean {
        lastError = null
        val cal = calendar(d.calendarId) ?: defaultCalendar()
        if (cal == null || !cal.writable) { lastError = t("Something went wrong"); return false }
        if (d.title.isBlank()) d.title = t("New Event")
        val result = runCatching {
            if (existing == null || existing.calendarId != cal.id && !existing.isRecurring) {
                // new, or moved to another calendar: insert there (and remove the old one)
                val rule = d.recurrence?.rrule(d.start, d.allDay)
                val v = values(d, rule).apply { put(Events.CALENDAR_ID, cal.id) }
                val uri = resolver.insert(eventUri(cal), v) ?: error("insert")
                val id = ContentUris.parseId(uri)
                writeReminders(id, d.alarms)
                saveEmoji(id.toString(), d.emoji)
                if (existing != null) deleteRow(existing.eventId, calendar(existing.calendarId))
                true
            } else if (!existing.isRecurring) {
                val v = values(d, d.recurrence?.rrule(d.start, d.allDay))
                resolver.update(eventUri(cal, existing.eventId), v, null, null)
                writeReminders(existing.eventId, d.alarms)
                saveEmoji(existing.key, d.emoji)
                true
            } else if (existing.originalId != null) {
                // already a changed occurrence: change that one
                resolver.update(eventUri(cal, existing.eventId), values(d, null), null, null)
                writeReminders(existing.eventId, d.alarms)
                true
            } else {
                when (span) {
                    Span.THIS -> {
                        val v = values(d, null).apply { put(Events.ORIGINAL_INSTANCE_TIME, existing.start); put(Events.STATUS, Events.STATUS_CONFIRMED) }
                        val uri = resolver.insert(exceptionUri(cal, existing.eventId), v) ?: error("exception")
                        writeReminders(ContentUris.parseId(uri), d.alarms)
                        true
                    }
                    Span.FUTURE -> {
                        val master = masterStart(existing.eventId)
                        if (master != null && master >= existing.start) {
                            saveAll(d, existing, cal)
                        } else {
                            endSeriesBefore(existing, cal)
                            val v = values(d, d.recurrence?.rrule(d.start, d.allDay)).apply { put(Events.CALENDAR_ID, cal.id) }
                            val uri = resolver.insert(eventUri(cal), v) ?: error("insert")
                            writeReminders(ContentUris.parseId(uri), d.alarms)
                            true
                        }
                    }
                    Span.ALL -> saveAll(d, existing, cal)
                }
            }
        }
        invalidate()
        return result.getOrElse { lastError = t("Weekdot could not add the event.") + " (" + (it.message ?: "") + ")"; false }
    }

    /** Changes the whole series: the time shift of this occurrence is applied to the series' start. */
    private fun saveAll(d: EventDraft, existing: EventItem, cal: CalendarInfo): Boolean {
        val masterStart = masterStart(existing.eventId) ?: existing.start
        val shift = (if (d.allDay) utc(d.start) else Dates.millis(d.start)) - existing.start
        val newStart = Dates.local(masterStart + shift)
        val len = Duration.between(d.start, d.end)
        val series = d.copy(start = if (d.allDay) Instant.ofEpochMilli(masterStart + shift).atZone(ZoneOffset.UTC).toLocalDateTime() else newStart,
            end = if (d.allDay) Instant.ofEpochMilli(masterStart + shift).atZone(ZoneOffset.UTC).toLocalDateTime().plus(len) else newStart.plus(len))
        val rule = d.recurrence?.rrule(series.start, d.allDay)
        resolver.update(eventUri(cal, existing.eventId), values(series, rule), null, null)
        writeReminders(existing.eventId, d.alarms)
        saveEmoji(existing.key, d.emoji)
        return true
    }

    private fun masterStart(eventId: Long): Long? = eventColumns(eventId, arrayOf(Events.DTSTART))?.getOrNull(0)?.toLongOrNull()

    private fun exceptionUri(cal: CalendarInfo, eventId: Long): Uri {
        val u = ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, eventId)
        return if (cal.isWeekdot) syncAdapter(u) else u
    }

    /** Ends a series just before [item] (UNTIL = one second before it). */
    private fun endSeriesBefore(item: EventItem, cal: CalendarInfo) {
        val rule = eventColumns(item.eventId, arrayOf(Events.RRULE))?.getOrNull(0) ?: return
        val until = Instant.ofEpochMilli(item.start - 1000).atZone(ZoneOffset.UTC)
            .format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
        val parts = rule.split(";").filterNot { it.startsWith("UNTIL=") || it.startsWith("COUNT=") } + "UNTIL=$until"
        resolver.update(eventUri(cal, item.eventId), ContentValues().apply { put(Events.RRULE, parts.joinToString(";")) }, null, null)
    }

    private fun deleteRow(eventId: Long, cal: CalendarInfo?) {
        resolver.delete(eventUri(cal, eventId), null, null)
    }

    fun delete(item: EventItem, span: Span = Span.THIS): Boolean {
        val cal = calendar(item.calendarId)
        val ok = runCatching {
            if (!item.isRecurring || item.originalId != null && span == Span.THIS) {
                deleteRow(item.eventId, cal)
            } else if (item.originalId != null) {
                // an exception of a series: act on the series
                val master = item.copy(eventId = item.originalId, originalId = null)
                return delete(master, span)
            } else when (span) {
                Span.THIS -> {
                    val v = ContentValues().apply { put(Events.ORIGINAL_INSTANCE_TIME, item.start); put(Events.STATUS, Events.STATUS_CANCELED) }
                    resolver.insert(exceptionUri(cal ?: error("calendar"), item.eventId), v)
                }
                Span.FUTURE -> {
                    val master = masterStart(item.eventId)
                    if (master != null && master >= item.start) deleteRow(item.eventId, cal) else endSeriesBefore(item, cal ?: error("calendar"))
                }
                Span.ALL -> deleteRow(item.eventId, cal)
            }
            true
        }.getOrElse { lastError = it.message; false }
        invalidate()
        return ok
    }

    /** A copy of [item] starting at [start] (paste, duplicate). */
    fun copy(item: EventItem, start: LocalDateTime, calendarId: Long? = null): Boolean {
        val d = draft(item)
        val len = Duration.between(d.start, d.end)
        d.start = if (item.isAllDay) start.toLocalDate().atStartOfDay() else start
        d.end = d.start.plus(len)
        d.recurrence = null
        d.calendarId = calendarId?.takeIf { calendar(it)?.writable == true } ?: d.calendarId.takeIf { calendar(it)?.writable == true } ?: (defaultCalendar()?.id ?: -1)
        return save(d, null)
    }

    /** Moves a single event to [start], keeping its length. */
    fun move(item: EventItem, start: LocalDateTime, span: Span = Span.THIS): Boolean {
        val d = draft(item)
        val len = Duration.between(d.start, d.end)
        d.start = if (item.isAllDay) start.toLocalDate().atStartOfDay() else start
        d.end = d.start.plus(len)
        return save(d, item, span)
    }

    private fun saveEmoji(key: String, emoji: String?) {
        settings.update { s ->
            if (emoji.isNullOrBlank()) s.copy(eventEmoji = s.eventEmoji - key) else s.copy(eventEmoji = s.eventEmoji + (key to emoji))
        }
    }

    // ------------------------------------------------------------------ subscriptions (written by FeedManager)

    /** Replaces all events of a subscription calendar. */
    fun replaceFeedEvents(calendarId: Long, events: List<FeedEvent>) {
        val evUri = syncAdapter(Events.CONTENT_URI)
        resolver.delete(evUri, "${Events.CALENDAR_ID}=?", arrayOf(calendarId.toString()))
        val zone = ZoneId.systemDefault()
        for (e in events.take(5000)) {
            val v = ContentValues().apply {
                put(Events.CALENDAR_ID, calendarId)
                put(Events._SYNC_ID, e.uid)
                put(Events.TITLE, e.title)
                put(Events.EVENT_LOCATION, e.location ?: "")
                put(Events.DESCRIPTION, listOfNotNull(e.description, e.url).joinToString("\n"))
                put(Events.ALL_DAY, if (e.allDay) 1 else 0)
                put(Events.DTSTART, e.start)
                put(Events.EVENT_TIMEZONE, if (e.allDay) "UTC" else (e.timeZone ?: zone.id))
                if (e.rrule != null) {
                    val secs = maxOf(0, (e.end - e.start) / 1000)
                    put(Events.DURATION, if (e.allDay) "P${maxOf(1, secs / 86400)}D" else "P${secs}S")
                    put(Events.RRULE, e.rrule)
                    if (e.exdates.isNotEmpty()) put(Events.EXDATE, e.exdates.joinToString(","))
                } else {
                    put(Events.DTEND, e.end)
                }
                put(Events.AVAILABILITY, if (e.free) Events.AVAILABILITY_FREE else Events.AVAILABILITY_BUSY)
                put(Events.STATUS, Events.STATUS_CONFIRMED)
            }
            runCatching { resolver.insert(evUri, v) }
        }
        invalidate()
    }

    companion object {
        const val ACCOUNT = "Weekdot"
    }
}

/** An event read from a subscription (ICS). Times in UTC millis; all-day starts at UTC midnight. */
data class FeedEvent(
    val uid: String, val title: String, val start: Long, val end: Long, val allDay: Boolean,
    val location: String? = null, val description: String? = null, val url: String? = null,
    val rrule: String? = null, val exdates: List<String> = emptyList(), val timeZone: String? = null, val free: Boolean = false,
)
