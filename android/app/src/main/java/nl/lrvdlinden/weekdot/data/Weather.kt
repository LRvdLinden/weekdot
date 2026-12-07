package nl.lrvdlinden.weekdot.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nl.lrvdlinden.weekdot.core.SettingsStore
import nl.lrvdlinden.weekdot.core.TemperatureUnit
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale

/**
 * Daily weather for the week and day views. The Apple app uses Apple WeatherKit; on Android the forecast comes from
 * Open-Meteo (free, no account, no tracking), for the town in the settings or the approximate device location.
 */
class WeatherService(private val context: Context, private val settings: SettingsStore) {
    data class Day(val date: LocalDate, val code: Int, val max: Double, val min: Double) {
        val symbol: String get() = symbolFor(code)
        val maxText: String get() = "${Math.round(max)}°"
    }

    private val _days = MutableStateFlow<Map<LocalDate, Day>>(emptyMap())
    val days: StateFlow<Map<LocalDate, Day>> = _days
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    var place: String? = null
        private set
    private var loadedKey: String? = null
    private var loadedAt = 0L

    fun forecast(day: LocalDate): Day? = _days.value[day]

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        val s = settings.value
        if (!s.showWeather) { _days.value = emptyMap(); return@withContext }
        val key = "${s.weatherCity}|${s.temperatureUnit}"
        if (!force && key == loadedKey && System.currentTimeMillis() - loadedAt < 2 * 3600_000L && _days.value.isNotEmpty()) return@withContext
        _loading.value = true
        try {
            val loc = location(s.weatherCity) ?: return@withContext
            val fahrenheit = when (s.temperatureUnit) {
                TemperatureUnit.FAHRENHEIT -> true
                TemperatureUnit.CELSIUS -> false
                TemperatureUnit.SYSTEM -> Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")
            }
            val url = "https://api.open-meteo.com/v1/forecast?latitude=${loc.first}&longitude=${loc.second}" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=16" +
                (if (fahrenheit) "&temperature_unit=fahrenheit" else "")
            val obj = Json.parseToJsonElement(get(url)).jsonObject["daily"]?.jsonObject ?: return@withContext
            val dates = obj["time"]!!.jsonArray.map { LocalDate.parse(it.jsonPrimitive.content) }
            val codes = obj["weather_code"]!!.jsonArray
            val max = obj["temperature_2m_max"]!!.jsonArray
            val min = obj["temperature_2m_min"]!!.jsonArray
            _days.value = dates.indices.associate { i ->
                dates[i] to Day(dates[i], codes[i].jsonPrimitive.int, max[i].jsonPrimitive.double, min[i].jsonPrimitive.double)
            }
            loadedKey = key
            loadedAt = System.currentTimeMillis()
        } catch (_: Exception) {
        } finally {
            _loading.value = false
        }
    }

    /** Latitude/longitude of the town, or of the last known (approximate) device location. */
    @SuppressLint("MissingPermission")
    private fun location(city: String): Pair<Double, Double>? {
        if (city.isNotBlank()) {
            val q = URLEncoder.encode(city.trim(), "UTF-8")
            val res = Json.parseToJsonElement(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=${Locale.getDefault().language}")).jsonObject
            val first = (res["results"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return null
            place = first["name"]?.jsonPrimitive?.content
            return first["latitude"]!!.jsonPrimitive.double to first["longitude"]!!.jsonPrimitive.double
        }
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            ?: return null
        place = null
        // rounded: the forecast doesn't need the exact spot
        return Math.round(loc.latitude * 100) / 100.0 to Math.round(loc.longitude * 100) / 100.0
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "Weekdot/Android")
        return try { c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } } finally { c.disconnect() }
    }

    companion object {
        /** WMO weather code → symbol. */
        fun symbolFor(code: Int): String = when (code) {
            0 -> "☀️"
            1 -> "🌤️"
            2 -> "⛅"
            3 -> "☁️"
            45, 48 -> "🌫️"
            51, 53, 55, 56, 57 -> "🌦️"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
            71, 73, 75, 77, 85, 86 -> "🌨️"
            95, 96, 99 -> "⛈️"
            else -> "🌡️"
        }
    }
}
