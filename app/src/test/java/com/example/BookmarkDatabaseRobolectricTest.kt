package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.bookmarks.BookmarkRepository
import com.example.data.bookmarks.SaveBookmarkResult
import com.example.data.bookmarks.StoredSiteRepository
import com.example.data.db.OpenBrowserDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookmarkDatabaseRobolectricTest {

    private lateinit var db: OpenBrowserDatabase
    private lateinit var bookmarkRepository: BookmarkRepository
    private lateinit var storedSiteRepository: StoredSiteRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OpenBrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        bookmarkRepository = BookmarkRepository(db.bookmarkDao(), db.folderDao())
        storedSiteRepository = StoredSiteRepository(db.storedSiteDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun bookmarkCrud_preventsDuplicatesAndPersistsEditsAndOrder() = runTest {
        val first = bookmarkRepository.saveNewBookmark(
            title = "GitHub",
            rawUrl = "https://github.com/",
            folderId = null,
            isPinned = true,
        )
        assertTrue(first is SaveBookmarkResult.Saved)

        val duplicate = bookmarkRepository.saveNewBookmark(
            title = "Duplicate GitHub",
            rawUrl = "https://GITHUB.com",
            folderId = null,
            isPinned = false,
        )
        assertTrue(duplicate is SaveBookmarkResult.DuplicateExists)

        val second = bookmarkRepository.saveNewBookmark(
            title = "MDN",
            rawUrl = "https://developer.mozilla.org",
            folderId = null,
            isPinned = false,
        )
        assertTrue(second is SaveBookmarkResult.Saved)

        val allInitial = bookmarkRepository.allBookmarks.first()
        assertEquals(2, allInitial.size)

        // Reorder MDN before GitHub
        val gh = allInitial.first { it.title == "GitHub" }
        val mdn = allInitial.first { it.title == "MDN" }
        bookmarkRepository.reorderBookmarks(listOf(mdn.id, gh.id))

        val reordered = bookmarkRepository.allBookmarks.first()
        assertEquals("MDN", reordered[0].title)
        assertEquals("GitHub", reordered[1].title)

        // Update title
        val updateRes = bookmarkRepository.updateBookmark(
            existing = gh,
            title = "GitHub Desktop",
            rawUrl = gh.url,
            folderId = null,
            isPinned = true,
        )
        assertTrue(updateRes is SaveBookmarkResult.Updated)
        assertEquals("GitHub Desktop", bookmarkRepository.findByUrl("https://github.com")?.title)
    }

    @Test
    fun deletingFolder_preservesBookmarksAndMovesToRoot() = runTest {
        val workId = bookmarkRepository.createFolder("Work", null)
        assertNotNull(workId)

        val saved = bookmarkRepository.saveNewBookmark(
            title = "Docs",
            rawUrl = "https://example.com/docs",
            folderId = workId,
            isPinned = false,
        )
        assertTrue(saved is SaveBookmarkResult.Saved)

        bookmarkRepository.deleteFolder(workId!!)

        val remaining = bookmarkRepository.findByUrl("https://example.com/docs")
        assertNotNull(remaining)
        assertNull(remaining?.folderId)
    }

    @Test
    fun storedSites_recordsAndRemovesSingleOrigin() = runTest {
        storedSiteRepository.recordVisitedOrigin("https://github.com/login")
        storedSiteRepository.recordVisitedOrigin("https://example.com/page")

        assertEquals(2, storedSiteRepository.allSites.first().size)

        storedSiteRepository.removeOrigin("https://github.com")
        val remaining = storedSiteRepository.allSites.first()
        assertEquals(1, remaining.size)
        assertEquals("https://example.com", remaining[0].origin)
    }

    @Test
    fun pinnedBookmarks_reorderIndependentlyAndStartPageReturnsOnlyPinned() = runTest {
        val resA = bookmarkRepository.saveNewBookmark(
            title = "Alpha",
            rawUrl = "https://alpha.example",
            folderId = null,
            isPinned = true,
        )
        val resB = bookmarkRepository.saveNewBookmark(
            title = "Beta",
            rawUrl = "https://beta.example",
            folderId = null,
            isPinned = false,
        )
        val resC = bookmarkRepository.saveNewBookmark(
            title = "Gamma",
            rawUrl = "https://gamma.example",
            folderId = null,
            isPinned = true,
        )
        assertTrue(resA is SaveBookmarkResult.Saved)
        assertTrue(resB is SaveBookmarkResult.Saved)
        assertTrue(resC is SaveBookmarkResult.Saved)

        val allBefore = bookmarkRepository.allBookmarks.first()
        val alpha = allBefore.first { it.title == "Alpha" }
        val gamma = allBefore.first { it.title == "Gamma" }
        val originalOrder = allBefore.map { it.title }

        // Reorder pinned list: Gamma before Alpha
        bookmarkRepository.reorderPinnedBookmarks(listOf(gamma.id, alpha.id))

        val startPagePinned = bookmarkRepository.observeStartPageShortcuts().first()
        assertEquals(listOf("Gamma", "Alpha"), startPagePinned.map { it.title })

        // Verify regular bookmark ordering was untouched
        val allAfter = bookmarkRepository.allBookmarks.first()
        assertEquals(originalOrder, allAfter.map { it.title })
    }

    @Test
    fun renameFolder_updatesTimestamp() = runTest {
        val folderId = bookmarkRepository.createFolder("Projects", null)
        assertNotNull(folderId)

        val before = bookmarkRepository.allFolders.first().first { it.id == folderId }
        // Move updatedAt earlier so we can assert it advances deterministically
        db.openHelper.writableDatabase.execSQL(
            "UPDATE bookmark_folders SET updatedAt = 1000 WHERE id = ?",
            arrayOf(folderId!!),
        )

        bookmarkRepository.renameFolder(folderId, "Active Projects")

        val after = bookmarkRepository.allFolders.first().first { it.id == folderId }
        assertEquals("Active Projects", after.name)
        assertTrue("Expected updatedAt to increase", after.updatedAt > 1000L)
        assertEquals(before.createdAt, after.createdAt)
    }

    @Test
    fun migration1To2_preservesRowsAndBackfillsColumns() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_2_test.db"
        context.deleteDatabase(dbName)

        // Create a v1 schema database directly using SupportSQLiteOpenHelper
        val sqliteHelper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            db.execSQL(
                                """
                                CREATE TABLE IF NOT EXISTS `bookmark_folders` (
                                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                    `name` TEXT NOT NULL,
                                    `parentFolderId` INTEGER,
                                    `position` INTEGER NOT NULL,
                                    `createdAt` INTEGER NOT NULL,
                                    FOREIGN KEY(`parentFolderId`) REFERENCES `bookmark_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                                )
                                """.trimIndent()
                            )
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmark_folders_parentFolderId` ON `bookmark_folders` (`parentFolderId`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmark_folders_position` ON `bookmark_folders` (`position`)")
                            db.execSQL(
                                """
                                CREATE TABLE IF NOT EXISTS `bookmarks` (
                                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                    `title` TEXT NOT NULL,
                                    `url` TEXT NOT NULL,
                                    `folderId` INTEGER,
                                    `favicon` BLOB,
                                    `createdAt` INTEGER NOT NULL,
                                    `updatedAt` INTEGER NOT NULL,
                                    `position` INTEGER NOT NULL,
                                    `isPinned` INTEGER NOT NULL,
                                    `visitCount` INTEGER NOT NULL,
                                    FOREIGN KEY(`folderId`) REFERENCES `bookmark_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                                )
                                """.trimIndent()
                            )
                            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmarks_url` ON `bookmarks` (`url`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_folderId` ON `bookmarks` (`folderId`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_isPinned` ON `bookmarks` (`isPinned`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_position` ON `bookmarks` (`position`)")
                            db.execSQL(
                                """
                                CREATE TABLE IF NOT EXISTS `stored_sites` (
                                    `origin` TEXT NOT NULL,
                                    `host` TEXT NOT NULL,
                                    `lastVisitedAt` INTEGER NOT NULL,
                                    PRIMARY KEY(`origin`)
                                )
                                """.trimIndent()
                            )
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_stored_sites_host` ON `stored_sites` (`host`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_stored_sites_lastVisitedAt` ON `stored_sites` (`lastVisitedAt`)")

                            db.execSQL("INSERT INTO `bookmark_folders` (`id`, `name`, `parentFolderId`, `position`, `createdAt`) VALUES (1, 'Work', NULL, 0, 12345)")
                            db.execSQL(
                                "INSERT INTO `bookmarks` (`id`, `title`, `url`, `folderId`, `favicon`, `createdAt`, `updatedAt`, `position`, `isPinned`, `visitCount`) " +
                                    "VALUES (10, 'Example', 'https://example.com', 1, NULL, 12345, 12345, 7, 1, 3)"
                            )
                        }

                        override fun onUpgrade(
                            db: androidx.sqlite.db.SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    }
                )
                .build()
        )
        // Trigger creation and close before Room opens it with migration
        sqliteHelper.writableDatabase.close()
        sqliteHelper.close()

        val migratedDb = Room.databaseBuilder(context, OpenBrowserDatabase::class.java, dbName)
            .addMigrations(*OpenBrowserDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val raw = migratedDb.openHelper.writableDatabase
            raw.query("SELECT id, name, createdAt, updatedAt FROM bookmark_folders WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Work", c.getString(1))
                assertEquals(12345L, c.getLong(2))
                assertEquals(12345L, c.getLong(3))
            }
            raw.query("SELECT id, title, position, pinnedPosition, isPinned FROM bookmarks WHERE id = 10").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Example", c.getString(1))
                assertEquals(7, c.getInt(2))
                assertEquals(7, c.getInt(3))
                assertEquals(1, c.getInt(4))
            }
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
