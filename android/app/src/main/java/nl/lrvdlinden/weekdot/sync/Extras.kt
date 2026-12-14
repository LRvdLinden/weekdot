package nl.lrvdlinden.weekdot.sync

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.service.quicksettings.TileService
import android.text.Html
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import nl.lrvdlinden.weekdot.App
import nl.lrvdlinden.weekdot.MainActivity
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.Dates
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.Fmt
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.t
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.concurrent.TimeUnit

/**
 * Weekdot 1.1.0 on Android: the alternatives for the new Apple features.
 * - Siri & Shortcuts, Control Center, Action button → launcher shortcuts (long-press the icon) and Quick Settings tiles
 * - Live Activity → an ongoing notification with a countdown for the current or next event
 * - Daily overview → a morning notification, scheduled with WorkManager
 * - Print or PDF → Android's print dialog (also "Save as PDF")
 */
/**
 * 1.1.1: "Update Homey" without opening Weekdot (launcher shortcut, or pinned on the home screen from the Homey settings).
 * Shows a short toast and lets HomeyWorker do the work.
 */
class HomeyUpdateActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        App.init(applicationContext)
        val msg = if (App.homey.isLinked) {
            HomeyWorker.now(applicationContext)
            nl.lrvdlinden.weekdot.core.t("Updating Homey…")
        } else nl.lrvdlinden.weekdot.core.t("Weekdot is not linked to Homey.")
        android.widget.Toast.makeText(applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        const val ACTION = "nl.lrvdlinden.weekdot.UPDATE_HOMEY"

        /** Asks the launcher to pin "Update Homey" on the home screen. False when the launcher can't. */
        fun pin(context: Context): Boolean {
            if (!androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
            val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(context, "update_homey_pin")
                .setShortLabel(context.getString(R.string.tile_update_homey))
                .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, R.drawable.ic_shortcut_homey))
                .setIntent(Intent(context, HomeyUpdateActivity::class.java).setAction(ACTION))
                .build()
            return androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(context, info, null)
        }
    }
}

object Shortcuts {
    const val ACTION_NEW = "nl.lrvdlinden.weekdot.NEW_EVENT"
    const val ACTION_TODAY = "nl.lrvdlinden.weekdot.TODAY"
    const val ACTION_DAY = "nl.lrvdlinden.weekdot.DAY"

