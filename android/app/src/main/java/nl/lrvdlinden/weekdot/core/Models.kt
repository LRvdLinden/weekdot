package nl.lrvdlinden.weekdot.core

import android.graphics.Color as AColor
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

const val WEEKDOT_RED = 0xFFE8352F.toInt()

/** A calendar on the device: the Android calendar provider (Google, Exchange, Samsung, DAVx5 …) or a Weekdot one. */
data class CalendarInfo(
    val id: Long,
    val title: String,
    val color: Int,
    val accountName: String,
    val accountType: String,
    val writable: Boolean,
    val visibleInSystem: Boolean,
    /** Made by Weekdot: its own calendars and subscriptions. */
    val isWeekdot: Boolean,
    /** "feed:<url>" for subscriptions, otherwise null. */
    val feedUrl: String? = null,
    val isPrimary: Boolean = false,
) {
    val colorHex: String get() = String.format("#%06X", 0xFFFFFF and color)
    /** Shown under the name: "Google · name@gmail.com", "Weekdot", "Subscription". */
    val sourceTitle: String
        get() = when {
            feedUrl != null -> t("Subscription")
            isWeekdot -> "Weekdot"
            accountType == "com.google" -> "Google"
            accountType.contains("exchange", true) || accountType.contains("outlook", true) -> "Exchange"
            accountType.contains("samsung", true) -> "Samsung"
            accountType.contains("davx5", true) || accountType.contains("bitfire", true) -> "CalDAV"
            accountType == "LOCAL" -> t("On this device")
            else -> accountName
        }
}

/** One occurrence of an event, as the views show it. */
data class EventItem(
    /** Unique per occurrence: "<eventId>@<begin>". */
    val id: String,
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val location: String?,
    val notes: String?,
    val start: Long,
    val end: Long,
    val isAllDay: Boolean,
    val color: Int,
    val calendarTitle: String,
    val rrule: String?,
    val originalId: Long?,
    val writable: Boolean,
    val selfStatus: Int,
    val availabilityFree: Boolean,
    val hasAlarm: Boolean,
    val emoji: String? = null,
    val timeZone: String? = null,
) {
    val isRecurring: Boolean get() = !rrule.isNullOrBlank() || originalId != null
    /** Declined by the user (attendee status). */
    val isDeclined: Boolean get() = selfStatus == 2
    val conference: Conference? by lazy { ConferenceDetector.detect(location, notes) }
    val displayTitle: String get() = (emoji?.let { "$it " } ?: "") + title.ifBlank { t("New Event") }
    val colorHex: String get() = String.format("#%06X", 0xFFFFFF and color)
    /** First day (local) of the event. */
    fun startDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        if (isAllDay) Instant.ofEpochMilli(start).atZone(ZoneId.of("UTC")).toLocalDate()
        else Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    /** Last day (local) the event is on. */
    fun endDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        if (isAllDay) Instant.ofEpochMilli(maxOf(start, end - 1)).atZone(ZoneId.of("UTC")).toLocalDate()
        else Instant.ofEpochMilli(maxOf(start, end - 1)).atZone(zone).toLocalDate()
    fun isOn(day: LocalDate): Boolean = !day.isBefore(startDay()) && !day.isAfter(endDay())
    fun startLocal(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(start), if (isAllDay) ZoneId.of("UTC") else ZoneId.systemDefault())
    fun endLocal(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(end), if (isAllDay) ZoneId.of("UTC") else ZoneId.systemDefault())
    val key: String get() = (originalId ?: eventId).toString()
}

/** Everything the editor can change. Times are local; all-day events use whole days (end = last day). */
data class EventDraft(
    var title: String = "",
    var location: String = "",
    var notes: String = "",
    var allDay: Boolean = false,
    var start: LocalDateTime = LocalDateTime.now().withSecond(0).withNano(0),
    var end: LocalDateTime = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0),
    var calendarId: Long = -1,
    var recurrence: RecurrenceSpec? = null,
    var alarms: List<Int> = emptyList(),
    var free: Boolean = false,
    var emoji: String? = null,
)

enum class Span { THIS, FUTURE, ALL }

// ---------------------------------------------------------------- formatting

object Fmt {
    @Volatile var timeFormat: TimeFormat = TimeFormat.SYSTEM
    @Volatile var system24: Boolean = true
    val uses24: Boolean get() = when (timeFormat) {
        TimeFormat.H24 -> true
        TimeFormat.H12 -> false
        TimeFormat.SYSTEM -> system24
    }
    private val loc: Locale get() = L.locale

