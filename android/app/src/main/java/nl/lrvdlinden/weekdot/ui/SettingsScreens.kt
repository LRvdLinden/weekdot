package nl.lrvdlinden.weekdot.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.BuildConfig
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Appearance
import nl.lrvdlinden.weekdot.core.ColorX
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EmojiRule
import nl.lrvdlinden.weekdot.core.EventStyle
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.TemperatureUnit
import nl.lrvdlinden.weekdot.core.TimeFormat
import nl.lrvdlinden.weekdot.core.ViewMode
import nl.lrvdlinden.weekdot.core.WeekGridOrder
import nl.lrvdlinden.weekdot.core.WeekLayout
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.data.HomeyService
import nl.lrvdlinden.weekdot.update.UpdateChecker
import nl.lrvdlinden.weekdot.widget.Widgets

private fun set(change: (AppSettings) -> AppSettings) { App.settings.update(change); App.repo.invalidate() }

@Composable
fun SettingsScreen(s: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val alarmOptions = listOf(-1, 0, 5, 10, 15, 30, 60, 120, 1440)
    var city by remember { mutableStateOf(s.weatherCity) }

    Page(t("Settings"), onBack = { Nav.pop(); Widgets.requestUpdate(context) }) {
        item {
            SectionHeader(t("Views"))
            Card {
                PickerRow(t("Start View"), ViewMode.entries, s.defaultView, { t(it.titleKey) }) { v -> set { it.copy(defaultView = v, lastView = v) } }
                Divider()
                PickerRow(t("Week Layout"), WeekLayout.entries, s.weekLayout, { t(it.titleKey) }) { v -> set { it.copy(weekLayout = v) } }
                if (s.weekLayout == WeekLayout.GRID) {
                    PickerRow(t("Day Order"), WeekGridOrder.entries, s.weekGridOrder, { t(it.titleKey) }) { v -> set { it.copy(weekGridOrder = v) } }
                }
                Divider()
                PickerRow(t("Week Starts On"), listOf(0, 2, 7, 1), s.firstWeekday, {
                    when (it) { 0 -> t("Automatic"); 1 -> Fmt.weekdayLong(java.time.LocalDate.of(2024, 1, 7)); 2 -> Fmt.weekdayLong(java.time.LocalDate.of(2024, 1, 1)); else -> Fmt.weekdayLong(java.time.LocalDate.of(2024, 1, 6)) }
                }) { v -> set { it.copy(firstWeekday = v) } }
                Divider()
                PickerRow(t("Days in Week View"), listOf(5, 6, 7), s.weekDayCount, { it.toString() }) { v -> set { it.copy(weekDayCount = v) } }
                Divider()
                PickerRow(t("Days in Multiple Days View"), (2..6).toList(), s.multiDayCount, { it.toString() }) { v -> set { it.copy(multiDayCount = v) } }
                Divider()
                PickerRow(t("Weeks in Multiple Weeks View"), (2..6).toList(), s.multiWeekCount, { it.toString() }) { v -> set { it.copy(multiWeekCount = v) } }
                Divider()
                PickerRow(t("Hour Height"), listOf(40, 52, 64, 80, 100), s.hourHeight, { it.toString() }) { v -> set { it.copy(hourHeight = v) } }
                Divider()
                PickerRow(t("Scroll to"), (0..12).toList(), s.dayStartHour, { Fmt.hourLabel(it) }) { v -> set { it.copy(dayStartHour = v) } }
                Divider()
                ToggleRow(t("Week Numbers"), s.showWeekNumbers) { v -> set { it.copy(showWeekNumbers = v) } }
                Divider()
                Row(t("App Icon"), value = t(AppIcons.current(context).titleKey), chevron = true, onClick = { Nav.push(Screen.AppIcon) })
                Divider()
                // 1.1.5 (121): second hour column in the time grid (off by default)
                ToggleRow(t("Second Time Zone"), s.secondTimeZone != null) { v ->
                    set { it.copy(secondTimeZone = if (v) (if (java.time.ZoneId.systemDefault().id == "America/New_York") "Europe/London" else "America/New_York") else null) }
                }
                if (s.secondTimeZone != null) {
                    Divider()
                    val zones = (SECOND_ZONES + listOfNotNull(s.secondTimeZone)).distinct()
                    PickerRow(t("Time Zone"), zones, s.secondTimeZone, { zoneName(it) }) { v -> set { it.copy(secondTimeZone = v, secondTimeZoneLabel = "") } }
                    Divider()
                    Field(s.secondTimeZoneLabel, t("Short Name") + " (" + s.secondZoneLabel + ")") { v -> set { it.copy(secondTimeZoneLabel = v.take(5)) } }
                }
                Divider()
                ToggleRow(t("Quarter Starts This Week"), s.quarterFromThisWeek) { v -> set { it.copy(quarterFromThisWeek = v) } }
                Divider()
                ToggleRow(t("Shade Weekends"), s.shadeWeekends) { v -> set { it.copy(shadeWeekends = v) } }
                Divider()
                ToggleRow(t("Highlight Today"), s.highlightToday) { v -> set { it.copy(highlightToday = v) } }
                Divider()
                ToggleRow(t("Half-Hour Lines"), s.halfHourLines) { v -> set { it.copy(halfHourLines = v) } }
                Divider()
                ToggleRow(t("Time Line Across All Days"), s.nowLineAllDays) { v -> set { it.copy(nowLineAllDays = v) } }
                Divider()
                ToggleRow(t("Show Declined Events"), s.showDeclined) { v -> set { it.copy(showDeclined = v) } }
                Divider()
                ToggleRow(t("Busy Days in Year View"), s.showYearHeatmap) { v -> set { it.copy(showYearHeatmap = v) } }
            }
        }
        item {
            SectionHeader(t("Look"))
            Card {
                PickerRow(t("Appearance"), Appearance.entries, s.appearance, { t(it.titleKey) }) { v -> set { it.copy(appearance = v) } }
                Divider()
                PickerRow(t("Event Style"), EventStyle.entries, s.eventStyle, { t(it.titleKey) }) { v -> set { it.copy(eventStyle = v) } }
                Divider()
                PickerRow(t("Accent Color"), listOf<String?>(null) + ColorX.palette.drop(1), s.accentHex, { it?.let { h -> "●  $h" } ?: t("Use Weekdot Red") }) { v -> set { it.copy(accentHex = v) } }
                Divider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(t("Text Size") + "  " + "${(s.textScale * 100).toInt()}%", color = c.text, fontSize = 16.sp)
                    Slider(s.textScale, { v -> App.settings.update { it.copy(textScale = (v * 20).toInt() / 20f) } }, valueRange = 0.8f..1.4f, steps = 11)
                }
            }
        }
        item {
            SectionHeader(t("Time Format"))
            Card {
                PickerRow(t("Time Format"), TimeFormat.entries, s.timeFormat, { t(it.titleKey) }) { v -> set { it.copy(timeFormat = v) }; Widgets.requestUpdate(context) }
            }
        }
        item {
            SectionHeader(t("Events"))
            Card {
                val cals = App.repo.writableCalendars()
                PickerRow(t("Default Calendar"), listOf<Long?>(null) + cals.map { it.id }, s.defaultCalendarId, { id -> id?.let { i -> cals.firstOrNull { it.id == i }?.title } ?: t("Automatic") }) { v -> set { it.copy(defaultCalendarId = v) } }
                Divider()
                PickerRow(t("Default Duration"), listOf(15, 30, 45, 60, 90, 120), s.defaultDurationMinutes, { Fmt.duration(it) }) { v -> set { it.copy(defaultDurationMinutes = v) } }
                Divider()
                PickerRow(t("Default Alert"), alarmOptions, s.defaultAlarmMinutes, { if (it < 0) t("None") else alarmLabel(it) }) { v -> set { it.copy(defaultAlarmMinutes = v) } }
                Divider()
                PickerRow(t("Default Alert for All-Day Events"), listOf<Int?>(null, 0, 1440 - 9 * 60, 2880 - 9 * 60), s.defaultAllDayAlarmMinutes, { if (it == null) t("None") else alarmLabel(it) }) { v -> set { it.copy(defaultAllDayAlarmMinutes = v) } }
                Divider()
                ToggleRow(t("Suggest From Earlier Events"), s.autofillFromHistory) { v -> set { it.copy(autofillFromHistory = v) } }
                Divider()
                ToggleRow(t("Warn About Overlapping Events"), s.conflictWarning) { v -> set { it.copy(conflictWarning = v) } }
                Divider()
                Row(t("Colour & Emoji Rules"), value = s.rules.size.takeIf { it > 0 }?.toString(), chevron = true, onClick = { Nav.push(Screen.Rules) })
                Divider()
                Row(t("Templates"), value = s.templates.size.takeIf { it > 0 }?.toString(), chevron = true, onClick = { Nav.push(Screen.Templates) })
                Divider()
                Row(t("Hidden Events"), value = s.hidden.size.takeIf { it > 0 }?.toString(), chevron = true, onClick = { Nav.push(Screen.Hidden) })
                Divider()
                Row(t("Attachments"), chevron = true, onClick = { Nav.push(Screen.Attachments) })
            }
        }
        item {
            SectionHeader(t("Notifications"))
            Card {
                Row(t("Weekdot Alerts"), value = alertSummary(s), chevron = true, onClick = { Nav.push(Screen.Alerts) })
                Divider()
                Row(t("Alarms"), value = if (s.alarmCalendarIds.isEmpty()) t("Off") else t("%@ calendars", s.alarmCalendarIds.size.toString()), chevron = true, onClick = { Nav.push(Screen.Alarms) })
                Divider()
                Row(t("Notifications"), chevron = true, onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                })
                Divider()
                // 1.1.0: Android's Live Activity: an ongoing notification with a countdown
                ToggleRow(t("Now & Next"), s.nowNotification, t("Your current or next event with a countdown, from an hour before it starts.")) { v ->
                    set { it.copy(nowNotification = v) }
                    nl.lrvdlinden.weekdot.sync.NowNext.update(context)
                }
                Divider()
                ToggleRow(t("Daily Overview"), s.dailyOverview, t("Every morning a quiet notification with what's planned for your day.")) { v ->
                    set { it.copy(dailyOverview = v) }
                    nl.lrvdlinden.weekdot.sync.DailyOverview.schedule(context)
                }
                if (s.dailyOverview) {
                    Divider()
                    val h = s.dailyOverviewMinutes / 60; val m = s.dailyOverviewMinutes % 60
                    Row(t("Time"), value = Fmt.time(java.time.LocalTime.of(h, m)), chevron = true, onClick = {
                        android.app.TimePickerDialog(context, { _, hh, mm ->
                            set { it.copy(dailyOverviewMinutes = hh * 60 + mm) }
                            nl.lrvdlinden.weekdot.sync.DailyOverview.schedule(context)
                        }, h, m, android.text.format.DateFormat.is24HourFormat(context)).show()
                    })
                }
            }
        }
        item {
            SectionHeader(t("Weather"))
            Card {
                ToggleRow(t("Weather in Week View"), s.showWeather) { v -> set { it.copy(showWeather = v) } }
                if (s.showWeather) {
                    Divider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Field(city, t("Town or city (optional)")) { city = it } }
                        if (city != s.weatherCity) TextButton({ set { it.copy(weatherCity = city.trim()) }; scope.launch { App.weather.refresh(force = true) } }) { Text(t("Save"), color = c.accent) }
                    }
                    Divider()
                    PickerRow(t("Unit"), TemperatureUnit.entries, s.temperatureUnit, { t(it.titleKey) }) { v -> set { it.copy(temperatureUnit = v) } }
                }
            }
            SectionFooter(t("Without a town, Weekdot uses your approximate location."))
            Text(t("Weather data by Open-Meteo.com (CC BY 4.0)"), color = c.accent, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 4.dp).clickable { context.openUrl("https://open-meteo.com/") })
        }
        item {
            SectionHeader(t("Smart Home"))
            Card { Row(t("Homey"), value = App.homey.selected.collectAsState().value?.name ?: t("Off"), chevron = true, onClick = { Nav.push(Screen.Homey) }) }
        }
        item {
            SectionHeader(t("Language"))
            Card {
                Row(t("Change App Language"), chevron = true, onClick = {
                    val i = if (Build.VERSION.SDK_INT >= 33) Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:" + context.packageName))
                    else Intent(Settings.ACTION_LOCALE_SETTINGS)
                    runCatching { context.startActivity(i) }
                })
            }
        }
        item { UpdatesSection() }
        item {
            SectionHeader(t("About Weekdot"))
            Card {
                Row(t("About Weekdot"), chevron = true, onClick = { Nav.push(Screen.About) })
                Divider()
                Row(t("Help & Support"), chevron = true, onClick = { context.openUrl(App.SUPPORT) })
                Divider()
                Row(t("Privacy"), chevron = true, onClick = { context.openUrl(App.PRIVACY) })
            }
        }
        item { Spacer(Modifier.height(18.dp)); MoreAppsCard() }
        item {
            Text("Weekdot ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = c.tertiary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(top = 20.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun UpdatesSection() {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by UpdateChecker.latest.collectAsState()
    val checking by UpdateChecker.checking.collectAsState()
    var checked by remember { mutableStateOf(false) }
    SectionHeader(t("Updates"))
    Card {
        Row(t("Version"), value = "${UpdateChecker.currentName} (${UpdateChecker.currentCode})")
        Divider()
        if (UpdateChecker.isNewer(latest)) {
            val r = latest!!
            val required = UpdateChecker.isRequired(r)
            Row(t("Download %@ (build %lld)", r.versionName, r.versionCode), titleColor = c.accent,
                subtitle = if (required) (r.urgentText ?: t("This version of Weekdot will stop working soon. Please update to %@.", r.versionName)) else r.note,
                onClick = { context.openUrl(r.url) })
        } else {
            Row(
                if (checking) t("Checking…") else if (checked) t("Weekdot is up to date") else t("Check for Updates"),
                titleColor = c.accent,
                onClick = { scope.launch { UpdateChecker.check(context, notify = false); checked = true } },
                trailing = { if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) },
            )
        }
    }
    SectionFooter(t("You get a notification with a download link when a new version is ready."))
}

