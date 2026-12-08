package com.tvsettings.app

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager

/** Bytes per package over the last week on wifi and wired networks. Needs usage access; empty without it. */
object NetUsage {
    private const val WEEK_MS = 7 * 86_400_000L

    fun weekByPackage(context: Context): Map<String, Long> {
        if (!UsageInfo.allowed(context)) return emptyMap()
        val manager = context.getSystemService(NetworkStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val byUid = HashMap<Int, Long>()
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_ETHERNET)) {
            runCatching {
                manager.querySummary(type, null, now - WEEK_MS, now).use { stats: NetworkStats ->
                    val bucket = NetworkStats.Bucket()
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(bucket)
                        byUid[bucket.uid] = (byUid[bucket.uid] ?: 0L) + bucket.rxBytes + bucket.txBytes
                    }
                }
            }
        }
        val byPackage = HashMap<String, Long>()
        for ((uid, bytes) in byUid) {
            context.packageManager.getPackagesForUid(uid)?.forEach { pkg ->
                byPackage[pkg] = (byPackage[pkg] ?: 0L) + bytes
            }
        }
        return byPackage
    }
}
