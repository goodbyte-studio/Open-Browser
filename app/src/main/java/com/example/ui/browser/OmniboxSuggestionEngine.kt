package com.example.ui.browser

import androidx.compose.runtime.Immutable
import com.example.core.model.HOME_URL
import com.example.core.model.SearchEngine
import com.example.core.url.UrlResolver
import com.example.data.db.BookmarkEntity
import com.example.data.db.HistoryEntity

enum class OmniboxSuggestionKind {
    DIRECT_URL,
    SEARCH_QUERY,
    BOOKMARK,
    HISTORY,
}

@Immutable
data class OmniboxSuggestion(
    val id: String,
    val kind: OmniboxSuggestionKind,
    val title: String,
    val subtitle: String,
    val targetUrl: String,
    val fillText: String,
    val favicon: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OmniboxSuggestion) return false
        return id == other.id &&
            kind == other.kind &&
            title == other.title &&
            subtitle == other.subtitle &&
            targetUrl == other.targetUrl &&
            fillText == other.fillText &&
            favicon.contentEquals(other.favicon)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + subtitle.hashCode()
        result = 31 * result + targetUrl.hashCode()
        result = 31 * result + fillText.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * Pure Kotlin suggestion ranker for the omnibox. Combines direct URL navigation,
 * default search engine query, matching bookmarks, and recent browsing history
 * with deduplication and deterministic relevance ordering.
 */
object OmniboxSuggestionEngine {

