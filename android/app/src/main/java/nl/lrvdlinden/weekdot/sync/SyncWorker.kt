package nl.lrvdlinden.weekdot.sync

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.MainActivity
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.ConferenceDetector
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.widget.Widgets
import java.util.concurrent.TimeUnit

/**
 * Every 30 minutes (when Android allows): refreshes subscriptions, sends the schedule to Homey (and adds events made
 * in Homey Flows) and redraws the widgets.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        App.init(applicationContext)
        runCatching { App.feeds.refreshAll() }
        runCatching { App.homey.sync() }
        runCatching { App.weather.refresh() }
        runCatching { Widgets.updateAll(applicationContext) }
        runCatching { NowNext.update(applicationContext) }
        runCatching { EventAlarms.schedule(applicationContext) }
        runCatching { nl.lrvdlinden.weekdot.update.UpdateChecker.maybeCheck(applicationContext) }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            // 1.1.1: every 15 minutes (Android's shortest) when linked to Homey, so Flows see changes sooner
            // and events made in Homey Flows arrive sooner; otherwise every 30 minutes
            App.init(context)
            val minutes = if (App.homey.isLinked) 15L else 30L
            val req = PeriodicWorkRequestBuilder<SyncWorker>(minutes, TimeUnit.MINUTES).build()
            val wm = WorkManager.getInstance(context)
            val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
            val policy = if (prefs.getLong("period", 0L) == minutes) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
            wm.enqueueUniquePeriodicWork("weekdot-sync", policy, req)
            prefs.edit().putLong("period", minutes).apply()
        }

        /** Runs the work soon (after a change in the app). */
        fun soon(context: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(8, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("weekdot-sync-soon", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/** 1.1.1: "Update Homey" (launcher shortcut or pinned on the home screen): sends the schedule and fetches Flow events. */
class HomeyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        App.init(applicationContext)
        runCatching { App.homey.sync(force = true) }
        runCatching { Widgets.updateAll(applicationContext) }
        return Result.success()
    }

    companion object {
        fun now(context: Context) {
            val req = OneTimeWorkRequestBuilder<HomeyWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork("weekdot-homey-now", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/**
 * Alerts: Android's calendar provider sends EVENT_REMINDER when an alert of any event is due. Weekdot shows it as a
 * notification with the title, the time and a Join button for video calls (like the Apple app's alerts).
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        App.init(context)
        when (intent.action) {
            CalendarContract.ACTION_EVENT_REMINDER -> showAlerts(context, intent)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED -> {
                SyncWorker.schedule(context)
                Widgets.requestUpdate(context)
                NewYear.schedule(context)
                EventAlarms.schedule(context)
            }
        }
    }

    private fun showAlerts(context: Context, intent: Intent) {
        if (!App.repo.hasPermission()) return
        val alarmTime = intent.data?.lastPathSegment?.toLongOrNull() ?: intent.getLongExtra("alarmTime", 0L)
        if (alarmTime == 0L) return
        val calendars = App.repo.calendars().associateBy { it.id }
        val settings = App.settings.value
        val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val proj = arrayOf(
            CalendarContract.CalendarAlerts.EVENT_ID, CalendarContract.CalendarAlerts.BEGIN, CalendarContract.CalendarAlerts.END,
            CalendarContract.CalendarAlerts.TITLE, CalendarContract.CalendarAlerts.EVENT_LOCATION, CalendarContract.CalendarAlerts.DESCRIPTION,
            CalendarContract.CalendarAlerts.ALL_DAY, CalendarContract.CalendarAlerts.CALENDAR_ID,
        )
        runCatching {
            context.contentResolver.query(
                CalendarContract.CalendarAlerts.CONTENT_URI, proj, "${CalendarContract.CalendarAlerts.ALARM_TIME}=?",
                arrayOf(alarmTime.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val eventId = c.getLong(0); val begin = c.getLong(1); val end = c.getLong(2)
                    val calId = c.getLong(7)
                    val cal = calendars[calId]
                    if (calId in settings.hiddenCalendarIds) continue
                    if (!settings.alerts(calId, cal?.isWeekdot == true)) continue
                    val tag = "$eventId@$begin@$alarmTime"
                    if (prefs.getBoolean(tag, false)) continue
                    prefs.edit().putBoolean(tag, true).apply()
                    val title = c.getString(3)?.ifBlank { null } ?: t("New Event")
                    val location = c.getString(4)
                    val allDay = c.getInt(6) == 1
                    // 1.1.5 (121): marked events ring as an alarm instead
                    if (!allDay && (eventId in settings.alarmEventIds || calId in settings.alarmCalendarIds)) {
                        EventAlarms.ring(context, eventId, begin, end, (settings.eventEmoji[eventId.toString()]?.let { "$it " } ?: "") + title, location, cal?.color)
                        continue
                    }
                    val whenText = if (allDay) t("All-day") else Fmt.time(begin) + " – " + Fmt.time(end)
                    val text = listOfNotNull(whenText, location?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    val id = (eventId * 31 + begin / 60000).toInt()
                    val open = PendingIntent.getActivity(
                        context, id,
                        Intent(context, MainActivity::class.java).setAction("open-event").putExtra("eventId", eventId).putExtra("begin", begin)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    val b = NotificationCompat.Builder(context, App.CHANNEL_ALERTS)
                        .setSmallIcon(R.drawable.ic_stat_weekdot)
                        .setContentTitle((settings.eventEmoji[eventId.toString()]?.let { "$it " } ?: "") + title)
                        .setContentText(text)
                        .setSubText(cal?.title)
                        .setColor(cal?.color ?: 0xFFE8352F.toInt())
                        .setCategory(NotificationCompat.CATEGORY_EVENT)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setWhen(begin).setShowWhen(true)
                        .setContentIntent(open)
                        .setAutoCancel(true)
                    ConferenceDetector.detect(location, c.getString(5))?.let { conf ->
                        val join = PendingIntent.getActivity(context, id + 1, Intent(Intent.ACTION_VIEW, Uri.parse(conf.url)), PendingIntent.FLAG_IMMUTABLE)
                        b.addAction(0, t("Join %@", conf.service.displayName), join)
                    }
                    if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                        runCatching { NotificationManagerCompat.from(context).notify(id, b.build()) }
                    }
                }
            }
        }
    }
}
