package nl.lrvdlinden.weekdot.sync

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.MainActivity
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.t
import java.time.LocalDate

/**
 * 1.1.5 (121): important events ring as an alarm (Settings › Notifications › Alarms, or "Ring as Alarm" in an event):
 * alarm sound that keeps going, on the lock screen over the full screen, until you tap Stop.
 * At the event's alert (through the calendar's reminder) or, without an alert, at its start (exact alarm).
 */
object EventAlarms {
    const val CHANNEL = "alarms"
    private const val ACTION = "nl.lrvdlinden.weekdot.EVENT_ALARM"
    private const val STOP = "nl.lrvdlinden.weekdot.EVENT_ALARM_STOP"
    private const val PREFS = "event-alarms"

    fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL, context.getString(R.string.channel_alarms), NotificationManager.IMPORTANCE_HIGH)
        ch.description = context.getString(R.string.channel_alarms_desc)
        ch.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        )
        ch.enableVibration(true)
        ch.vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
        ch.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannel(ch)
    }

    /** Plans exact alarms for the next 8 days for marked events that have no alert of their own. */
    fun schedule(context: Context) {
        App.init(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getStringSet("codes", emptySet()).orEmpty().forEach { code ->
            am.cancel(pending(context, code.toInt(), 0L, 0L))
        }
        val s = App.settings.value
        if (s.alarmCalendarIds.isEmpty() && s.alarmEventIds.isEmpty()) { prefs.edit().putStringSet("codes", emptySet()).apply(); return }
        if (!App.repo.hasPermission()) return
        val now = System.currentTimeMillis()
        val codes = mutableSetOf<String>()
        App.repo.events(LocalDate.now(), LocalDate.now().plusDays(8))
            .filter { !it.isAllDay && !it.hasAlarm && it.start > now && s.ringsAsAlarm(it) }
            .sortedBy { it.start }.take(30)
            .forEach { e ->
                val code = (e.eventId * 31 + e.start / 60000).toInt()
                val pi = pending(context, code, e.eventId, e.start)
                runCatching {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                        am.setAlarmClock(AlarmManager.AlarmClockInfo(e.start, null), pi)
                    } else {
                        am.setWindow(AlarmManager.RTC_WAKEUP, e.start, 60_000L, pi)
                    }
                    codes += code.toString()
                }
            }
        prefs.edit().putStringSet("codes", codes).apply()
    }

    private fun pending(context: Context, code: Int, eventId: Long, begin: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, code,
            Intent(context, EventAlarmReceiver::class.java).setAction(ACTION).putExtra("eventId", eventId).putExtra("begin", begin),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Shows the ringing alarm. Used by the reminder receiver too, for marked events. */
    fun ring(context: Context, eventId: Long, begin: Long, end: Long, title: String, location: String?, calendarColor: Int?) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val id = (eventId * 31 + begin / 60000).toInt() + 7
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).setAction("open-event").putExtra("eventId", eventId).putExtra("begin", begin)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getBroadcast(
            context, id + 1, Intent(context, EventAlarmReceiver::class.java).setAction(STOP).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = listOfNotNull(Fmt.time(begin) + " – " + Fmt.time(end), location?.takeIf { it.isNotBlank() }).joinToString(" · ")
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_weekdot)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(calendarColor ?: 0xFFE8352F.toInt())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, t("Stop"), stop)
            .setTimeoutAfter(10 * 60_000L)
        val n = b.build()
        n.flags = n.flags or android.app.Notification.FLAG_INSISTENT
        runCatching { nm.notify(id, n) }
    }

    internal fun stop(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    internal fun isAction(intent: Intent) = intent.action == ACTION
    internal fun isStop(intent: Intent) = intent.action == STOP
}

class EventAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        App.init(context)
        when {
            EventAlarms.isStop(intent) -> EventAlarms.stop(context, intent.getIntExtra("id", 0))
            EventAlarms.isAction(intent) -> {
                val eventId = intent.getLongExtra("eventId", 0L)
                val begin = intent.getLongExtra("begin", 0L)
                val e = App.repo.events(LocalDate.now().minusDays(1), LocalDate.now().plusDays(1))
                    .firstOrNull { it.eventId == eventId && it.start == begin }
                if (e != null && App.settings.value.ringsAsAlarm(e)) {
                    EventAlarms.ring(context, e.eventId, e.start, e.end, e.displayTitle, e.location, e.color)
                }
                EventAlarms.schedule(context)
            }
        }
    }
}
