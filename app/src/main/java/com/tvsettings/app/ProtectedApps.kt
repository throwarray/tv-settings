package com.tvsettings.app

import android.content.Context

/**
 * Packages Android refused to force-stop. The system doesn't say which packages are protected, so the first refusal is
 * what we learn; the label stays after that.
 */
object ProtectedApps {
    private const val KEY = "protected_apps"

    private fun prefs(context: Context) = context.getSharedPreferences("tvsettings", Context.MODE_PRIVATE)

    fun mark(context: Context, pkg: String) {
        val now = prefs(context).getStringSet(KEY, emptySet()).orEmpty() + pkg
        prefs(context).edit().putStringSet(KEY, now).apply()
    }

    fun isMarked(context: Context, pkg: String): Boolean = prefs(context).getStringSet(KEY, emptySet()).orEmpty().contains(pkg)
}
