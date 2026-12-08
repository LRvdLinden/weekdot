package nl.lrvdlinden.weekdot.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.CalendarInfo
import nl.lrvdlinden.weekdot.core.ColorX
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.data.Catalog
import nl.lrvdlinden.weekdot.sync.SyncWorker

object CalendarsState {
    /** A webcal link opened from another app, shown in the subscribe dialog. */
    val pendingUrl = MutableStateFlow<String?>(null)
}

@Composable
fun CalendarsScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by App.repo.revision.collectAsState()
    val calendars = remember(revision) { App.repo.calendars() }
    var edit by remember { mutableStateOf<CalendarInfo?>(null) }
    var newCal by remember { mutableStateOf(false) }
    val pending by CalendarsState.pendingUrl.collectAsState()
    var subscribe by remember { mutableStateOf(false) }

    Page(t("Calendars"), onBack = { Nav.pop() }) {
        val groups = calendars.groupBy { if (it.feedUrl != null) t("Subscriptions added by Weekdot") else it.sourceTitle + if (!it.isWeekdot && it.accountName.contains("@")) " · " + it.accountName else "" }
        groups.forEach { (title, list) ->
            item {
                SectionHeader(title)
                Card {
                    list.forEachIndexed { i, cal ->
                        if (i > 0) Divider()
                        val visible = cal.id !in settings.hiddenCalendarIds
                        Row(
                            cal.title, leading = {
                                Box(
                                    Modifier.size(24.dp).clip(CircleShape).background(if (visible) Color(cal.color) else Color.Transparent)
                                        .border(2.dp, Color(cal.color), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) { if (visible) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                            },
                            subtitle = if (!cal.writable && cal.feedUrl == null) t("Read only") else settings.subscriptions.firstOrNull { it.calendarId == cal.id }?.let { s ->
                                s.lastError ?: if (s.lastRefresh > 0) t("Updated %@", Fmt.dateTime(nl.lrvdlinden.weekdot.core.Dates.local(s.lastRefresh))) else null
                            },
                            onClick = {
                                App.settings.update { s -> s.copy(hiddenCalendarIds = if (visible) s.hiddenCalendarIds + cal.id else s.hiddenCalendarIds - cal.id) }
                                App.repo.invalidate()
                            },
                            trailing = { TextButton({ edit = cal }) { Text(t("Edit"), color = c.accent) } },
                        )
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(18.dp))
            Card {
                Row(t("New Calendar"), titleColor = c.accent, onClick = { newCal = true })
                Divider()
                Row(t("Subscribe to Calendar"), titleColor = c.accent, onClick = { subscribe = true })
                Divider()
                Row(t("Discover Calendars"), titleColor = c.accent, chevron = true, onClick = { Nav.push(Screen.Discover) })
                Divider()
                Row(t("Add Account (Google, Outlook …)"), titleColor = c.accent, onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf("com.android.calendar"))) }
                })
                Divider()
                Row(t("Hidden Events"), chevron = true, value = settings.hidden.size.takeIf { it > 0 }?.toString(), onClick = { Nav.push(Screen.Hidden) })
            }
            SectionFooter(t("iCloud calendars: add them with the free app DAVx5 (CalDAV) and they appear here automatically."))
            Text(t("About DAVx5"), color = c.accent, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp, top = 4.dp).clickable { context.openUrl("https://www.davx5.com/tested-with/icloud") })
            if (settings.subscriptions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TextButton({ scope.launch { withContext(Dispatchers.IO) { settings.subscriptions.forEach { App.feeds.refresh(it) } }; Nav.show(t("Refresh Now")) } }) {
                    Text(t("Refresh Now"), color = c.accent)
                }
            }
        }
    }

    edit?.let { cal -> EditCalendarDialog(cal, settings) { edit = null } }
    if (newCal) NameColorDialog(t("New Calendar"), "", ColorX.palette[6], onDismiss = { newCal = false }) { name, color ->
        newCal = false
        scope.launch { withContext(Dispatchers.IO) { App.repo.createCalendar(name.ifBlank { t("New Calendar") }, color) }; App.repo.invalidate() }
    }
    if (subscribe || pending != null) SubscribeDialog(pending ?: "", "") { subscribe = false; CalendarsState.pendingUrl.value = null }
}

