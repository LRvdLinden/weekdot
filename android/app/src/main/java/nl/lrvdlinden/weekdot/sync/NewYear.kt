package nl.lrvdlinden.weekdot.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.t
import java.time.LocalDate
import java.time.ZoneId

/**
 * 1.1.5: "Happy New Year" from team Weekdot at exactly 00:00 on 1 January, in the phone's own time zone and in the
 * app's language. An exact alarm (calendar apps may use USE_EXACT_ALARM); without that permission a short window
 * around midnight. Planned again at start-up, after a reboot, a time-zone change and when the setting changes.
 */
object NewYear {
    private const val REQ = 2027_0101
    private const val ID = 4401

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context)
        am.cancel(pi)
        if (!App.settings.value.newYearGreeting) return
        val zone = ZoneId.systemDefault()
        val year = LocalDate.now(zone).year + 1
        val at = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pi)
            }
        }
    }

    private fun pending(context: Context): PendingIntent =
        PendingIntent.getBroadcast(context, REQ, Intent(context, NewYearReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun show(context: Context) {
        App.init(context)
        if (!App.settings.value.newYearGreeting) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val year = LocalDate.now().year.toString()
        val open = PendingIntent.getActivity(context, ID, Shortcuts.open(context, Shortcuts.ACTION_TODAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val body = t("Team Weekdot wishes you a happy New Year and a well-planned %@.", year)
        val b = NotificationCompat.Builder(context, App.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_weekdot)
            .setContentTitle(t("Happy New Year!"))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(0xFFE8352F.toInt())
            .setAutoCancel(true)
            .setContentIntent(open)
        runCatching { nm.notify(ID, b.build()) }
    }
}

class NewYearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NewYear.show(context)
        NewYear.schedule(context)   // next year
    }
}
