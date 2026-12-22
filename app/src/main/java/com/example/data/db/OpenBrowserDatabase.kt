package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        BookmarkEntity::class,
        BookmarkFolderEntity::class,
        StoredSiteEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OpenBrowserDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderDao(): BookmarkFolderDao
    abstract fun storedSiteDao(): StoredSiteDao

    companion object {
        private const val DATABASE_NAME = "open_browser_local.db"

        /**
         * Explicit non-destructive migrations list. Future schema updates must add migrations
         * here so user bookmarks and folders are never dropped on app upgrade.
         */
        val ALL_MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile
        private var instance: OpenBrowserDatabase? = null

        fun getInstance(context: Context): OpenBrowserDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    OpenBrowserDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
