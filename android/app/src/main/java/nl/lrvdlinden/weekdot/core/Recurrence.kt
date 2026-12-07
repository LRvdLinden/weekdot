package nl.lrvdlinden.weekdot.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** How an event repeats (same model as the Apple app), written as an iCalendar RRULE for the calendar provider. */
data class RecurrenceSpec(
    val frequency: Frequency = Frequency.WEEKLY,
    val interval: Int = 1,
    /** Weekdays for weekly repeats. Empty = the event's own weekday. */
    val weekdays: Set<DayOfWeek> = emptySet(),
    val nthWeekday: Boolean = false,
    val until: LocalDate? = null,
    val count: Int? = null,
) {
    enum class Frequency(val titleKey: String, val rrule: String) {
        DAILY("Daily", "DAILY"), WEEKLY("Weekly", "WEEKLY"), MONTHLY("Monthly", "MONTHLY"), YEARLY("Yearly", "YEARLY")
    }

    val isWeekdaysOnly: Boolean
        get() = frequency == Frequency.WEEKLY && interval == 1 &&
            weekdays == setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    fun summary(first: DayOfWeek = DayOfWeek.MONDAY): String {
        var base = when {
            frequency == Frequency.DAILY && interval == 1 -> t("Every Day")
            frequency == Frequency.WEEKLY && interval == 1 && isWeekdaysOnly -> t("Every Weekday")
            frequency == Frequency.WEEKLY && interval == 1 && weekdays.size <= 1 -> t("Every Week")
            frequency == Frequency.WEEKLY && interval == 2 && weekdays.size <= 1 -> t("Every 2 Weeks")
            frequency == Frequency.MONTHLY && interval == 1 -> t("Every Month")
            frequency == Frequency.YEARLY && interval == 1 -> t("Every Year")
            frequency == Frequency.DAILY -> t("Every %lld days", interval)
            frequency == Frequency.WEEKLY -> if (interval == 1) t("Every Week") else t("Every %lld weeks", interval)
            frequency == Frequency.MONTHLY -> t("Every %lld months", interval)
            else -> t("Every %lld years", interval)
        }
        if (frequency == Frequency.WEEKLY && weekdays.size > 1 && !isWeekdaysOnly) {
            base += " · " + Dates.weekdays(first).filter { it in weekdays }
                .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, L.locale).trimEnd('.') }
        }
        until?.let { base += " · " + t("until %@", Fmt.dateMedium(it)) }
            ?: count?.let { base += " · " + t("%lld times", it) }
        return base
    }

    /** RRULE value (without "RRULE:"), for an event that starts at [start]. */
    fun rrule(start: LocalDateTime, allDay: Boolean): String {
        val parts = mutableListOf("FREQ=${frequency.rrule}")
        if (interval > 1) parts += "INTERVAL=$interval"
        if (frequency == Frequency.WEEKLY && weekdays.isNotEmpty()) {
            parts += "BYDAY=" + DayOfWeek.values().filter { it in weekdays }.joinToString(",") { code(it) }
        }
        if (frequency == Frequency.MONTHLY && nthWeekday) {
            val n = (start.dayOfMonth - 1) / 7 + 1
            parts += "BYDAY=${if (n >= 5) -1 else n}${code(start.dayOfWeek)}"
        }
        if (until != null) {
            // the end of that day, in UTC
            val u = if (allDay) until.atStartOfDay(ZoneOffset.UTC).plusDays(1).minusSeconds(1)
            else until.plusDays(1).atStartOfDay(ZoneId.systemDefault()).minusSeconds(1).withZoneSameInstant(ZoneOffset.UTC)
            parts += "UNTIL=" + u.format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
        } else if (count != null && count > 0) {
            parts += "COUNT=$count"
        }
        return parts.joinToString(";")
    }

    companion object {
        val DAILY = RecurrenceSpec(Frequency.DAILY)
        val WEEKLY = RecurrenceSpec(Frequency.WEEKLY)
        val BIWEEKLY = RecurrenceSpec(Frequency.WEEKLY, 2)
        val MONTHLY = RecurrenceSpec(Frequency.MONTHLY)
        val YEARLY = RecurrenceSpec(Frequency.YEARLY)
        val WEEKDAYS = RecurrenceSpec(Frequency.WEEKLY, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))

        private val CODES = mapOf(
            DayOfWeek.MONDAY to "MO", DayOfWeek.TUESDAY to "TU", DayOfWeek.WEDNESDAY to "WE", DayOfWeek.THURSDAY to "TH",
            DayOfWeek.FRIDAY to "FR", DayOfWeek.SATURDAY to "SA", DayOfWeek.SUNDAY to "SU",
        )
        fun code(d: DayOfWeek) = CODES.getValue(d)

        /** Reads an RRULE (as Google, Exchange and CalDAV write it). Rules Weekdot can't show stay as they are. */
        fun parse(rule: String?): RecurrenceSpec? {
            if (rule.isNullOrBlank()) return null
            val map = rule.removePrefix("RRULE:").split(";").mapNotNull {
                val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i).uppercase() to it.substring(i + 1)
            }.toMap()
            var freq = when (map["FREQ"]?.uppercase()) {
                "DAILY" -> Frequency.DAILY
                "WEEKLY" -> Frequency.WEEKLY
                "MONTHLY" -> Frequency.MONTHLY
                "YEARLY" -> Frequency.YEARLY
                else -> return null
            }
            val interval = map["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val byday = map["BYDAY"]?.split(",").orEmpty()
            val plain = byday.filter { it.length == 2 }.mapNotNull { c -> CODES.entries.firstOrNull { it.value == c.uppercase() }?.key }.toSet()
            val nth = byday.any { it.length > 2 }
            var days = plain
            // "every weekday" written as FREQ=DAILY;BYDAY=MO..FR
            if (freq == Frequency.DAILY && days.isNotEmpty() && interval == 1) freq = Frequency.WEEKLY
            if (freq != Frequency.WEEKLY) days = emptySet()
            val until = map["UNTIL"]?.let { u ->
                runCatching { LocalDate.parse(u.take(8), DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
            }
            val count = map["COUNT"]?.toIntOrNull()
            return RecurrenceSpec(freq, interval, days, freq == Frequency.MONTHLY && nth, until, count)
        }
    }
}
