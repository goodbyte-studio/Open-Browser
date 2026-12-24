package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        BookmarkFolderEntity::class,
        StoredSiteEntity::class,
        BrowserTabEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        UserscriptEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class OpenBrowserDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderDao(): BookmarkFolderDao
    abstract fun storedSiteDao(): StoredSiteDao
    abstract fun browserTabDao(): BrowserTabDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun userscriptDao(): UserscriptDao

    companion object {
        private const val DATABASE_NAME = "open_browser_local.db"

        /**
         * Non-destructive migration from v1 to v2:
         * - Adds `updatedAt` to `bookmark_folders` backfilled from `createdAt`.
         * - Adds `pinnedPosition` to `bookmarks` backfilled from `position` + index.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE bookmark_folders ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE bookmark_folders SET updatedAt = createdAt WHERE updatedAt = 0"
                )
                db.execSQL(
                    "ALTER TABLE bookmarks ADD COLUMN pinnedPosition INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE bookmarks SET pinnedPosition = position"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bookmarks_pinnedPosition ON bookmarks(pinnedPosition)"
                )
            }
        }

        /**
         * Non-destructive migration from v2 to v3 (Phase 3):
         * Adds `browser_tabs`, `history_entries`, `downloads`, and `userscripts` tables
         * without altering existing bookmarks, folders, or stored sites.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `browser_tabs` (
                        `id` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `favicon` BLOB,
                        `position` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `scrollY` INTEGER NOT NULL,
                        `lastAccessedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_tabs_position` ON `browser_tabs` (`position`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_tabs_isActive` ON `browser_tabs` (`isActive`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `history_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `domain` TEXT NOT NULL,
                        `favicon` BLOB,
                        `visitedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_entries_url` ON `history_entries` (`url`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_entries_domain` ON `history_entries` (`domain`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_entries_visitedAt` ON `history_entries` (`visitedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `systemDownloadId` INTEGER NOT NULL,
                        `url` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `localUri` TEXT,
                        `totalBytes` INTEGER NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `speedBytesPerSec` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_systemDownloadId` ON `downloads` (`systemDownloadId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_createdAt` ON `downloads` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `userscripts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `matchPatterns` TEXT NOT NULL,
                        `scriptCode` TEXT NOT NULL,
                        `permissionsSummary` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `installedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_userscripts_isEnabled` ON `userscripts` (`isEnabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_userscripts_installedAt` ON `userscripts` (`installedAt`)")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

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
