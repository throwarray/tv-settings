package com.tvsettings.app

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Application log for the remapper, mouse, Home and boot. Two capped files (current and previous), each about
 * [MAX_BYTES]; nothing is kept in memory. Turning logging off stops writing and keeps what is there until cleared.
 */
object AppLog {
    private const val MAX_BYTES = 96L * 1024
    private const val TAIL_BYTES = 16L * 1024
    private const val CURRENT = "tvsettings.log"
    private const val PREVIOUS = "tvsettings.log.1"
    private const val PREFS = "tvsettings"
    private const val ON = "log_on"

    private var appContext: Context? = null
    private val lock = Any()
    private val stamp = ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US) }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun enabled(): Boolean =
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getBoolean(ON, true) ?: false

    fun setEnabled(on: Boolean) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(ON, on)?.apply()
    }

    private fun file(name: String): File? = appContext?.let { File(it.filesDir, name) }

    fun d(tag: String, message: String) {
        if (!enabled()) return
        val current = file(CURRENT) ?: return
        val line = stamp.get().format(Date()) + " " + tag + ": " + message + "\n"
        synchronized(lock) {
            if (current.length() > MAX_BYTES) {
                val previous = File(current.parentFile, PREVIOUS)
                previous.delete()
                current.renameTo(previous)
            }
            current.appendText(line)
        }
    }

    /** The last lines of the current log, read from its end so the file is never loaded whole. */
    fun tail(maxLines: Int = 40): List<String> {
        val current = file(CURRENT) ?: return emptyList()
        if (!current.exists()) return emptyList()
        val bytes = RandomAccessFile(current, "r").use { raf ->
            val start = (raf.length() - TAIL_BYTES).coerceAtLeast(0L)
            raf.seek(start)
            ByteArray((raf.length() - start).toInt()).also { raf.readFully(it) }
        }
        return String(bytes, Charsets.UTF_8).lines().filter { it.isNotBlank() }.takeLast(maxLines)
    }

    /** Both generations, oldest first, for copying. Bounded by the two caps. */
    fun copyText(): String =
        listOfNotNull(file(PREVIOUS), file(CURRENT)).filter { it.exists() }.joinToString("") { it.readText() }

    fun clear() {
        synchronized(lock) {
            file(CURRENT)?.delete()
            file(PREVIOUS)?.delete()
        }
    }
}
