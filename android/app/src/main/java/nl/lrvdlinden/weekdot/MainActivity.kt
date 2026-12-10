package nl.lrvdlinden.weekdot

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.ui.Nav
import nl.lrvdlinden.weekdot.ui.Root
import nl.lrvdlinden.weekdot.ui.Screen
import nl.lrvdlinden.weekdot.ui.WeekdotTheme
import nl.lrvdlinden.weekdot.update.UpdateChecker
import nl.lrvdlinden.weekdot.widget.Widgets

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        App.init(this)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(0, 0), navigationBarStyle = SystemBarStyle.auto(0, 0))
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            val settings by App.settings.flow.collectAsState()
            WeekdotTheme(settings) {
                BackHandler(enabled = Nav.stack.isNotEmpty()) { Nav.pop() }
                Root(settings)
            }
        }
        lifecycleScope.launch { runCatching { App.weather.refresh() } }
        lifecycleScope.launch { runCatching { UpdateChecker.maybeCheck(this@MainActivity) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        App.repo.start()
        App.repo.invalidate()
        lifecycleScope.launch { runCatching { nl.lrvdlinden.weekdot.sync.NowNext.update(this@MainActivity) } }
    }

    override fun onStop() {
        super.onStop()
        Widgets.requestUpdate(this)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val data = intent.data
        when {
            data?.scheme == "weekdot" && data.host == "homey" -> {
                Nav.clear(); Nav.push(Screen.Settings); Nav.push(Screen.Homey)
                lifecycleScope.launch { App.homey.handleCallback(data) }
            }
            data?.scheme == "webcal" -> {
                Nav.clear(); Nav.push(Screen.Calendars)
                nl.lrvdlinden.weekdot.ui.CalendarsState.pendingUrl.value = data.toString()
            }
            // 1.1.0: launcher shortcuts, Quick Settings tiles and the "+" in the widget
            intent.action == nl.lrvdlinden.weekdot.sync.Shortcuts.ACTION_NEW -> {
                Nav.clear(); Nav.push(Screen.Editor(start = nl.lrvdlinden.weekdot.ui.defaultStart(Dates.today())))
            }
            intent.action == nl.lrvdlinden.weekdot.sync.Shortcuts.ACTION_TODAY -> {
                Nav.clear(); Nav.anchor.value = Dates.today()
            }
            intent.action == "open-event" -> {
                val id = intent.getLongExtra("eventId", -1); val begin = intent.getLongExtra("begin", 0)
                if (id > 0 && App.repo.hasPermission()) {
                    val day = Dates.local(begin).toLocalDate()
                    Nav.anchor.value = day
                    App.repo.events(day.minusDays(1), day.plusDays(2)).firstOrNull { it.eventId == id && it.start == begin }
                        ?.let { Nav.clear(); Nav.push(Screen.Detail(it)) }
                }
            }
        }
    }

    companion object {
        val calendarPermissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        val notificationPermission: String? = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
    }
}