    fun open(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}

/** Quick Settings tiles: "New Event" and "Today". */
abstract class OpenTile(private val action: String) : TileService() {
    override fun onClick() {
        super.onClick()
        val intent = Shortcuts.open(this, action)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, action.hashCode(), intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class NewEventTile : OpenTile(Shortcuts.ACTION_NEW)
class TodayTile : OpenTile(Shortcuts.ACTION_TODAY)

/** Ongoing notification for the event that is on, or starts within the hour, with a countdown (Settings › Now & Next). */
object NowNext {
    const val CHANNEL = "now"
    private const val ID = 7001
    private const val LEAD = 60 * 60 * 1000L

    fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, t("Now & Next"), NotificationManager.IMPORTANCE_LOW)
        ch.description = t("Your current or next event with a countdown, from an hour before it starts.")
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    fun update(context: Context) {
        App.init(context)
        val nm = NotificationManagerCompat.from(context)
        val s = App.settings.value
        if (!s.nowNotification || !App.repo.hasPermission() || !nm.areNotificationsEnabled()) { nm.cancel(ID); return }
        val now = System.currentTimeMillis()
        val list = App.repo.events(Dates.today(), Dates.today().plusDays(1))
            .filter { !it.isAllDay && !it.isDeclined && !it.availabilityFree && it.end > now && it.start <= now + LEAD }
        val e = list.filter { it.start <= now }.maxByOrNull { it.start } ?: list.filter { it.start > now }.minByOrNull { it.start }
        if (e == null) { nm.cancel(ID); return }
        val on = e.start <= now
        val open = PendingIntent.getActivity(
            context, ID,
            Intent(context, MainActivity::class.java).setAction("open-event").putExtra("eventId", e.eventId).putExtra("begin", e.start)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = listOfNotNull(Fmt.time(e.start) + " – " + Fmt.time(e.end), e.location?.takeIf { it.isNotBlank() }).joinToString(" · ")
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_weekdot)
            .setContentTitle(e.displayTitle)
            .setContentText(text)
            .setSubText(t(if (on) "Now" else "Next"))
            .setColor(e.color)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(if (on) e.end else e.start)
            .setShowWhen(true)
            .setTimeoutAfter((e.end - now).coerceAtLeast(60_000L))
            .setContentIntent(open)
        e.conference?.let { conf ->
            val join = PendingIntent.getActivity(context, ID + 1, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(conf.url)), PendingIntent.FLAG_IMMUTABLE)
            b.addAction(0, t("Join"), join)
        }
        runCatching { nm.notify(ID, b.build()) }
        // look again when the event starts (the countdown then goes to the end)
        if (!on) {
            val req = OneTimeWorkRequestBuilder<NowNextWorker>().setInitialDelay(e.start - now + 1000, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("weekdot-now", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

class NowNextWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { NowNext.update(applicationContext) }
        return Result.success()
    }
}

/** Morning notification with the day's events (Settings › Daily Overview). */
object DailyOverview {
    const val CHANNEL = "daily"
    private const val ID = 7002

    fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, t("Daily Overview"), NotificationManager.IMPORTANCE_DEFAULT)
        ch.description = t("Every morning a quiet notification with what's planned for your day.")
        ch.setSound(null, null)
        nm.createNotificationChannel(ch)
    }

    /** Plans the next morning (or cancels when it is off). */
    fun schedule(context: Context) {
        val s = App.settings.value
        val wm = WorkManager.getInstance(context)
        if (!s.dailyOverview) { wm.cancelUniqueWork("weekdot-daily"); return }
        val now = LocalDateTime.now()
        var next = LocalDate.now().atStartOfDay().plusMinutes(s.dailyOverviewMinutes.toLong())
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        val req = OneTimeWorkRequestBuilder<DailyWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        wm.enqueueUniqueWork("weekdot-daily", ExistingWorkPolicy.REPLACE, req)
    }

    fun show(context: Context) {
        App.init(context)
        val nm = NotificationManagerCompat.from(context)
        if (!App.repo.hasPermission() || !nm.areNotificationsEnabled()) return
        val today = Dates.today()
        val list = App.repo.events(today, today.plusDays(1)).filter { !it.isDeclined }
            .sortedWith(compareBy<EventItem>({ !it.isAllDay }, { it.start }))
        val lines = list.take(6).map { (if (it.isAllDay) t("all-day") else Fmt.time(it.start)) + "  " + it.displayTitle }.toMutableList()
        if (list.size > 6) lines += t("+%lld more", (list.size - 6).toString())
        val body = if (lines.isEmpty()) t("Nothing planned for this day.") else lines.joinToString("\n")
        val open = PendingIntent.getActivity(context, ID, Shortcuts.open(context, Shortcuts.ACTION_TODAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_weekdot)
            .setContentTitle(t("Your Day") + " · " + Fmt.weekdayDayMonth(today))
            .setContentText(lines.firstOrNull() ?: body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(0xFFE8352F.toInt())
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(open)
        runCatching { nm.notify(ID, b.build()) }
    }
}

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        App.init(applicationContext)
        runCatching { DailyOverview.show(applicationContext) }
        runCatching { DailyOverview.schedule(applicationContext) }
        return Result.success()
    }
}

/** Print the week or month, or save it as a PDF, with Android's print dialog. */
object Printing {
    private var webView: WebView? = null

    fun print(activity: Activity, month: Boolean, anchor: LocalDate) {
        App.init(activity)
        val s = App.settings.value
        val (title, html) = if (month) monthHtml(YearMonth.from(anchor), s.weekStart) else weekHtml(Dates.startOfWeek(anchor, s.weekStart))
        val wv = WebView(activity)
        webView = wv
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val pm = activity.getSystemService(PrintManager::class.java)
                val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape()).build()
                pm.print("Weekdot $title", view.createPrintDocumentAdapter("Weekdot $title"), attrs)
                webView = null
            }
        }
        wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun esc(s: String) = Html.escapeHtml(s)

