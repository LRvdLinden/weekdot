package nl.lrvdlinden.weekdot.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import nl.lrvdlinden.weekdot.core.EventItem
import java.time.LocalDate
import java.time.LocalDateTime

/** The screens on top of the calendar, as a simple back stack. */
sealed interface Screen {
    data class Detail(val event: EventItem) : Screen
    /** New event when [existing] is null; [start] / [allDay] preset the time. */
    data class Editor(val existing: EventItem? = null, val start: LocalDateTime? = null, val allDay: Boolean = false, val duplicate: Boolean = false, val title: String? = null, val draft: nl.lrvdlinden.weekdot.core.EventDraft? = null) : Screen
    data object Calendars : Screen
    data object Discover : Screen
    data object Settings : Screen
    data object Homey : Screen
    data object Rules : Screen
    data object Templates : Screen
    data object Alerts : Screen
    data object Alarms : Screen
    data object Hidden : Screen
    data object Attachments : Screen
    data object AppIcon : Screen
    data object About : Screen
    data object Search : Screen
    data object QuickAdd : Screen
    data object Insights : Screen
}

object Nav {
    val stack = mutableStateListOf<Screen>()
    /** The day the calendar shows; other screens can move it ("Go to Date", search results). */
    val anchor = mutableStateOf(LocalDate.now())
    val toast = mutableStateOf<String?>(null)
    fun push(s: Screen) { stack.add(s) }
    fun pop(): Boolean = if (stack.isEmpty()) false else { stack.removeAt(stack.lastIndex); true }
    fun popTo(predicate: (Screen) -> Boolean) { while (stack.isNotEmpty() && !predicate(stack.last())) stack.removeAt(stack.lastIndex) }
    fun clear() = stack.clear()
    fun show(message: String) { toast.value = message }
}
