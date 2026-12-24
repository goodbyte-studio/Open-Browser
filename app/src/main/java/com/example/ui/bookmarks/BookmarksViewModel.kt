package com.example.ui.bookmarks

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.bookmarks.BookmarkRepository
import com.example.data.bookmarks.SaveBookmarkResult
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderEntity
import com.example.data.db.OpenBrowserDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BookmarkFilterTab {
    ALL,
    PINNED,
    FOLDER,
}

@Immutable
data class BookmarksUiState(
    val selectedTab: BookmarkFilterTab = BookmarkFilterTab.ALL,
    val activeFolderId: Long? = null,
    val searchQuery: String = "",
    val allFolders: List<BookmarkFolderEntity> = emptyList(),
    val visibleSubfolders: List<BookmarkFolderEntity> = emptyList(),
    val breadcrumb: List<BookmarkFolderEntity> = emptyList(),
    val visibleBookmarks: List<BookmarkEntity> = emptyList(),
    val folderCounts: Map<Long, Int> = emptyMap(),
    val totalBookmarkCount: Int = 0,
    val pinnedBookmarkCount: Int = 0,
    val snackbarMessage: String? = null,
) {
    val canReorder: Boolean
        get() = searchQuery.isBlank() && visibleBookmarks.size > 1
}

private data class FilterState(
    val tab: BookmarkFilterTab = BookmarkFilterTab.ALL,
    val activeFolderId: Long? = null,
    val searchQuery: String = "",
    val snackbarMessage: String? = null,
)

class BookmarksViewModel(
    application: Application,
    private val repository: BookmarkRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = OpenBrowserDatabase.getInstance(application).let { db ->
            BookmarkRepository(db.bookmarkDao(), db.folderDao())
        },
    )

    private val filterState = MutableStateFlow(FilterState())

    val uiState: StateFlow<BookmarksUiState> = combine(
        repository.allBookmarks,
        repository.allFolders,
        filterState,
    ) { bookmarks, folders, filter ->
        val trimmedQuery = filter.searchQuery.trim().lowercase()
        val folderById = folders.associateBy { it.id }

        val breadcrumb = buildList {
            var currentId = filter.activeFolderId
            val visited = mutableSetOf<Long>()
            while (currentId != null && visited.add(currentId)) {
                val folder = folderById[currentId] ?: break
                add(folder)
                currentId = folder.parentFolderId
            }
        }.reversed()

        val visibleSubfolders = if (trimmedQuery.isNotEmpty()) {
            folders.filter { it.name.lowercase().contains(trimmedQuery) }
        } else {
            when (filter.tab) {
                BookmarkFilterTab.ALL -> folders.filter { it.parentFolderId == null }
                BookmarkFilterTab.FOLDER -> folders.filter { it.parentFolderId == filter.activeFolderId }
                BookmarkFilterTab.PINNED -> emptyList()
            }
        }

        val visibleBookmarks = if (trimmedQuery.isNotEmpty()) {
            bookmarks.filter {
                it.title.lowercase().contains(trimmedQuery) ||
                    it.url.lowercase().contains(trimmedQuery)
            }
        } else {
            when (filter.tab) {
                BookmarkFilterTab.ALL -> bookmarks
                BookmarkFilterTab.PINNED -> bookmarks
                    .filter { it.isPinned }
                    .sortedWith(compareBy<BookmarkEntity> { it.pinnedPosition }.thenByDescending { it.updatedAt })
                BookmarkFilterTab.FOLDER -> bookmarks.filter { it.folderId == filter.activeFolderId }
            }
        }

        val counts = mutableMapOf<Long, Int>()
        for (bm in bookmarks) {
            val fid = bm.folderId ?: continue
            counts[fid] = (counts[fid] ?: 0) + 1
        }

        BookmarksUiState(
            selectedTab = filter.tab,
            activeFolderId = filter.activeFolderId,
            searchQuery = filter.searchQuery,
            allFolders = folders,
            visibleSubfolders = visibleSubfolders,
            breadcrumb = breadcrumb,
            visibleBookmarks = visibleBookmarks,
            folderCounts = counts,
            totalBookmarkCount = bookmarks.size,
            pinnedBookmarkCount = bookmarks.count { it.isPinned },
            snackbarMessage = filter.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookmarksUiState(),
    )

    fun selectAllTab() {
        filterState.value = filterState.value.copy(
            tab = BookmarkFilterTab.ALL,
            activeFolderId = null,
        )
    }

    fun selectPinnedTab() {
        filterState.value = filterState.value.copy(
            tab = BookmarkFilterTab.PINNED,
            activeFolderId = null,
        )
    }

    fun openFolder(folderId: Long) {
        filterState.value = filterState.value.copy(
            tab = BookmarkFilterTab.FOLDER,
            activeFolderId = folderId,
            searchQuery = "",
        )
    }

    fun navigateUpFolder(): Boolean {
        val state = uiState.value
        if (state.selectedTab != BookmarkFilterTab.FOLDER) return false
        val current = state.allFolders.find { it.id == state.activeFolderId }
        val parentId = current?.parentFolderId
        if (parentId != null) {
            openFolder(parentId)
        } else {
            selectAllTab()
        }
        return true
    }

    fun updateSearchQuery(query: String) {
        filterState.value = filterState.value.copy(searchQuery = query)
    }

    fun createFolder(name: String, parentFolderId: Long?) {
        viewModelScope.launch {
            val createdId = repository.createFolder(name, parentFolderId)
            if (createdId != null) {
                emitMessage("Folder created")
            }
        }
    }

    fun renameFolder(folderId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameFolder(folderId, newName)
            emitMessage("Folder renamed")
        }
    }

    fun deleteFolder(folderId: Long) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
            if (filterState.value.activeFolderId == folderId) {
                selectAllTab()
            }
            emitMessage("Folder deleted")
        }
    }

    fun saveNewBookmark(
        title: String,
        url: String,
        folderId: Long?,
        isPinned: Boolean,
        onResult: (SaveBookmarkResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = repository.saveNewBookmark(title, url, folderId, isPinned)
            if (result is SaveBookmarkResult.Saved) {
                emitMessage("Bookmark saved")
            }
            onResult(result)
        }
    }

    fun updateBookmark(
        existing: BookmarkEntity,
        title: String,
        url: String,
        folderId: Long?,
        isPinned: Boolean,
        onResult: (SaveBookmarkResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = repository.updateBookmark(existing, title, url, folderId, isPinned)
            if (result is SaveBookmarkResult.Updated) {
                emitMessage("Bookmark updated")
            }
            onResult(result)
        }
    }

    fun togglePinned(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            repository.togglePinned(bookmark)
        }
    }

    fun moveBookmark(bookmarkId: Long, targetFolderId: Long?) {
        viewModelScope.launch {
            repository.moveBookmark(bookmarkId, targetFolderId)
            emitMessage("Bookmark moved")
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
            emitMessage("Bookmark deleted")
        }
    }

    fun persistBookmarkOrder(orderedIds: List<Long>) {
        viewModelScope.launch {
            if (filterState.value.tab == BookmarkFilterTab.PINNED) {
                repository.reorderPinnedBookmarks(orderedIds)
            } else {
                repository.reorderBookmarks(orderedIds)
            }
        }
    }

    fun consumeSnackbar() {
        filterState.value = filterState.value.copy(snackbarMessage = null)
    }

    private fun emitMessage(message: String) {
        filterState.value = filterState.value.copy(snackbarMessage = message)
    }
}