    fun time(t: LocalTime): String = t.format(DateTimeFormatter.ofPattern(if (uses24) "HH:mm" else "h:mm a", loc))
    fun time(ms: Long): String = time(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).toLocalTime())
    fun hourLabel(h: Int): String = if (uses24) String.format("%02d", h) else
        LocalTime.of(h % 24, 0).format(DateTimeFormatter.ofPattern("h a", loc))
    fun dateTime(dt: LocalDateTime): String = dateMedium(dt.toLocalDate()) + " " + time(dt.toLocalTime())
    fun dateMedium(d: LocalDate): String = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(loc))
    fun dateLong(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", loc))
    fun dayMonth(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern(if (loc.language == "en" && loc.country == "US") "MMM d" else "d MMM", loc))
    fun weekdayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, loc).trimEnd('.')
    fun weekdayLong(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.FULL, loc)
    fun weekdayNarrow(d: DayOfWeek): String = d.getDisplayName(TextStyle.NARROW, loc)
    fun monthYear(ym: YearMonth): String = ym.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", loc)).cap()
    fun month(ym: YearMonth): String = ym.atDay(1).format(DateTimeFormatter.ofPattern("LLLL", loc)).cap()
    fun monthShort(m: Int): String = YearMonth.of(2024, m).atDay(1).format(DateTimeFormatter.ofPattern("LLL", loc)).trimEnd('.').cap()
    /** "ma 7 dec" */
    fun weekdayDayMonth(d: LocalDate): String = weekdayShort(d) + " " + dayMonth(d)
    fun String.cap(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase(loc) else it.toString() }

    /** "09:00 – 10:30", "All-day", or with days when it spans more than one. */
    fun span(e: EventItem): String {
        if (e.isAllDay) {
            val a = e.startDay(); val b = e.endDay()
            return if (a == b) t("All-day") else dayMonth(a) + " – " + dayMonth(b)
        }
        val s = e.startLocal(); val en = e.endLocal()
        return if (s.toLocalDate() == en.toLocalDate() || (en.toLocalTime() == LocalTime.MIDNIGHT && en.toLocalDate() == s.toLocalDate().plusDays(1)))
            time(s.toLocalTime()) + " – " + time(en.toLocalTime())
        else dayMonth(s.toLocalDate()) + " " + time(s.toLocalTime()) + " – " + dayMonth(en.toLocalDate()) + " " + time(en.toLocalTime())
    }

    /** "45 min", "1 hr", "1 hr, 30 min" in the app language (ICU knows every language). */
    fun duration(minutes: Int): String {
        val f = android.icu.text.MeasureFormat.getInstance(loc, android.icu.text.MeasureFormat.FormatWidth.SHORT)
        val parts = mutableListOf<android.icu.util.Measure>()
        if (minutes >= 60) parts += android.icu.util.Measure(minutes / 60, android.icu.util.MeasureUnit.HOUR)
        if (minutes % 60 != 0 || minutes == 0) parts += android.icu.util.Measure(minutes % 60, android.icu.util.MeasureUnit.MINUTE)
        return f.formatMeasures(*parts.toTypedArray())
    }
}

object Dates {
    fun today(): LocalDate = LocalDate.now()
    fun startOfWeek(d: LocalDate, first: DayOfWeek): LocalDate = d.with(TemporalAdjusters.previousOrSame(first))
    fun weekNumber(d: LocalDate): Int = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    fun millis(d: LocalDate): Long = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun millis(dt: LocalDateTime): Long = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun utcMillis(d: LocalDate): Long = d.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    fun isWeekend(d: LocalDate): Boolean = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
    /** The 7 weekdays in display order. */
    fun weekdays(first: DayOfWeek): List<DayOfWeek> = (0 until 7).map { first.plus(it.toLong()) }
    fun zoned(ms: Long): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
}

object ColorX {
    fun parse(hex: String?, fallback: Int = WEEKDOT_RED): Int = try {
        if (hex.isNullOrBlank()) fallback else AColor.parseColor(if (hex.startsWith("#")) hex else "#$hex")
    } catch (e: Exception) { fallback }
    fun isLight(c: Int): Boolean {
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b > 165
    }
    /** Colours offered for calendars (as in the Apple app). */
    val palette = listOf(
        "#E8352F", "#FF9500", "#FFCC00", "#34C759", "#00C7BE", "#30B0C7", "#0A84FF", "#5856D6", "#AF52DE", "#FF2D55", "#A2845E", "#8E8E93",
    )
}
