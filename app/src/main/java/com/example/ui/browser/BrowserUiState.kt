package com.example.ui.browser

import android.view.View
import androidx.compose.runtime.Immutable
import com.example.core.model.BrowserError
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.FindInPageState
import com.example.core.model.HOME_URL
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderEntity
import com.example.ui.bookmarks.components.BookmarkEditorRequest

@Immutable
data class BrowserUiState(
    val currentUrl: String = HOME_URL,
    val omniboxText: String = "",
    val isEditingOmnibox: Boolean = false,
    val pageTitle: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val securityState: SecurityState = SecurityState.HOME,
    val defaultSiteMode: SiteMode = SiteMode.DESKTOP,
    val activeSiteMode: SiteMode = SiteMode.DESKTOP,
    val isCurrentHostOverridden: Boolean = false,
    val isFullScreen: Boolean = false,
    val activeError: BrowserError? = null,
    val findInPage: FindInPageState = FindInPageState(),
    val isMenuExpanded: Boolean = false,
    val isClearDataDialogVisible: Boolean = false,
    val isEngineInfoSheetVisible: Boolean = false,
    val isBookmarksScreenVisible: Boolean = false,
    val isSettingsScreenVisible: Boolean = false,
    val currentPageBookmark: BookmarkEntity? = null,
    val startPageBookmarks: List<BookmarkEntity> = emptyList(),
    val bookmarkFolders: List<BookmarkFolderEntity> = emptyList(),
    val bookmarkEditorRequest: BookmarkEditorRequest? = null,
    val bookmarkEditorError: String? = null,
    val engineInfo: EngineInfoSnapshot = EngineInfoSnapshot(),
    val jsDialog: JsDialogState? = null,
    val snackbarMessage: String? = null,
    val customFullscreenView: View? = null,
    val customViewExitCallback: (() -> Unit)? = null,
) {
    val isHomeVisible: Boolean get() = currentUrl == HOME_URL
    val isDesktopModeActive: Boolean get() = activeSiteMode == SiteMode.DESKTOP
    val isShareAvailable: Boolean get() = !isHomeVisible && currentUrl.startsWith("http")
    val isCurrentPageBookmarked: Boolean get() = currentPageBookmark != null
}
