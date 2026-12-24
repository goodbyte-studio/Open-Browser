package com.example.data.bookmarks

import com.example.core.url.UrlResolver
import com.example.data.db.BookmarkDao
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderDao
import com.example.data.db.BookmarkFolderEntity
import com.example.data.db.StoredSiteDao
import com.example.data.db.StoredSiteEntity
import kotlinx.coroutines.flow.Flow

sealed interface SaveBookmarkResult {
    data class Saved(val id: Long) : SaveBookmarkResult
    data class Updated(val id: Long) : SaveBookmarkResult
    data class DuplicateExists(val existing: BookmarkEntity) : SaveBookmarkResult
    data class InvalidUrl(val message: String) : SaveBookmarkResult
}

class BookmarkRepository(
    private val bookmarkDao: BookmarkDao,
    private val folderDao: BookmarkFolderDao,
) {
    val allBookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val pinnedBookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observePinned()
    val allFolders: Flow<List<BookmarkFolderEntity>> = folderDao.observeAll()

    fun observeStartPageShortcuts(limit: Int = 8): Flow<List<BookmarkEntity>> =
        bookmarkDao.observeStartPagePinned(limit)

    fun observeByUrl(rawUrl: String): Flow<BookmarkEntity?> =
        bookmarkDao.observeByUrl(UrlResolver.normalizeBookmarkUrl(rawUrl))

    suspend fun findByUrl(rawUrl: String): BookmarkEntity? =
        bookmarkDao.findByUrl(UrlResolver.normalizeBookmarkUrl(rawUrl))

    suspend fun saveNewBookmark(
        title: String,
        rawUrl: String,
        folderId: Long?,
        isPinned: Boolean,
        favicon: ByteArray? = null,
    ): SaveBookmarkResult {
        val normalizedUrl = UrlResolver.normalizeBookmarkUrl(rawUrl)
        if (!isValidWebUrl(normalizedUrl)) {
            return SaveBookmarkResult.InvalidUrl("Enter a valid http:// or https:// URL")
        }
        val existing = bookmarkDao.findByUrl(normalizedUrl)
        if (existing != null) {
            return SaveBookmarkResult.DuplicateExists(existing)
        }
        val now = System.currentTimeMillis()
        val position = bookmarkDao.nextPositionInFolder(folderId)
        val pinnedPosition = if (isPinned) bookmarkDao.nextPinnedPosition() else 0
        val cleanTitle = title.trim().ifBlank { UrlResolver.formatDisplayHost(normalizedUrl) }
        val id = bookmarkDao.insert(
            BookmarkEntity(
                title = cleanTitle,
                url = normalizedUrl,
                folderId = folderId,
                favicon = favicon,
                createdAt = now,
                updatedAt = now,
                position = position,
                pinnedPosition = pinnedPosition,
                isPinned = isPinned,
            )
        )
        return SaveBookmarkResult.Saved(id)
    }

    suspend fun updateBookmark(
        existing: BookmarkEntity,
        title: String,
        rawUrl: String,
        folderId: Long?,
        isPinned: Boolean,
        favicon: ByteArray? = existing.favicon,
    ): SaveBookmarkResult {
        val normalizedUrl = UrlResolver.normalizeBookmarkUrl(rawUrl)
        if (!isValidWebUrl(normalizedUrl)) {
            return SaveBookmarkResult.InvalidUrl("Enter a valid http:// or https:// URL")
        }
        val conflict = bookmarkDao.findByUrl(normalizedUrl)
        if (conflict != null && conflict.id != existing.id) {
            return SaveBookmarkResult.DuplicateExists(conflict)
        }
        val cleanTitle = title.trim().ifBlank { UrlResolver.formatDisplayHost(normalizedUrl) }
        val pinnedPosition = when {
            isPinned && !existing.isPinned -> bookmarkDao.nextPinnedPosition()
            isPinned -> existing.pinnedPosition
            else -> 0
        }
        val updated = existing.copy(
            title = cleanTitle,
            url = normalizedUrl,
            folderId = folderId,
            favicon = favicon ?: existing.favicon,
            updatedAt = System.currentTimeMillis(),
            pinnedPosition = pinnedPosition,
            isPinned = isPinned,
        )
        bookmarkDao.update(updated)
        return SaveBookmarkResult.Updated(existing.id)
    }

    suspend fun togglePinned(bookmark: BookmarkEntity) {
        val nowPinned = !bookmark.isPinned
        val nextPos = if (nowPinned) bookmarkDao.nextPinnedPosition() else 0
        bookmarkDao.setPinnedWithPosition(
            id = bookmark.id,
            isPinned = nowPinned,
            pinnedPosition = nextPos,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun moveBookmark(bookmarkId: Long, targetFolderId: Long?) {
        val position = bookmarkDao.nextPositionInFolder(targetFolderId)
        bookmarkDao.moveToFolder(
            id = bookmarkId,
            folderId = targetFolderId,
            position = position,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.deleteById(bookmarkId)
    }

    suspend fun reorderBookmarks(orderedIds: List<Long>) {
        bookmarkDao.reorderBookmarks(orderedIds)
    }

    suspend fun reorderPinnedBookmarks(orderedIds: List<Long>) {
        bookmarkDao.reorderPinnedBookmarks(orderedIds)
    }

    suspend fun recordVisit(rawUrl: String) {
        val normalized = UrlResolver.normalizeBookmarkUrl(rawUrl)
        if (normalized.isNotBlank()) {
            bookmarkDao.incrementVisitCount(normalized, System.currentTimeMillis())
        }
    }

    suspend fun updateFavicon(rawUrl: String, faviconBytes: ByteArray) {
        val normalized = UrlResolver.normalizeBookmarkUrl(rawUrl)
        if (normalized.isNotBlank()) {
            bookmarkDao.updateFavicon(normalized, faviconBytes)
        }
    }

    suspend fun createFolder(name: String, parentFolderId: Long?): Long? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val position = folderDao.nextPosition(parentFolderId)
        return folderDao.insert(
            BookmarkFolderEntity(
                name = trimmed,
                parentFolderId = parentFolderId,
                position = position,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun renameFolder(folderId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        folderDao.rename(folderId, trimmed, System.currentTimeMillis())
    }

    suspend fun deleteFolder(folderId: Long) {
        folderDao.deleteById(folderId)
    }

    private fun isValidWebUrl(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.startsWith("https://") || lower.startsWith("http://")) &&
            !UrlResolver.extractHost(url).isNullOrBlank()
    }
}

class StoredSiteRepository(
    private val storedSiteDao: StoredSiteDao,
) {
    val allSites: Flow<List<StoredSiteEntity>> = storedSiteDao.observeAll()

    suspend fun recordVisitedOrigin(rawUrl: String) {
        val origin = UrlResolver.extractOrigin(rawUrl) ?: return
        val host = UrlResolver.extractHost(origin) ?: return
        storedSiteDao.upsert(
            StoredSiteEntity(
                origin = origin,
                host = host,
                lastVisitedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeOrigin(origin: String) {
        storedSiteDao.deleteByOrigin(origin)
    }

    suspend fun clearAll() {
        storedSiteDao.deleteAll()
    }
}
