package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.AppThemeMode
import com.example.data.db.HistoryEntity
import com.example.data.db.OpenBrowserDatabase
import com.example.data.extensions.InstallUserscriptResult
import com.example.data.extensions.UserscriptRepository
import com.example.data.history.HistoryRange
import com.example.data.history.HistoryRepository
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.data.tabs.TabRepository
import com.example.engine.downloads.BrowserDownloadManager
import com.example.engine.extensions.UserscriptParser
import com.example.ui.browser.TabThumbnailCache
import com.example.ui.history.HistoryDateBucket
import com.example.ui.history.HistoryViewModel
import java.util.Calendar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Phase3FeaturesRobolectricTest {

    private lateinit var db: OpenBrowserDatabase
    private lateinit var tabRepository: TabRepository
    private lateinit var historyRepository: HistoryRepository
    private lateinit var userscriptRepository: UserscriptRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OpenBrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tabRepository = TabRepository(db.browserTabDao())
        historyRepository = HistoryRepository(db.historyDao())
        userscriptRepository = UserscriptRepository(db.userscriptDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun tabs_persistOrderActiveStateAndScroll() = runTest {
        val tab1 = tabRepository.createNewTabEntity(url = "https://example.com", title = "Example", position = 0, isActive = false)
        val tab2 = tabRepository.createNewTabEntity(url = "https://github.com", title = "GitHub", position = 1, isActive = true)
        tabRepository.replaceAll(listOf(tab1, tab2))
        tabRepository.updateScrollY(tab2.id, 420)

        val restored = tabRepository.getAllTabs()
        assertEquals(2, restored.size)
        assertEquals(listOf("https://example.com", "https://github.com"), restored.map { it.url })
        assertTrue(restored[1].isActive)
        assertEquals(420, restored[1].scrollY)

        tabRepository.setActiveTab(tab1.id)
        val afterSwitch = tabRepository.getAllTabs()
        assertTrue(afterSwitch[0].isActive)
        assertFalse(afterSwitch[1].isActive)
    }

    @Test
    fun history_deduplicatesRapidReloadsAndClearsByRange() = runTest {
        val base = 1_700_000_000_000L
        historyRepository.recordVisit("https://example.com/a", "Example A", nowMs = base)
        // Reload within 5 minutes updates existing row rather than inserting duplicate
        historyRepository.recordVisit("https://example.com/a/", "Example A Updated", nowMs = base + 60_000L)
        // Visit 10 minutes later creates a new row
        historyRepository.recordVisit("https://example.com/a", "Example A Later", nowMs = base + 10L * 60_000L)

        val entries = historyRepository.recentHistory.first()
        assertEquals(2, entries.size)
        assertEquals("Example A Later", entries[0].title)
        assertEquals("Example A Updated", entries[1].title)

        historyRepository.clearRange(HistoryRange.LAST_HOUR, nowMs = base + 11L * 60_000L)
        assertTrue(historyRepository.recentHistory.first().isEmpty())
    }

    @Test
    fun history_groupsEntriesIntoCorrectDateBuckets() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val day = 24L * 60L * 60L * 1000L
        val entries = listOf(
            HistoryEntity(id = 1, url = "https://t.example", title = "Today", domain = "t.example", visitedAt = now),
            HistoryEntity(id = 2, url = "https://y.example", title = "Yesterday", domain = "y.example", visitedAt = now - day),
            HistoryEntity(id = 3, url = "https://w.example", title = "Week", domain = "w.example", visitedAt = now - 3 * day),
            HistoryEntity(id = 4, url = "https://o.example", title = "Old", domain = "o.example", visitedAt = now - 15 * day),
        )

        val groups = HistoryViewModel.groupByDate(entries, nowMs = now)
        assertEquals(
            listOf(
                HistoryDateBucket.TODAY,
                HistoryDateBucket.YESTERDAY,
                HistoryDateBucket.PREVIOUS_7_DAYS,
                HistoryDateBucket.OLDER,
            ),
            groups.map { it.bucket },
        )
    }

    @Test
    fun downloads_sanitizeFilenamesAndRestrictSchemes() {
        assertTrue(BrowserDownloadManager.isAllowedDownloadUrl("https://example.com/file.pdf"))
        assertTrue(BrowserDownloadManager.isAllowedDownloadUrl("http://example.com/img.png"))
        assertFalse(BrowserDownloadManager.isAllowedDownloadUrl("javascript:alert(1)"))
        assertFalse(BrowserDownloadManager.isAllowedDownloadUrl("file:///etc/passwd"))
        assertFalse(BrowserDownloadManager.isAllowedDownloadUrl("data:text/html,<script></script>"))

        val safe = BrowserDownloadManager.sanitizeFileName(
            rawName = "../../evil:file?.pdf",
            fallbackUrl = "https://example.com/doc.pdf",
            mimeType = "application/pdf",
        )
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains(".."))
        assertTrue(safe.endsWith(".pdf"))
    }

    @Test
    fun userscriptParser_validatesOriginsAndRejectsUnsafeSchemes() = runTest {
        val sample = """
            // ==UserScript==
            // @name         Wiki Helper
            // @version      1.2
            // @description  Adjusts article width
            // @author       Tester
            // @match        https://*.wikipedia.org/*
            // @match        file:///tmp/*
            // @match        javascript:alert(1)
            // @grant        GM_xmlhttpRequest
            // ==/UserScript==
            console.log('ok');
        """.trimIndent()

        val meta = UserscriptParser.parseMetadata(sample)
        assertEquals("Wiki Helper", meta.name)
        assertEquals("1.2", meta.version)

        val rules = UserscriptParser.validateOriginRules(meta.matches)
        assertEquals(listOf("https://*.wikipedia.org"), rules)
        assertTrue(UserscriptParser.matchesUrl("https://en.wikipedia.org/wiki/Android", rules))
        assertFalse(UserscriptParser.matchesUrl("https://example.com", rules))

        val res = userscriptRepository.installFromSource(
            rawScript = sample,
            sourceType = UserscriptRepository.SOURCE_PASTED,
            sourceLabel = "Test",
            enableImmediately = false,
        )
        assertTrue(res is InstallUserscriptResult.Installed)
        val installed = userscriptRepository.allScripts.first().single()
        assertFalse(installed.isEnabled)
        assertTrue(installed.permissionsSummary.contains("NOT supported"))
    }

    @Test
    fun migration2To3_preservesBookmarksAndAddsPhase3Tables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_3_test.db"
        context.deleteDatabase(dbName)

        val sqliteHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                """
                                CREATE TABLE IF NOT EXISTS `bookmark_folders` (
                                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                    `name` TEXT NOT NULL,
                                    `parentFolderId` INTEGER,
                                    `position` INTEGER NOT NULL,
                                    `createdAt` INTEGER NOT NULL,
                                    `updatedAt` INTEGER NOT NULL,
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
                                    `pinnedPosition` INTEGER NOT NULL,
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
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_pinnedPosition` ON `bookmarks` (`pinnedPosition`)")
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
                            db.execSQL(
                                "INSERT INTO `bookmarks` (`id`, `title`, `url`, `folderId`, `favicon`, `createdAt`, `updatedAt`, `position`, `pinnedPosition`, `isPinned`, `visitCount`) " +
                                    "VALUES (1, 'Saved Site', 'https://saved.example', NULL, NULL, 100, 100, 0, 0, 1, 2)"
                            )
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    }
                )
                .build()
        )
        sqliteHelper.writableDatabase.close()
        sqliteHelper.close()

        val migratedDb = Room.databaseBuilder(context, OpenBrowserDatabase::class.java, dbName)
            .addMigrations(*OpenBrowserDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val raw = migratedDb.openHelper.writableDatabase
            raw.query("SELECT title, url FROM bookmarks WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Saved Site", c.getString(0))
                assertEquals("https://saved.example", c.getString(1))
            }
            for (table in listOf("browser_tabs", "history_entries", "downloads", "userscripts")) {
                raw.query("SELECT COUNT(*) FROM `$table`").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
            }
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun history_observeTopSitesGroupsByDomainAndOrdersByVisits() = runTest {
        val base = 1_700_000_000_000L
        val step = 10L * 60_000L
        historyRepository.recordVisit("https://github.com/a", "GitHub A", nowMs = base)
        historyRepository.recordVisit("https://github.com/b", "GitHub B", nowMs = base + step)
        historyRepository.recordVisit("https://github.com/c", "GitHub C", nowMs = base + 2 * step)
        historyRepository.recordVisit("https://example.org", "Example Org", nowMs = base + 3 * step)
        historyRepository.recordVisit("https://docs.kotlinlang.org", "Kotlin Docs", nowMs = base + 4 * step)

        val topSites = historyRepository.observeTopSites(limit = 2).first()
        assertEquals(2, topSites.size)
        assertEquals("github.com", topSites[0].domain)
        assertEquals(3, topSites[0].visitCount)
        assertEquals("docs.kotlinlang.org", topSites[1].domain)
        assertEquals(1, topSites[1].visitCount)
    }

    @Test
    fun tabThumbnailCache_evictsLruAndClearsOnDemand() {
        // Each 10x10 RGB_565 bitmap uses 200 bytes
        val bmp1 = Bitmap.createBitmap(10, 10, Bitmap.Config.RGB_565)
        val bmp2 = Bitmap.createBitmap(10, 10, Bitmap.Config.RGB_565)
        val bmp3 = Bitmap.createBitmap(10, 10, Bitmap.Config.RGB_565)
        val cache = TabThumbnailCache(maxSizeBytes = bmp1.byteCount * 2)

        val v0 = cache.version.value
        cache.put("t1", bmp1)
        cache.put("t2", bmp2)
        assertTrue(cache.version.value > v0)
        assertNotNull(cache.get("t1")) // Access t1 so t2 becomes least recently used

        cache.put("t3", bmp3)
        assertNotNull(cache.get("t1"))
        assertNull(cache.get("t2"))
        assertNotNull(cache.get("t3"))

        cache.remove("t1")
        assertNull(cache.get("t1"))

        cache.clear()
        assertNull(cache.get("t3"))
        assertEquals(0, cache.byteCount())
    }

    @Test
    fun history_observeTopSitesUsesLatestRowMetadataAndFaviconFallback() = runTest {
        val base = 1_700_000_000_000L
        val step = 10L * 60_000L
        val oldIcon = byteArrayOf(1, 2, 3, 4)

        historyRepository.recordVisit(
            rawUrl = "https://news.example/article-1",
            rawTitle = "Old Article",
            nowMs = base,
        )
        historyRepository.updateFavicon("https://news.example/article-1", oldIcon)

        historyRepository.recordVisit(
            rawUrl = "https://news.example/article-2",
            rawTitle = "Latest Article",
            nowMs = base + step,
        )
        historyRepository.recordVisit(
            rawUrl = "https://other.example/home",
            rawTitle = "Other Home",
            nowMs = base + 2 * step,
        )

        val topSites = historyRepository.observeTopSites(limit = 4).first()
        val news = topSites.first { it.domain == "news.example" }
        assertEquals(2, news.visitCount)
        assertEquals("https://news.example/article-2", news.url)
        assertEquals("Latest Article", news.title)
        assertNotNull(news.favicon)
        assertEquals(oldIcon.toList(), news.favicon!!.toList())
    }

    @Test
    fun sitePreferences_persistsThemeZoomAndPullToRefreshAndSnapsInvalidZoom() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = DataStoreSitePreferencesRepository(context)

        val initial = repo.preferences.first()
        assertEquals(AppThemeMode.SYSTEM, initial.appThemeMode)
        assertEquals(100, initial.pageTextZoomPercent)
        assertTrue(initial.pullToRefreshEnabled)

        repo.setAppThemeMode(AppThemeMode.DARK)
        repo.setPageTextZoomPercent(125)
        repo.setPullToRefreshEnabled(false)

        val updated = repo.preferences.first()
        assertEquals(AppThemeMode.DARK, updated.appThemeMode)
        assertEquals(125, updated.pageTextZoomPercent)
        assertFalse(updated.pullToRefreshEnabled)

        // Invalid zoom snaps to nearest supported percentage (110 is closest to 114)
        repo.setPageTextZoomPercent(114)
        assertEquals(110, repo.preferences.first().pageTextZoomPercent)

        // Restore defaults so shared Robolectric DataStore stays clean
        repo.setAppThemeMode(AppThemeMode.SYSTEM)
        repo.setPageTextZoomPercent(100)
        repo.setPullToRefreshEnabled(true)
    }
}
