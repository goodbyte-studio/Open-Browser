package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmark_folders",
    foreignKeys = [
        ForeignKey(
            entity = BookmarkFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentFolderId"],
            onDelete = ForeignKey.SET_NULL,
        )
    ],
    indices = [
        Index(value = ["parentFolderId"]),
        Index(value = ["position"]),
    ],
)
data class BookmarkFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val parentFolderId: Long? = null,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookmarkFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        )
    ],
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["folderId"]),
        Index(value = ["isPinned"]),
        Index(value = ["position"]),
        Index(value = ["pinnedPosition"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val folderId: Long? = null,
    val favicon: ByteArray? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val position: Int = 0,
    val pinnedPosition: Int = 0,
    val isPinned: Boolean = false,
    val visitCount: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BookmarkEntity) return false
        return id == other.id &&
            title == other.title &&
            url == other.url &&
            folderId == other.folderId &&
            favicon.contentEquals(other.favicon) &&
            createdAt == other.createdAt &&
            updatedAt == other.updatedAt &&
            position == other.position &&
            pinnedPosition == other.pinnedPosition &&
            isPinned == other.isPinned &&
            visitCount == other.visitCount
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + (folderId?.hashCode() ?: 0)
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + updatedAt.hashCode()
        result = 31 * result + position
        result = 31 * result + pinnedPosition
        result = 31 * result + isPinned.hashCode()
        result = 31 * result + visitCount
        return result
    }
}

@Entity(
    tableName = "stored_sites",
    indices = [
        Index(value = ["host"]),
        Index(value = ["lastVisitedAt"]),
    ],
)
data class StoredSiteEntity(
    @PrimaryKey val origin: String,
    val host: String,
    val lastVisitedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "browser_tabs",
    indices = [
        Index(value = ["position"]),
        Index(value = ["isActive"]),
    ],
)
data class BrowserTabEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val favicon: ByteArray? = null,
    val position: Int = 0,
    val isActive: Boolean = false,
    val scrollY: Int = 0,
    val lastAccessedAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BrowserTabEntity) return false
        return id == other.id &&
            url == other.url &&
            title == other.title &&
            favicon.contentEquals(other.favicon) &&
            position == other.position &&
            isActive == other.isActive &&
            scrollY == other.scrollY &&
            lastAccessedAt == other.lastAccessedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + position
        result = 31 * result + isActive.hashCode()
        result = 31 * result + scrollY
        result = 31 * result + lastAccessedAt.hashCode()
        return result
    }
}

@Entity(
    tableName = "history_entries",
    indices = [
        Index(value = ["url"]),
        Index(value = ["domain"]),
        Index(value = ["visitedAt"]),
    ],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    val title: String,
    val domain: String,
    val favicon: ByteArray? = null,
    val visitedAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistoryEntity) return false
        return id == other.id &&
            url == other.url &&
            title == other.title &&
            domain == other.domain &&
            favicon.contentEquals(other.favicon) &&
            visitedAt == other.visitedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + domain.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + visitedAt.hashCode()
        return result
    }
}

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["systemDownloadId"]),
        Index(value = ["status"]),
        Index(value = ["createdAt"]),
    ],
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val systemDownloadId: Long = -1L,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val localUri: String? = null,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: String,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "userscripts",
    indices = [
        Index(value = ["isEnabled"]),
        Index(value = ["installedAt"]),
    ],
)
data class UserscriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val sourceType: String,
    val sourceLabel: String,
    val matchPatterns: String,
    val scriptCode: String,
    val permissionsSummary: String,
    val isEnabled: Boolean = false,
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
