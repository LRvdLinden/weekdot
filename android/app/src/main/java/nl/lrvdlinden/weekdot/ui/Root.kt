package nl.lrvdlinden.weekdot.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.MainActivity
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.sync.SyncWorker

@Composable
fun Root(settings: AppSettings) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    var permissionTick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionTick++
        App.repo.start(); App.repo.invalidate()
        SyncWorker.soon(context)
    }
    val hasCalendar = remember(permissionTick, settings.onboardingDone) { App.repo.hasPermission() }

    Box(Modifier.fillMaxSize().background(c.background)) {
        when {
            !settings.onboardingDone -> Onboarding {
                App.settings.update { it.copy(onboardingDone = true) }
                launcher.launch(MainActivity.calendarPermissions + listOfNotNull(MainActivity.notificationPermission))
            }
            !hasCalendar -> NoAccess(
                onAsk = { launcher.launch(MainActivity.calendarPermissions + listOfNotNull(MainActivity.notificationPermission)) },
                onSettings = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                },
            )
            else -> {
                MainScreen(settings)
                val top = Nav.stack.lastOrNull()
                AnimatedContent(
                    targetState = top,
                    transitionSpec = {
                        if (targetState != null && (initialState == null || Nav.stack.size > 0 && targetState == Nav.stack.last()))
                            (slideInHorizontally(tween(220)) { it / 3 } + fadeIn(tween(220))) togetherWith fadeOut(tween(150))
                        else fadeIn(tween(150)) togetherWith (slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(200)))
                    },
                    label = "screens",
                ) { s ->
                    if (s != null) Box(Modifier.fillMaxSize().background(c.background)) { ScreenHost(s, settings) }
                }
            }
        }
        val toast by Nav.toast
        toast?.let { msg ->
            LaunchedEffect(msg) { delay(2200); Nav.toast.value = null }
            Snackbar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).padding(bottom = 70.dp)) { Text(msg) }
        }
    }
}

@Composable
private fun ScreenHost(s: Screen, settings: AppSettings) {
    when (s) {
        is Screen.Detail -> EventDetailScreen(s.event, settings)
        is Screen.Editor -> EditorScreen(s, settings)
        Screen.Calendars -> CalendarsScreen(settings)
        Screen.Discover -> DiscoverScreen(settings)
        Screen.Settings -> SettingsScreen(settings)
        Screen.Homey -> HomeyScreen(settings)
        Screen.Rules -> RulesScreen(settings)
        Screen.Templates -> TemplatesScreen(settings)
        Screen.Alerts -> AlertsScreen(settings)
        Screen.Alarms -> AlarmsScreen(settings)
        Screen.Hidden -> HiddenScreen(settings)
        Screen.Attachments -> AttachmentsStorageScreen()
        Screen.AppIcon -> AppIconScreen()
        Screen.About -> AboutScreen()
        Screen.Search -> SearchScreen(settings)
        Screen.QuickAdd -> QuickAddScreen(settings)
        Screen.Insights -> InsightsScreen(settings)
    }
}

@Composable
private fun Onboarding(onContinue: () -> Unit) {
    val c = LocalWeekdot.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(132.dp).clip(RoundedCornerShape(30.dp)))
        Spacer(Modifier.height(16.dp))
        Text(t("Welcome to Weekdot"), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(t("Your week at a glance"), fontSize = 17.sp, color = c.secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(34.dp))
        Feature(Icons.Filled.ViewWeek, t("Day, week, month and year views"), t("Seven days at a glance."))
        Feature(Icons.Filled.CalendarMonth, t("Holidays & Smart Calendars"), t("Formula 1, leagues and football clubs"))
        Feature(Icons.Filled.Notifications, t("Alerts"), t("Alerts for your events, with a Join button for video calls."))
        Feature(Icons.Filled.Home, t("Homey"), t("Your next events in Homey widgets and Flows."))
        Spacer(Modifier.height(30.dp))
        Button(onContinue, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = c.accent)) {
            Text(t("Continue"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        Text(t("Weekdot uses the calendars on your phone (Google, Exchange, Samsung, CalDAV). Your events stay on your device."), fontSize = 13.sp, color = c.secondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    val c = LocalWeekdot.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = 16.sp)
            Text(text, color = c.secondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun NoAccess(onAsk: () -> Unit, onSettings: () -> Unit) {
    val c = LocalWeekdot.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.CalendarMonth, null, tint = c.accent, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text(t("Allow Calendar Access in Settings"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(t("Weekdot needs access to your calendars to show and add events."), color = c.secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onAsk, colors = ButtonDefaults.buttonColors(containerColor = c.accent)) { Text(t("Continue")) }
        TextButton(onSettings) { Text(t("Open Settings"), color = c.accent) }
    }
}