    fun buildSuggestions(
        rawQuery: String,
        searchEngine: SearchEngine,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>,
        maxSuggestions: Int = 8,
    ): List<OmniboxSuggestion> {
        val query = rawQuery.trim()
        val queryLower = query.lowercase()
        val results = mutableListOf<OmniboxSuggestion>()
        val seenUrls = mutableSetOf<String>()

        fun addUnique(suggestion: OmniboxSuggestion): Boolean {
            val normalizedKey = when (suggestion.kind) {
                OmniboxSuggestionKind.SEARCH_QUERY -> "search:${suggestion.title.lowercase()}"
                else -> UrlResolver.normalizeBookmarkUrl(suggestion.targetUrl).lowercase()
            }
            if (normalizedKey.isBlank() || !seenUrls.add(normalizedKey)) return false
            results.add(suggestion)
            return true
        }

        // Empty query: show top pinned/recent bookmarks followed by recent unique history
        if (query.isEmpty()) {
            bookmarks
                .sortedWith(compareByDescending<BookmarkEntity> { it.isPinned }.thenByDescending { it.visitCount })
                .forEach { bookmark ->
                    if (results.size >= maxSuggestions) return results
                    val displayHost = UrlResolver.formatDisplayHost(bookmark.url).ifBlank { bookmark.url }
                    addUnique(
                        OmniboxSuggestion(
                            id = "bm_${bookmark.id}",
                            kind = OmniboxSuggestionKind.BOOKMARK,
                            title = bookmark.title.ifBlank { displayHost },
                            subtitle = displayHost,
                            targetUrl = bookmark.url,
                            fillText = bookmark.url,
                            favicon = bookmark.favicon,
                        )
                    )
                }

            history.forEach { entry ->
                if (results.size >= maxSuggestions) return results
                if (entry.url.equals(HOME_URL, ignoreCase = true)) return@forEach
                val displayHost = entry.domain.ifBlank { UrlResolver.formatDisplayHost(entry.url) }
                addUnique(
                    OmniboxSuggestion(
                        id = "hi_${entry.id}",
                        kind = OmniboxSuggestionKind.HISTORY,
                        title = entry.title.ifBlank { displayHost },
                        subtitle = entry.url,
                        targetUrl = entry.url,
                        fillText = entry.url,
                        favicon = entry.favicon,
                    )
                )
            }
            return results
        }

        // Non-empty query: first offer direct URL or default search row
        val resolved = UrlResolver.resolve(query, searchEngine)
        val looksLikeUrl = !resolved.startsWith(searchEngine.searchUrlPrefix) &&
            !resolved.equals(HOME_URL, ignoreCase = true)

        if (looksLikeUrl) {
            addUnique(
                OmniboxSuggestion(
                    id = "direct_$resolved",
                    kind = OmniboxSuggestionKind.DIRECT_URL,
                    title = UrlResolver.formatDisplayHost(resolved).ifBlank { query },
                    subtitle = resolved,
                    targetUrl = resolved,
                    fillText = query,
                )
            )
        } else {
            addUnique(
                OmniboxSuggestion(
                    id = "search_$queryLower",
                    kind = OmniboxSuggestionKind.SEARCH_QUERY,
                    title = query,
                    subtitle = "Search with ${searchEngine.displayName}",
                    targetUrl = resolved,
                    fillText = query,
                )
            )
        }

        // Score bookmarks ahead of history for matching ties
        val scoredBookmarks = bookmarks.mapNotNull { bookmark ->
            val score = matchScore(
                queryLower = queryLower,
                title = bookmark.title,
                url = bookmark.url,
                host = UrlResolver.extractHost(bookmark.url).orEmpty(),
                isBookmark = true,
                visitCount = bookmark.visitCount,
            )
            if (score <= 0) null else bookmark to score
        }.sortedByDescending { it.second }

        val scoredHistory = history.mapNotNull { entry ->
            if (entry.url.equals(HOME_URL, ignoreCase = true)) return@mapNotNull null
            val score = matchScore(
                queryLower = queryLower,
                title = entry.title,
                url = entry.url,
                host = entry.domain.ifBlank { UrlResolver.extractHost(entry.url).orEmpty() },
                isBookmark = false,
                visitCount = 0,
            )
            if (score <= 0) null else entry to score
        }.sortedWith(
            compareByDescending<Pair<HistoryEntity, Int>> { it.second }
                .thenByDescending { it.first.visitedAt }
        )

        for ((bookmark, _) in scoredBookmarks) {
            if (results.size >= maxSuggestions) break
            addUnique(
                OmniboxSuggestion(
                    id = "bm_${bookmark.id}",
                    kind = OmniboxSuggestionKind.BOOKMARK,
                    title = bookmark.title.ifBlank { UrlResolver.formatDisplayHost(bookmark.url) },
                    subtitle = bookmark.url,
                    targetUrl = bookmark.url,
                    fillText = bookmark.url,
                    favicon = bookmark.favicon,
                )
            )
        }

        for ((entry, _) in scoredHistory) {
            if (results.size >= maxSuggestions) break
            val fallbackHost = entry.domain.ifBlank { UrlResolver.formatDisplayHost(entry.url) }
            addUnique(
                OmniboxSuggestion(
                    id = "hi_${entry.id}",
                    kind = OmniboxSuggestionKind.HISTORY,
                    title = entry.title.ifBlank { fallbackHost },
                    subtitle = entry.url,
                    targetUrl = entry.url,
                    fillText = entry.url,
                    favicon = entry.favicon,
                )
            )
        }

        // If user typed a URL-like query, still include a fallback search row at the bottom
        if (looksLikeUrl && results.size < maxSuggestions) {
            val searchUrl = UrlResolver.resolve(query, searchEngine)
            // Construct explicit search URL even when query looks like a domain
            val encoded = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8.name())
            val explicitSearchUrl = "${searchEngine.searchUrlPrefix}$encoded"
            if (explicitSearchUrl != searchUrl || !looksLikeUrl) {
                addUnique(
                    OmniboxSuggestion(
                        id = "search_$queryLower",
                        kind = OmniboxSuggestionKind.SEARCH_QUERY,
                        title = query,
                        subtitle = "Search with ${searchEngine.displayName}",
                        targetUrl = explicitSearchUrl,
                        fillText = query,
                    )
                )
            }
        }

        return results.take(maxSuggestions)
    }

    private fun matchScore(
        queryLower: String,
        title: String,
        url: String,
        host: String,
        isBookmark: Boolean,
        visitCount: Int,
    ): Int {
        val titleLower = title.lowercase()
        val urlLower = url.lowercase()
        val hostLower = host.lowercase()

        var score = 0
        when {
            hostLower == queryLower -> score = 100
            hostLower.startsWith(queryLower) -> score = 85
            titleLower.startsWith(queryLower) -> score = 75
            hostLower.contains(queryLower) -> score = 60
            titleLower.contains(queryLower) -> score = 50
            urlLower.contains(queryLower) -> score = 35
            else -> return 0
        }
        if (isBookmark) score += 20
        score += visitCount.coerceAtMost(10)
        return score
    }
}
