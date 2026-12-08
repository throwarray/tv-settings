package com.tvsettings.app

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The weather from Open-Meteo (no key). The forecast point is the current location, the mock location, or custom
 * coordinates. Celsius is fetched and converted on screen, so the unit switch shows at once.
 */
object Weather {
    const val SOURCE_CURRENT = "current"
    const val SOURCE_MOCK = "mock"
    const val SOURCE_CUSTOM = "custom"

    class Now(val tempC: Double, val code: Int, val at: Long)

    private fun prefs(context: Context) = context.getSharedPreferences("tvsettings", Context.MODE_PRIVATE)

    // Off until the user turns it on: the forecast needs a location, and nothing is fetched or scheduled before that
    fun enabled(context: Context): Boolean = prefs(context).getBoolean("weather_on", false)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean("weather_on", on).apply()

    fun source(context: Context): String = prefs(context).getString("weather_source", SOURCE_CURRENT) ?: SOURCE_CURRENT
    fun setSource(context: Context, source: String) = prefs(context).edit().putString("weather_source", source).apply()

    fun fahrenheit(context: Context): Boolean = prefs(context).getBoolean("weather_f", false)
    fun setFahrenheit(context: Context, on: Boolean) = prefs(context).edit().putBoolean("weather_f", on).apply()

    fun intervalMinutes(context: Context): Int = prefs(context).getInt("weather_minutes", 60)
    fun setIntervalMinutes(context: Context, minutes: Int) = prefs(context).edit().putInt("weather_minutes", minutes).apply()

    fun customLat(context: Context): String = prefs(context).getString("weather_lat", "") ?: ""
    fun customLon(context: Context): String = prefs(context).getString("weather_lon", "") ?: ""
    fun setCustom(context: Context, lat: String, lon: String) =
        prefs(context).edit().putString("weather_lat", lat).putString("weather_lon", lon).apply()

    fun cached(context: Context): Now? {
        val p = prefs(context)
        if (!p.contains("wx_at")) return null
        return Now(p.getFloat("wx_temp", 0f).toDouble(), p.getInt("wx_code", -1), p.getLong("wx_at", 0L))
    }

    fun displayTemp(context: Context, tempC: Double): String =
        if (fahrenheit(context)) "%.0f\u00B0F".format(tempC * 9 / 5 + 32) else "%.0f\u00B0C".format(tempC)

    @SuppressLint("MissingPermission")
    private fun coordinates(context: Context): Pair<Double, Double>? = when (source(context)) {
        SOURCE_MOCK -> MockLocation.coordinates(context)
        SOURCE_CUSTOM -> customLat(context).toDoubleOrNull()?.let { lat ->
            customLon(context).toDoubleOrNull()?.let { lon -> lat to lon }
        }
        else -> lastKnownFix(context)
    }

    // Where the map opens: the current location, else the mock point
    fun mapStart(context: Context): Pair<Double, Double> = lastKnownFix(context) ?: MockLocation.coordinates(context)

    fun lastKnownFix(context: Context): Pair<Double, Double>? = runCatching {
        val manager = context.getSystemService(LocationManager::class.java)
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let { it.latitude to it.longitude }
    }.getOrNull()

    fun place(context: Context): String? = prefs(context).getString("wx_place", "")?.takeIf { it.isNotEmpty() }

    // The city name for the point, where the system can give one (Open-Meteo gives coordinates only)
    @Suppress("DEPRECATION")
    private fun placeName(context: Context, lat: Double, lon: Double): String? =
        runCatching {
            android.location.Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()
                ?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
        }.getOrNull() ?: reversePlace(lat, lon)

    // OpenStreetMap's reverse lookup: one request per refresh, identified as this app as its usage policy asks
    private fun reversePlace(lat: Double, lon: Double): String? = runCatching {
        val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&lat=%.4f&lon=%.4f".format(lat, lon)
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("User-Agent", "TVSettings/1.0 (Fire TV settings app)")
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            if (connection.responseCode != 200) return@runCatching null
            val address = JSONObject(connection.inputStream.bufferedReader().readText()).optJSONObject("address")
                ?: return@runCatching null
            listOf("city", "town", "village", "municipality", "county", "state").firstNotNullOfOrNull { address.optString(it).takeIf { s -> s.isNotEmpty() } }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    // Blocking (network). Null on success, else the reason for the screen.
    fun refresh(context: Context): String? {
        if (!enabled(context)) return "Weather is off: turn it on in Advanced"
        val (lat, lon) = coordinates(context)
            ?: return "No location: grant location access, or pick another source"
        val url = "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code"
            .format(lat, lon)
        val body = try {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                if (connection.responseCode != 200) return "The weather service answered ${connection.responseCode}"
                connection.inputStream.bufferedReader().readText()
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            return "No connection: ${e.javaClass.simpleName}"
        }
        val current = try {
            JSONObject(body).getJSONObject("current")
        } catch (e: Exception) {
            return "Unexpected reply from the weather service"
        }
        prefs(context).edit()
            .putFloat("wx_temp", current.getDouble("temperature_2m").toFloat())
            .putInt("wx_code", current.getInt("weather_code"))
            .putLong("wx_at", System.currentTimeMillis())
            .putString("wx_place", placeName(context, lat, lon) ?: "")
            .apply()
        WeatherWidget.refresh(context)
        return null
    }

    // WMO weather codes, as the words the widget shows
    fun condition(code: Int): Int = when (code) {
        0, 1 -> R.string.wx_clear
        2, 3 -> R.string.wx_cloudy
        45, 48 -> R.string.wx_fog
        in 51..57 -> R.string.wx_drizzle
        in 61..67, in 80..82 -> R.string.wx_rain
        in 71..77, in 85..86 -> R.string.wx_snow
        in 95..99 -> R.string.wx_storm
        else -> R.string.wx_unknown
    }

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(WeatherWidget.ACTION_REFRESH).setClass(context, WeatherWidget::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    // Repeats at the chosen interval; called while a weather widget is on the home screen
    fun schedule(context: Context) {
        if (!enabled(context) || !WeatherWidget.hasWidgets(context)) return cancel(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val every = intervalMinutes(context) * 60_000L
        alarms.cancel(refreshIntent(context))
        alarms.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + every, every, refreshIntent(context))
    }

    fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
}
