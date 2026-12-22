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
}
