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

    @Query("SELECT * FROM bookmarks WHERE isPinned = 1 ORDER BY position ASC, updatedAt DESC")
    fun observePinned(): Flow<List<BookmarkEntity>>

    @Query(
        "SELECT * FROM bookmarks ORDER BY isPinned DESC, visitCount DESC, updatedAt DESC LIMIT :limit"
    )
    fun observeStartPageShortcuts(limit: Int = 8): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :normalizedUrl LIMIT 1")
    fun observeByUrl(normalizedUrl: String): Flow<BookmarkEntity?>

    @Query("SELECT * FROM bookmarks WHERE url = :normalizedUrl LIMIT 1")
    suspend fun findByUrl(normalizedUrl: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookmarkEntity?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM bookmarks WHERE (:folderId IS NULL AND folderId IS NULL) OR folderId = :folderId")
    suspend fun nextPositionInFolder(folderId: Long?): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BookmarkEntity): Long

    @Update
    suspend fun update(entity: BookmarkEntity)

    @Delete
    suspend fun delete(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookmarks SET isPinned = :isPinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: Long, isPinned: Boolean, updatedAt: Long)

    @Query("UPDATE bookmarks SET folderId = :folderId, position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, position: Int, updatedAt: Long)

    @Query("UPDATE bookmarks SET visitCount = visitCount + 1, updatedAt = :updatedAt WHERE url = :normalizedUrl")
    suspend fun incrementVisitCount(normalizedUrl: String, updatedAt: Long)

    @Query("UPDATE bookmarks SET favicon = :favicon WHERE url = :normalizedUrl")
    suspend fun updateFavicon(normalizedUrl: String, favicon: ByteArray)

    @Query("UPDATE bookmarks SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int)

    @Transaction
    suspend fun reorderBookmarks(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updatePosition(id, index)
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

    @Query("UPDATE bookmark_folders SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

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
