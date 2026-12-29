package nl.lrvdlinden.weekdot.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import nl.lrvdlinden.weekdot.BuildConfig
import nl.lrvdlinden.weekdot.core.EventDraft
import nl.lrvdlinden.weekdot.core.L
import nl.lrvdlinden.weekdot.core.SettingsStore
import nl.lrvdlinden.weekdot.core.t
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.TimeZone
import java.util.UUID

/**
 * Link with the Weekdot app on Homey (same protocol as the Apple app): sign in with the Homey account (Athom OAuth)
 * to find the user's Homeys, register a secret key with the Weekdot Homey app (POST /pair) and send the coming months
 * of events (POST /schedule). Events made in Homey Flows are fetched from POST /outbox and reported back.
 */
class HomeyService(private val context: Context, private val repo: CalendarRepo, private val settings: SettingsStore) {
    @Serializable data class HomeyInfo(val id: String, val name: String, val platform: String? = null, val localUrlSecure: String? = null, val remoteUrl: String? = null)
    @Serializable private data class Tokens(val access: String, val refresh: String, val expires: Long)

    class HomeyError(message: String, val kind: String = "") : Exception(message)

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs: SharedPreferences = context.getSharedPreferences("homey", Context.MODE_PRIVATE)
    private val secure: SharedPreferences by lazy {
        runCatching {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(context, "homey_secure", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        }.getOrElse { context.getSharedPreferences("homey_secure_fallback", Context.MODE_PRIVATE) }
    }

    val homeys = MutableStateFlow<List<HomeyInfo>>(emptyList())
    val selected = MutableStateFlow(prefs.getString("selected", null)?.let { runCatching { json.decodeFromString<HomeyInfo>(it) }.getOrNull() })
    val lastSync = MutableStateFlow(prefs.getLong("lastSync", 0L))
    val lastCount = MutableStateFlow(prefs.getInt("lastCount", 0))
    val appInstalled = MutableStateFlow<Boolean?>(null)
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val steps = MutableStateFlow<List<String>>(emptyList())
    private val _signedIn = MutableStateFlow(tokens() != null)
    val signedIn: StateFlow<Boolean> = _signedIn
    val isLinked: Boolean get() = selected.value != null

    private fun step(s: String) { steps.value = (steps.value + s).takeLast(30) }

    // ------------------------------------------------------------------ sign in

    /** The link to open in the browser; the answer comes back through [handleCallback]. */
    fun authorizeUrl(): String {
        val state = UUID.randomUUID().toString()
        prefs.edit().putString("oauthState", state).apply()
        return CLOUD + "/oauth2/authorise?client_id=" + enc(CLIENT_ID) + "&redirect_uri=" + enc(REDIRECT) +
            "&response_type=code&authorization_type=code&state=" + enc(state)
    }

    /** weekdot://homey/callback?code=…&state=… (forwarded by weekdot.com/homey/callback/). */
    suspend fun handleCallback(uri: Uri) = withContext(Dispatchers.IO) {
        error.value = null
        val code = uri.getQueryParameter("code")
        if (uri.getQueryParameter("state") != prefs.getString("oauthState", null) || code.isNullOrBlank()) {
            error.value = t("Homey sent an unexpected answer. Try again later."); return@withContext
        }
        busy.value = true
        try {
            exchange(mapOf("grant_type" to "authorization_code", "code" to code, "authorization_code" to code, "redirect_uri" to REDIRECT))
            loadHomeys()
            busy.value = false
            homeys.value.singleOrNull()?.let { choose(it) }
        } catch (e: Exception) {
            error.value = e.message
        } finally {
            busy.value = false
        }
    }

    fun signOut() {
        secure.edit().remove("tokens").apply()
        _signedIn.value = false
        selected.value = null
        homeys.value = emptyList()
        appInstalled.value = null
        lastSync.value = 0
        prefs.edit().remove("selected").remove("lastSync").remove("digest").apply()
    }

    suspend fun loadHomeys() = withContext(Dispatchers.IO) {
        val obj = json.parseToJsonElement(cloudRequest("GET", "/user/me")).jsonObject
        val list = (obj["homeys"] as? JsonArray ?: JsonArray(emptyList())).mapNotNull { e ->
            val h = e as? JsonObject ?: return@mapNotNull null
            val id = h.str("_id") ?: h.str("id") ?: return@mapNotNull null
            HomeyInfo(id, h.str("name") ?: "Homey", h.str("platform"), h.str("localUrlSecure"), h.str("remoteUrl"))
        }
        homeys.value = list
        selected.value?.let { sel -> list.firstOrNull { it.id == sel.id }?.let { store(it) } }
    }

    suspend fun choose(h: HomeyInfo) {
        store(h)
        appInstalled.value = null
        prefs.edit().remove("digest").apply()
        checkApp()
        if (appInstalled.value == true) sync(force = true)
    }

    private fun store(h: HomeyInfo) {
        selected.value = h
        prefs.edit().putString("selected", json.encodeToString(h)).apply()
    }

    suspend fun checkApp() = withContext(Dispatchers.IO) {
        try {
            publicRequest("GET", "/ping", null)
            step("✓ Weekdot app found on this Homey")
            appInstalled.value = true
            error.value = null
        } catch (e: HomeyError) {
            if (e.kind == "missing") appInstalled.value = false else error.value = e.message
        } catch (e: Exception) {
            error.value = e.message
        }
    }

    fun forceNext() { prefs.edit().remove("digest").apply() }

    // ------------------------------------------------------------------ sync

    /** Sends today plus the chosen 1, 2 or 3 months. Skipped when nothing changed and the last update is recent. */
    suspend fun sync(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!isLinked || busy.value || !repo.hasPermission()) return@withContext
        if (force) steps.value = emptyList()
        processOutbox()
        val payload = payload()
        val stable = JsonObject(payload - "sentAt")
        val digest = MessageDigest.getInstance("SHA-256").digest(stable.toString().toByteArray()).joinToString("") { "%02x".format(it) }
        if (!force && prefs.getString("digest", null) == digest && System.currentTimeMillis() - lastSync.value < 3 * 3600_000L) return@withContext
        busy.value = true
        try {
            val events = (payload["events"] as JsonArray).size
            step("→ $events events")
            val key = linkKey()
            publicRequest("POST", "/pair", buildJsonObject { put("key", key); put("device", deviceName) })
            step("✓ Linked with the Weekdot Homey app")
            publicRequest("POST", "/schedule", JsonObject(payload + ("key" to JsonPrimitive(key))))
            step("✓ Homey app received the schedule")
            appInstalled.value = true
            lastSync.value = System.currentTimeMillis()
            lastCount.value = events
            error.value = null
            prefs.edit().putLong("lastSync", lastSync.value).putInt("lastCount", events).putString("digest", digest).apply()
        } catch (e: HomeyError) {
            if (e.kind == "missing") { appInstalled.value = false; step("✗ Weekdot app not found on this Homey (404)") }
            else { error.value = e.message; step("✗ " + e.message) }
        } catch (e: Exception) {
            error.value = e.message; step("✗ " + e.message)
        } finally {
            busy.value = false
        }
    }

