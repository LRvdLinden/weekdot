package nl.lrvdlinden.weekdot.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import nl.lrvdlinden.weekdot.BuildConfig
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.t
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Updates of the APK (no Google Play, no Firebase): a few times a day the app reads the latest version from
 * beheer.weekdot.com (or weekdot.com/download/android.json when beheer can't be reached). When there is a newer build,
 * it shows a notification with a Download button that opens the APK link. Once a day it also sends an anonymous
 * ping (random install id, version, Android version, language) so beheer can count active installs per version.
 */
object UpdateChecker {
    const val CHANNEL = "updates"
    private const val LATEST = "https://beheer.weekdot.com/api/android/latest"
    private const val FALLBACK = "https://weekdot.com/download/android.json"
    private const val PING = "https://beheer.weekdot.com/api/ping"
    const val DOWNLOAD_PAGE = "https://weekdot.com/android/"

    @Serializable
    data class Release(
        val versionName: String,
        val versionCode: Int,
        val url: String = "https://weekdot.com/download/weekdot.apk",
        val size: Long? = null,
        val sha256: String? = null,
        val published: String? = null,
        val minSdk: Int? = null,
        val notes: Map<String, String> = emptyMap(),
        /** Set in beheer: builds below this get an urgent notification ("this version will stop working"). */
        val minVersionCode: Int = 0,
        val urgent: Map<String, String> = emptyMap(),
    ) {
        val note: String? get() = (notes[L.code.substringBefore('-')] ?: notes["en"])?.takeIf { it.isNotBlank() }
        val urgentText: String? get() = (urgent[L.code.substringBefore('-')] ?: urgent["en"])?.takeIf { it.isNotBlank() }
    }

    private val json = Json { ignoreUnknownKeys = true }
    val latest = MutableStateFlow<Release?>(null)
    val checking = MutableStateFlow(false)

    val currentName: String get() = BuildConfig.VERSION_NAME
    val currentCode: Int get() = BuildConfig.VERSION_CODE

    fun isNewer(r: Release?) = r != null && r.versionCode > currentCode && (r.minSdk ?: 0) <= Build.VERSION.SDK_INT
    /** This build is below the minimum version set in beheer. */
    fun isRequired(r: Release?) = isNewer(r) && r!!.minVersionCode > currentCode

    /** Reads the latest release; [notify] shows the notification once per new build. */
    suspend fun check(context: Context, notify: Boolean = true): Release? = withContext(Dispatchers.IO) {
        checking.value = true
        try {
            val r = fetch(LATEST) ?: fetch(FALLBACK)
            if (r != null) latest.value = r
            val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
            if (notify && isNewer(r)) {
                val required = isRequired(r)
                // An urgent (required) update is repeated once a day until it is installed; a normal one only once per build.
                val due = if (required) System.currentTimeMillis() - prefs.getLong("urgentAt", 0) > 20 * 3600_000L
                          else prefs.getInt("notified", 0) < r!!.versionCode
                if (due && show(context, r!!, required)) {
                    prefs.edit().putInt("notified", r.versionCode).putLong("urgentAt", if (required) System.currentTimeMillis() else 0).apply()
                }
            }
            ping(context)
            r
        } finally {
            checking.value = false
        }
    }

    private fun fetch(url: String): Release? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Weekdot-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (c.responseCode != 200) null
            else json.decodeFromString<Release>(c.inputStream.bufferedReader().readText()).takeIf { it.versionCode > 0 && it.url.startsWith("https://") }
        } finally { c.disconnect() }
    }.getOrNull()

    private fun show(context: Context, r: Release, required: Boolean = false): Boolean {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        val download = PendingIntent.getActivity(context, 9001, Intent(Intent.ACTION_VIEW, Uri.parse(r.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val page = PendingIntent.getActivity(context, 9002, Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val text = if (required) r.urgentText ?: t("This version of Weekdot will stop working soon. Please update to %@.", r.versionName)
                   else t("Weekdot %@ (build %lld) is ready to download.", r.versionName, r.versionCode)
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_weekdot)
            .setColor(0xFFE8352F.toInt())
            .setContentTitle(if (required) t("Please update Weekdot") else t("New version available"))
            .setPriority(if (required) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(text, r.note).joinToString("\n\n")))
            .setContentIntent(download)
            .addAction(0, t("Download"), download)
            .addAction(0, t("What's New"), page)
            .setAutoCancel(true)
        return runCatching { nm.notify(9000, b.build()); true }.getOrDefault(false)
    }

    private fun ping(context: Context) {
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("pinged", 0) < 20 * 3600_000L) return
        val install = prefs.getString("install", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("install", it).apply() }
        val body = buildJsonObject {
            put("install", install); put("platform", "android")
            put("versionName", BuildConfig.VERSION_NAME); put("versionCode", BuildConfig.VERSION_CODE)
            put("os", "Android " + Build.VERSION.RELEASE); put("locale", L.locale.toLanguageTag())
        }.toString()
        runCatching {
            val c = (URL(PING).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode in 200..299) prefs.edit().putLong("pinged", now).apply()
            } finally { c.disconnect() }
        }
    }

    /** Checks at most every 6 hours from the background worker. */
    suspend fun maybeCheck(context: Context) {
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0) < 6 * 3600_000L) return
        prefs.edit().putLong("checked", now).apply()
        check(context)
    }
}
