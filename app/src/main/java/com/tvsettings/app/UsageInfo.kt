package com.tvsettings.app

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process

/** Usage of one app, from the usage stats and network stats services. Needs usage access granted to this app. */
object UsageInfo {
    private const val DAY = 86_400_000L

    class Stats(
        val lastUsed: Long,
        val todayMs: Long, val weekMs: Long,         // time in front
        val runTodayMs: Long, val runWeekMs: Long,   // time running as a foreground service (Android 10+)
        val netTodayBytes: Long, val netWeekBytes: Long,
    )

    fun allowed(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun load(context: Context, pkg: String): Stats? {
        if (!allowed(context)) return null
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val today = usage.queryAndAggregateUsageStats(now - DAY, now)[pkg]
        val week = usage.queryAndAggregateUsageStats(now - 7 * DAY, now)[pkg]
        val uid = runCatching { context.packageManager.getApplicationInfo(pkg, 0).uid }.getOrDefault(-1)
        val nsm = context.getSystemService(NetworkStatsManager::class.java)
        return Stats(
            lastUsed = week?.lastTimeUsed ?: 0L,
            todayMs = today?.totalTimeInForeground ?: 0L,
            weekMs = week?.totalTimeInForeground ?: 0L,
            runTodayMs = running(today),
            runWeekMs = running(week),
            netTodayBytes = networkBytes(nsm, uid, now - DAY, now),
            netWeekBytes = networkBytes(nsm, uid, now - 7 * DAY, now),
        )
    }

    private fun running(stats: android.app.usage.UsageStats?): Long =
        if (Build.VERSION.SDK_INT >= 29) stats?.totalTimeForegroundServiceUsed ?: 0L else 0L

    // Wi-Fi and wired traffic (a TV has no mobile data). Each network type is read on its own; one failing doesn't hide the other.
    private fun networkBytes(nsm: NetworkStatsManager?, uid: Int, start: Long, end: Long): Long {
        if (nsm == null || uid < 0) return 0L
        var total = 0L
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_ETHERNET)) {
            runCatching {
                nsm.queryDetailsForUid(type, null, start, end, uid).use { stats: NetworkStats ->
                    val bucket = NetworkStats.Bucket()
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(bucket)
                        total += bucket.rxBytes + bucket.txBytes
                    }
                }
            }
        }
        return total
    }
}
