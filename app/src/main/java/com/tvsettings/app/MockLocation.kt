package com.tvsettings.app

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.util.Locale

object MockLocation {
    private const val PREFS = "tvsettings"
    private const val KEY_ENABLED = "mock_enabled"
    private const val KEY_LAT = "mock_lat"
    private const val KEY_LON = "mock_lon"
    private const val DEFAULT_LAT = "40.7128" // New York
    private const val DEFAULT_LON = "-74.0060"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)
    fun latitude(context: Context): String = prefs(context).getString(KEY_LAT, null) ?: DEFAULT_LAT
    fun longitude(context: Context): String = prefs(context).getString(KEY_LON, null) ?: DEFAULT_LON

    fun coordinates(context: Context): Pair<Double, Double> =
        (latitude(context).toDoubleOrNull() ?: 0.0) to (longitude(context).toDoubleOrNull() ?: 0.0)

    fun setCoordinates(context: Context, latitude: Double, longitude: Double) {
        prefs(context).edit().putString(KEY_LAT, latitude.toString()).putString(KEY_LON, longitude.toString()).apply()
    }

    @Suppress("DEPRECATION")
    private fun isMockApp(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow("android:mock_location", Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow("android:mock_location", Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private const val FINE = "android.permission.ACCESS_FINE_LOCATION"

    // Last known fix from the system, without applying anything. Needs the location permission.
    fun currentLocation(context: Context): String {
        if (context.checkSelfPermission(FINE) != PackageManager.PERMISSION_GRANTED) return "needs the location permission"
        val manager = context.getSystemService(LocationManager::class.java)
        val fix = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull {
                try {
                    manager.getLastKnownLocation(it)
                } catch (_: Exception) {
                    null
                }
            }
            .maxByOrNull { it.time } ?: return "(no fix yet)"
        return String.format(Locale.US, "%.5f, %.5f  %s ±%.0f m", fix.latitude, fix.longitude, fix.provider, fix.accuracy)
    }

    // Blocking; needs Shizuku.
    fun grantLocation(context: Context): Boolean = Shell.permission(context.packageName, FINE, true).ok

    // The accessibility service starts or stops its feed to match (on the main thread, where its handler is)
    fun feedChanged() {
        Handler(Looper.getMainLooper()).post { overlayServiceInstance?.feedChanged() }
    }

    // Blocking. Enabling makes this app the mock-location app (an app-op) through Shizuku, then runs the feed.
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        if (!enabled) {
            prefs(context).edit().putBoolean(KEY_ENABLED, false).apply()
            OverlayPrefs.syncAccessibility(context)
            feedChanged()
            return true
        }
        if (!isMockApp(context)) {
            Shell.appOpsSet(context.packageName, "android:mock_location", "allow")
            for (attempt in 0 until 5) {
                if (isMockApp(context)) break
                Thread.sleep(150)
            }
        }
        if (!isMockApp(context)) return false
        prefs(context).edit().putBoolean(KEY_ENABLED, true).apply()
        OverlayPrefs.syncAccessibility(context)   // keeps the accessibility service bound, which runs the feed
        feedChanged()
        return true
    }
}

/** Feeds the saved coordinates to the GPS and network providers once a second. */
/**
 * The mock location feed, run by the accessibility service (OverlayService): it has no foreground notification, and the
 * system keeps accessibility services bound, so the feed starts with the service and survives the boot without one.
 */
class MockFeed(private val service: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    private var running = false
    private var ready = false
    private var attempts = 0

    private val tick = object : Runnable {
        override fun run() {
            push()
            handler.postDelayed(this, 1000)
        }
    }

    private val retry = Runnable { startTicking() }

    fun start() {
        if (running) return
        running = true
        attempts = 0
        startTicking()
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        handler.removeCallbacks(retry)
        if (ready) {
            val manager = service.getSystemService(LocationManager::class.java)
            providers.forEach { runCatching { manager.removeTestProvider(it) } }
        }
        ready = false
    }

    // The providers can refuse while the system settles: try again for about a minute, then give up
    private fun startTicking() {
        if (!running) return
        if (!ready) ready = setUpProviders()
        if (!ready) {
            if (++attempts > 20) running = false else handler.postDelayed(retry, 3000)
            return
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun setUpProviders(): Boolean {
        val manager = service.getSystemService(LocationManager::class.java)
        return try {
            providers.forEach { name ->
                runCatching { manager.removeTestProvider(name) }
                manager.addTestProvider(
                    name, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE
                )
                manager.setTestProviderEnabled(name, true)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun push() {
        val (lat, lon) = MockLocation.coordinates(service)
        val manager = service.getSystemService(LocationManager::class.java)
        providers.forEach { name ->
            val location = Location(name).apply {
                latitude = lat
                longitude = lon
                altitude = 0.0
                accuracy = 5f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            }
            runCatching { manager.setTestProviderLocation(name, location) }
        }
    }
}