    private fun payload(): Map<String, JsonElement> {
        val s = settings.value
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        // 1.1.2 (115): the chosen days of history first, so past events stay on Homey's dashboard (grey)
        val history = s.homeyHistory.takeIf { it in listOf(0, 7, 14, 30) } ?: 7
        val from = today.minusDays(history.toLong())
        val to = today.plusMonths(s.homeyMonths.coerceIn(1, 3).toLong()).plusDays(1)
        val iso = DateTimeFormatter.ISO_INSTANT
        val excluded = s.homeyExcluded.toSet()
        val items = repo.events(from, to).filter { !it.isDeclined && it.calendarId !in excluded }
        val events = buildJsonArray {
            for (e in items) add(buildJsonObject {
                put("id", e.id)
                put("start", iso.format(Instant.ofEpochMilli(if (e.isAllDay) e.startDay().atStartOfDay(zone).toInstant().toEpochMilli() else e.start)))
                put("end", iso.format(Instant.ofEpochMilli(if (e.isAllDay) e.endDay().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() else e.end)))
                put("allDay", e.isAllDay)
                put("startDay", e.startDay().toString())
                put("endDay", e.endDay().plusDays(1).toString())
                put("calendarId", e.calendarId.toString())
                put("calendar", e.calendarTitle)
                put("color", e.colorHex)
                put("free", e.availabilityFree)
                e.conference?.let { c ->
                    put("call", c.service.homeyKey)
                    if (!s.homeyHideDetails) put("callUrl", c.url)
                }
                if (s.homeyHideDetails) put("title", t("Busy")) else {
                    put("title", e.title)
                    e.emoji?.takeIf { it.isNotBlank() }?.let { put("emoji", it) }
                    e.location?.takeIf { it.isNotBlank() }?.let { put("location", it) }
                }
            })
        }
        val calendars = buildJsonArray {
            for (c in repo.calendars().filter { it.id !in excluded && it.id !in s.hiddenCalendarIds }) add(buildJsonObject {
                put("id", c.id.toString()); put("title", c.title); put("color", c.colorHex); put("writable", c.writable); put("source", c.sourceTitle)
            })
        }
        return mapOf(
            "version" to JsonPrimitive(1), "app" to JsonPrimitive("Weekdot"), "appVersion" to JsonPrimitive(BuildConfig.VERSION_NAME + " (Android)"),
            "device" to JsonPrimitive(deviceName), "sentAt" to JsonPrimitive(iso.format(Instant.now())),
            "timeZone" to JsonPrimitive(zone.id), "language" to JsonPrimitive(L.code.substringBefore('-')),
            "from" to JsonPrimitive(iso.format(from.atStartOfDay(zone).toInstant())), "to" to JsonPrimitive(iso.format(to.atStartOfDay(zone).toInstant())),
            "calendars" to calendars, "events" to events, "outbox" to JsonPrimitive(2),   // 2: also deletes events (Homey app 1.1.3+)
            "historyDays" to JsonPrimitive(history),   // Homey app 1.1.5 (121)+ keeps these days (grey) and removes older ones
        )
    }

