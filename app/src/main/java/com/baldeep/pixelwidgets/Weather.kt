package com.baldeep.pixelwidgets

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

/** A place on the clock. With no coordinates it has a time, but no weather. */
data class City(val name: String, val zone: String, val lat: Double?, val lon: Double?, val area: String = "") {
    /** The city's name, where a clock saved before version 3 of [Style] may hold one that the person typed. */
    fun ownName(): String = when {
        lat != null && lon != null -> Weather.known.firstOrNull { abs(it.lat!! - lat) < 0.02 && abs(it.lon!! - lon) < 0.02 }?.name ?: name
        zone.isEmpty() -> "Here"
        else -> zone.substringAfterLast('/').replace('_', ' ')
    }
}

/** The weather at one time. [high] and [low] are those of the city's whole day, [rain] is a chance in percent. */
data class Reading(
    val code: Int, val celsius: Double, val wind: Double, val feels: Double? = null, val humidity: Double? = null,
    val rain: Double? = null, val high: Double? = null, val low: Double? = null,
) {
    /** How much more water the air could hold, in kPa (Tetens). */
    val vpd: Double? get() = humidity?.let { 0.6108 * exp(17.27 * celsius / (celsius + 237.3)) * (1 - it / 100) }
}

/**
 * The weather from Open-Meteo, which needs no key. The only thing that leaves the phone is a city's
 * coordinates, or the letters typed into the city search.
 */
object Weather {
    /** Set by the tests, which have no network. */
    var sample: ((City) -> Reading?)? = null

    private const val HOUR = 3_600_000L
    /** The form in which weather is saved. */
    private const val FORM = 2
    private val ROW = listOf("weather_code", "temperature_2m", "wind_speed_10m", "apparent_temperature", "relative_humidity_2m", "precipitation_probability")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private fun key(lat: Double, lon: Double) = String.format(Locale.US, "%.2f,%.2f", lat, lon)

