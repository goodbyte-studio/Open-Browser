package com.example.ui.browser

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Lightweight, strictly in-memory LRU cache holding scaled RGB_565 tab preview thumbnails.
 *
 * Previews are never written to disk and are evicted automatically under the byte budget
 * (default 4 MiB) or cleared when tabs close, browsing data is wiped, or memory is trimmed.
 * Bitmaps are deliberately not recycled synchronously on eviction so Compose never attempts
 * to draw a recycled bitmap during an in-flight frame.
 */
class TabThumbnailCache(
    maxSizeBytes: Int = DEFAULT_MAX_SIZE_BYTES,
) {
    private val cache = object : LruCache<String, Bitmap>(maxSizeBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    fun put(tabId: String, bitmap: Bitmap) {
        if (tabId.isBlank() || bitmap.isRecycled) return
        cache.put(tabId, bitmap)
        _version.update { it + 1 }
    }

    @Synchronized
    fun get(tabId: String): Bitmap? {
        val bitmap = cache.get(tabId) ?: return null
        return if (bitmap.isRecycled) {
            cache.remove(tabId)
            null
        } else {
            bitmap
        }
    }

    @Synchronized
    fun remove(tabId: String) {
        if (cache.remove(tabId) != null) {
            _version.update { it + 1 }
        }
    }

    @Synchronized
    fun retainOnly(openTabIds: Set<String>) {
        val snapshotKeys = cache.snapshot().keys.toList()
        var changed = false
        for (key in snapshotKeys) {
            if (key !in openTabIds) {
                cache.remove(key)
                changed = true
            }
        }
        if (changed) {
            _version.update { it + 1 }
        }
    }

    @Synchronized
    fun clear() {
        val hadItems = cache.size() > 0
        cache.evictAll()
        if (hadItems) {
            _version.update { it + 1 }
        }
    }

    @Synchronized
    fun byteCount(): Int = cache.size()

    companion object {
        const val DEFAULT_MAX_SIZE_BYTES: Int = 4 * 1024 * 1024
    }
}
