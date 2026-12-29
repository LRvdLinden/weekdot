package nl.lrvdlinden.weekdot

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.SettingsStore
import nl.lrvdlinden.weekdot.data.CalendarRepo
import nl.lrvdlinden.weekdot.data.FeedManager
import nl.lrvdlinden.weekdot.data.HomeyService
import nl.lrvdlinden.weekdot.data.WeatherService
import nl.lrvdlinden.weekdot.sync.SyncWorker

/** The app's shared objects (one of each), reachable from screens, widgets, receivers and workers. */
object App {
    lateinit var context: Context
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var repo: CalendarRepo
        private set
    lateinit var feeds: FeedManager
        private set
    lateinit var weather: WeatherService
        private set
    lateinit var homey: HomeyService
        private set
    @Volatile private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        val c = context.applicationContext
        this.context = c
        L.init(c)
        settings = SettingsStore(c)
        repo = CalendarRepo(c, settings)
        feeds = FeedManager(repo, settings)
        weather = WeatherService(c, settings)
        homey = HomeyService(c, repo, settings)
        ready = true
        repo.start()
    }

    const val WEBSITE = "https://weekdot.com/"
    const val SUPPORT = "https://weekdot.com/support/"
    const val PRIVACY = "https://weekdot.com/privacy/"
    const val DEVELOPER = "https://lrvdlinden.app"
    const val CHANNEL_ALERTS = "alerts"
}

class WeekdotApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        App.init(this)
        createChannels()
        SyncWorker.schedule(this)
        nl.lrvdlinden.weekdot.sync.DailyOverview.schedule(this)
        nl.lrvdlinden.weekdot.sync.NewYear.schedule(this)
        nl.lrvdlinden.weekdot.sync.EventAlarms.schedule(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        L.refresh(this, newConfig)
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(App.CHANNEL_ALERTS, getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH)
        ch.description = getString(R.string.channel_alerts_desc)
        nm.createNotificationChannel(ch)
        val up = NotificationChannel(nl.lrvdlinden.weekdot.update.UpdateChecker.CHANNEL, getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT)
        up.description = getString(R.string.channel_updates_desc)
        nm.createNotificationChannel(up)
        nl.lrvdlinden.weekdot.sync.NowNext.channel(this)
        nl.lrvdlinden.weekdot.sync.DailyOverview.channel(this)
        nl.lrvdlinden.weekdot.sync.EventAlarms.channel(this)
    }
}