/** "More apps by the developer" (Léon's standard card), without showing the address. */
@Composable
fun MoreAppsCard() {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    Card {
        Row(Modifier.fillMaxWidth().clickable { context.openUrl(App.DEVELOPER) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(11.dp)).background(c.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Apps, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t("More Apps by the Developer"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = 16.sp)
                Text(t("Discover"), color = c.secondary, fontSize = 13.sp)
            }
            Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text(t("Visit"), color = c.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    Page(t("About Weekdot"), onBack = { Nav.pop() }) {
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(110.dp).clip(RoundedCornerShape(26.dp)))
                Text("Weekdot", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(t("Version") + " ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = c.secondary)
            }
            Card {
                Row(t("Website"), chevron = true, onClick = { context.openUrl(App.WEBSITE) })
                Divider()
                Row(t("Help & Support"), chevron = true, onClick = { context.openUrl(App.SUPPORT) })
                Divider()
                Row(t("Privacy"), chevron = true, onClick = { context.openUrl(App.PRIVACY) })
                Divider()
                Row(t("Legal attribution"), subtitle = t("Weather data by Open-Meteo.com (CC BY 4.0)"), chevron = true, onClick = { context.openUrl("https://open-meteo.com/") })
            }
            Spacer(Modifier.height(18.dp))
            MoreAppsCard()
            Text("© ${java.time.Year.now()} Léon van der Linden", color = c.tertiary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(top = 20.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- alerts per calendar

/** Turns the old all-or-nothing switch (off) into per-calendar choices before changing one. */
private fun AppSettings.migrated(): AppSettings =
    if (alertsForAllCalendars) this
    else copy(alertsForAllCalendars = true, mutedAlertCalendarIds = mutedAlertCalendarIds + App.repo.calendars().filter { !it.isWeekdot }.map { it.id })

fun setCalendarAlerts(id: Long, on: Boolean) = App.settings.update { s ->
    val m = s.migrated()
    m.copy(mutedAlertCalendarIds = if (on) m.mutedAlertCalendarIds - id else m.mutedAlertCalendarIds + id)
}

fun alertSummary(s: AppSettings): String {
    val all = App.repo.calendars()
    val on = all.count { s.alerts(it.id, it.isWeekdot) }
    return if (on == all.size) t("All Calendars") else t("%lld of %lld calendars", on, all.size)
}

@Composable
fun AlertsScreen(s: AppSettings) {
    val c = LocalWeekdot.current
    val calendars = remember { App.repo.calendars() }
    Page(t("Weekdot Alerts"), onBack = { Nav.pop() }) {
        item {
            Card {
                Row(t("Turn All On"), titleColor = c.accent, onClick = { App.settings.update { it.migrated().copy(mutedAlertCalendarIds = emptySet()) } })
                Divider()
                Row(t("Turn All Off"), titleColor = c.accent, onClick = { App.settings.update { it.migrated().copy(mutedAlertCalendarIds = calendars.map { x -> x.id }.toSet()) } })
            }
            SectionFooter(t("Choose which calendars Weekdot alerts you for. New calendars are on automatically. The Calendar app may also alert for iCloud, Google and Exchange events."))
        }
        calendars.groupBy { it.sourceTitle }.forEach { (source, list) ->
            item {
                SectionHeader(source)
                Card {
                    list.forEachIndexed { i, cal ->
                        if (i > 0) Divider()
                        Row(cal.title, leading = { Dot(Color(cal.color)) }, onClick = { setCalendarAlerts(cal.id, !s.alerts(cal.id, cal.isWeekdot)) }) {
                            androidx.compose.material3.Switch(
                                checked = s.alerts(cal.id, cal.isWeekdot), onCheckedChange = { setCalendarAlerts(cal.id, it) },
                                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 1.1.5 (121): calendars whose events ring as an alarm. */
@Composable
fun AlarmsScreen(s: AppSettings) {
    val context = LocalContext.current
    val calendars = remember { App.repo.calendars() }
    fun setCal(id: Long, on: Boolean) {
        App.settings.update { it.copy(alarmCalendarIds = if (on) it.alarmCalendarIds + id else it.alarmCalendarIds - id) }
        nl.lrvdlinden.weekdot.sync.EventAlarms.schedule(context)
    }
    Page(t("Alarms"), onBack = { Nav.pop() }) {
        item {
            SectionFooter(t("Events in these calendars ring as an alarm at their alert time (or at the start), also in Silent mode and Focus, until you stop it. You can also turn this on for a single event."))
        }
        calendars.groupBy { it.sourceTitle }.forEach { (source, list) ->
            item {
                SectionHeader(source)
                Card {
                    list.forEachIndexed { i, cal ->
                        if (i > 0) Divider()
                        val on = cal.id in s.alarmCalendarIds
                        Row(cal.title, leading = { Dot(Color(cal.color)) }, onClick = { setCal(cal.id, !on) }) {
                            androidx.compose.material3.Switch(
                                checked = on, onCheckedChange = { setCal(cal.id, it) },
                                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent),
                            )
                        }
                    }
                }
            }
        }
        if (s.alarmEventIds.isNotEmpty()) item {
            Spacer(Modifier.height(16.dp))
            Card {
                Row(t("Turn Off for Single Events"), titleColor = Color(0xFFFF3B30), onClick = {
                    App.settings.update { it.copy(alarmEventIds = emptySet()) }
                    nl.lrvdlinden.weekdot.sync.EventAlarms.schedule(context)
                })
            }
        }
    }
}

/** Common zones for the second hour column. */
val SECOND_ZONES = listOf(
    "Europe/London", "Europe/Amsterdam", "Europe/Lisbon", "Europe/Helsinki", "Europe/Istanbul", "Europe/Moscow",
    "America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles", "America/Anchorage", "Pacific/Honolulu",
    "America/Toronto", "America/Mexico_City", "America/Sao_Paulo", "America/Argentina/Buenos_Aires",
    "Africa/Lagos", "Africa/Johannesburg", "Africa/Cairo", "Asia/Dubai", "Asia/Kolkata", "Asia/Bangkok", "Asia/Jakarta",
    "Asia/Singapore", "Asia/Hong_Kong", "Asia/Shanghai", "Asia/Tokyo", "Asia/Seoul", "Australia/Perth", "Australia/Sydney",
    "Pacific/Auckland", "UTC",
)

fun zoneName(id: String): String = runCatching {
    val z = java.time.ZoneId.of(id)
    val city = id.substringAfterLast('/').replace('_', ' ')
    val off = z.rules.getOffset(java.time.Instant.now()).id.let { if (it == "Z") "+00:00" else it }
    "$city (UTC$off)"
}.getOrDefault(id)

// ---------------------------------------------------------------- Homey

@Composable
fun HomeyScreen(s: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val h = App.homey
    val signedIn by h.signedIn.collectAsState()
    val selected by h.selected.collectAsState()
    val homeys by h.homeys.collectAsState()
    val installed by h.appInstalled.collectAsState()
    val error by h.error.collectAsState()
    val busy by h.busy.collectAsState()
    val lastSync by h.lastSync.collectAsState()
    val lastCount by h.lastCount.collectAsState()
    val steps by h.steps.collectAsState()
    var showSteps by remember { mutableStateOf(false) }
    LaunchedEffect(signedIn) {
        if (signedIn) runCatching { h.loadHomeys(); if (h.isLinked) h.checkApp() }
        nl.lrvdlinden.weekdot.sync.SyncWorker.schedule(context)   // 15 minutes once linked
    }

    Page(t("Homey"), onBack = { Nav.pop() }) {
        item {
            Card {
                Row(t("Weekdot for Homey"), subtitle = t("Your next events in Homey widgets and Flows."))
            }
            if (!signedIn) {
                Spacer(Modifier.height(14.dp))
                Card { Row(t("Sign In with Homey"), titleColor = c.accent, onClick = { context.openUrl(h.authorizeUrl()) }) }
            }
            error?.let { Text(it, color = Color(0xFFFF3B30), fontSize = 13.sp, modifier = Modifier.padding(14.dp)) }
        }
        if (signedIn) {
            item {
                SectionHeader(t("Your Homey"))
                Card {
                    if (homeys.isEmpty()) Row(t("Choose your Homey first."))
                    homeys.forEachIndexed { i, x ->
                        if (i > 0) Divider()
                        Row(x.name, subtitle = x.platform, value = if (x.id == selected?.id) "✓" else null, onClick = { scope.launch { h.choose(x) } })
                    }
                }
            }
            if (selected != null) item {
                SectionHeader(t("Sync"))
                Card {
                    when (installed) {
                        false -> Row(t("Install Weekdot on Homey"), titleColor = c.accent, onClick = { context.openUrl(HomeyService.APP_STORE) })
                        true -> Row(t("Linked"), value = "✓")
                        null -> Row(t("Homey"), trailing = { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) })
                    }
                    Divider()
                    Row(t("Last Update"), value = if (lastSync > 0) Fmt.dateTime(Dates.local(lastSync)) else "-")
                    Divider()
                    Row(t("Events Sent"), value = lastCount.toString())
                    Divider()
                    Row(if (busy) t("Importing and syncing events…") else t("Update Now"), titleColor = c.accent, onClick = { scope.launch { if (installed != true) h.checkApp(); h.sync(force = true) } })
                    if (steps.isNotEmpty()) {
                        Divider()
                        Row(t("Details"), chevron = true, onClick = { showSteps = !showSteps })
                        if (showSteps) Text(steps.joinToString("\n"), color = c.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
                SectionHeader(t("Calendars Sent to Homey"))
                Card {
                    PickerRow(t("Months"), listOf(1, 2, 3), s.homeyMonths, { t("%lld months", it) }) { v -> App.settings.update { it.copy(homeyMonths = v) }; h.forceNext() }
                    Divider()
                    // 1.1.2 (115): past events stay on Homey's dashboard (grey) for this many days
                    PickerRow(t("History on Homey"), listOf(0, 7, 14, 30), s.homeyHistory, { if (it == 0) t("Off") else t("%lld days", it) }) { v -> App.settings.update { it.copy(homeyHistory = v) }; h.forceNext() }
                    Divider()
                    ToggleRow(t("Hide Details"), s.homeyHideDetails) { v -> App.settings.update { it.copy(homeyHideDetails = v) }; h.forceNext() }
                    App.repo.calendars().filter { it.id !in s.hiddenCalendarIds }.forEach { cal ->
                        Divider()
                        ToggleRow(cal.title, cal.id !in s.homeyExcluded, subtitle = cal.sourceTitle) { on ->
                            App.settings.update { it.copy(homeyExcluded = if (on) it.homeyExcluded - cal.id else it.homeyExcluded + cal.id) }; h.forceNext()
                        }
                    }
                }
                SectionFooter(t("Past events stay on Homey's dashboard, grey, for this many days. Older ones are removed automatically."))
                SectionFooter(t("The Weekdot app on Homey links to one phone at a time. If your iPhone is already linked, unlink it in the Homey app first."))
                // 1.1.1: "Update Homey" with one tap from the home screen
                SectionHeader(t("Update Homey"))
                Card {
                    Row(t("Add to Home Screen"), titleColor = c.accent, onClick = {
                        if (!nl.lrvdlinden.weekdot.sync.HomeyUpdateActivity.pin(context))
                            android.widget.Toast.makeText(context, t("Your launcher can't add shortcuts. Long-press the Weekdot icon and drag Update Homey to your home screen."), android.widget.Toast.LENGTH_LONG).show()
                    })
                }
                SectionFooter(t("Weekdot updates Homey about every 15 minutes in the background, when Android allows it. With Update Homey on your home screen you update it with one tap, without opening Weekdot."))
            }
            item {
                Spacer(Modifier.height(18.dp))
                Card { Row(t("Sign Out of Homey"), titleColor = Color(0xFFFF3B30), onClick = { h.signOut() }) }
            }
        }
    }
}

// ---------------------------------------------------------------- rules and templates

@Composable
fun RulesScreen(s: AppSettings) {
    val c = LocalWeekdot.current
    var edit by remember { mutableStateOf<EmojiRule?>(null) }
    Page(t("Colour & Emoji Rules"), onBack = { Nav.pop() }, actions = { TextButton({ edit = EmojiRule(keyword = "") }) { Text(t("Add"), color = c.accent) } }) {
        item { SectionFooter(t("Colours and emoji for your events")) ; Spacer(Modifier.height(8.dp)) }
        items(s.rules, key = { it.id }) { r ->
            Card(Modifier.padding(vertical = 3.dp)) {
                Row(
                    (r.emoji?.let { "$it  " } ?: "") + r.keyword, leading = { Dot(Color(ColorX.parse(r.colorHex, 0xFF8E8E93.toInt()))) },
                    onClick = { edit = r },
                    trailing = { IconButton({ set { it.copy(rules = it.rules - r) } }) { Icon(Icons.Filled.Delete, t("Delete"), tint = c.secondary) } },
                )
            }
        }
    }
    edit?.let { r ->
        var kw by remember(r) { mutableStateOf(r.keyword) }
        var emoji by remember(r) { mutableStateOf(r.emoji ?: "") }
        var color by remember(r) { mutableStateOf(r.colorHex) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(t("Rule")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(kw, { kw = it }, label = { Text(t("Word in the title")) }, singleLine = true)
                    OutlinedTextField(emoji, { emoji = it.take(8) }, label = { Text(t("Emoji")) }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (listOf<String?>(null) + ColorX.palette).forEach { hex ->
                            Box(
                                Modifier.size(22.dp).clip(RoundedCornerShape(50)).background(hex?.let { Color(ColorX.parse(it)) } ?: c.cardAlt)
                                    .clickable { color = hex },
                                contentAlignment = Alignment.Center,
                            ) { if (hex == color) Text("✓", color = Color.White, fontSize = 12.sp) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    val n = r.copy(keyword = kw.trim(), emoji = emoji.trim().ifBlank { null }, colorHex = color)
                    if (n.keyword.isNotBlank()) set { st -> st.copy(rules = if (st.rules.any { it.id == r.id }) st.rules.map { if (it.id == r.id) n else it } else st.rules + n) }
                    edit = null
                }) { Text(t("Save")) }
            },
            dismissButton = { TextButton({ edit = null }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
fun TemplatesScreen(s: AppSettings) {
    val c = LocalWeekdot.current
    Page(t("Templates"), onBack = { Nav.pop() }) {
        if (s.templates.isEmpty()) item { SectionFooter(t("Templates, copy & paste and drag & drop")) }
        items(s.templates, key = { it.id }) { tpl ->
            Card(Modifier.padding(vertical = 3.dp)) {
                Row(
                    tpl.name, subtitle = listOfNotNull(tpl.title.takeIf { it != tpl.name }, if (tpl.isAllDay) t("All-day") else Fmt.duration(tpl.durationMinutes)).joinToString(" · "),
                    onClick = {
                        Nav.pop(); Nav.pop()
                        Nav.push(Screen.Editor(start = defaultStart(Nav.anchor.value), title = tpl.title))
                    },
                    trailing = { IconButton({ App.settings.update { it.copy(templates = it.templates - tpl) } }) { Icon(Icons.Filled.Delete, t("Delete"), tint = c.secondary) } },
                )
            }
        }
    }
}

