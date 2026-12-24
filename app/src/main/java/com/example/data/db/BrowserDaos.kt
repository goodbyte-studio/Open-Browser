package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY position ASC, updatedAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE isPinned = 1 ORDER BY pinnedPosition ASC, updatedAt DESC")
    fun observePinned(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE isPinned = 1 ORDER BY pinnedPosition ASC, updatedAt DESC LIMIT :limit")
    fun observeStartPagePinned(limit: Int = 8): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :normalizedUrl LIMIT 1")
    fun observeByUrl(normalizedUrl: String): Flow<BookmarkEntity?>

    @Query("SELECT * FROM bookmarks WHERE url = :normalizedUrl LIMIT 1")
    suspend fun findByUrl(normalizedUrl: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookmarkEntity?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM bookmarks WHERE (:folderId IS NULL AND folderId IS NULL) OR folderId = :folderId")
    suspend fun nextPositionInFolder(folderId: Long?): Int

    @Query("SELECT COALESCE(MAX(pinnedPosition), -1) + 1 FROM bookmarks WHERE isPinned = 1")
    suspend fun nextPinnedPosition(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BookmarkEntity): Long

    @Update
    suspend fun update(entity: BookmarkEntity)

    @Delete
    suspend fun delete(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookmarks SET isPinned = :isPinned, pinnedPosition = :pinnedPosition, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinnedWithPosition(id: Long, isPinned: Boolean, pinnedPosition: Int, updatedAt: Long)

    @Query("UPDATE bookmarks SET folderId = :folderId, position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, position: Int, updatedAt: Long)

    @Query("UPDATE bookmarks SET visitCount = visitCount + 1, updatedAt = :updatedAt WHERE url = :normalizedUrl")
    suspend fun incrementVisitCount(normalizedUrl: String, updatedAt: Long)

    @Query("UPDATE bookmarks SET favicon = :favicon WHERE url = :normalizedUrl")
    suspend fun updateFavicon(normalizedUrl: String, favicon: ByteArray)

    @Query("UPDATE bookmarks SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int)

    @Query("UPDATE bookmarks SET pinnedPosition = :pinnedPosition WHERE id = :id")
    suspend fun updatePinnedPosition(id: Long, pinnedPosition: Int)

    @Transaction
    suspend fun reorderBookmarks(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updatePosition(id, index)
        }
    }

    @Transaction
    suspend fun reorderPinnedBookmarks(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updatePinnedPosition(id, index)
        }
    }
}

@Dao
interface BookmarkFolderDao {
    @Query("SELECT * FROM bookmark_folders ORDER BY position ASC, createdAt ASC")
    fun observeAll(): Flow<List<BookmarkFolderEntity>>

    @Query("SELECT * FROM bookmark_folders WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookmarkFolderEntity?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM bookmark_folders WHERE (:parentId IS NULL AND parentFolderId IS NULL) OR parentFolderId = :parentId")
    suspend fun nextPosition(parentId: Long?): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BookmarkFolderEntity): Long

    @Update
    suspend fun update(entity: BookmarkFolderEntity)

    @Query("UPDATE bookmark_folders SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long)

    @Query("DELETE FROM bookmark_folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface StoredSiteDao {
    @Query("SELECT * FROM stored_sites ORDER BY lastVisitedAt DESC")
    fun observeAll(): Flow<List<StoredSiteEntity>>

    @Query("SELECT * FROM stored_sites ORDER BY lastVisitedAt DESC")
    suspend fun getAll(): List<StoredSiteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StoredSiteEntity)

    @Query("DELETE FROM stored_sites WHERE origin = :origin")
    suspend fun deleteByOrigin(origin: String)

    @Query("DELETE FROM stored_sites")
    suspend fun deleteAll()
}

@Dao
interface BrowserTabDao {
    @Query("SELECT * FROM browser_tabs ORDER BY position ASC, lastAccessedAt ASC")
    fun observeAll(): Flow<List<BrowserTabEntity>>

    @Query("SELECT * FROM browser_tabs ORDER BY position ASC, lastAccessedAt ASC")
    suspend fun getAll(): List<BrowserTabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BrowserTabEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<BrowserTabEntity>)

    @Query("DELETE FROM browser_tabs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM browser_tabs")
    suspend fun deleteAll()

    @Query("UPDATE browser_tabs SET isActive = (id = :activeTabId)")
    suspend fun setActiveTab(activeTabId: String)

    @Query("UPDATE browser_tabs SET favicon = :favicon WHERE id = :id")
    suspend fun updateFavicon(id: String, favicon: ByteArray)

    @Query("UPDATE browser_tabs SET scrollY = :scrollY WHERE id = :id")
    suspend fun updateScrollY(id: String, scrollY: Int)

    @Transaction
    suspend fun replaceAll(tabs: List<BrowserTabEntity>) {
        deleteAll()
        if (tabs.isNotEmpty()) {
            upsertAll(tabs)
        }
    }
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries ORDER BY visitedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history_entries ORDER BY visitedAt DESC LIMIT 1")
    suspend fun getLatest(): HistoryEntity?

    @Query("SELECT * FROM history_entries WHERE url = :url ORDER BY visitedAt DESC LIMIT 1")
    suspend fun getLatestForUrl(url: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: HistoryEntity): Long

    @Query("UPDATE history_entries SET title = :title, visitedAt = :visitedAt WHERE id = :id")
    suspend fun updateVisit(id: Long, title: String, visitedAt: Long)

    @Query("UPDATE history_entries SET title = :title WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String)

    @Query("UPDATE history_entries SET favicon = :favicon WHERE url = :url")
    suspend fun updateFaviconForUrl(url: String, favicon: ByteArray)

    @Query("DELETE FROM history_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history_entries WHERE visitedAt >= :sinceTimestamp")
    suspend fun deleteSince(sinceTimestamp: Long)

    @Query("DELETE FROM history_entries")
    suspend fun deleteAll()

    @Query(
        """
        SELECT h.domain AS domain,
               h.url AS url,
               h.title AS title,
               COALESCE(
                   h.favicon,
                   (
                       SELECT h3.favicon
                       FROM history_entries h3
                       WHERE h3.domain = agg.domain AND h3.favicon IS NOT NULL
                       ORDER BY h3.visitedAt DESC, h3.id DESC
                       LIMIT 1
                   )
               ) AS favicon,
               agg.visitCount AS visitCount,
               agg.lastVisitedAt AS lastVisitedAt
        FROM history_entries h
        INNER JOIN (
            SELECT domain,
                   COUNT(*) AS visitCount,
                   MAX(visitedAt) AS lastVisitedAt
            FROM history_entries
            WHERE domain != ''
            GROUP BY domain
        ) agg ON h.id = (
            SELECT h2.id
            FROM history_entries h2
            WHERE h2.domain = agg.domain
            ORDER BY h2.visitedAt DESC, h2.id DESC
            LIMIT 1
        )
        ORDER BY agg.visitCount DESC, agg.lastVisitedAt DESC
        LIMIT :limit
        """
    )
    fun observeTopSites(limit: Int = 8): Flow<List<TopSiteRecord>>
}

data class TopSiteRecord(
    val domain: String,
    val url: String,
    val title: String,
    val favicon: ByteArray?,
    val visitCount: Int,
    val lastVisitedAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TopSiteRecord) return false
        return domain == other.domain &&
            url == other.url &&
            title == other.title &&
            favicon.contentEquals(other.favicon) &&
            visitCount == other.visitCount &&
            lastVisitedAt == other.lastVisitedAt
    }

    override fun hashCode(): Int {
        var result = domain.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + visitCount
        result = 31 * result + lastVisitedAt.hashCode()
        return result
    }
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    suspend fun getAll(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE systemDownloadId = :systemId LIMIT 1")
    suspend fun findBySystemId(systemId: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'RUNNING', 'PAUSED')")
    suspend fun getActive(): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()
}

@Dao
interface UserscriptDao {
    @Query("SELECT * FROM userscripts ORDER BY installedAt DESC")
    fun observeAll(): Flow<List<UserscriptEntity>>

    @Query("SELECT * FROM userscripts WHERE isEnabled = 1 ORDER BY installedAt ASC")
    fun observeEnabled(): Flow<List<UserscriptEntity>>

    @Query("SELECT * FROM userscripts WHERE isEnabled = 1 ORDER BY installedAt ASC")
    suspend fun getEnabled(): List<UserscriptEntity>

    @Query("SELECT * FROM userscripts WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserscriptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: UserscriptEntity): Long

    @Update
    suspend fun update(entity: UserscriptEntity)

    @Query("UPDATE userscripts SET isEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM userscripts WHERE id = :id")
    suspend fun deleteById(id: Long)
}
