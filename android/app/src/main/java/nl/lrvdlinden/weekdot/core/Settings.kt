package nl.lrvdlinden.weekdot.core

import android.content.Context
import android.text.format.DateFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID

@Serializable
enum class ViewMode(val titleKey: String) {
    LIST("List"), DAY("Day"), DAYS("Multiple Days"), WEEK("Week"), WEEKS("Multiple Weeks"),
    MONTH("Mini Month"), MONTH_LIST("Month & List"), QUARTER("Quarter"), YEAR("Year")
}

@Serializable enum class Appearance(val titleKey: String) { SYSTEM("Automatic"), LIGHT("Light"), DARK("Dark") }
@Serializable enum class EventStyle(val titleKey: String) { TINTED("Tinted"), FILLED("Filled"), OUTLINED("Outlined") }
@Serializable enum class WeekLayout(val titleKey: String) { GRID("Grid"), TIMELINE("Timeline") }
/** 1.1.1: day order in the week grid. COLUMNS = Mon–Wed down the left; ROWS = Mon Tue / Wed Thu / Fri Sat-Sun. */
@Serializable enum class WeekGridOrder(val titleKey: String) { COLUMNS("Top to Bottom"), ROWS("Left to Right") }
@Serializable enum class TemperatureUnit(val titleKey: String) { SYSTEM("Automatic"), CELSIUS("Celsius"), FAHRENHEIT("Fahrenheit") }
@Serializable enum class TimeFormat(val titleKey: String) { SYSTEM("Automatic"), H24("24-Hour"), H12("12-Hour (AM/PM)") }

/** Keyword → emoji and colour, applied to matching event titles (like Rules in the Apple app). */
@Serializable
data class EmojiRule(
    val id: String = UUID.randomUUID().toString(),
    val keyword: String,
    val emoji: String? = null,
    val colorHex: String? = null,
    val enabled: Boolean = true,
)

/** A saved event to add with one tap. */
@Serializable
data class EventTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val title: String,
    val location: String = "",
    val notes: String = "",
    val durationMinutes: Int = 60,
    val isAllDay: Boolean = false,
    val alarmMinutes: List<Int> = emptyList(),
    val calendarId: Long? = null,
    val startMinutes: Int? = null,
)

/** A calendar subscription (ICS feed): its events live in a Weekdot calendar that is refreshed every few hours. */
@Serializable
data class Subscription(
    val url: String,
    val name: String,
    val colorHex: String = "#0A84FF",
    val calendarId: Long = -1,
    val lastRefresh: Long = 0,
    val lastError: String? = null,
    val count: Int = 0,
    /** "sport", "holidays", "waste", "url" */
    val kind: String = "url",
)

/** An event hidden by the user (an occurrence when start is set, else the whole series). */
@Serializable
data class HiddenEvent(val key: String, val start: Long? = null, val title: String, val calendarTitle: String = "")

