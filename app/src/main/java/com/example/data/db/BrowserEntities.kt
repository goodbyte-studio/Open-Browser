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
