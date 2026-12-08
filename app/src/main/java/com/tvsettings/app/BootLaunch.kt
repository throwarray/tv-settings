package com.tvsettings.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * The app launched at boot. Handled by:
 *  - accessibility: launches when the accessibility service connects. That is earlier than BOOT_COMPLETED, because the
 *    system binds accessibility services during boot; the VPN dot is drawn from the same connect.
 *  - boot receiver: launches at BOOT_COMPLETED.
 * The launch is an alarm's intent, which system_server sends, so the post-HOME launch delay doesn't hold it back (as
 * dumbtv does for Home). Each boot launches once, and only early in the boot.
 */
object BootLaunch {
    const val ACTION = "com.tvsettings.app.BOOT_LAUNCH"
    const val ACCESSIBILITY = "accessibility"
    const val RECEIVER = "receiver"

    private const val SAFETY_MS = 90_000L
    private const val WINDOW_MS = 10 * 60_000L

    private fun prefs(context: Context) = context.getSharedPreferences("boot_launch", Context.MODE_PRIVATE)

    fun handler(context: Context): String =
        prefs(context).getString("handler", ACCESSIBILITY)?.takeIf { it == ACCESSIBILITY || it == RECEIVER } ?: ACCESSIBILITY

    fun setHandler(context: Context, handler: String) = prefs(context).edit().putString("handler", handler).apply()

    // An earlier version set a system-wide alarm speed-up; this removes it
    fun undoSpeedup(context: Context): Boolean =
        Shell.batch(listOf("settings delete global alarm_manager_constants")).ok

    // Home on boot if set, else the custom app; never this app itself
    fun target(context: Context): ComponentName? {
        val home = if (OverlayPrefs.homeOnBoot(context)) ComponentName.unflattenFromString(OverlayPrefs.homeLaunchTarget(context)) else null
        val chosen = if (BootFlags.get(context, "launch_on")) ComponentName.unflattenFromString(BootFlags.launchTarget(context)) else null
        return (home ?: chosen)?.takeIf { it.packageName != context.packageName }
    }

    // Launches the target, once per boot, and only early in the boot
    fun tryLaunch(context: Context, source: String, direct: Boolean = false) {
        if (SystemClock.elapsedRealtime() > WINDOW_MS) return
        val boot = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0)
        if (prefs(context).getInt("launched_boot", -1) == boot) return
        val component = target(context) ?: return
        prefs(context).edit().putInt("launched_boot", boot).apply()
        AppLog.d("boot", "boot launch from $source")
        val intent = Intent(Intent.ACTION_MAIN).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        // the boot receiver starts it directly: an alarm would wait its minimum lead time
        if (direct) runCatching { context.startActivity(intent) }.onSuccess { return }
        val sent = runCatching {
            context.getSystemService(AlarmManager::class.java).set(
                AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 1, PendingIntent.getActivity(context, 4, intent, flags),
            )
        }.isSuccess
        if (!sent) runCatching { context.startActivity(intent) }
    }

    // The accessibility service connected after boot
    fun onAccessibilityConnected(context: Context) {
        if (handler(context) == ACCESSIBILITY) tryLaunch(context, "accessibility")
    }

    // At BOOT_COMPLETED
    fun arm(context: Context) {
        AppLog.d("boot", "boot completed: handler ${handler(context)}")
        if (handler(context) == RECEIVER) {
            tryLaunch(context, "boot receiver", direct = true)
            return
        }
        alarm(context, SAFETY_MS)
    }

    private fun alarm(context: Context, ms: Long) {
        val intent = Intent(context, BootReceiver::class.java).setAction(ACTION)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        context.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + ms, PendingIntent.getBroadcast(context, 3, intent, flags))
    }
}