    // ------------------------------------------------------------------ events made in Homey Flows

    private suspend fun processOutbox() {
        val key = linkKey()
        if (key.isEmpty()) return
        val items = try {
            val res = json.parseToJsonElement(publicRequest("POST", "/outbox", buildJsonObject { put("key", key); put("device", deviceName); put("v", 2) })).jsonObject
            res["items"]?.jsonArray ?: return
        } catch (e: Exception) { return }
        if (items.isEmpty()) return
        val done = (prefs.getStringSet("outboxDone", emptySet()) ?: emptySet()).toMutableSet()
        val results = buildJsonArray {
            for (el in items) {
                val item = el as? JsonObject ?: continue
                val id = item.str("id") ?: continue
                if (id in done) { add(buildJsonObject { put("id", id); put("ok", true) }); continue }
                // 1.1.1: "Delete events from a calendar" (Homey app 1.1.3)
                if (item.str("kind") == "delete") {
                    val (count, delErr) = deleteOutboxEvents(item)
                    if (delErr == null) {
                        done += id
                        step("✓ " + t("Deleted from Homey: %@ (%lld)", item.str("title") ?: "", count))
                        add(buildJsonObject { put("id", id); put("ok", true); put("count", count) })
                    } else {
                        step("✗ $delErr")
                        add(buildJsonObject { put("id", id); put("ok", false); put("error", delErr) })
                    }
                    continue
                }
                val err = addOutboxEvent(item)
                if (err == null) {
                    done += id
                    step("✓ " + t("Added from Homey: %@", item.str("title") ?: ""))
                    add(buildJsonObject { put("id", id); put("ok", true) })
                } else {
                    step("✗ $err")
                    add(buildJsonObject { put("id", id); put("ok", false); put("error", err) })
                }
            }
        }
        prefs.edit().putStringSet("outboxDone", done.toList().takeLast(200).toSet()).apply()
        runCatching { publicRequest("POST", "/outbox/done", buildJsonObject { put("key", key); put("results", results) }) }
    }

    /**
     * 1.1.1: deletes the events whose title contains the text, in the chosen calendar ("*" = any), on the given day or,
     * without a day, from today through the coming 3 months. Read-only calendars are skipped; a repeating event loses
     * only the occurrences in that period. Returns the number deleted, or an error.
     */
    private fun deleteOutboxEvents(item: JsonObject): Pair<Int, String?> {
        val word = item.str("title")?.trim()?.lowercase().orEmpty()
        if (word.isEmpty()) return 0 to t("Weekdot could not delete the events.")
        val calId = item.str("calendarId")
        val day = item.str("day")?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val from = day ?: LocalDate.now()
        val until = day?.plusDays(1) ?: from.plusMonths(3)
        val matches = repo.events(from, until).filter {
            it.writable && (calId == null || calId == "*" || it.calendarId.toString() == calId)
                && it.title.lowercase().contains(word)
                && !it.startDay().isBefore(from) && it.startDay().isBefore(until)
        }
        var count = 0
        for (e in matches) if (repo.delete(e)) count++
        if (count == 0 && matches.isNotEmpty()) return 0 to (repo.lastError ?: t("Weekdot could not delete the events."))
        return count to null
    }