@Composable
fun SubscribeDialog(url: String, name: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf(url) }
    var title by remember { mutableStateOf(name) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone() },
        title = { Text(t("Calendar Subscription")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(link, { link = it }, label = { Text(t("URL")) }, placeholder = { Text(t("webcal:// or https:// …ics")) }, singleLine = true)
                OutlinedTextField(title, { title = it }, label = { Text(t("Name")) }, singleLine = true)
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                error?.let { Text(it, color = Color(0xFFFF3B30), fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && link.isNotBlank(), onClick = {
                busy = true; error = null
                scope.launch {
                    val n = title.ifBlank { link.substringAfter("://").substringBefore("/") }
                    val err = App.feeds.subscribe(link, n, ColorX.palette[(link.hashCode() and 0x7fffffff) % ColorX.palette.size])
                    busy = false
                    if (err == null) { App.repo.invalidate(); SyncWorker.soon(context); Nav.show(t("Subscribed")); onDone() } else error = err
                }
            }) { Text(t("Subscribe")) }
        },
        dismissButton = { TextButton(onDone, enabled = !busy) { Text(t("Cancel")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NameColorDialog(title: String, name: String, color: String, onDelete: (() -> Unit)? = null, nameEditable: Boolean = true, extra: (@Composable () -> Unit)? = null, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var n by remember { mutableStateOf(name) }
    var col by remember { mutableStateOf(color) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (nameEditable) OutlinedTextField(n, { n = it }, label = { Text(t("Calendar Name")) }, singleLine = true)
                Text(t("Calendar Color"), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ColorX.palette.forEach { hex ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color(ColorX.parse(hex))).clickable { col = hex },
                            contentAlignment = Alignment.Center,
                        ) { if (hex.equals(col, true)) Icon(Icons.Filled.Check, null, tint = Color.White) }
                    }
                }
                extra?.invoke()
                if (onDelete != null) TextButton(onDelete) { Text(t("Delete Calendar"), color = Color(0xFFFF3B30)) }
            }
        },
        confirmButton = { TextButton({ onSave(n.trim(), col) }) { Text(t("Save")) } },
        dismissButton = { TextButton(onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun EditCalendarDialog(cal: CalendarInfo, settings: AppSettings, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sub = settings.subscriptions.firstOrNull { it.calendarId == cal.id }
    NameColorDialog(
        title = t("Edit Calendar"), name = cal.title, color = cal.colorHex, nameEditable = cal.isWeekdot,
        extra = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Alerts"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = settings.alerts(cal.id, cal.isWeekdot), onCheckedChange = { setCalendarAlerts(cal.id, it) })
                }
                Text(t("Weekdot alerts you for the events in this calendar that have an alert."), fontSize = 12.sp)
            }
        },
        onDelete = if (cal.isWeekdot) ({
            onDone()
            scope.launch {
                withContext(Dispatchers.IO) { if (sub != null) App.feeds.unsubscribe(sub) else App.repo.deleteCalendar(cal.id) }
                App.repo.invalidate()
            }
        }) else null,
        onDismiss = onDone,
    ) { name, color ->
        onDone()
        scope.launch {
            withContext(Dispatchers.IO) {
                if (cal.isWeekdot) {
                    if (name.isNotBlank() && name != cal.title) App.repo.renameCalendar(cal.id, name)
                    App.repo.setCalendarColor(cal.id, color)
                    if (sub != null) App.settings.update { s -> s.copy(subscriptions = s.subscriptions.map { if (it.url == sub.url) it.copy(name = name.ifBlank { it.name }, colorHex = color) else it }) }
                } else {
                    // other apps' calendars: Weekdot only changes the colour it shows
                    App.settings.update { s -> s.copy(calendarColors = s.calendarColors + (cal.id.toString() to color)) }
                }
            }
            App.repo.invalidate()
        }
    }
}

// ---------------------------------------------------------------- discover

@Composable
fun DiscoverScreen(settings: AppSettings) {
    val c = LocalWeekdot.current
    var country by remember { mutableStateOf(java.util.Locale.getDefault().country.ifBlank { "NL" }.let { if (it in Catalog.countries()) it else "NL" }) }
    var pick by remember { mutableStateOf<Catalog.Feed?>(null) }
    val feeds = remember(country) { Catalog.feeds(country) }
    Page(t("Discover Calendars"), onBack = { Nav.pop() }) {
        item {
            Card {
                PickerRow(t("Country"), Catalog.countries(), country, { Catalog.flag(it) + "  " + Catalog.countryName(it) }) { country = it }
            }
        }
        Catalog.Category.entries.forEach { cat ->
            val list = feeds.filter { it.category == cat.name }
            if (list.isEmpty()) return@forEach
            item {
                SectionHeader(t(cat.titleKey))
                Card {
                    list.forEachIndexed { i, f ->
                        if (i > 0) Divider()
                        val subscribed = settings.subscriptions.any { it.url == App.feeds.normalize(f.url) }
                        Row(
                            f.name, subtitle = f.source, leading = { Dot(Color(cat.color), 12.dp) },
                            trailing = {
                                if (subscribed) Icon(Icons.Filled.Check, null, tint = Color(0xFF34C759))
                                else TextButton({ pick = f }) { Text(t("Subscribe"), color = c.accent) }
                            },
                        )
                    }
                }
                SectionFooter(t(cat.subtitleKey))
            }
        }
    }
    pick?.let { f -> SubscribeDialog(f.url, f.name) { pick = null } }
}

@Composable
fun HiddenScreen(settings: AppSettings) {
    Page(t("Hidden Events"), onBack = { Nav.pop() }) {
        if (settings.hidden.isEmpty()) item { SectionFooter(t("No events")) }
        items(settings.hidden, key = { it.key + it.start }) { h ->
            Card(Modifier.padding(vertical = 3.dp)) {
                Row(
                    h.title.ifBlank { t("New Event") },
                    subtitle = listOfNotNull(h.calendarTitle.ifBlank { null }, h.start?.let { Fmt.dateTime(nl.lrvdlinden.weekdot.core.Dates.local(it)) }).joinToString(" · "),
                    trailing = {
                        TextButton({ App.settings.update { s -> s.copy(hidden = s.hidden - h) }; App.repo.invalidate() }) { Text(t("Show"), color = LocalWeekdot.current.accent) }
                    },
                )
            }
        }
    }
}
