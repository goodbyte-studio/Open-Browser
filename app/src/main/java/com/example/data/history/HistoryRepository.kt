package com.example.data.history

import com.example.core.model.HOME_URL
import com.example.core.url.UrlResolver
import com.example.data.db.HistoryDao
import com.example.data.db.HistoryEntity
import com.example.data.db.TopSiteRecord
import kotlinx.coroutines.flow.Flow

enum class HistoryRange(val label: String) {
    LAST_HOUR("Last hour"),
    LAST_24_HOURS("Last 24 hours"),
    LAST_7_DAYS("Last 7 days"),
    ALL_TIME("All time"),
}

class HistoryRepository(
    private val historyDao: HistoryDao,
) {
    val recentHistory: Flow<List<HistoryEntity>> = historyDao.observeRecent(limit = 500)

    fun observeTopSites(limit: Int = 8): Flow<List<TopSiteRecord>> =
        historyDao.observeTopSites(limit)

    /**
     * Records a web visit while deduplicating rapid reloads or consecutive visits
     * to the exact same URL inside [dedupeWindowMs] (default 5 minutes).
     */
    suspend fun recordVisit(
        rawUrl: String,
        rawTitle: String?,
        favicon: ByteArray? = null,
        nowMs: Long = System.currentTimeMillis(),
        dedupeWindowMs: Long = DEFAULT_DEDUPE_WINDOW_MS,
    ) {
        if (!isRecordableUrl(rawUrl)) return
        val normalizedUrl = UrlResolver.normalizeBookmarkUrl(rawUrl)
        val domain = UrlResolver.formatDisplayHost(normalizedUrl)
        val cleanTitle = rawTitle?.trim()?.takeIf { it.isNotBlank() } ?: domain

        val latestForUrl = historyDao.getLatestForUrl(normalizedUrl)
        if (latestForUrl != null && (nowMs - latestForUrl.visitedAt) in 0L..dedupeWindowMs) {
            historyDao.updateVisit(
                id = latestForUrl.id,
                title = cleanTitle,
                visitedAt = nowMs,
            )
            if (favicon != null && favicon.isNotEmpty()) {
                historyDao.updateFaviconForUrl(normalizedUrl, favicon)
            }
            return
        }

        historyDao.insert(
            HistoryEntity(
                url = normalizedUrl,
                title = cleanTitle,
                domain = domain,
                favicon = favicon,
                visitedAt = nowMs,
            )
        )
    }

    suspend fun updateTitleIfLatest(rawUrl: String, rawTitle: String?) {
        val cleanTitle = rawTitle?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (!isRecordableUrl(rawUrl)) return
        val normalizedUrl = UrlResolver.normalizeBookmarkUrl(rawUrl)
        val latest = historyDao.getLatestForUrl(normalizedUrl) ?: return
        if (latest.title != cleanTitle) {
            historyDao.updateTitle(latest.id, cleanTitle)
        }
    }

    suspend fun updateFavicon(rawUrl: String, favicon: ByteArray) {
        if (!isRecordableUrl(rawUrl) || favicon.isEmpty()) return
        val normalizedUrl = UrlResolver.normalizeBookmarkUrl(rawUrl)
        historyDao.updateFaviconForUrl(normalizedUrl, favicon)
    }

    suspend fun deleteEntry(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clearRange(range: HistoryRange, nowMs: Long = System.currentTimeMillis()) {
        when (range) {
            HistoryRange.LAST_HOUR -> historyDao.deleteSince(nowMs - HOUR_MS)
            HistoryRange.LAST_24_HOURS -> historyDao.deleteSince(nowMs - DAY_MS)
            HistoryRange.LAST_7_DAYS -> historyDao.deleteSince(nowMs - 7L * DAY_MS)
            HistoryRange.ALL_TIME -> historyDao.deleteAll()
        }
    }

    suspend fun clearAll() {
        historyDao.deleteAll()
    }

    companion object {
        const val DEFAULT_DEDUPE_WINDOW_MS = 5L * 60L * 1000L
        private const val HOUR_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * HOUR_MS

        fun isRecordableUrl(url: String?): Boolean {
            if (url.isNullOrBlank() || url.equals(HOME_URL, ignoreCase = true)) return false
            val lower = url.trim().lowercase()
            return lower.startsWith("http://") || lower.startsWith("https://")
        }
    }
}