    private fun addOutboxEvent(item: JsonObject): String? {
        val calId = item.str("calendarId")?.toLongOrNull()
        if (calId == null || repo.writableCalendars().none { it.id == calId }) return t("The calendar was not found on this device, or events can't be added to it.")
        val day = runCatching { LocalDate.parse(item.str("day")) }.getOrNull() ?: return t("Weekdot could not add the event.")
        val s = settings.value
        val d = EventDraft(title = item.str("title")?.trim().orEmpty(), location = item.str("location").orEmpty(), notes = item.str("notes").orEmpty(), calendarId = calId)
        if (d.title.isBlank()) return t("Weekdot could not add the event.")
        val allDay = (item["allDay"] as? JsonPrimitive)?.booleanOrNull ?: false
        if (allDay) {
            d.allDay = true; d.start = day.atStartOfDay(); d.end = day.atStartOfDay()
            d.alarms = s.defaultAllDayAlarmMinutes?.let { listOf(it) } ?: emptyList()
        } else {
            val time = runCatching { LocalTime.parse(item.str("time")) }.getOrNull() ?: return t("Weekdot could not add the event.")
            val homeyZone = item.str("timeZone")?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
            val start = LocalDateTime.of(day, time).atZone(homeyZone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
            val minutes = ((item["minutes"] as? JsonPrimitive)?.intOrNull ?: s.defaultDurationMinutes).coerceIn(1, 10080)
            d.start = start; d.end = start.plusMinutes(minutes.toLong())
            if (s.defaultAlarmMinutes >= 0) d.alarms = listOf(s.defaultAlarmMinutes)
        }
        return if (repo.save(d, null)) null else (repo.lastError ?: t("Weekdot could not add the event."))
    }

    // ------------------------------------------------------------------ requests

    /** One key per Homey, made once and kept on this device. */
    private fun linkKey(): String {
        val h = selected.value ?: return ""
        val name = "link.${h.id}"
        secure.getString(name, null)?.takeIf { it.isNotEmpty() }?.let { return it }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val key = bytes.joinToString("") { "%02x".format(it) }
        secure.edit().putString(name, key).apply()
        return key
    }

    /** Public endpoint of the Weekdot Homey app: local address first, then Homey's cloud address. */
    private fun publicRequest(method: String, path: String, body: JsonObject?): String {
        val h = selected.value ?: throw HomeyError(t("Choose your Homey first."))
        var bases = listOfNotNull(h.localUrlSecure, h.remoteUrl)
        if (bases.isEmpty()) bases = listOf("https://${h.id}.connect.athom.com")
        // 1.1.1: local address failed recently (e.g. a DNS filter blocks homeylocal.com)? Go straight to the cloud.
        val downKey = "localDownUntil.${h.id}"
        if (bases.size > 1 && h.localUrlSecure != null && System.currentTimeMillis() < prefs.getLong(downKey, 0)) {
            bases = bases.drop(1)
            step("→ via Homey Cloud (local address not reachable)")
        }
        var last: Exception = IOException(t("Homey could not be reached (%@). Try again later.", "0"))
        for ((i, base) in bases.withIndex()) {
            val isLocal = base == h.localUrlSecure && bases.size > 1
            try {
                val (code, text) = http(method, base.trimEnd('/') + "/api/app/$APP_ID$path", body?.toString(), "application/json", null,
                    if (i == 0 && bases.size > 1) 4000 else 25000)
                if (isLocal) prefs.edit().remove(downKey).apply()
                if (code in 200..299) return text
                if (code == 404) throw HomeyError(t("Install the Weekdot app on your Homey first."), "missing")
                val msg = runCatching { json.parseToJsonElement(text).let { el -> (el as? JsonObject)?.let { it.str("error") ?: it.str("message") } ?: (el as? JsonPrimitive)?.contentOrNull } }.getOrNull() ?: text.take(200)
                if (msg.contains("already_linked")) throw HomeyError(t("This Homey is already linked with another Weekdot. Unlink it in the settings of the Weekdot app on your Homey."), "linked")
                throw HomeyError(if (msg.isBlank()) t("Homey could not be reached (%@). Try again later.", code.toString()) else "Homey ($code): $msg")
            } catch (e: HomeyError) {
                throw e
            } catch (e: Exception) {
                if (isLocal) {
                    // not an error: the cloud address is tried next; skip the local one for 3 hours
                    prefs.edit().putLong(downKey, System.currentTimeMillis() + 3 * 3600_000L).apply()
                    step("… local address not reachable (" + e.message + "), trying Homey Cloud")
                } else {
                    step("… " + (runCatching { URL(base).host }.getOrNull() ?: "Homey") + ": " + e.message)
                }
                last = e
            }
        }
        throw last
    }

    private fun tokens(): Tokens? = secure.getString("tokens", null)?.let { runCatching { json.decodeFromString<Tokens>(it) }.getOrNull() }

    private fun validAccess(): String {
        val t0 = tokens() ?: throw HomeyError(t("Sign in to Homey again."))
        if (t0.expires > System.currentTimeMillis() + 60_000) return t0.access
        exchange(mapOf("grant_type" to "refresh_token", "refresh_token" to t0.refresh))
        return tokens()?.access ?: throw HomeyError(t("Sign in to Homey again."))
    }

    private fun exchange(form: Map<String, String>) {
        val all = form + mapOf("client_id" to CLIENT_ID, "client_secret" to CLIENT_SECRET)
        val body = all.entries.joinToString("&") { enc(it.key) + "=" + enc(it.value) }
        val basic = Base64.encodeToString("$CLIENT_ID:$CLIENT_SECRET".toByteArray(), Base64.NO_WRAP)
        val (code, text) = http("POST", "$CLOUD/oauth2/token", body, "application/x-www-form-urlencoded", "Basic $basic", 25000)
        if (code == 400 || code == 401) {
            if (form["grant_type"] == "refresh_token") { signOut(); throw HomeyError(t("Sign in to Homey again.")) }
            throw HomeyError(t("Homey could not be reached (%@). Try again later.", code.toString()))
        }
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        val access = obj?.str("access_token") ?: throw HomeyError(t("Homey could not be reached (%@). Try again later.", code.toString()))
        val refresh = obj.str("refresh_token") ?: tokens()?.refresh ?: ""
        val expires = System.currentTimeMillis() + ((obj["expires_in"] as? JsonPrimitive)?.intOrNull ?: 3600) * 1000L
        secure.edit().putString("tokens", json.encodeToString(Tokens(access, refresh, expires))).apply()
        _signedIn.value = true
    }

    private fun cloudRequest(method: String, path: String, retried: Boolean = false): String {
        val (code, text) = http(method, CLOUD + path, null, null, "Bearer " + validAccess(), 25000)
        if (code == 401 && !retried) {
            tokens()?.let { secure.edit().putString("tokens", json.encodeToString(it.copy(expires = 0))).apply() }
            return cloudRequest(method, path, true)
        }
        if (code !in 200..299) throw HomeyError("Homey ($code): " + text.take(200))
        return text
    }

    private fun http(method: String, url: String, body: String?, type: String?, auth: String?, timeout: Int): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = timeout; c.readTimeout = timeout
        auth?.let { c.setRequestProperty("Authorization", it) }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", type ?: "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        return try {
            val code = c.responseCode
            val stream = if (code in 200..399) c.inputStream else c.errorStream
            code to (stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
        } finally { c.disconnect() }
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull

    companion object {
        const val APP_ID = "nl.lrvdlinden.weekdot"
        const val APP_STORE = "https://homey.app/en-nl/app/nl.lrvdlinden.weekdot/Weekdot/test/"
        const val REDIRECT = "https://weekdot.com/homey/callback/"
        private const val CLOUD = "https://api.athom.com"
        private const val CLIENT_ID = "6ae4b72af352fa45ed000fd5"
        private const val CLIENT_SECRET = "6bad81ea917153b8ca528b185f93380d"
        val deviceName: String get() = Build.MODEL ?: "Android"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}