@Serializable
data class AppSettings(
    /** 0 = follow the device, 1 = Sunday … 7 = Saturday (as in the Apple app). */
    val firstWeekday: Int = 0,
    val weekDayCount: Int = 7,
    val multiDayCount: Int = 3,
    val multiWeekCount: Int = 2,
    val defaultView: ViewMode = ViewMode.WEEK,
    val lastView: ViewMode? = null,
    val weekLayout: WeekLayout = WeekLayout.GRID,
    val weekGridOrder: WeekGridOrder = WeekGridOrder.COLUMNS,
    val hourHeight: Int = 52,
    val dayStartHour: Int = 7,
    val showWeekNumbers: Boolean = true,
    val shadeWeekends: Boolean = true,
    /** 1.1.5: thin line at every half hour in the time grid. */
    val halfHourLines: Boolean = true,
    /** 1.1.5: today's column / cell gets a light tint in every view. */
    val highlightToday: Boolean = true,
    /** 1.1.5: the current-time line runs over all days in the time grid (strong on today). */
    val nowLineAllDays: Boolean = true,
    /** 1.1.5: "Happy New Year" from team Weekdot at 00:00 on 1 January, local time. */
    val newYearGreeting: Boolean = true,
    /** 1.1.5 (121): the quarter view starts at the current week (13 weeks) instead of the first month of the quarter. */
    val quarterFromThisWeek: Boolean = false,
    /** 1.1.5 (121): second hour column in the time grid (null = off) and its short label. */
    val secondTimeZone: String? = null,
    val secondTimeZoneLabel: String = "",
    /** 1.1.5 (121): warn when a new or changed event overlaps another one. */
    val conflictWarning: Boolean = true,
    /** 1.1.5 (121): events in these calendars, and these single events, ring as an alarm. */
    val alarmCalendarIds: Set<Long> = emptySet(),
    val alarmEventIds: Set<Long> = emptySet(),
    val defaultDurationMinutes: Int = 60,
    /** Minutes before; -1 = none. */
    val defaultAlarmMinutes: Int = 15,
    /** Minutes before the start of the day (negative = the day before, e.g. -540 = 9:00 the day before); null = none. */
    val defaultAllDayAlarmMinutes: Int? = null,
    val defaultCalendarId: Long? = null,
    val hiddenCalendarIds: List<Long> = emptyList(),
    val appearance: Appearance = Appearance.SYSTEM,
    val eventStyle: EventStyle = EventStyle.TINTED,
    val textScale: Float = 1f,
    val showWeather: Boolean = true,
    val weatherCity: String = "",
    val temperatureUnit: TemperatureUnit = TemperatureUnit.SYSTEM,
    val showDeclined: Boolean = true,
    val showYearHeatmap: Boolean = true,
    val autofillFromHistory: Boolean = true,
    val accentHex: String? = null,
    val alternateCalendar: String = "none",
    val alertsForAllCalendars: Boolean = true,
    /** Calendars Weekdot does NOT alert for; every other calendar, also a new one, alerts (1.0.9). */
    val mutedAlertCalendarIds: Set<Long> = emptySet(),
    val timeFormat: TimeFormat = TimeFormat.SYSTEM,
    val onboardingDone: Boolean = false,
    val rules: List<EmojiRule> = emptyList(),
    val templates: List<EventTemplate> = emptyList(),
    val hidden: List<HiddenEvent> = emptyList(),
    /** Per event colour/emoji chosen in Weekdot (key = event id). */
    val eventEmoji: Map<String, String> = emptyMap(),
    val firstUse: Long = 0,
    /** Weekdot's own colour for calendars of other accounts (id → "#RRGGBB"). */
    val calendarColors: Map<String, String> = emptyMap(),
    val subscriptions: List<Subscription> = emptyList(),
    /** Months ahead sent to Homey (1, 2 or 3). */
    val homeyMonths: Int = 1,
    /** 1.1.2 (115): days of history sent to Homey (0, 7, 14 or 30), like on iPhone. */
    val homeyHistory: Int = 7,
    val homeyHideDetails: Boolean = false,
    val homeyExcluded: List<Long> = emptyList(),
    /** 1.1.0: morning notification with the day's events, at this many minutes after midnight. */
    val dailyOverview: Boolean = false,
    val dailyOverviewMinutes: Int = 450,
    /** 1.1.0: ongoing notification with a countdown for the current or next event (Android's Live Activity). */
    val nowNotification: Boolean = true,
) {
    /** Does Weekdot alert for this calendar? Before 1.0.9 one switch covered all non-Weekdot calendars. */
    fun alerts(calendarId: Long, isWeekdot: Boolean): Boolean =
        (isWeekdot || alertsForAllCalendars) && calendarId !in mutedAlertCalendarIds

    fun ringsAsAlarm(e: EventItem): Boolean = e.eventId in alarmEventIds || e.calendarId in alarmCalendarIds

    /** Label above the second hour column ("NYC"), or the zone's short name. */
    val secondZoneLabel: String
        get() = secondTimeZoneLabel.trim().take(5).ifEmpty {
            secondTimeZone?.let { runCatching { java.time.ZoneId.of(it).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()) }.getOrNull() } ?: ""
        }

    val weekStart: DayOfWeek
        get() = if (firstWeekday in 1..7) {
            // 1 = Sunday … 7 = Saturday
            DayOfWeek.of(((firstWeekday + 5) % 7) + 1)
        } else WeekFields.of(Locale.getDefault()).firstDayOfWeek
}

/** Stores the settings as JSON in the app's preferences; widgets and workers read the same file. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("weekdot", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val appContext = context.applicationContext
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<AppSettings> = _flow
    val value: AppSettings get() = _flow.value

    private fun read(): AppSettings = prefs.getString("settings", null)?.let {
        runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull()
    } ?: AppSettings(firstUse = System.currentTimeMillis())

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(_flow.value)
        if (next == _flow.value) return
        _flow.value = next
        prefs.edit().putString("settings", json.encodeToString(next)).apply()
        Fmt.timeFormat = next.timeFormat
    }

    init {
        Fmt.timeFormat = _flow.value.timeFormat
        Fmt.system24 = DateFormat.is24HourFormat(appContext)
    }
}
