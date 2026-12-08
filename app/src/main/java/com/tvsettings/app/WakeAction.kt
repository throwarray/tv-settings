package com.tvsettings.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * What happens when the screen comes back on. Handled by: off, auto or accessibility (both react through the
 * accessibility service's screen-on receiver), or log only. The app and activity to open, and the static overlay
 * on top of it, are chosen separately. Nothing runs during the boot window: a boot launch is not a wake.
 */
object WakeAction {
    const val MODE_OFF = "off"
    const val MODE_APP = "app"
    const val MODE_HOME = "home"

    const val HANDLER_OFF = "off"
    const val HANDLER_AUTO = "auto"
    const val HANDLER_ACCESSIBILITY = "accessibility"

    private fun prefs(context: Context) = context.getSharedPreferences("tvsettings", Context.MODE_PRIVATE)

    // Off is not a handler any more: the handled-by choice is disabled instead while there is nothing to do
    // Accessibility is the only handler for now
    fun handler(context: Context): String = HANDLER_ACCESSIBILITY
    fun setHandler(context: Context, handler: String) = prefs(context).edit().putString("wake_handler", handler).apply()

    fun mode(context: Context): String = prefs(context).getString("wake_mode", MODE_OFF) ?: MODE_OFF
    fun setMode(context: Context, mode: String) = prefs(context).edit().putString("wake_mode", mode).apply()

    fun target(context: Context): String = prefs(context).getString("wake_target", "") ?: ""
    fun setTarget(context: Context, component: String) = prefs(context).edit().putString("wake_target", component).apply()

    fun isStatic(context: Context): Boolean = prefs(context).getBoolean("wake_static", false)
    fun setStatic(context: Context, on: Boolean) = prefs(context).edit().putBoolean("wake_static", on).apply()

    // The accessibility service only listens while something is opened or the static is on
    fun enabled(context: Context): Boolean = mode(context) != MODE_OFF || isStatic(context)

    // Opens the chosen app and activity, underneath the static
    fun launchTarget(context: Context) {
        val component = when (mode(context)) {
            MODE_APP -> target(context)
            MODE_HOME -> OverlayPrefs.homeLaunchTarget(context)
            else -> return
        }
        val intent = ComponentName.unflattenFromString(component)
            ?.let { Intent(Intent.ACTION_MAIN).setComponent(it) } ?: return
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // On screen-on, after the delay. The static, when on, goes on top of whatever opened.
    fun fire(context: Context, showStatic: () -> Unit) {
        if (!enabled(context) || OverlayPrefs.inBootWindow(context)) return
        launchTarget(context)
        if (isStatic(context)) showStatic()
    }

    // The preview button: runs now, without the delay
    fun preview(context: Context) {
        launchTarget(context)
        if (isStatic(context)) overlayServiceInstance?.previewEffect()
    }
}
