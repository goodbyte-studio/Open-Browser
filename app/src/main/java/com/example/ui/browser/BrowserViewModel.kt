package com.example.ui.browser

import android.app.Application
import android.os.Bundle
import android.view.View
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.BrowserError
import com.example.core.model.FindInPageState
import com.example.core.model.HOME_URL
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.bookmarks.BookmarkRepository
import com.example.data.bookmarks.SaveBookmarkResult
import com.example.data.bookmarks.StoredSiteRepository
import com.example.data.db.OpenBrowserDatabase
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.data.preferences.SitePreferencesRepository
import com.example.data.preferences.SitePreferencesSnapshot
import com.example.engine.BrowserEngine
import com.example.engine.BrowserEngineCallbacks
import com.example.engine.webview.WebStorageSessionManager
import com.example.ui.bookmarks.components.BookmarkEditorRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BrowserViewModel(
    application: Application,
    private val preferencesRepository: SitePreferencesRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val storedSiteRepository: StoredSiteRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        preferencesRepository = DataStoreSitePreferencesRepository(application),
        bookmarkRepository = OpenBrowserDatabase.getInstance(application).let { db ->
            BookmarkRepository(db.bookmarkDao(), db.folderDao())
        },
        storedSiteRepository = StoredSiteRepository(
            OpenBrowserDatabase.getInstance(application).storedSiteDao()
        ),
    )

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private var latestPrefs = SitePreferencesSnapshot()
    private var engine: BrowserEngine? = null
    private var lastLoadedWebUrl: String? = null
    private var latestFaviconUrl: String? = null
    private var latestFaviconBytes: ByteArray? = null
    private var hasHandledColdStartSweep = false
    private var allBookmarksCache = emptyList<com.example.data.db.BookmarkEntity>()

    val engineCallbacks: BrowserEngineCallbacks = object : BrowserEngineCallbacks {
        override fun onPageStarted(url: String, securityState: SecurityState) {
            lastLoadedWebUrl = url
            val host = UrlResolver.extractHost(url)
            val resolvedMode = latestPrefs.resolveModeForHost(host)
            val matchingBookmark = findBookmarkMatch(url)
            _uiState.update { state ->
                state.copy(
                    currentUrl = url,
                    omniboxText = if (state.isEditingOmnibox) state.omniboxText else url,
                    isLoading = true,
                    progress = 8,
                    securityState = securityState,
                    activeError = null,
                    activeSiteMode = resolvedMode,
                    isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                    currentPageBookmark = matchingBookmark,
                )
            }
        }

        override fun onPageFinished(url: String, title: String?, securityState: SecurityState) {
            lastLoadedWebUrl = url
            val host = UrlResolver.extractHost(url)
            val resolvedMode = latestPrefs.resolveModeForHost(host)
            val matchingBookmark = findBookmarkMatch(url)
            _uiState.update { state ->
                state.copy(
                    currentUrl = url,
                    omniboxText = if (state.isEditingOmnibox) state.omniboxText else url,
                    pageTitle = title?.takeIf { it.isNotBlank() } ?: state.pageTitle,
                    isLoading = false,
                    progress = 100,
                    securityState = securityState,
                    activeSiteMode = resolvedMode,
                    isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                    currentPageBookmark = matchingBookmark,
                )
            }
            if (url.startsWith("http")) {
                viewModelScope.launch {
                    storedSiteRepository.recordVisitedOrigin(url)
                    bookmarkRepository.recordVisit(url)
                }
            }
        }

        override fun onTitleChanged(title: String) {
            _uiState.update { it.copy(pageTitle = title) }
        }

        override fun onFaviconReceived(url: String, faviconBytes: ByteArray) {
            val normalized = UrlResolver.normalizeBookmarkUrl(url)
            latestFaviconUrl = normalized
            latestFaviconBytes = faviconBytes
            viewModelScope.launch {
                bookmarkRepository.updateFavicon(normalized, faviconBytes)
            }
        }

        override fun onProgressChanged(progress: Int) {
            _uiState.update {
                it.copy(
                    progress = progress.coerceIn(0, 100),
                    isLoading = progress in 1..99,
                )
            }
        }

        override fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
            _uiState.update {
                it.copy(
                    canGoBack = canGoBack || !it.isHomeVisible,
                    canGoForward = canGoForward,
                )
            }
        }

        override fun onPageError(error: BrowserError) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    securityState = SecurityState.ERROR,
                    activeError = error,
                )
            }
        }

        override fun onFindResult(
            activeMatchOrdinal: Int,
            numberOfMatches: Int,
            isDoneCounting: Boolean,
        ) {
            _uiState.update { state ->
                state.copy(
                    findInPage = state.findInPage.copy(
                        activeMatchIndex = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0,
                        totalMatches = numberOfMatches,
                    )
                )
            }
        }

        override fun onPopupRouted(url: String) {
            _uiState.update {
                it.copy(snackbarMessage = "Opened popup link in current window")
            }
        }

        override fun onJsDialogRequested(dialog: JsDialogState) {
            _uiState.update { it.copy(jsDialog = dialog) }
        }

        override fun resolveSiteModeForUrl(url: String): SiteMode {
            val host = UrlResolver.extractHost(url)
            return latestPrefs.resolveModeForHost(host)
        }

        override fun onCustomViewChanged(view: View?, onExitCustomView: (() -> Unit)?) {
            _uiState.update {
                it.copy(
                    customFullscreenView = view,
                    customViewExitCallback = onExitCustomView,
                )
            }
        }
    }

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                latestPrefs = prefs
                val currentHost = UrlResolver.extractHost(_uiState.value.currentUrl)
                val resolvedMode = prefs.resolveModeForHost(currentHost)
                _uiState.update { state ->
                    state.copy(
                        defaultSiteMode = prefs.defaultSiteMode,
                        activeSiteMode = resolvedMode,
                        isCurrentHostOverridden = prefs.isHostOverridden(currentHost),
                    )
                }
                if (_uiState.value.isHomeVisible) {
                    engine?.applySiteMode(resolvedMode, reloadIfLoaded = false)
                }
            }
        }

        viewModelScope.launch {
            bookmarkRepository.allBookmarks.collect { bookmarks ->
                allBookmarksCache = bookmarks
                val currentMatch = findBookmarkMatch(_uiState.value.currentUrl)
                _uiState.update { it.copy(currentPageBookmark = currentMatch) }
            }
        }

        viewModelScope.launch {
            bookmarkRepository.observeStartPageShortcuts(limit = 8).collect { shortcuts ->
                _uiState.update { it.copy(startPageBookmarks = shortcuts) }
            }
        }

        viewModelScope.launch {
            bookmarkRepository.allFolders.collect { folders ->
                _uiState.update { it.copy(bookmarkFolders = folders) }
            }
        }
    }

    fun attachEngine(browserEngine: BrowserEngine) {
        engine = browserEngine
        _uiState.update {
            it.copy(
                engineInfo = browserEngine.getEngineInfo(),
                activeSiteMode = latestPrefs.resolveModeForHost(
                    UrlResolver.extractHost(it.currentUrl)
                ),
            )
        }
        runColdStartSessionCheckIfNeeded()
    }

    private fun runColdStartSessionCheckIfNeeded() {
        if (hasHandledColdStartSweep) return
        hasHandledColdStartSweep = true
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            latestPrefs = prefs
            when {
                prefs.pendingExitClear && prefs.clearDataOnExit -> {
                    performExitDataWipe()
                    preferencesRepository.setPendingExitClear(false)
                }
                prefs.pendingExitClear && !prefs.keepMeLoggedIn -> {
                    WebStorageSessionManager.clearAllCookies()
                    preferencesRepository.setPendingExitClear(false)
                }
                else -> {
                    // Ensure cookies remain enabled and persisted across launches by default
                    WebStorageSessionManager.ensurePersistentCookiesEnabled()
                }
            }
        }
    }

    fun detachEngine() {
        engine = null
    }

    fun syncWebViewDarkTheme(isDarkTheme: Boolean) {
        engine?.setDarkModeEnabled(isDarkTheme)
    }

    fun navigateTo(rawInput: String) {
        val resolved = UrlResolver.resolve(rawInput)
        _uiState.update {
            it.copy(
                isEditingOmnibox = false,
                activeError = null,
                isBookmarksScreenVisible = false,
                isSettingsScreenVisible = false,
            )
        }

        if (resolved == HOME_URL) {
            goHome()
            return
        }

        val host = UrlResolver.extractHost(resolved)
        val targetMode = latestPrefs.resolveModeForHost(host)
        lastLoadedWebUrl = resolved
        _uiState.update {
            it.copy(
                currentUrl = resolved,
                omniboxText = resolved,
                isLoading = true,
                progress = 5,
                securityState = if (UrlResolver.isSecureUrl(resolved)) {
                    SecurityState.SECURE
                } else {
                    SecurityState.INSECURE
                },
                activeSiteMode = targetMode,
                isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                canGoBack = true,
                findInPage = FindInPageState(),
                currentPageBookmark = findBookmarkMatch(resolved),
            )
        }
        engine?.clearFindMatches()
        engine?.loadUrl(resolved, targetMode)
    }

    fun goHome() {
        engine?.stopLoading()
        engine?.clearFindMatches()
        _uiState.update {
            it.copy(
                currentUrl = HOME_URL,
                omniboxText = "",
                isEditingOmnibox = false,
                pageTitle = "",
                isLoading = false,
                progress = 0,
                securityState = SecurityState.HOME,
                activeError = null,
                activeSiteMode = latestPrefs.defaultSiteMode,
                isCurrentHostOverridden = false,
                canGoBack = false,
                canGoForward = !lastLoadedWebUrl.isNullOrBlank(),
                findInPage = FindInPageState(),
                isFullScreen = false,
                currentPageBookmark = null,
            )
        }
    }

    fun handleBackPressed(): Boolean {
        val state = _uiState.value
        if (state.isBookmarksScreenVisible) {
            closeBookmarksScreen()
            return true
        }
        if (state.isSettingsScreenVisible) {
            closeSettingsScreen()
            return true
        }
        if (state.customFullscreenView != null) {
            state.customViewExitCallback?.invoke()
            return true
        }
        if (state.isEngineInfoSheetVisible) {
            dismissEngineInfoSheet()
            return true
        }
        if (state.isClearDataDialogVisible) {
            dismissClearDataDialog()
            return true
        }
        if (state.isMenuExpanded) {
            dismissOverflowMenu()
            return true
        }
        if (state.findInPage.isActive) {
            closeFindInPage()
            return true
        }
        if (state.isEditingOmnibox) {
            cancelEditingOmnibox()
            return true
        }
        if (state.isFullScreen) {
            exitFullScreen()
            return true
        }
        if (!state.isHomeVisible) {
            val wentBack = engine?.goBack() ?: false
            if (!wentBack) {
                goHome()
            }
            return true
        }
        return false
    }

    fun goForward() {
        val state = _uiState.value
        if (state.isHomeVisible && !lastLoadedWebUrl.isNullOrBlank()) {
            navigateTo(lastLoadedWebUrl!!)
        } else {
            engine?.goForward()
        }
    }

    fun reloadOrStop() {
        val state = _uiState.value
        if (state.isHomeVisible) return
        if (state.isLoading) {
            engine?.stopLoading()
            _uiState.update { it.copy(isLoading = false, progress = 0) }
        } else {
            _uiState.update { it.copy(activeError = null, isLoading = true, progress = 8) }
            engine?.reload()
        }
    }

    fun retryCurrentPage() {
        val targetUrl = _uiState.value.activeError?.failingUrl
            ?.takeIf { it.isNotBlank() }
            ?: _uiState.value.currentUrl
        if (targetUrl == HOME_URL) return
        navigateTo(targetUrl)
    }

    fun toggleCurrentSiteMode() {
        val state = _uiState.value
        val newMode = if (state.activeSiteMode == SiteMode.DESKTOP) {
            SiteMode.MOBILE
        } else {
            SiteMode.DESKTOP
        }

        if (state.isHomeVisible) {
            viewModelScope.launch {
                preferencesRepository.setDefaultSiteMode(newMode)
            }
            engine?.applySiteMode(newMode, reloadIfLoaded = false)
            _uiState.update {
                it.copy(
                    defaultSiteMode = newMode,
                    activeSiteMode = newMode,
                    snackbarMessage = if (newMode == SiteMode.DESKTOP) {
                        "New sites will default to desktop mode"
                    } else {
                        "New sites will default to mobile mode"
                    },
                )
            }
            return
        }

        val host = UrlResolver.extractHost(state.currentUrl)
        viewModelScope.launch {
            if (host != null) {
                preferencesRepository.setHostOverride(host, newMode)
            }
        }
        engine?.applySiteMode(newMode, reloadIfLoaded = true)
        _uiState.update {
            it.copy(
                activeSiteMode = newMode,
                isCurrentHostOverridden = host != null,
                activeError = null,
                isLoading = true,
                progress = 8,
                snackbarMessage = if (newMode == SiteMode.DESKTOP) {
                    "Switched to desktop browser mode"
                } else {
                    "Switched to mobile layout for this site"
                },
            )
        }
    }

    fun toggleDefaultSiteMode() {
        val newMode = if (_uiState.value.defaultSiteMode == SiteMode.DESKTOP) {
            SiteMode.MOBILE
        } else {
            SiteMode.DESKTOP
        }
        viewModelScope.launch {
            preferencesRepository.setDefaultSiteMode(newMode)
        }
        _uiState.update {
            it.copy(
                defaultSiteMode = newMode,
                snackbarMessage = if (newMode == SiteMode.DESKTOP) {
                    "New sites will default to desktop mode"
                } else {
                    "New sites will default to mobile mode"
                },
            )
        }
    }

    // Bookmark toolbar star & Add/Edit modal sheet
    fun openBookmarkEditorForCurrentPage() {
        val state = _uiState.value
        if (state.isHomeVisible) return
        val normalizedCurrent = UrlResolver.normalizeBookmarkUrl(state.currentUrl)
        val existing = state.currentPageBookmark ?: findBookmarkMatch(normalizedCurrent)
        val matchedFavicon = if (latestFaviconUrl == normalizedCurrent) latestFaviconBytes else null

        _uiState.update {
            it.copy(
                bookmarkEditorError = null,
                bookmarkEditorRequest = BookmarkEditorRequest(
                    existing = existing,
                    initialTitle = state.pageTitle.ifBlank { UrlResolver.formatDisplayHost(state.currentUrl) },
                    initialUrl = normalizedCurrent,
                    capturedFavicon = matchedFavicon,
                ),
            )
        }
    }

    fun saveBookmarkFromEditor(
        title: String,
        rawUrl: String,
        folderId: Long?,
        isPinned: Boolean,
    ) {
        val request = _uiState.value.bookmarkEditorRequest ?: return
        viewModelScope.launch {
            val existing = request.existing
            val result = if (existing != null) {
                bookmarkRepository.updateBookmark(
                    existing = existing,
                    title = title,
                    rawUrl = rawUrl,
                    folderId = folderId,
                    isPinned = isPinned,
                    favicon = existing.favicon ?: request.capturedFavicon,
                )
            } else {
                bookmarkRepository.saveNewBookmark(
                    title = title,
                    rawUrl = rawUrl,
                    folderId = folderId,
                    isPinned = isPinned,
                    favicon = request.capturedFavicon,
                )
            }

            when (result) {
                is SaveBookmarkResult.Saved -> {
                    _uiState.update {
                        it.copy(
                            bookmarkEditorRequest = null,
                            bookmarkEditorError = null,
                            snackbarMessage = "Bookmark saved",
                        )
                    }
                }
                is SaveBookmarkResult.Updated -> {
                    _uiState.update {
                        it.copy(
                            bookmarkEditorRequest = null,
                            bookmarkEditorError = null,
                            snackbarMessage = "Bookmark updated",
                        )
                    }
                }
                is SaveBookmarkResult.DuplicateExists -> {
                    _uiState.update {
                        it.copy(bookmarkEditorError = "This URL is already bookmarked")
                    }
                }
                is SaveBookmarkResult.InvalidUrl -> {
                    _uiState.update {
                        it.copy(bookmarkEditorError = result.message)
                    }
                }
            }
        }
    }

    fun deleteBookmarkFromEditor(bookmarkId: Long) {
        viewModelScope.launch {
            bookmarkRepository.deleteBookmark(bookmarkId)
            _uiState.update {
                it.copy(
                    bookmarkEditorRequest = null,
                    bookmarkEditorError = null,
                    snackbarMessage = "Bookmark deleted",
                )
            }
        }
    }

    fun dismissBookmarkEditor() {
        _uiState.update {
            it.copy(bookmarkEditorRequest = null, bookmarkEditorError = null)
        }
    }

    fun openBookmarksScreen() {
        _uiState.update {
            it.copy(
                isMenuExpanded = false,
                isSettingsScreenVisible = false,
                isBookmarksScreenVisible = true,
            )
        }
    }

    fun closeBookmarksScreen() {
        _uiState.update { it.copy(isBookmarksScreenVisible = false) }
    }

    fun openSettingsScreen() {
        _uiState.update {
            it.copy(
                isMenuExpanded = false,
                isBookmarksScreenVisible = false,
                isSettingsScreenVisible = true,
            )
        }
    }

    fun closeSettingsScreen() {
        _uiState.update { it.copy(isSettingsScreenVisible = false) }
    }

    fun startEditingOmnibox() {
        _uiState.update { state ->
            state.copy(
                isEditingOmnibox = true,
                omniboxText = if (state.isHomeVisible) "" else state.currentUrl,
            )
        }
    }

    fun onOmniboxTextChanged(text: String) {
        _uiState.update { it.copy(omniboxText = text) }
    }

    fun cancelEditingOmnibox() {
        _uiState.update { state ->
            state.copy(
                isEditingOmnibox = false,
                omniboxText = if (state.isHomeVisible) "" else state.currentUrl,
            )
        }
    }

    fun toggleFullScreen() {
        _uiState.update { it.copy(isFullScreen = !it.isFullScreen, isMenuExpanded = false) }
    }

    fun exitFullScreen() {
        _uiState.update { it.copy(isFullScreen = false) }
    }

    fun openFindInPage() {
        _uiState.update {
            it.copy(
                isMenuExpanded = false,
                isFullScreen = false,
                findInPage = FindInPageState(isActive = true),
            )
        }
    }

    fun updateFindQuery(query: String) {
        _uiState.update {
            it.copy(findInPage = it.findInPage.copy(query = query))
        }
        engine?.findInPage(query)
    }

    fun findNext() {
        engine?.findNext(forward = true)
    }

    fun findPrevious() {
        engine?.findNext(forward = false)
    }

    fun closeFindInPage() {
        engine?.clearFindMatches()
        _uiState.update { it.copy(findInPage = FindInPageState()) }
    }

    fun openOverflowMenu() {
        _uiState.update { it.copy(isMenuExpanded = true) }
    }

    fun dismissOverflowMenu() {
        _uiState.update { it.copy(isMenuExpanded = false) }
    }

    fun showClearDataDialog() {
        _uiState.update { it.copy(isMenuExpanded = false, isClearDataDialogVisible = true) }
    }

    fun dismissClearDataDialog() {
        _uiState.update { it.copy(isClearDataDialogVisible = false) }
    }

    fun confirmClearBrowsingData(resetSiteOverrides: Boolean) {
        clearAllBrowsingDataInternal()
        if (resetSiteOverrides) {
            viewModelScope.launch {
                preferencesRepository.clearAllOverrides()
                preferencesRepository.setDefaultSiteMode(SiteMode.DESKTOP)
            }
        }
        _uiState.update {
            it.copy(
                isClearDataDialogVisible = false,
                snackbarMessage = "Browsing data cleared",
            )
        }
    }

    fun clearAllBrowsingDataInternal() {
        engine?.clearBrowsingData()
        lastLoadedWebUrl = null
        viewModelScope.launch {
            storedSiteRepository.clearAll()
        }
        _uiState.update {
            it.copy(
                currentUrl = HOME_URL,
                omniboxText = "",
                pageTitle = "",
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                securityState = SecurityState.HOME,
                activeError = null,
                findInPage = FindInPageState(),
                currentPageBookmark = null,
            )
        }
    }

    private fun performExitDataWipe() {
        engine?.clearBrowsingData()
        WebStorageSessionManager.clearAllWebStorage()
        WebStorageSessionManager.clearAllCookies()
        viewModelScope.launch {
            storedSiteRepository.clearAll()
        }
    }

    fun showEngineInfoSheet() {
        val freshInfo = engine?.getEngineInfo() ?: _uiState.value.engineInfo
        _uiState.update {
            it.copy(
                isMenuExpanded = false,
                isEngineInfoSheetVisible = true,
                engineInfo = freshInfo,
            )
        }
    }

    fun dismissEngineInfoSheet() {
        _uiState.update { it.copy(isEngineInfoSheetVisible = false) }
    }

    fun dismissJsDialog() {
        _uiState.update { it.copy(jsDialog = null) }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun saveEngineState(outState: Bundle) {
        engine?.flushCookies()
        engine?.saveState(outState)
    }

    fun restoreEngineState(savedState: Bundle): Boolean {
        return engine?.restoreState(savedState) ?: false
    }

    fun onHostPause() {
        engine?.flushCookies()
        engine?.onPause()
    }

    fun onHostResume() {
        engine?.onResume()
        viewModelScope.launch {
            if (latestPrefs.pendingExitClear) {
                preferencesRepository.setPendingExitClear(false)
            }
        }
    }

    fun onHostStop(isFinishing: Boolean) {
        engine?.flushCookies()
        viewModelScope.launch {
            when {
                latestPrefs.clearDataOnExit && isFinishing -> {
                    performExitDataWipe()
                    preferencesRepository.setPendingExitClear(false)
                }
                !latestPrefs.keepMeLoggedIn && isFinishing -> {
                    WebStorageSessionManager.clearAllCookies()
                    preferencesRepository.setPendingExitClear(false)
                }
                latestPrefs.clearDataOnExit || !latestPrefs.keepMeLoggedIn -> {
                    // Mark pending so force-stops or process kills also respect user preference
                    preferencesRepository.setPendingExitClear(true)
                }
            }
        }
    }

    private fun findBookmarkMatch(url: String?): com.example.data.db.BookmarkEntity? {
        if (url.isNullOrBlank() || url == HOME_URL) return null
        val normalized = UrlResolver.normalizeBookmarkUrl(url)
        return allBookmarksCache.find { it.url == normalized }
    }

    override fun onCleared() {
        engine?.flushCookies()
        engine?.destroy()
        engine = null
        super.onCleared()
    }
}
