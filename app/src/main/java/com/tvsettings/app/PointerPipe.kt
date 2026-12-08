package com.tvsettings.app

import android.content.Context
import android.os.SystemClock
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom

/**
 * Pointer commands for the accessibility cursor. They go to PointerInjector, a daemon of its own: Shizuku starts it
 * once (like remapd) and it keeps running without Shizuku, on a loopback port that only this app's token opens. It
 * exits after a few idle minutes; the next press starts it again while Shizuku is up. When the daemon can't be reached,
 * each call falls back to the per-command shell (Shizuku), and returns false when neither works.
 */
object PointerPipe {
    private const val PORT = 47813
    private const val RETRY_MS = 10_000L

    private val lock = Any()
    @Volatile private var socket: Socket? = null
    private var out: OutputStream? = null
    private var reader: BufferedReader? = null
    private var retryAt = 0L

    // a press can reach a pointer: the daemon is connected, or Shizuku can start it
    fun ready(): Boolean = socket != null || ShizukuManager.isReady

    // The secret that opens the daemon's port: made once, kept in this app's private preferences
    private fun token(context: Context): String {
        val prefs = context.getSharedPreferences("pointer", Context.MODE_PRIVATE)
        prefs.getString("token", null)?.let { return it }
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val made = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString("token", made).apply()
        return made
    }

    private fun close() {
        runCatching { socket?.close() }
        socket = null
        out = null
        reader = null
    }

    private fun connect(context: Context): Boolean {
        close()
        return try {
            val s = Socket()
            s.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 300)
            s.tcpNoDelay = true
            s.soTimeout = 2000
            val o = s.getOutputStream()
            val r = BufferedReader(InputStreamReader(s.getInputStream()))
            o.write((token(context) + "\n").toByteArray())
            o.flush()
            if (r.readLine() == "READY") {
                socket = s
                out = o
                reader = r
                true
            } else {
                s.close()
                false
            }
        } catch (_: IOException) {
            false
        }
    }

    // Shizuku starts the daemon once; it then runs on its own
    private fun start(context: Context): Boolean {
        if (!ShizukuManager.isReady || SystemClock.uptimeMillis() < retryAt) return false
        AppLog.d("pointer", "starting the pointer daemon")
        Shell.startPointerDaemon(context.packageCodePath, PORT, token(context))
        repeat(12) {
            if (connect(context)) {
                AppLog.d("pointer", "daemon up")
                return true
            }
            Thread.sleep(150)
        }
        retryAt = SystemClock.uptimeMillis() + RETRY_MS
        AppLog.d("pointer", "daemon didn't start")
        return false
    }

    // The daemon's reply, or null when the connection is gone
    private fun exchange(line: String): String? = try {
        val o = out
        val r = reader
        if (o == null || r == null) {
            null
        } else {
            o.write((line + "\n").toByteArray())
            o.flush()
            r.readLine()
        }
    } catch (_: IOException) {
        null
    }

    private fun send(context: Context, line: String): Boolean = synchronized(lock) {
        var reply = exchange(line)
        if (reply == null) {
            // not connected, or the daemon went away: reconnect, or start it (Shizuku)
            if (connect(context) || start(context)) reply = exchange(line)
        }
        reply == "ok"
    }

    /** Starts the daemon when it isn't up and Shizuku is (after boot, or when Shizuku comes back). Otherwise does nothing. */
    fun keepAlive(context: Context) = synchronized(lock) {
        if (socket == null && ShizukuManager.isReady) connect(context) || start(context)
    }

    /** Asks the daemon to exit now (it also exits on its own when idle), so its memory is free when the mouse is off. */
    fun stop() = synchronized(lock) {
        runCatching {
            out?.write("X\n".toByteArray())
            out?.flush()
        }
        close()
    }

    fun motion(context: Context, action: String, x: Int, y: Int): Boolean {
        val code = when (action) {
            "DOWN" -> "D"
            "UP" -> "U"
            else -> "M"
        }
        return send(context, "$code $x $y") || (ShizukuManager.isReady && Shell.motion(action, x, y).ok)
    }

    fun tap(context: Context, x: Int, y: Int): Boolean =
        send(context, "C $x $y") || (ShizukuManager.isReady && Shell.tap(x, y).ok)

    fun swipe(context: Context, x1: Int, y1: Int, x2: Int, y2: Int, ms: Int): Boolean =
        send(context, "S $x1 $y1 $x2 $y2 $ms") || (ShizukuManager.isReady && Shell.swipe(x1, y1, x2, y2, ms).ok)
}
