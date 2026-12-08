package com.tvsettings.app

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build

/**
 * A launcher shortcut that presses a key through Shizuku. It goes through LaunchTrampolineActivity, which leaves the
 * screen first so its black window isn't in front when the key lands, then sends the key from the shell.
 */
object KeyShortcut {
    const val GUIDE = 172   // KeyEvent.KEYCODE_GUIDE

    // The allowlist entry for a key, checked by the trampoline
    fun allowKey(code: Int) = "key/$code"

    fun add(context: Context, code: Int, label: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        ActivityPrefs.allowShortcut(context, allowKey(code))
        val intent = Intent(context, LaunchTrampolineActivity::class.java)
            .setAction(LaunchTrampolineActivity.ACTION)
            .putExtra("keycode", code)
        val info = ShortcutInfo.Builder(context, "key:$code")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(Icon.createWithBitmap(FrozenShortcut.appIcon(context, context.packageName)))
            .setIntent(intent)
            .build()
        return sm.requestPinShortcut(info, null)
    }
}
