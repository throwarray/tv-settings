package com.tvsettings.app

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Icons for the app list and the pickers, capped by count: enough for a full screen of rows plus a margin for scrolling.
 * Icons are small, so the count is what keeps memory predictable.
 */
object IconCache {
    private val cache = LruCache<String, Bitmap>(128)

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun image(key: String): ImageBitmap? = cache.get(key)?.asImageBitmap()
}