    private fun line(e: EventItem): String {
        val time = if (e.isAllDay) "" else "<b>${esc(Fmt.time(e.start))}</b> "
        val cls = if (e.isAllDay) "e a" else "e"
        return "<div class='$cls' style='--c:${e.colorHex}'>$time${esc(e.displayTitle)}</div>"
    }

    /** 1.1.2 (114): branded page — the red band with the seven dots of the logo, a title row and a footer with the
     *  calendars on the page and when it was printed. */
    private fun page(title: String, subtitle: String, body: String, events: List<EventItem>): String {
        val legend = events.filter { !it.isDeclined && it.calendarTitle.isNotBlank() }.distinctBy { it.calendarTitle }.take(6)
            .joinToString("") { "<span class=l><i style='background:${it.colorHex}'></i>${esc(it.calendarTitle)}</span>" }
        val printed = t("Printed on %@", java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm", L.locale)))
        val dots = "<i></i>".repeat(7)
        return """
        <html><head><meta charset=utf-8><style>
        @page { size: A4 landscape; margin: 0 }
        * { box-sizing: border-box }
        body { font-family: sans-serif; color: #121214; margin: 0; -webkit-print-color-adjust: exact; print-color-adjust: exact }
        .band { background: #E8352F; color: #fff; height: 15mm; padding: 0 10mm; display: flex; align-items: center; justify-content: space-between }
        .band b { font-size: 15px; letter-spacing: .2px; display: flex; align-items: center; gap: 8px }
        .band b span { width: 9mm; height: 9mm; border-radius: 2mm; background: #fff; display: inline-flex; flex-direction: column; overflow: hidden; border: 1px solid #fff }
        .band b span::before { content: ''; height: 35%; background: #E8352F }
        .dots { display: flex; gap: 6px } .dots i { width: 6px; height: 6px; border-radius: 3px; background: #fff; display: block }
        .main { padding: 5mm 10mm 0 }
        h1 { font-size: 24px; font-weight: 800; margin: 0 0 4mm; display: flex; align-items: baseline; gap: 10px }
        h1 small { font-size: 13px; font-weight: 500; color: #737379 }
        table { width: 100%; border-collapse: separate; border-spacing: 0; table-layout: fixed; border: .75px solid #dcdcde; border-radius: 6px; overflow: hidden }
        td, th { border-right: .5px solid #e4e4e6; border-bottom: .5px solid #e4e4e6; vertical-align: top; padding: 4px; font-size: 8px }
        th { text-align: left; font-size: 8px; color: #737379; text-transform: uppercase; letter-spacing: .4px; background: #f8f8f9; font-weight: 600 }
        .we { background: #f8f8f9 }
        .d { font-weight: 700; font-size: 11px; margin-bottom: 3px; display: flex; align-items: center; gap: 5px }
        .d span { font-size: 7.5px; font-weight: 600; color: #737379; text-transform: uppercase; letter-spacing: .4px }
        .d em { font-style: normal; display: inline-block; min-width: 18px; height: 18px; line-height: 18px; text-align: center; border-radius: 9px }
        .t em { background: #E8352F; color: #fff } .t span { color: #E8352F } .o em { color: #b4b4b8 }
        .e { margin: 1.5px 0; padding: 1.5px 3px 1.5px 5px; border-radius: 2.5px; overflow: hidden; position: relative;
             background: color-mix(in srgb, var(--c) 10%, white) }
        .e::before { content: ''; position: absolute; left: 0; top: 0; bottom: 0; width: 2px; background: var(--c) }
        .e.a { background: color-mix(in srgb, var(--c) 22%, white) } .e.a::before { display: none }
        .more { color: #737379; font-size: 7px }
        .foot { margin: 3mm 10mm 0; padding-top: 2mm; border-top: .5px solid #dcdcde; display: flex; align-items: center; gap: 12px; font-size: 7.5px }
        .l { display: inline-flex; align-items: center; gap: 4px } .l i { width: 6px; height: 6px; border-radius: 3px; display: inline-block }
        .foot .sp { flex: 1 } .foot .p { color: #737379 } .foot .w { color: #E8352F; font-weight: 600 }
        </style></head><body>
        <div class=band><b><span></span>Weekdot</b><div class=dots>$dots</div></div>
        <div class=main><h1>${esc(title)}<small>${esc(subtitle)}</small></h1>$body</div>
        <div class=foot>$legend<span class=sp></span><span class=p>${esc(printed)}</span><span class=w>weekdot.com</span></div>
        </body></html>
        """.trimIndent()
    }

    private fun dayCell(d: LocalDate, label: String, inMonth: Boolean = true): String {
        val cls = when { d == Dates.today() -> "d t"; !inMonth -> "d o"; else -> "d" }
        return "<div class='$cls'><em>${d.dayOfMonth}</em>${if (label.isEmpty()) "" else "<span>${esc(label)}</span>"}</div>"
    }

    private fun weekend(d: LocalDate) = d.dayOfWeek == java.time.DayOfWeek.SATURDAY || d.dayOfWeek == java.time.DayOfWeek.SUNDAY

    private fun weekHtml(start: LocalDate): Pair<String, String> {
        val end = start.plusDays(6)
        val title = t("Week %@", Dates.weekNumber(start).toString())
        val subtitle = start.format(DateTimeFormatter.ofPattern("d MMMM", L.locale)) + " – " + end.format(DateTimeFormatter.ofPattern("d MMMM yyyy", L.locale))
        val byDay = App.repo.eventsByDay(start, 7)
        val cells = (0..6).joinToString("") { i ->
            val d = start.plusDays(i.toLong())
            val events = byDay[d].orEmpty().filter { !it.isDeclined }.sortedWith(compareBy<EventItem>({ !it.isAllDay }, { it.start }))
            "<td class='${if (weekend(d)) "we" else ""}' style='height:160mm'>" + dayCell(d, d.dayOfWeek.getDisplayName(TextStyle.FULL, L.locale)) +
                events.take(16).joinToString("") { line(it) } + "</td>"
        }
        return "$title · $subtitle" to page(title, subtitle, "<table><tr>$cells</tr></table>", byDay.values.flatten())
    }

    private fun monthHtml(month: YearMonth, first: java.time.DayOfWeek): Pair<String, String> {
        val title = month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", L.locale)).replaceFirstChar { it.titlecase(L.locale) }
        val start = Dates.startOfWeek(month.atDay(1), first)
        val weeks = ((java.time.temporal.ChronoUnit.DAYS.between(start, month.atEndOfMonth()) / 7) + 1).toInt()
        val byDay = App.repo.eventsByDay(start, weeks * 7)
        val head = (0..6).joinToString("") { "<th>${esc(start.plusDays(it.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, L.locale).trimEnd('.'))}</th>" }
        val rows = (0 until weeks).joinToString("") { w ->
            "<tr>" + (0..6).joinToString("") { i ->
                val d = start.plusDays((w * 7 + i).toLong())
                val inMonth = YearMonth.from(d) == month
                val events = if (inMonth) byDay[d].orEmpty().filter { !it.isDeclined }.sortedWith(compareBy<EventItem>({ !it.isAllDay }, { it.start })) else emptyList()
                val more = if (events.size > 4) "<div class=more>" + esc(t("+%lld more", (events.size - 4).toString())) + "</div>" else ""
                "<td class='${if (weekend(d) || !inMonth) "we" else ""}' style='height:${(150 / weeks)}mm'>" + dayCell(d, "", inMonth) +
                    events.take(4).joinToString("") { line(it) } + more + "</td>"
            } + "</tr>"
        }
        val inMonthEvents = byDay.filterKeys { YearMonth.from(it) == month }.values.flatten()
        return title to page(month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL", L.locale)).replaceFirstChar { it.titlecase(L.locale) },
            month.year.toString(), "<table><tr>$head</tr>$rows</table>", inMonthEvents)
    }
}
