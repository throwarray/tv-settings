package com.tvsettings.app

import android.content.Context

// Button remapping through remapd, Stickman's daemon (MIT, Mohamed Nofal; see THIRD_PARTY.md).
// It runs under Shizuku's shell. Without Shizuku the accessibility Home redirect stays in charge.
object RemapEngine {
    private const val DIR = "/data/local/tmp/stickman"
    private const val REMOTE = "Amazon Fire TV Remote"
    private const val PREFS = "remap_engine"
    // Linux input codes for Home: KEY_HOME, KEY_HOMEPAGE
    private val HOME_CODES = listOf(102, 172)
    // Play/Pause: a double press toggles the remote mouse (remapd draws it as a real HID pointer when it can)
    private const val MOUSE_TOGGLE_CODE = 164
    // True while remapd is up. The accessibility path stays off while it is, and comes back if it goes down.
    @Volatile private var up = false

    // The engine owns Home and the mouse toggle: TVSettings's accessibility versions stand down.
    fun active(context: Context): Boolean = up && enabled(context) && ShizukuManager.isReady

    // remapd also runs for the mouse alone: only with Home remap on does it own Home, else the accessibility redirect keeps it
    fun ownsHome(context: Context): Boolean = active(context) && homeRemapping(context)

    // remapd owns Home for auto (while it runs) and remap; off and accessibility leave Home to the redirect or nothing
    fun homeRemapping(context: Context): Boolean =
        OverlayPrefs.homeBackend(context).let { it == MouseBackend.AUTO || it == MouseBackend.REMAP }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)


    // The engine runs while Home remap or the remote mouse is on
    fun enabled(context: Context): Boolean = remapperOn(context) && (homeRemapping(context) || mouseOn(context))

    // Off: Stickman or another remapper owns the remote. Home then falls back to accessibility and the mouse is off.
    fun remapperOn(context: Context): Boolean = prefs(context).getBoolean("remapper", true)

    fun setRemapperOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("remapper", on).apply()
        if (on && enabled(context)) restart(context) else stop()
    }

    // Stop, wait until the old remapd is really gone, then start a fresh one with the current rules
    // After an update the binary and its files are new: a running engine is started again
    fun restartIfEnabled(context: Context): Boolean = enabled(context) && ShizukuManager.isReady && restart(context)

    fun restart(context: Context): Boolean {
        stop()
        for (i in 0 until 15) {
            if (!running()) break
            Thread.sleep(200)
        }
        return start(context, OverlayPrefs.homeLaunchTarget(context))
    }

    // Brings the engine in line with the settings: started when wanted, stopped when nothing needs it
    fun sync(context: Context): Boolean {
        val launch = OverlayPrefs.homeLaunchTarget(context)
        if (!enabled(context)) return if (up) stop() else true
        // already running: rewrite the rules (Home remap on or off, the mouse toggle) instead of leaving the old ones
        if (ShizukuManager.isReady && running()) return updateRules(context, launch)
        return start(context, launch)
    }

    fun running(): Boolean = Shell.pidAlive("$DIR/remapd.pid", "remapd")

    // remap.conf v2 lines: "<code> <layer> <action>"
    // Linux code for the remote's Recents key, from getevent -l
    const val RECENT_CODE = 748   // 0x02ec from getevent -l

    // Recents: off, auto, remap or accessibility, as Home is handled
    fun recentsBackend(context: Context): String = prefs(context).getString("recents_backend", MouseBackend.AUTO) ?: MouseBackend.AUTO

    fun setRecentsBackend(context: Context, backend: String) {
        prefs(context).edit().putString("recents_backend", backend).apply()
        updateRules(context, OverlayPrefs.homeLaunchTarget(context))
    }

    // remapd owns the recents key while it runs, for auto and remap
    fun recentsRemapping(context: Context): Boolean =
        recentsBackend(context).let { it == MouseBackend.AUTO || it == MouseBackend.REMAP }

    // the accessibility key handler takes the key when remapd doesn't
    fun recentsByAccessibility(context: Context): Boolean =
        recentsBackend(context).let { it == MouseBackend.AUTO || it == MouseBackend.ACCESSIBILITY } &&
            !(active(context) && recentsRemapping(context))

    fun doubleMs(context: Context): Int = prefs(context).getInt("double_ms", 250)
    fun holdMs(context: Context): Int = prefs(context).getInt("hold_ms", 600)

    // Written into the rules file; remapd picks them up when the file changes
    fun setTiming(context: Context, doubleMs: Int, holdMs: Int) {
        prefs(context).edit().putInt("double_ms", doubleMs).putInt("hold_ms", holdMs).apply()
        updateRules(context, OverlayPrefs.homeLaunchTarget(context))
    }


    // The recents activity to intercept (the one the key stands for); empty means the platform key
    fun recentsIntercept(context: Context): String = prefs(context).getString("recents_intercept", "") ?: ""

    fun setRecentsIntercept(context: Context, component: String): Boolean {
        prefs(context).edit().putString("recents_intercept", component).apply()
        return true
    }

    // The activity the recents key opens; empty means the platform recents key
    fun recentsTarget(context: Context): String = prefs(context).getString("recents_target", "") ?: ""

    // false when the redirect would be the intercepted activity itself (it would loop)
    // The same activity as the intercept is allowed: the key then relaunches it fresh (see OverlayService)
    fun setRecentsTarget(context: Context, component: String): Boolean {
        prefs(context).edit().putString("recents_target", component).apply()
        updateRules(context, OverlayPrefs.homeLaunchTarget(context))
        return true
    }

    private fun noLaunch(launch: String) = ShellText.component(launch) == null

    // Home opens the launcher the way a Home press does (HOME category); Play/Pause double press toggles the mouse
    private fun rules(context: Context, launch: String): List<String> {
        // one tap: the custom launcher; double press: the stock (FTV) home, as the accessibility path does
        val stock = OverlayPrefs.homeRedirectTarget(context)
        val start = "sh am start -a android.intent.action.MAIN -c android.intent.category.HOME -f 0x10200000 -n"
        val stockTarget = ShellText.component(stock)
        // Home is mapped only while Home remap is on: remapd can also be running for the mouse alone
        // and only with a launch target: without one home.sh doesn't exist, and Home would do nothing
        val home = if (!homeRemapping(context) || noLaunch(launch)) emptyList() else
            HOME_CODES.flatMap { code -> listOfNotNull("$code tap sh $DIR/home.sh", stockTarget?.let { "$code double $start $it" }) }
        // Play/Pause's double press toggles the remap pointer only when the remap pointer is the backend;
        // otherwise the key passes through to the accessibility cursor
        val mouse = if (MouseBackend.resolve(context) == MouseBackend.REMAP) {
            listOf("$MOUSE_TOGGLE_CODE double act mouse_toggle")
        } else {
            emptyList()
        }
        // KEYCODE_APP_SWITCH (187): the platform recents key, the same on every device
        val recentRule = when {
            !recentsRemapping(context) -> emptyList()
            // -f 0x14000000: new task, clear top: a relaunch, so an activity stuck offline starts again
            ShellText.component(recentsTarget(context)) != null -> listOf("$RECENT_CODE tap sh am start -f 0x14000000 -n ${recentsTarget(context)}")
            else -> listOf("$RECENT_CODE tap sh input keyevent 187")
        }
        // Order matters: remapd before this version sends any unknown "set" name to hold_ms, so mouse_speed comes
        // first and hold_ms last. Then an older libremapd.so still ends with the right hold time.
        val timing = listOf(
            "set mouse_speed ${OverlayPrefs.speedPercent(context)}",
            "set double_ms ${doubleMs(context)}",
            "set hold_ms ${holdMs(context)}",
        )
        return timing + home + mouse + recentRule
    }

    // remapd on the shell's side: the extracted native library if it exists, else copied out of the APK.
    private fun binaryPath(context: Context): String? {
        val native = context.applicationInfo.nativeLibraryDir + "/libremapd.so"
        if (Shell.fileExists(native)) return native
        val staged = context.getExternalFilesDir(null)?.resolve("remapd") ?: return null
        java.util.zip.ZipFile(context.packageCodePath).use { zip ->
            val entry = zip.getEntry("lib/armeabi-v7a/libremapd.so") ?: return null
            zip.getInputStream(entry).use { input -> staged.outputStream().use { input.copyTo(it) } }
        }
        val dest = "$DIR/remapd"
        return dest.takeIf { Shell.installExecutable(staged.path, DIR, dest) }
    }

    // Why the last start failed, for the toast
    var lastError = ""
        private set

    private fun logTail(): String =
        Shell.logTail("RemapD", 3).ifEmpty { "no RemapD log lines" }

    fun start(context: Context, launch: String): Boolean {
        lastError = ""
        if (!ShizukuManager.isReady) {
            lastError = "Shizuku isn't running"
            return false
        }
        if (running()) {
            up = true
            return true
        }
        val lib = binaryPath(context)
        if (lib == null) {
            lastError = "remapd not found in the APK or the native library folder"
            return false
        }
        val conf = rules(context, launch).joinToString(" ") { "'$it'" }
        val steps = listOf(
            "mkdir -p $DIR",
            "printf '%s' '${context.packageCodePath}' > $DIR/apk",
            "printf '%s\\n' $conf > $DIR/remap.conf",
            homeScriptWrite(launch),
            "( setsid $lib $DIR/remap.conf '$REMOTE' $DIR/remapd.pid || $lib $DIR/remap.conf '$REMOTE' $DIR/remapd.pid ) </dev/null >/dev/null 2>&1 &",
        )
        if (!Shell.script(steps).ok) {
            lastError = "couldn't write to $DIR"
            return false
        }
        repeat(40) {
            if (running()) {
                up = true
                return true
            }
            Thread.sleep(200)
        }
        lastError = "remapd exited: " + logTail()
        return false
    }

    // Used when the Advanced page opens: restart the engine after a reboot or a crash, if it was turned on.
    fun ensure(context: Context, launch: String) {
        up = running()
        // a running remapd may have older rules (before a rule was added): rewrite them every time
        if (up) Shell.script(listOf(homeScriptWrite(launch), rulesWrite(context, launch)))
        sync(context)
    }

    // The script behind the Home tap. Wake and One Touch Play only when the screen is asleep: sent to an awake TV they
    // switch input (a Roku then goes to its own home). The launcher opens either way.
    private fun homeScriptWrite(launch: String): String {
        // a name that isn't a plain package/class writes nothing: Home keeps its last script
        val target = ShellText.component(launch) ?: return ":"
        return ShellText.writeFile(
            "$DIR/home.sh",
            "if ! dumpsys power 2>/dev/null | grep -q mWakefulness=Awake; then input keyevent KEYCODE_WAKEUP >/dev/null 2>&1; cmd hdmi_control onetouchplay >/dev/null 2>&1; fi; am start -a android.intent.action.MAIN -c android.intent.category.HOME -f 0x10200000 -n $target",
            executable = true,
        )
    }

    private fun rulesWrite(context: Context, launch: String): String =
        ShellText.writeFile("$DIR/remap.conf", rules(context, launch).joinToString("\n"))

    // Applies a new launch target to a running engine. remapd re-reads remap.conf when it changes.
    fun updateRules(context: Context, launch: String): Boolean {
        if (!enabled(context) || !ShizukuManager.isReady || !running()) return false
        up = true
        return Shell.script(listOf(homeScriptWrite(launch), rulesWrite(context, launch))).ok
    }

    private const val MOUSE_CMD = "$DIR/mouse.cmd"

    fun mouseOn(context: Context): Boolean = prefs(context).getBoolean("mouse_on", false)

    // remapd reads "on" / "off" from mouse.cmd (the same file Stickman's app writes) and consumes it
    fun setMouse(context: Context, on: Boolean): Boolean {
        prefs(context).edit().putBoolean("mouse_on", on).apply()
        val running = sync(context)
        return running && Shell.writeText(MOUSE_CMD, if (on) "on" else "off").ok
    }

    // Clears the remap mouse's flag without starting or stopping anything
    fun clearMouse(context: Context) {
        prefs(context).edit().putBoolean("mouse_on", false).apply()
        if (running()) Shell.writeText(MOUSE_CMD, "off")
    }

    fun stop(): Boolean {
        up = false
        return Shell.killPid("$DIR/remapd.pid", "remapd")
    }
}