    private fun get(address: String): String {
        val c = URL(address).openConnection() as HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 5000
        try {
            if (c.responseCode != 200) throw java.io.IOException("status ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Gets each city anew if its weather is older than [maxAge]. What cannot be had stays as it was. */
    suspend fun refresh(ctx: Context, cities: List<City>, maxAge: Long) = withContext(Dispatchers.IO) {
        cities.distinctBy { it.lat to it.lon }.forEach { city ->
            val lat = city.lat ?: return@forEach
            val lon = city.lon ?: return@forEach
            val now = System.currentTimeMillis()
            val old = prefs(ctx).getString(key(lat, lon), null)
            // Weather saved by an older version of the app has no details, so it is not fresh
            if (old != null && JSONObject(old).optInt("form") == FORM && now - JSONObject(old).optLong("at") in 0 until maxAge) return@forEach
            try {
                val fields = "weather_code,temperature_2m,wind_speed_10m,apparent_temperature,relative_humidity_2m"
                val r = JSONObject(
                    get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=$fields&hourly=$fields,precipitation_probability&past_hours=24&forecast_hours=36&timeformat=unixtime&timezone=GMT")
                )
                val current = r.getJSONObject("current")
                current.getInt("weather_code"); current.getDouble("temperature_2m") // without these it is no reading
                val h = r.getJSONObject("hourly")
                val times = h.getJSONArray("time")
                val hours = JSONArray()
                for (i in 0 until times.length()) hours.put(JSONArray().apply { ROW.forEach { put(h.optJSONArray(it)?.opt(i) ?: JSONObject.NULL) } })
                val save = JSONObject().put("form", FORM).put("at", now).put("start", times.getLong(0) * 1000)
                    .put("now", JSONArray().apply { ROW.forEach { put(current.opt(it) ?: JSONObject.NULL) } }).put("hours", hours)
                prefs(ctx).edit().putString(key(lat, lon), save.toString()).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                // Offline: the forecast from the last time goes on
            } catch (e: org.json.JSONException) {
                // A reply of another form: the same
            }
        }
    }

    /** The last reading while it is fresh, then the forecast for this hour, then nothing. */
    fun at(ctx: Context, city: City, now: Long = System.currentTimeMillis()): Reading? {
        sample?.let { return it(city) }
        val o = prefs(ctx).getString(key(city.lat ?: return null, city.lon ?: return null), null)?.let(::JSONObject) ?: return null
        val hours = o.getJSONArray("hours")
        val start = o.getLong("start")
        val hour = hours.optJSONArray(((now - start) / HOUR).toInt())
        val row = (if (now - o.getLong("at") < 45 * 60_000) o.getJSONArray("now") else hour) ?: return null
        if (row.isNull(0) || row.isNull(1)) return null
        fun JSONArray.number(i: Int): Double? = if (isNull(i)) null else optDouble(i).takeIf { !it.isNaN() }
        val zone = if (city.zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(city.zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = (0 until hours.length()).filter { Instant.ofEpochMilli(start + it * HOUR).atZone(zone).toLocalDate() == today }
            .mapNotNull { hours.getJSONArray(it).number(1) }
        val all = if (day.size < 20) emptyList() else day + row.getDouble(1)
        return Reading(
            row.getInt(0), row.getDouble(1), row.number(2) ?: 0.0, row.number(3), row.number(4),
            hour?.number(5), all.maxOrNull(), all.minOrNull(),
        )
    }

    suspend fun search(text: String): List<City> = withContext(Dispatchers.IO) {
        try {
            val all = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=12&name=" + URLEncoder.encode(text, "UTF-8"))).optJSONArray("results") ?: JSONArray()
            List(all.length()) { all.getJSONObject(it) }.filter { it.optString("timezone").isNotEmpty() }.map {
                City(it.getString("name"), it.getString("timezone"), it.getDouble("latitude"), it.getDouble("longitude"),
                    listOf(it.optString("admin1"), it.optString("country")).filter(String::isNotEmpty).joinToString(", "))
            }
        } catch (e: java.io.IOException) {
            emptyList()
        } catch (e: org.json.JSONException) {
            emptyList()
        }
    }

    /** Offered before anything is typed, and without a network. */
    val known = listOf(
        City("Gainesville", "America/New_York", 29.65, -82.32, "Florida, United States"),
        City("Patiala", "Asia/Kolkata", 30.34, 76.39, "Punjab, India"),
        City("Amritsar", "Asia/Kolkata", 31.63, 74.87, "Punjab, India"),
        City("Ludhiana", "Asia/Kolkata", 30.90, 75.86, "Punjab, India"),
        City("Chandigarh", "Asia/Kolkata", 30.74, 76.79, "India"),
        City("Delhi", "Asia/Kolkata", 28.65, 77.23, "India"),
        City("Mumbai", "Asia/Kolkata", 19.07, 72.88, "India"),
        City("Live Oak", "America/New_York", 30.29, -82.98, "Florida, United States"),
        City("New York", "America/New_York", 40.71, -74.01, "United States"),
        City("Chicago", "America/Chicago", 41.85, -87.65, "United States"),
        City("Denver", "America/Denver", 39.74, -104.98, "United States"),
        City("Los Angeles", "America/Los_Angeles", 34.05, -118.24, "United States"),
        City("Toronto", "America/Toronto", 43.71, -79.40, "Canada"),
        City("Vancouver", "America/Vancouver", 49.25, -123.12, "Canada"),
        City("London", "Europe/London", 51.51, -0.13, "United Kingdom"),
        City("Dubai", "Asia/Dubai", 25.08, 55.31, "United Arab Emirates"),
        City("Singapore", "Asia/Singapore", 1.29, 103.85, "Singapore"),
        City("Tokyo", "Asia/Tokyo", 35.69, 139.69, "Japan"),
        City("Sydney", "Australia/Sydney", -33.87, 151.21, "Australia"),
        City("Melbourne", "Australia/Melbourne", -37.81, 144.96, "Australia"),
    )
}
