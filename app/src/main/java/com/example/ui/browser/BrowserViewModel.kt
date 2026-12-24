package com.example.ui.browser

import android.app.Application
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.ContextCompat
import com.example.core.model.BrowserError
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DocumentViewerRequest
import com.example.core.model.DownloadRequest
import com.example.core.model.FindInPageState
import com.example.core.model.HOME_URL
import com.example.core.model.JsDialogState
import com.example.core.model.LocationPreset
import com.example.core.model.ProxyConnectionStatus
import com.example.core.model.ProxyLatencyFilter
import com.example.core.model.ProxyRelayNode
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.bookmarks.BookmarkRepository
import com.example.data.bookmarks.SaveBookmarkResult
import com.example.data.bookmarks.StoredSiteRepository
import com.example.data.db.BookmarkEntity
import com.example.data.db.BrowserTabEntity
import com.example.data.db.HistoryEntity
import com.example.data.db.OpenBrowserDatabase
import com.example.data.downloads.DownloadRepository
import com.example.data.extensions.UserscriptRepository
import com.example.data.history.HistoryRepository
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.data.preferences.SitePreferencesRepository
import com.example.data.preferences.SitePreferencesSnapshot
import com.example.data.tabs.TabRepository
import com.example.engine.BrowserEngineCallbacks
import com.example.engine.LivePageDiagnostics
import com.example.engine.PageConsoleEntry
import com.example.engine.VirtualPointerAction
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.diagnostics.DetectionLogFilter
import com.example.engine.diagnostics.DetectionLogMerger
import com.example.engine.diagnostics.LogRedactor
import com.example.engine.downloads.BrowserDownloadManager
import com.example.engine.extensions.ExtensionCompatibilityProfile
import com.example.engine.extensions.UserscriptParser
import com.example.engine.geolocation.GeolocationOverrideProvider
import com.example.engine.privacy.BlockedTrackerEntry
import com.example.engine.privacy.TrackerMatch
import com.example.engine.proxy.ProxyRelayService
import com.example.engine.proxy.WebViewProxyManager
import com.example.engine.webview.AndroidWebViewEngine
import com.example.engine.webview.WebStorageSessionManager
import com.example.ui.bookmarks.components.BookmarkEditorRequest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val tabRepository: TabRepository,
    private val historyRepository: HistoryRepository,
    private val downloadRepository: DownloadRepository,
    private val userscriptRepository: UserscriptRepository,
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
        tabRepository = TabRepository(OpenBrowserDatabase.getInstance(application).browserTabDao()),
        historyRepository = HistoryRepository(OpenBrowserDatabase.getInstance(application).historyDao()),
        downloadRepository = DownloadRepository(OpenBrowserDatabase.getInstance(application).downloadDao()),
        userscriptRepository = UserscriptRepository(OpenBrowserDatabase.getInstance(application).userscriptDao()),
    )

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _extensionCompat = MutableStateFlow<ExtensionCompatibilityProfile?>(null)
    val extensionCompat: StateFlow<ExtensionCompatibilityProfile?> = _extensionCompat.asStateFlow()

    @Volatile
    private var latestPrefs = SitePreferencesSnapshot()
    private var tabPool: TabEnginePool? = null
    private var thumbnailVersionJob: Job? = null
    private var proxyFetchJob: Job? = null
    private var proxyConnectJob: Job? = null
    private var isDarkThemeEnabled = false
    private var hasHandledColdStartSweep = false
    private var hasRestoredTabs = false
    private var hasSyncedInitialProxy = false
    private var allBookmarksCache = emptyList<BookmarkEntity>()
    private var recentHistoryCache = emptyList<HistoryEntity>()
    private val recentlyClosedTabs = ArrayDeque<BrowserTabSummary>()
    private val pendingRewriteByTab = mutableMapOf<String, Pair<String, String>>()
    private var lastVirtualMoveDispatchMs = 0L

    init {
        val proxySupported = WebViewProxyManager.isProxyOverrideSupported()
        _uiState.update {
            it.copy(
                isMultiProfileSupported = AndroidWebViewEngine.isMultiProfileSupported(),
                isProxySupported = proxySupported,
                proxyConnectionStatus = if (proxySupported) ProxyConnectionStatus.DIRECT else ProxyConnectionStatus.UNSUPPORTED,
            )
        }
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                latestPrefs = prefs
                val stateSnapshot = _uiState.value
                val currentHost = UrlResolver.extractHost(stateSnapshot.currentUrl)
                val resolvedIdentity = prefs.resolveIdentityForHost(currentHost)
                val resolvedMode = resolvedIdentity.effectiveSiteMode
                val isOverridden = prefs.isHostOverridden(currentHost)
                val trackerEnabledForCurrent = prefs.resolveTrackerBlockingForHost(currentHost)
                val trackerOverridden = prefs.isTrackerHostOverridden(currentHost)
                val activeGeoScript = if (prefs.mockLocationEnabled) {
                    prefs.activeLocationPreset?.let { GeolocationOverrideProvider.buildOverrideScript(it) }
                } else {
                    null
                }
                _uiState.update { state ->
                    val updated = state.copy(
                        defaultSiteMode = prefs.defaultSiteMode,
                        activeSiteMode = resolvedMode,
                        defaultIdentity = prefs.defaultIdentitySelection,
                        activeIdentity = resolvedIdentity,
                        isDesktopShellEnabled = prefs.desktopShellEnabled,
                        searchEngine = prefs.searchEngine,
                        appThemeMode = prefs.appThemeMode,
                        pageTextZoomPercent = prefs.pageTextZoomPercent,
                        pullToRefreshEnabled = prefs.pullToRefreshEnabled,
                        isCurrentHostOverridden = isOverridden,
                        trackerBlockingDefault = prefs.trackerBlockingEnabled,
                        isTrackerBlockingEnabledForCurrentSite = trackerEnabledForCurrent,
                        isCurrentTrackerHostOverridden = trackerOverridden,
                        mockLocationEnabled = prefs.mockLocationEnabled,
                        activeLocationPresetId = prefs.activeLocationPresetId,
                        locationPresets = prefs.locationPresets,
                        customProxyNodes = prefs.customProxyNodes,
                        proxyLocations = if (state.proxyLocations.isEmpty() && prefs.cachedProxyNodes.isNotEmpty()) {
                            prefs.cachedProxyNodes.filter {
                                it.isStrictSecureProtocol && !it.verifiedExitIp.isNullOrBlank()
                            }
                        } else {
                            state.proxyLocations
                        },
                    )
                    if (updated.isEditingOmnibox) {
                        updated.copy(omniboxSuggestions = computeSuggestions(updated.omniboxText))
                    } else {
                        updated
                    }
                }
                tabPool?.setTextZoomPercent(prefs.pageTextZoomPercent)
                tabPool?.applyGeolocationOverride(activeGeoScript)
                if (!hasSyncedInitialProxy) {
                    hasSyncedInitialProxy = true
                    if (prefs.proxyRelayEnabled || prefs.selectedProxyNode != null) {
                        val executor = ContextCompat.getMainExecutor(getApplication())
                        WebViewProxyManager.clearProxy(executor = executor)
                        preferencesRepository.setProxyRelayState(enabled = false, node = null)
                    }
                }
                val engine = activeEngine()
                if (engine != null && !isOverridden && engine.activeIdentity != resolvedIdentity) {
                    engine.applyIdentity(
                        identity = resolvedIdentity,
                        reloadIfLoaded = !stateSnapshot.isHomeVisible,
                    )
                }
            }
        }
        viewModelScope.launch {
            bookmarkRepository.allBookmarks.collect { bookmarks ->
                allBookmarksCache = bookmarks
                val currentMatch = findBookmarkMatch(_uiState.value.currentUrl)
                _uiState.update { state ->
                    val updated = state.copy(currentPageBookmark = currentMatch)
                    if (updated.isEditingOmnibox) {
                        updated.copy(omniboxSuggestions = computeSuggestions(updated.omniboxText))
                    } else {
                        updated
                    }
                }
            }
        }
        viewModelScope.launch {
            bookmarkRepository.observeStartPageShortcuts(limit = 8).collect { shortcuts ->
                _uiState.update { it.copy(startPageBookmarks = shortcuts) }
            }
        }
        viewModelScope.launch {
            historyRepository.observeTopSites(limit = 8).collect { sites ->
                _uiState.update { it.copy(topSites = sites) }
            }
        }
        viewModelScope.launch {
            historyRepository.recentHistory.collect { entries ->
                recentHistoryCache = entries.take(200)
                if (_uiState.value.isEditingOmnibox) {
                    _uiState.update { state ->
                        state.copy(omniboxSuggestions = computeSuggestions(state.omniboxText))
                    }
                }
            }
        }
        viewModelScope.launch {
            bookmarkRepository.allFolders.collect { folders ->
                _uiState.update { it.copy(bookmarkFolders = folders) }
            }
        }
        viewModelScope.launch {
            userscriptRepository.enabledScripts.collect { entities ->
                val activeScripts = entities.mapNotNull { UserscriptParser.toActiveUserscript(it) }
                tabPool?.applyUserscripts(activeScripts)
            }
        }
    }

    fun getDefaultSiteMode(): SiteMode = latestPrefs.defaultSiteMode

    fun getDefaultIdentity(): BrowserIdentitySelection = latestPrefs.defaultIdentitySelection

    fun createCallbacksForTab(tabId: String): BrowserEngineCallbacks = object : BrowserEngineCallbacks {
        override fun onPageStarted(url: String, securityState: SecurityState) {
            val isActive = _uiState.value.activeTabId == tabId
            val previousUrl = findTab(tabId)?.url
            val newHost = UrlResolver.extractHost(url)
            val hostChanged = newHost != UrlResolver.extractHost(previousUrl)
            val pendingRewrite = pendingRewriteByTab[tabId]
            val rewrittenFrom = if (pendingRewrite != null && newHost == pendingRewrite.second) {
                pendingRewrite.first
            } else {
                if (hostChanged) pendingRewriteByTab.remove(tabId)
                null
            }
            updateTabSummary(tabId) {
                it.copy(
                    url = url,
                    title = if (hostChanged) "" else it.title,
                    favicon = if (hostChanged) null else it.favicon,
                    isLoading = true,
                    progress = 8,
                    securityState = securityState,
                    activeError = null,
                    lastAccessedAt = System.currentTimeMillis(),
                    blockedTrackers = emptyList(),
                    rewrittenFromMobileHost = rewrittenFrom,
                    consoleLogs = if (hostChanged) emptyList() else it.consoleLogs,
                    detectionLogs = if (hostChanged) emptyList() else it.detectionLogs,
                )
            }
            if (isActive) {
                val resolvedIdentity = latestPrefs.resolveIdentityForHost(newHost)
                _uiState.update { state ->
                    state.copy(
                        currentUrl = url,
                        omniboxText = if (state.isEditingOmnibox) state.omniboxText else url,
                        pageTitle = if (hostChanged) "" else state.pageTitle,
                        isLoading = true,
                        progress = 8,
                        securityState = securityState,
                        activeError = null,
                        activeSiteMode = resolvedIdentity.effectiveSiteMode,
                        activeIdentity = resolvedIdentity,
                        isCurrentHostOverridden = latestPrefs.isHostOverridden(newHost),
                        isTrackerBlockingEnabledForCurrentSite = latestPrefs.resolveTrackerBlockingForHost(newHost),
                        isCurrentTrackerHostOverridden = latestPrefs.isTrackerHostOverridden(newHost),
                        currentTabBlockedTrackers = emptyList(),
                        rewrittenFromMobileHost = rewrittenFrom,
                        currentTabConsoleLogs = if (hostChanged) emptyList() else state.currentTabConsoleLogs,
                        currentTabDetectionLogs = if (hostChanged) emptyList() else state.currentTabDetectionLogs,
                        liveDiagnostics = null,
                        currentPageBookmark = findBookmarkMatch(url),
                    )
                }
            }
        }

        override fun onPageFinished(url: String, title: String?, securityState: SecurityState) {
            val isActive = _uiState.value.activeTabId == tabId
            val tabSnapshot = findTab(tabId)
            val isIncognito = tabSnapshot?.isIncognito == true
            val cleanTitle = title?.takeIf { it.isNotBlank() }
            val effectiveSecurity = if (securityState == SecurityState.ERROR) {
                SecurityState.ERROR
            } else {
                securityState
            }
            updateTabSummary(tabId) {
                it.copy(
                    url = url,
                    title = cleanTitle ?: it.title,
                    isLoading = false,
                    progress = 100,
                    securityState = effectiveSecurity,
                    activeError = if (effectiveSecurity == SecurityState.ERROR) it.activeError else null,
                    lastAccessedAt = System.currentTimeMillis(),
                )
            }
            if (isActive) {
                val host = UrlResolver.extractHost(url)
                val resolvedIdentity = latestPrefs.resolveIdentityForHost(host)
                _uiState.update { state ->
                    state.copy(
                        currentUrl = url,
                        omniboxText = if (state.isEditingOmnibox) state.omniboxText else url,
                        pageTitle = cleanTitle ?: state.pageTitle,
                        isLoading = false,
                        progress = 100,
                        securityState = effectiveSecurity,
                        activeError = if (effectiveSecurity == SecurityState.ERROR) state.activeError else null,
                        activeSiteMode = resolvedIdentity.effectiveSiteMode,
                        activeIdentity = resolvedIdentity,
                        isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                        isTrackerBlockingEnabledForCurrentSite = latestPrefs.resolveTrackerBlockingForHost(host),
                        isCurrentTrackerHostOverridden = latestPrefs.isTrackerHostOverridden(host),
                        currentPageBookmark = findBookmarkMatch(url),
                    )
                }
                if (effectiveSecurity != SecurityState.ERROR && url.startsWith("http")) {
                    tabPool?.captureTabThumbnail(tabId)
                }
            }
            if (!isIncognito) {
                persistTabById(tabId)
            }
            if (shouldRecordVisit(url, effectiveSecurity, isIncognito = isIncognito)) {
                val tabFavicon = findTab(tabId)?.favicon
                viewModelScope.launch {
                    storedSiteRepository.recordVisitedOrigin(url)
                    bookmarkRepository.recordVisit(url)
                    historyRepository.recordVisit(url, cleanTitle, tabFavicon)
                }
            }
        }

        override fun onTitleChanged(title: String) {
            updateTabSummary(tabId) { it.copy(title = title) }
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update { it.copy(pageTitle = title) }
            }
            val tab = findTab(tabId)
            val tabUrl = tab?.url
            if (tab != null && !tabUrl.isNullOrBlank() && shouldRecordVisit(tabUrl, tab.securityState, isIncognito = tab.isIncognito)) {
                viewModelScope.launch {
                    historyRepository.updateTitleIfLatest(tabUrl, title)
                }
            }
        }

        override fun onFaviconReceived(url: String, faviconBytes: ByteArray) {
            val tab = findTab(tabId)
            val normalized = UrlResolver.normalizeBookmarkUrl(url)
            updateTabSummary(tabId) { it.copy(favicon = faviconBytes) }
            if (tab?.isIncognito == true) return
            viewModelScope.launch {
                bookmarkRepository.updateFavicon(normalized, faviconBytes)
                historyRepository.updateFavicon(normalized, faviconBytes)
                tabRepository.updateFavicon(tabId, faviconBytes)
            }
        }

        override fun onProgressChanged(progress: Int) {
            val clamped = progress.coerceIn(0, 100)
            val loading = clamped in 1..99
            updateTabSummary(tabId) { it.copy(progress = clamped, isLoading = loading) }
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update { it.copy(progress = clamped, isLoading = loading) }
            }
        }

        override fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
            val tabIsHome = findTab(tabId)?.url == HOME_URL
            val effectiveBack = if (tabIsHome) false else true
            val effectiveForward = if (tabIsHome) false else canGoForward
            updateTabSummary(tabId) { it.copy(canGoBack = effectiveBack, canGoForward = effectiveForward) }
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update { it.copy(canGoBack = effectiveBack, canGoForward = effectiveForward) }
            }
        }

        override fun onPageError(error: BrowserError) {
            updateTabSummary(tabId) {
                it.copy(isLoading = false, progress = 0, securityState = SecurityState.ERROR, activeError = error)
            }
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update {
                    it.copy(isLoading = false, progress = 0, securityState = SecurityState.ERROR, activeError = error)
                }
            }
        }

        override fun onFindResult(activeMatchOrdinal: Int, numberOfMatches: Int, isDoneCounting: Boolean) {
            if (_uiState.value.activeTabId != tabId) return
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
            _uiState.update { it.copy(snackbarMessage = "Opened link in current tab") }
        }

        override fun onNewTabRequested(url: String) {
            val sourceIsIncognito = findTab(tabId)?.isIncognito == true
            if (sourceIsIncognito) {
                createNewIncognitoTab(initialUrl = url, switchToIt = true)
                _uiState.update { it.copy(snackbarMessage = "Opened link in a new Incognito tab") }
            } else {
                createNewTab(initialUrl = url, switchToIt = true)
                _uiState.update { it.copy(snackbarMessage = "Opened link in a new tab") }
            }
        }

        override fun onPopupWindowRequested(
            popupView: View,
            url: String,
            onCloseRequested: () -> Unit,
        ) {
            _uiState.update { state ->
                state.activePopupCloseCallback?.invoke()
                state.copy(
                    activePopupView = popupView,
                    activePopupUrl = url,
                    activePopupCloseCallback = onCloseRequested,
                )
            }
        }

        override fun onPopupWindowUrlChanged(url: String) {
            _uiState.update { state ->
                if (state.activePopupView != null) {
                    state.copy(activePopupUrl = url)
                } else {
                    state
                }
            }
        }

        override fun onPopupWindowClosed() {
            _uiState.update { state ->
                state.copy(
                    activePopupView = null,
                    activePopupUrl = "",
                    activePopupCloseCallback = null,
                )
            }
        }

        override fun onConsoleMessage(entry: PageConsoleEntry) {
            _uiState.update { state ->
                val updatedTabs = state.tabs.map { tab ->
                    if (tab.id == tabId) {
                        val trimmed = (tab.consoleLogs + entry).takeLast(40)
                        tab.copy(consoleLogs = trimmed)
                    } else {
                        tab
                    }
                }
                val activeLogs = if (state.activeTabId == tabId) {
                    updatedTabs.firstOrNull { it.id == tabId }?.consoleLogs ?: state.currentTabConsoleLogs
                } else {
                    state.currentTabConsoleLogs
                }
                state.copy(
                    tabs = updatedTabs,
                    currentTabConsoleLogs = activeLogs,
                )
            }
        }

        override fun onDetectionLogs(entries: List<DetectionLogEntry>) {
            if (entries.isEmpty()) return
            _uiState.update { state ->
                val updatedTabs = state.tabs.map { tab ->
                    if (tab.id == tabId) {
                        tab.copy(detectionLogs = DetectionLogMerger.merge(tab.detectionLogs, entries))
                    } else {
                        tab
                    }
                }
                val activeDetLogs = if (state.activeTabId == tabId) {
                    updatedTabs.firstOrNull { it.id == tabId }?.detectionLogs ?: state.currentTabDetectionLogs
                } else {
                    state.currentTabDetectionLogs
                }
                state.copy(
                    tabs = updatedTabs,
                    currentTabDetectionLogs = activeDetLogs,
                )
            }
        }

        override fun onLiveDiagnosticsCaptured(diagnostics: LivePageDiagnostics) {
            _uiState.update { state ->
                if (state.activeTabId == tabId) {
                    state.copy(liveDiagnostics = diagnostics, isRunningDiagnostics = false)
                } else {
                    state
                }
            }
        }

        override fun onDownloadRequested(request: DownloadRequest) {
            enqueueDownload(request)
        }

        override fun onJsDialogRequested(dialog: JsDialogState) {
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update { it.copy(jsDialog = dialog) }
            }
        }

        override fun resolveSiteModeForUrl(url: String): SiteMode =
            latestPrefs.resolveModeForHost(UrlResolver.extractHost(url))

        override fun resolveIdentityForUrl(url: String): BrowserIdentitySelection =
            latestPrefs.resolveIdentityForHost(UrlResolver.extractHost(url))

        override fun onCustomViewChanged(view: View?, onExitCustomView: (() -> Unit)?) {
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update {
                    it.copy(customFullscreenView = view, customViewExitCallback = onExitCustomView)
                }
            }
        }

        override fun isTrackerBlockingEnabledForUrl(url: String): Boolean =
            latestPrefs.resolveTrackerBlockingForHost(UrlResolver.extractHost(url))

        override fun onTrackerBlocked(match: TrackerMatch) {
            _uiState.update { state ->
                val updatedTabs = state.tabs.map { tab ->
                    if (tab.id == tabId) {
                        val nextEntries = mergeBlockedTracker(tab.blockedTrackers, match)
                        tab.copy(blockedTrackers = nextEntries)
                    } else {
                        tab
                    }
                }
                val activeBlocked = if (state.activeTabId == tabId) {
                    updatedTabs.firstOrNull { it.id == tabId }?.blockedTrackers ?: state.currentTabBlockedTrackers
                } else {
                    state.currentTabBlockedTrackers
                }
                state.copy(
                    tabs = updatedTabs,
                    currentTabBlockedTrackers = activeBlocked,
                )
            }
        }

        override fun onMobileSubdomainRewritten(originalHost: String, desktopHost: String) {
            val cleanDesktop = desktopHost.removePrefix("www.").lowercase()
            pendingRewriteByTab[tabId] = originalHost to cleanDesktop
            updateTabSummary(tabId) { it.copy(rewrittenFromMobileHost = originalHost) }
            if (_uiState.value.activeTabId == tabId) {
                _uiState.update {
                    it.copy(rewrittenFromMobileHost = originalHost)
                }
            }
        }
    }

    fun attachTabPool(pool: TabEnginePool) {
        tabPool = pool
        thumbnailVersionJob?.cancel()
        thumbnailVersionJob = viewModelScope.launch {
            pool.thumbnailCache.version.collect { version ->
                _uiState.update { it.copy(thumbnailVersion = version) }
            }
        }
        pool.setDarkModeEnabled(isDarkThemeEnabled)
        pool.setTextZoomPercent(latestPrefs.pageTextZoomPercent)
        val initialGeoScript = if (latestPrefs.mockLocationEnabled) {
            latestPrefs.activeLocationPreset?.let { GeolocationOverrideProvider.buildOverrideScript(it) }
        } else {
            null
        }
        pool.applyGeolocationOverride(initialGeoScript)
        runColdStartSessionCheckIfNeeded()
        if (!hasRestoredTabs) {
            hasRestoredTabs = true
            viewModelScope.launch {
                val enabled = userscriptRepository.getEnabledScripts()
                    .mapNotNull { UserscriptParser.toActiveUserscript(it) }
                pool.applyUserscripts(enabled)

                val savedTabs = tabRepository.getAllTabs()
                if (savedTabs.isEmpty()) {
                    val first = tabRepository.createNewTabEntity(url = HOME_URL, position = 0, isActive = true)
                    tabRepository.upsertTab(first)
                    val summary = first.toSummary()
                    _uiState.update { it.copy(tabs = listOf(summary), activeTabId = summary.id) }
                    activateEngineForTab(summary, loadUrlIfMissing = false)
                } else {
                    val summaries = savedTabs.map { it.toSummary() }
                    val active = savedTabs.firstOrNull { it.isActive } ?: savedTabs.first()
                    val activeSummary = active.toSummary()
                    _uiState.update {
                        it.copy(
                            tabs = summaries,
                            activeTabId = activeSummary.id,
                            currentUrl = activeSummary.url,
                            omniboxText = if (activeSummary.url == HOME_URL) "" else activeSummary.url,
                            pageTitle = activeSummary.title,
                            securityState = securityForUrl(activeSummary.url),
                            canGoBack = activeSummary.url != HOME_URL,
                        )
                    }
                    activateEngineForTab(activeSummary, loadUrlIfMissing = true)
                }
            }
        } else {
            val active = findTab(_uiState.value.activeTabId) ?: _uiState.value.tabs.firstOrNull()
            if (active != null) {
                activateEngineForTab(active, loadUrlIfMissing = true)
            }
        }
    }

    fun detachTabPool() {
        thumbnailVersionJob?.cancel()
        thumbnailVersionJob = null
        persistAllTabsSnapshot()
        tabPool = null
    }

    fun getTabThumbnail(tabId: String): Bitmap? = tabPool?.thumbnailCache?.get(tabId)

    private fun activateEngineForTab(tab: BrowserTabSummary, loadUrlIfMissing: Boolean) {
        val pool = tabPool ?: return
        val engine = pool.activateTab(tab.id, isIncognito = tab.isIncognito)
        val info = engine.getEngineInfo()
        val targetIdentity = latestPrefs.resolveIdentityForHost(UrlResolver.extractHost(tab.url))
        _uiState.update {
            it.copy(
                engineInfo = info,
                isMultiProfileSupported = info.supportsMultiProfile,
                activeIdentity = targetIdentity,
                activeSiteMode = targetIdentity.effectiveSiteMode,
            )
        }
        _extensionCompat.value = engine.getCompatibilityProfile()
        if (loadUrlIfMissing && tab.url.startsWith("http") && engine.webView.url.isNullOrBlank()) {
            engine.restoreScrollY(tab.scrollY)
            engine.loadUrl(tab.url, targetIdentity)
        }
    }

    private fun runColdStartSessionCheckIfNeeded() {
        if (hasHandledColdStartSweep) return
        hasHandledColdStartSweep = true
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            latestPrefs = prefs
            when {
                prefs.pendingExitClear && !prefs.keepMeLoggedIn -> {
                    WebStorageSessionManager.clearAllCookies()
                    preferencesRepository.setPendingExitClear(false)
                }
                else -> {
                    if (prefs.pendingExitClear) {
                        preferencesRepository.setPendingExitClear(false)
                    }
                    WebStorageSessionManager.ensurePersistentCookiesEnabled()
                }
            }
        }
    }

    fun syncWebViewDarkTheme(isDarkTheme: Boolean) {
        isDarkThemeEnabled = isDarkTheme
        tabPool?.setDarkModeEnabled(isDarkTheme)
    }

    // --- Multi-Tab Actions ---

    fun createNewTab(initialUrl: String = HOME_URL, switchToIt: Boolean = true) {
        val resolved = if (initialUrl == HOME_URL) {
            HOME_URL
        } else {
            UrlResolver.resolve(initialUrl, latestPrefs.searchEngine)
        }
        val newEntity = tabRepository.createNewTabEntity(
            url = resolved,
            title = "",
            position = _uiState.value.regularTabCount,
            isActive = switchToIt,
        )
        val summary = newEntity.toSummary()
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + summary,
                isMenuExpanded = false,
                isStartLauncherOpen = false,
                isDesktopWindowMinimized = if (switchToIt) false else state.isDesktopWindowMinimized,
                isTabSwitcherVisible = if (switchToIt) false else state.isTabSwitcherVisible,
                tabSwitcherShowsIncognito = false,
            )
        }
        if (switchToIt) {
            switchToTab(summary.id)
            if (resolved.startsWith("http")) {
                navigateTo(resolved)
            }
        } else {
            viewModelScope.launch { tabRepository.upsertTab(newEntity) }
        }
    }

    fun createNewIncognitoTab(initialUrl: String = HOME_URL, switchToIt: Boolean = true) {
        val resolved = if (initialUrl == HOME_URL) {
            HOME_URL
        } else {
            UrlResolver.resolve(initialUrl, latestPrefs.searchEngine)
        }
        val summary = BrowserTabSummary(
            id = "incog_${UUID.randomUUID()}",
            url = resolved,
            title = "",
            securityState = securityForUrl(resolved),
            canGoBack = resolved != HOME_URL,
            isIncognito = true,
        )
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + summary,
                isMenuExpanded = false,
                isStartLauncherOpen = false,
                isDesktopWindowMinimized = if (switchToIt) false else state.isDesktopWindowMinimized,
                isTabSwitcherVisible = if (switchToIt) false else state.isTabSwitcherVisible,
                tabSwitcherShowsIncognito = true,
            )
        }
        if (switchToIt) {
            switchToTab(summary.id)
            if (resolved.startsWith("http")) {
                navigateTo(resolved)
            }
        }
    }

    fun switchToTab(tabId: String) {
        val outgoingId = _uiState.value.activeTabId
        if (outgoingId.isNotEmpty() && outgoingId != tabId) {
            val outgoingTab = findTab(outgoingId)
            val scrollY = tabPool?.getExistingEngine(outgoingId)?.getScrollY() ?: 0
            updateTabSummary(outgoingId) { it.copy(scrollY = scrollY) }
            if (outgoingTab?.isIncognito != true) {
                viewModelScope.launch { tabRepository.updateScrollY(outgoingId, scrollY) }
            }
        }
        val target = findTab(tabId) ?: return
        val host = UrlResolver.extractHost(target.url)
        val resolvedIdentity = latestPrefs.resolveIdentityForHost(host)
        val isHome = target.url == HOME_URL
        _uiState.update { state ->
            state.copy(
                activeTabId = target.id,
                isIncognitoActive = target.isIncognito,
                tabSwitcherShowsIncognito = target.isIncognito,
                isDesktopWindowMinimized = false,
                isStartLauncherOpen = false,
                currentUrl = target.url,
                omniboxText = if (isHome) "" else target.url,
                isEditingOmnibox = false,
                omniboxSuggestions = emptyList(),
                pageTitle = target.title,
                isLoading = target.isLoading,
                progress = target.progress,
                canGoBack = target.canGoBack || !isHome,
                canGoForward = target.canGoForward,
                securityState = target.securityState,
                activeError = target.activeError,
                activeSiteMode = resolvedIdentity.effectiveSiteMode,
                activeIdentity = resolvedIdentity,
                isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                isTrackerBlockingEnabledForCurrentSite = latestPrefs.resolveTrackerBlockingForHost(host),
                isCurrentTrackerHostOverridden = latestPrefs.isTrackerHostOverridden(host),
                currentTabBlockedTrackers = target.blockedTrackers,
                rewrittenFromMobileHost = target.rewrittenFromMobileHost,
                currentTabConsoleLogs = target.consoleLogs,
                currentTabDetectionLogs = target.detectionLogs,
                liveDiagnostics = null,
                currentPageBookmark = findBookmarkMatch(target.url),
                findInPage = FindInPageState(),
                isTabSwitcherVisible = false,
                isMenuExpanded = false,
                isShieldSheetVisible = false,
                isIdentitySheetVisible = false,
                isDetectionLogSheetVisible = false,
            )
        }
        activateEngineForTab(target, loadUrlIfMissing = true)
        if (!target.isIncognito) {
            viewModelScope.launch { tabRepository.setActiveTab(target.id) }
        }
    }

    fun closeTab(tabId: String) {
        val currentTabs = _uiState.value.tabs
        val closingIndex = currentTabs.indexOfFirst { it.id == tabId }
        if (closingIndex == -1) return
        val closingTab = currentTabs[closingIndex]
        if (!closingTab.isIncognito && (closingTab.url != HOME_URL || closingTab.title.isNotBlank())) {
            recentlyClosedTabs.addFirst(closingTab)
            while (recentlyClosedTabs.size > 10) recentlyClosedTabs.removeLast()
        }

        tabPool?.closeTab(tabId)
        val remaining = currentTabs.filterNot { it.id == tabId }
        if (!closingTab.isIncognito) {
            viewModelScope.launch { tabRepository.deleteTab(tabId) }
        }

        val sameModeRemaining = remaining.filter { it.isIncognito == closingTab.isIncognito }
        if (closingTab.isIncognito) {
            _uiState.update {
                it.copy(
                    tabs = remaining,
                    tabSwitcherShowsIncognito = if (sameModeRemaining.isEmpty()) false else it.tabSwitcherShowsIncognito,
                )
            }
            if (_uiState.value.activeTabId == tabId) {
                val fallback = sameModeRemaining.lastOrNull() ?: remaining.lastOrNull()
                if (fallback != null) {
                    switchToTab(fallback.id)
                } else {
                    ensureFreshRegularTabAndSwitch()
                }
            }
            return
        }

        if (sameModeRemaining.isEmpty()) {
            val fresh = tabRepository.createNewTabEntity(url = HOME_URL, position = 0, isActive = true)
            val freshSummary = fresh.toSummary()
            _uiState.update {
                it.copy(
                    tabs = remaining + freshSummary,
                    canReopenClosedTab = recentlyClosedTabs.isNotEmpty(),
                )
            }
            viewModelScope.launch { tabRepository.upsertTab(fresh) }
            if (_uiState.value.activeTabId == tabId) {
                switchToTab(freshSummary.id)
            }
        } else {
            _uiState.update {
                it.copy(tabs = remaining, canReopenClosedTab = recentlyClosedTabs.isNotEmpty())
            }
            if (_uiState.value.activeTabId == tabId) {
                val nextIndex = (sameModeRemaining.lastIndex).coerceAtLeast(0)
                switchToTab(sameModeRemaining[nextIndex].id)
            }
            persistAllTabsSnapshot()
        }
    }

    private fun ensureFreshRegularTabAndSwitch() {
        val fresh = tabRepository.createNewTabEntity(url = HOME_URL, position = 0, isActive = true)
        val freshSummary = fresh.toSummary()
        _uiState.update {
            it.copy(
                tabs = it.tabs + freshSummary,
                isIncognitoActive = false,
                tabSwitcherShowsIncognito = false,
            )
        }
        viewModelScope.launch { tabRepository.upsertTab(fresh) }
        switchToTab(freshSummary.id)
    }

    fun duplicateTab(tabId: String) {
        val source = findTab(tabId) ?: return
        if (source.isIncognito) {
            createNewIncognitoTab(initialUrl = source.url, switchToIt = true)
        } else {
            createNewTab(initialUrl = source.url, switchToIt = true)
        }
    }

    fun reloadTab(tabId: String) {
        val engine = tabPool?.getExistingEngine(tabId)
        if (engine != null) {
            engine.reload()
        } else {
            switchToTab(tabId)
        }
    }

    fun reopenClosedTab() {
        val last = recentlyClosedTabs.removeFirstOrNull() ?: return
        _uiState.update { it.copy(canReopenClosedTab = recentlyClosedTabs.isNotEmpty()) }
        createNewTab(initialUrl = last.url, switchToIt = true)
    }

    fun closeAllTabs() {
        val incognitoTabs = _uiState.value.incognitoTabs
        _uiState.value.regularTabs.forEach { tab ->
            if (tab.url != HOME_URL) {
                recentlyClosedTabs.addFirst(tab)
            }
        }
        while (recentlyClosedTabs.size > 10) recentlyClosedTabs.removeLast()
        tabPool?.retainOnly(incognitoTabs.map { it.id }.toSet())
        val fresh = tabRepository.createNewTabEntity(url = HOME_URL, position = 0, isActive = true)
        val freshSummary = fresh.toSummary()
        _uiState.update {
            it.copy(
                tabs = incognitoTabs + freshSummary,
                activeTabId = freshSummary.id,
                isIncognitoActive = false,
                tabSwitcherShowsIncognito = false,
                canReopenClosedTab = recentlyClosedTabs.isNotEmpty(),
                currentUrl = HOME_URL,
                omniboxText = "",
                pageTitle = "",
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                securityState = SecurityState.HOME,
                activeError = null,
                currentPageBookmark = null,
                isTabSwitcherVisible = false,
                snackbarMessage = "Closed all tabs",
            )
        }
        viewModelScope.launch { tabRepository.replaceAll(listOf(fresh)) }
        activateEngineForTab(freshSummary, loadUrlIfMissing = false)
    }

    fun closeAllIncognitoTabs() {
        val regular = _uiState.value.regularTabs
        tabPool?.closeAllIncognitoTabs()
        if (regular.isEmpty()) {
            ensureFreshRegularTabAndSwitch()
            _uiState.update { it.copy(snackbarMessage = "Closed all Incognito tabs", isTabSwitcherVisible = false) }
            return
        }
        val wasIncognitoActive = _uiState.value.isIncognitoActive
        _uiState.update {
            it.copy(
                tabs = regular,
                tabSwitcherShowsIncognito = false,
                snackbarMessage = "Closed all Incognito tabs",
            )
        }
        if (wasIncognitoActive) {
            switchToTab(regular.last().id)
        }
    }

    fun setTabSwitcherShowsIncognito(showIncognito: Boolean) {
        _uiState.update { it.copy(tabSwitcherShowsIncognito = showIncognito) }
    }

    // --- Navigation ---

    fun navigateTo(rawInput: String) {
        val resolved = UrlResolver.resolve(rawInput, latestPrefs.searchEngine)
        _uiState.update {
            it.copy(
                isEditingOmnibox = false,
                omniboxSuggestions = emptyList(),
                activeError = null,
                isDesktopWindowMinimized = false,
                isStartLauncherOpen = false,
                isTabSwitcherVisible = false,
                isBookmarksScreenVisible = false,
                isHistoryScreenVisible = false,
                isDownloadsScreenVisible = false,
                isExtensionsScreenVisible = false,
                isSettingsScreenVisible = false,
            )
        }

        if (resolved == HOME_URL) {
            goHome()
            return
        }

        val activeId = _uiState.value.activeTabId
        val host = UrlResolver.extractHost(resolved)
        val targetIdentity = latestPrefs.resolveIdentityForHost(host)
        val targetMode = targetIdentity.effectiveSiteMode
        val secState = securityForUrl(resolved)
        pendingRewriteByTab.remove(activeId)
        updateTabSummary(activeId) {
            it.copy(
                url = resolved,
                isLoading = true,
                progress = 5,
                securityState = secState,
                activeError = null,
                lastAccessedAt = System.currentTimeMillis(),
                blockedTrackers = emptyList(),
                rewrittenFromMobileHost = null,
                consoleLogs = emptyList(),
                detectionLogs = emptyList(),
            )
        }
        _uiState.update {
            it.copy(
                currentUrl = resolved,
                omniboxText = resolved,
                isLoading = true,
                progress = 5,
                securityState = secState,
                activeSiteMode = targetMode,
                activeIdentity = targetIdentity,
                isCurrentHostOverridden = latestPrefs.isHostOverridden(host),
                isTrackerBlockingEnabledForCurrentSite = latestPrefs.resolveTrackerBlockingForHost(host),
                isCurrentTrackerHostOverridden = latestPrefs.isTrackerHostOverridden(host),
                currentTabBlockedTrackers = emptyList(),
                rewrittenFromMobileHost = null,
                currentTabConsoleLogs = emptyList(),
                currentTabDetectionLogs = emptyList(),
                liveDiagnostics = null,
                isShieldSheetVisible = false,
                isIdentitySheetVisible = false,
                isDetectionLogSheetVisible = false,
                canGoBack = true,
                findInPage = FindInPageState(),
                currentPageBookmark = findBookmarkMatch(resolved),
            )
        }
        activeEngine()?.clearFindMatches()
        activeEngine()?.loadUrl(resolved, targetIdentity)
        persistTabById(activeId)
    }

    fun goHome() {
        val activeId = _uiState.value.activeTabId
        if (!_uiState.value.isHomeVisible) {
            tabPool?.captureActiveThumbnail()
        }
        activeEngine()?.stopLoading()
        activeEngine()?.clearFindMatches()
        pendingRewriteByTab.remove(activeId)
        updateTabSummary(activeId) {
            it.copy(
                url = HOME_URL,
                title = "",
                favicon = null,
                isLoading = false,
                progress = 0,
                securityState = SecurityState.HOME,
                activeError = null,
                canGoBack = false,
                canGoForward = false,
                blockedTrackers = emptyList(),
                rewrittenFromMobileHost = null,
                consoleLogs = emptyList(),
                detectionLogs = emptyList(),
            )
        }
        val defaultSel = latestPrefs.defaultIdentitySelection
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
                activeSiteMode = defaultSel.effectiveSiteMode,
                activeIdentity = defaultSel,
                isCurrentHostOverridden = false,
                isTrackerBlockingEnabledForCurrentSite = latestPrefs.trackerBlockingEnabled,
                isCurrentTrackerHostOverridden = false,
                currentTabBlockedTrackers = emptyList(),
                rewrittenFromMobileHost = null,
                currentTabConsoleLogs = emptyList(),
                currentTabDetectionLogs = emptyList(),
                liveDiagnostics = null,
                isShieldSheetVisible = false,
                isIdentitySheetVisible = false,
                isDetectionLogSheetVisible = false,
                canGoBack = false,
                canGoForward = false,
                findInPage = FindInPageState(),
                isFullScreen = false,
                currentPageBookmark = null,
            )
        }
        persistTabById(activeId)
    }

    fun handleBackPressed(): Boolean {
        val state = _uiState.value
        if (state.isTabSwitcherVisible) { closeTabSwitcher(); return true }
        if (state.isBookmarksScreenVisible) { closeBookmarksScreen(); return true }
        if (state.isHistoryScreenVisible) { closeHistoryScreen(); return true }
        if (state.isDownloadsScreenVisible) { closeDownloadsScreen(); return true }
        if (state.isExtensionsScreenVisible) { closeExtensionsScreen(); return true }
        if (state.isSettingsScreenVisible) { closeSettingsScreen(); return true }
        if (state.customFullscreenView != null) { state.customViewExitCallback?.invoke(); return true }
        if (state.activePopupView != null) { dismissPopupWindow(); return true }
        if (state.isDetectionLogSheetVisible) { dismissDetectionLogSheet(); return true }
        if (state.isIdentitySheetVisible) { dismissIdentitySheet(); return true }
        if (state.isShieldSheetVisible) { dismissShieldSheet(); return true }
        if (state.isEngineInfoSheetVisible) { dismissEngineInfoSheet(); return true }
        if (state.isClearDataDialogVisible) { dismissClearDataDialog(); return true }
        if (state.isStartLauncherOpen) { dismissStartLauncher(); return true }
        if (state.isVirtualTrackpadVisible) { dismissVirtualTrackpad(); return true }
        if (state.isMenuExpanded) { dismissOverflowMenu(); return true }
        if (state.findInPage.isActive) { closeFindInPage(); return true }
        if (state.isEditingOmnibox) { cancelEditingOmnibox(); return true }
        if (state.isFullScreen) { exitFullScreen(); return true }
        if (!state.isHomeVisible && !state.isDesktopWindowMinimized) {
            val wentBack = activeEngine()?.goBack() ?: false
            if (!wentBack) goHome()
            return true
        }
        if (state.isDesktopShellEnabled && state.isDesktopWindowMinimized) {
            setDesktopWindowMinimized(false)
            return true
        }
        return false
    }

    fun goForward() {
        activeEngine()?.goForward()
    }

    fun reloadOrStop() {
        val state = _uiState.value
        if (state.isHomeVisible) return
        if (state.isLoading) {
            activeEngine()?.stopLoading()
            _uiState.update { it.copy(isLoading = false, progress = 0) }
        } else {
            _uiState.update { it.copy(activeError = null, isLoading = true, progress = 8) }
            activeEngine()?.reload()
        }
    }

    fun retryCurrentPage() {
        val targetUrl = _uiState.value.activeError?.failingUrl?.takeIf { it.isNotBlank() }
            ?: _uiState.value.currentUrl
        if (targetUrl != HOME_URL) navigateTo(targetUrl)
    }

    fun openIdentitySheet() {
        _uiState.update { it.copy(isMenuExpanded = false, isIdentitySheetVisible = true) }
    }

    fun dismissIdentitySheet() {
        _uiState.update { it.copy(isIdentitySheetVisible = false) }
    }

    fun selectIdentityForCurrentSite(selection: BrowserIdentitySelection) {
        val state = _uiState.value
        val effective = if (selection.preset == BrowserIdentityPreset.CUSTOM) {
            val cleanUa = BrowserIdentitySelection.sanitizeCustomUserAgent(selection.customUserAgent)
                .ifBlank { latestPrefs.customUserAgent }
            selection.copy(customUserAgent = cleanUa)
        } else {
            selection
        }
        if (state.isHomeVisible) {
            viewModelScope.launch { preferencesRepository.setDefaultIdentity(effective) }
            activeEngine()?.applyIdentity(effective, reloadIfLoaded = false)
            _uiState.update {
                it.copy(
                    defaultIdentity = effective,
                    activeIdentity = effective,
                    defaultSiteMode = effective.effectiveSiteMode,
                    activeSiteMode = effective.effectiveSiteMode,
                    isIdentitySheetVisible = false,
                    snackbarMessage = "New sites will use ${effective.displayLabel}",
                )
            }
            return
        }
        val host = UrlResolver.extractHost(state.currentUrl)
        viewModelScope.launch {
            if (host != null) {
                preferencesRepository.setHostIdentityOverride(host, effective)
            }
        }
        activeEngine()?.applyIdentity(effective, reloadIfLoaded = true)
        _uiState.update {
            it.copy(
                activeIdentity = effective,
                activeSiteMode = effective.effectiveSiteMode,
                isCurrentHostOverridden = host != null,
                isIdentitySheetVisible = false,
                activeError = null,
                isLoading = true,
                progress = 8,
                snackbarMessage = if (host != null) {
                    "Using ${effective.displayLabel} on $host"
                } else {
                    "Switched to ${effective.displayLabel}"
                },
            )
        }
    }

    fun clearCurrentHostIdentityOverride() {
        val state = _uiState.value
        val host = UrlResolver.extractHost(state.currentUrl) ?: return
        viewModelScope.launch {
            preferencesRepository.clearHostOverride(host)
        }
        val defaultSel = latestPrefs.defaultIdentitySelection
        activeEngine()?.applyIdentity(defaultSel, reloadIfLoaded = !state.isHomeVisible)
        _uiState.update {
            it.copy(
                activeIdentity = defaultSel,
                activeSiteMode = defaultSel.effectiveSiteMode,
                isCurrentHostOverridden = false,
                isIdentitySheetVisible = false,
                activeError = null,
                isLoading = !state.isHomeVisible,
                progress = if (state.isHomeVisible) 0 else 8,
                snackbarMessage = "Reset $host to default (${defaultSel.displayLabel})",
            )
        }
    }

    fun toggleCurrentSiteMode() {
        val state = _uiState.value
        val nextSelection = if (state.activeIdentity.effectiveDesktopLayout) {
            BrowserIdentitySelection(preset = BrowserIdentityPreset.ANDROID)
        } else {
            val defaultSel = latestPrefs.defaultIdentitySelection
            if (defaultSel.effectiveDesktopLayout) defaultSel
            else BrowserIdentitySelection(preset = BrowserIdentityPreset.WINDOWS)
        }
        selectIdentityForCurrentSite(nextSelection)
    }

    fun toggleDefaultSiteMode() {
        val newMode = if (_uiState.value.defaultSiteMode == SiteMode.DESKTOP) SiteMode.MOBILE else SiteMode.DESKTOP
        val selection = BrowserIdentitySelection.fromSiteMode(newMode)
        viewModelScope.launch { preferencesRepository.setDefaultIdentity(selection) }
        _uiState.update {
            it.copy(
                defaultSiteMode = newMode,
                defaultIdentity = selection,
                snackbarMessage = "New sites will use ${selection.displayLabel}",
            )
        }
    }

    // --- Downloads ---

    private fun enqueueDownload(request: DownloadRequest) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = BrowserDownloadManager.enqueue(
                context = getApplication(),
                url = request.url,
                userAgent = request.userAgent,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
            )
            result.onSuccess { entity ->
                downloadRepository.insert(entity)
                _uiState.update { it.copy(snackbarMessage = "Downloading ${entity.fileName}") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Download failed to start") }
            }
        }
    }

    // --- Bookmarks ---

    fun openBookmarkEditorForCurrentPage() {
        val state = _uiState.value
        if (state.isHomeVisible) return
        val normalizedCurrent = UrlResolver.normalizeBookmarkUrl(state.currentUrl)
        val existing = state.currentPageBookmark ?: findBookmarkMatch(normalizedCurrent)
        val tabFavicon = findTab(state.activeTabId)?.favicon
        _uiState.update {
            it.copy(
                bookmarkEditorError = null,
                bookmarkEditorRequest = BookmarkEditorRequest(
                    existing = existing,
                    initialTitle = state.pageTitle.ifBlank { UrlResolver.formatDisplayHost(state.currentUrl) },
                    initialUrl = normalizedCurrent,
                    capturedFavicon = tabFavicon,
                ),
            )
        }
    }

    fun saveBookmarkFromEditor(title: String, rawUrl: String, folderId: Long?, isPinned: Boolean) {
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
                is SaveBookmarkResult.Saved -> _uiState.update {
                    it.copy(bookmarkEditorRequest = null, bookmarkEditorError = null, snackbarMessage = "Bookmark saved")
                }
                is SaveBookmarkResult.Updated -> _uiState.update {
                    it.copy(bookmarkEditorRequest = null, bookmarkEditorError = null, snackbarMessage = "Bookmark updated")
                }
                is SaveBookmarkResult.DuplicateExists -> _uiState.update {
                    it.copy(bookmarkEditorError = "This URL is already bookmarked")
                }
                is SaveBookmarkResult.InvalidUrl -> _uiState.update {
                    it.copy(bookmarkEditorError = result.message)
                }
            }
        }
    }

    fun deleteBookmarkFromEditor(bookmarkId: Long) {
        viewModelScope.launch {
            bookmarkRepository.deleteBookmark(bookmarkId)
            _uiState.update {
                it.copy(bookmarkEditorRequest = null, bookmarkEditorError = null, snackbarMessage = "Bookmark deleted")
            }
        }
    }

    fun dismissBookmarkEditor() {
        _uiState.update { it.copy(bookmarkEditorRequest = null, bookmarkEditorError = null) }
    }

    // --- Overlays ---

    private fun closeAllOverlaysCopy(state: BrowserUiState): BrowserUiState = state.copy(
        isMenuExpanded = false,
        isStartLauncherOpen = false,
        isTabSwitcherVisible = false,
        isBookmarksScreenVisible = false,
        isHistoryScreenVisible = false,
        isDownloadsScreenVisible = false,
        isExtensionsScreenVisible = false,
        isSettingsScreenVisible = false,
        isProxyScreenVisible = false,
        isMockLocationScreenVisible = false,
        isIdentitySheetVisible = false,
        isDetectionLogSheetVisible = false,
        activeDocumentRequest = null,
    )

    fun openTabSwitcher() {
        if (!_uiState.value.isHomeVisible) {
            tabPool?.captureActiveThumbnail()
        }
        _uiState.update {
            closeAllOverlaysCopy(it).copy(
                isTabSwitcherVisible = true,
                tabSwitcherShowsIncognito = it.isIncognitoActive,
            )
        }
    }
    fun closeTabSwitcher() { _uiState.update { it.copy(isTabSwitcherVisible = false) } }
    fun openBookmarksScreen() { _uiState.update { closeAllOverlaysCopy(it).copy(isBookmarksScreenVisible = true) } }
    fun closeBookmarksScreen() { _uiState.update { it.copy(isBookmarksScreenVisible = false) } }
    fun openHistoryScreen() { _uiState.update { closeAllOverlaysCopy(it).copy(isHistoryScreenVisible = true) } }
    fun closeHistoryScreen() { _uiState.update { it.copy(isHistoryScreenVisible = false) } }
    fun openDownloadsScreen() { _uiState.update { closeAllOverlaysCopy(it).copy(isDownloadsScreenVisible = true) } }
    fun closeDownloadsScreen() { _uiState.update { it.copy(isDownloadsScreenVisible = false) } }
    fun openExtensionsScreen() { _uiState.update { closeAllOverlaysCopy(it).copy(isExtensionsScreenVisible = true) } }
    fun closeExtensionsScreen() { _uiState.update { it.copy(isExtensionsScreenVisible = false) } }
    fun openSettingsScreen() { _uiState.update { closeAllOverlaysCopy(it).copy(isSettingsScreenVisible = true) } }
    fun closeSettingsScreen() { _uiState.update { it.copy(isSettingsScreenVisible = false) } }

    fun openDocumentViewer(request: DocumentViewerRequest) {
        _uiState.update {
            closeAllOverlaysCopy(it).copy(activeDocumentRequest = request)
        }
    }

    fun closeDocumentViewer() {
        _uiState.update { it.copy(activeDocumentRequest = null) }
    }

    fun openProxyScreen() {
        _uiState.update { closeAllOverlaysCopy(it).copy(isProxyScreenVisible = true) }
        if (_uiState.value.proxyLocations.isEmpty() && !_uiState.value.isRefreshingProxies) {
            refreshProxyLocations()
        }
    }

    fun closeProxyScreen() {
        _uiState.update { it.copy(isProxyScreenVisible = false) }
    }

    fun refreshProxyLocations() {
        if (proxyFetchJob?.isActive == true) return
        _uiState.update { it.copy(isRefreshingProxies = true, proxyFetchError = null) }
        proxyFetchJob = viewModelScope.launch {
            val result = ProxyRelayService.fetchLiveLocations(ProxyRelayService.MAX_LOCATIONS)
            result.onSuccess { fetched ->
                preferencesRepository.saveCachedProxyNodes(fetched.nodes)
                _uiState.update {
                    it.copy(
                        proxyLocations = fetched.nodes,
                        isRefreshingProxies = false,
                        proxyFetchError = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRefreshingProxies = false,
                        proxyFetchError = err.message ?: "Unable to fetch live public relay nodes.",
                    )
                }
            }
        }
    }

    fun setProxyLatencyFilter(filter: ProxyLatencyFilter) {
        _uiState.update { it.copy(proxyLatencyFilter = filter) }
    }

    fun saveCustomProxyNode(node: ProxyRelayNode) {
        viewModelScope.launch {
            val customNode = node.copy(isCustom = true)
            preferencesRepository.saveCustomProxyNode(customNode)
            if (_uiState.value.activeProxyNode?.id == customNode.id) {
                _uiState.update { it.copy(activeProxyNode = customNode) }
            }
            showSnackbar("Saved server \"${customNode.displayTitle}\"")
        }
    }

    fun deleteCustomProxyNode(node: ProxyRelayNode) {
        val isActiveNode = _uiState.value.activeProxyNode?.id == node.id
        if (isActiveNode) {
            disconnectProxy {
                viewModelScope.launch {
                    preferencesRepository.deleteCustomProxyNode(node.id)
                }
            }
        } else {
            viewModelScope.launch {
                preferencesRepository.deleteCustomProxyNode(node.id)
                showSnackbar("Removed \"${node.displayTitle}\"")
            }
        }
    }

    fun retestProxyNode(node: ProxyRelayNode) {
        if (_uiState.value.retestingProxyNodeId != null) return
        _uiState.update { it.copy(retestingProxyNodeId = node.id, proxyFetchError = null) }
        viewModelScope.launch {
            val result = ProxyRelayService.verifySingleNode(node)
            result.onSuccess { verified ->
                if (verified.isCustom) {
                    preferencesRepository.saveCustomProxyNode(verified)
                } else {
                    _uiState.update { state ->
                        val updatedList = state.proxyLocations.map { existing ->
                            if (existing.id == verified.id) verified else existing
                        }.sortedBy { it.latencyMs ?: Int.MAX_VALUE }
                        state.copy(proxyLocations = updatedList)
                    }
                    preferencesRepository.saveCachedProxyNodes(_uiState.value.proxyLocations)
                }
                val pingText = verified.latencyMs?.let { "${it} ms" } ?: "OK"
                val exitText = verified.verifiedExitIp?.let { " · Exit IP $it" }.orEmpty()
                _uiState.update { state ->
                    state.copy(
                        retestingProxyNodeId = null,
                        activeProxyNode = if (state.activeProxyNode?.id == verified.id) verified else state.activeProxyNode,
                        snackbarMessage = "${verified.displayTitle}: $pingText$exitText",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        retestingProxyNodeId = null,
                        snackbarMessage = err.message ?: "Ping check failed for ${node.displayTitle}",
                    )
                }
            }
        }
    }

    fun connectProxyNode(node: ProxyRelayNode, showSnackbar: Boolean = true) {
        if (!node.isStrictSecureProtocol) {
            _uiState.update {
                it.copy(
                    proxyConnectionStatus = if (it.isProxySupported) ProxyConnectionStatus.DIRECT else ProxyConnectionStatus.UNSUPPORTED,
                    activeProxyNode = null,
                    proxyFailoverHint = null,
                    proxyFetchError = "Only verified SOCKS5 and HTTPS relays are supported.",
                    snackbarMessage = if (showSnackbar) "Only SOCKS5 and HTTPS relays are allowed" else it.snackbarMessage,
                )
            }
            return
        }
        val executor = ContextCompat.getMainExecutor(getApplication())
        proxyConnectJob?.cancel()
        _uiState.update {
            it.copy(
                proxyConnectionStatus = ProxyConnectionStatus.CONNECTING,
                activeProxyNode = node,
                proxyFailoverHint = if (node.isCustom) {
                    "Testing ${node.displayTitle}…"
                } else {
                    "Testing ${node.displayTitle} + backup relays…"
                },
                proxyFetchError = null,
            )
        }
        proxyConnectJob = viewModelScope.launch {
            val backupPool = if (node.isCustom) emptyList() else _uiState.value.proxyLocations
            val failoverResult = ProxyRelayService.verifyWithAutoFailover(
                primaryNode = node,
                backupCandidates = backupPool,
            )
            val outcome = failoverResult.getOrElse { err ->
                WebViewProxyManager.clearProxy(executor = executor)
                preferencesRepository.setProxyRelayState(enabled = false, node = null)
                _uiState.update {
                    it.copy(
                        proxyConnectionStatus = if (it.isProxySupported) ProxyConnectionStatus.DIRECT else ProxyConnectionStatus.UNSUPPORTED,
                        activeProxyNode = null,
                        proxyFailoverHint = null,
                        isMatchingCountryProxy = false,
                        proxyFetchError = err.message ?: "Relay failed live HTTPS & exit-IP check.",
                        snackbarMessage = if (showSnackbar) {
                            "${node.displayTitle} connection failed — staying direct"
                        } else {
                            it.snackbarMessage
                        },
                    )
                }
                return@launch
            }

            applyVerifiedProxyOutcome(outcome.node, outcome.failedOverFrom, executor, showSnackbar)
        }
    }

    fun connectCountryProxyForLocation(countryCode: String) {
        val targetIso = countryCode.trim().uppercase()
        if (targetIso.length != 2) return
        val executor = ContextCompat.getMainExecutor(getApplication())
        proxyConnectJob?.cancel()
        val countryName = ProxyRelayNode.resolveCountryName(targetIso)
        _uiState.update {
            it.copy(
                isMatchingCountryProxy = true,
                proxyConnectionStatus = ProxyConnectionStatus.CONNECTING,
                proxyFailoverHint = "Finding fastest verified $countryName relay…",
                proxyFetchError = null,
            )
        }
        proxyConnectJob = viewModelScope.launch {
            val cachedMatch = _uiState.value.proxyLocations
                .filter { it.countryCode == targetIso && it.isStrictSecureProtocol }
                .minByOrNull { it.latencyMs ?: Int.MAX_VALUE }

            val verifiedNode = if (cachedMatch != null) {
                ProxyRelayService.verifySingleNode(cachedMatch).getOrNull()
                    ?: ProxyRelayService.fetchBestForCountry(targetIso).getOrNull()
            } else {
                ProxyRelayService.fetchBestForCountry(targetIso).getOrNull()
            }

            if (verifiedNode == null) {
                _uiState.update {
                    it.copy(
                        isMatchingCountryProxy = false,
                        proxyFailoverHint = null,
                        proxyConnectionStatus = if (it.isProxyActive) ProxyConnectionStatus.CONNECTED
                        else if (it.isProxySupported) ProxyConnectionStatus.DIRECT
                        else ProxyConnectionStatus.UNSUPPORTED,
                        snackbarMessage = "No fast verified relay available in $countryName right now",
                    )
                }
                return@launch
            }

            applyVerifiedProxyOutcome(
                verifiedNode = verifiedNode,
                failedOverFrom = null,
                executor = executor,
                showSnackbar = true,
            )
        }
    }

    private fun applyVerifiedProxyOutcome(
        verifiedNode: ProxyRelayNode,
        failedOverFrom: ProxyRelayNode?,
        executor: java.util.concurrent.Executor,
        showSnackbar: Boolean,
    ) {
        if (!verifiedNode.isCustom) {
            _uiState.update { state ->
                val updatedList = if (state.proxyLocations.any { it.id == verifiedNode.id }) {
                    state.proxyLocations.map { existing ->
                        if (existing.id == verifiedNode.id) verifiedNode else existing
                    }
                } else {
                    (listOf(verifiedNode) + state.proxyLocations).take(ProxyRelayService.MAX_LOCATIONS)
                }
                state.copy(
                    proxyLocations = updatedList.sortedBy { it.latencyMs ?: Int.MAX_VALUE },
                    activeProxyNode = verifiedNode,
                )
            }
        } else {
            _uiState.update { it.copy(activeProxyNode = verifiedNode) }
        }

        WebViewProxyManager.applyProxy(verifiedNode, executor = executor) { result ->
            result.onSuccess {
                viewModelScope.launch {
                    if (verifiedNode.isCustom) {
                        preferencesRepository.saveCustomProxyNode(verifiedNode)
                    } else {
                        preferencesRepository.saveCachedProxyNodes(_uiState.value.proxyLocations)
                    }
                    preferencesRepository.setProxyRelayState(enabled = true, node = verifiedNode)
                }
                val reloaded = tabPool?.reloadActiveIfWebPage() == true
                _uiState.update {
                    val failoverPrefix = if (failedOverFrom != null) {
                        "Auto-switched from ${failedOverFrom.displayTitle} to "
                    } else {
                        "Routed via "
                    }
                    val pingPart = verifiedNode.latencyMs?.let { ms -> " · ${ms}ms" }.orEmpty()
                    val ipPart = verifiedNode.verifiedExitIp?.let { ip -> " · $ip" }.orEmpty()
                    val reloadPart = if (reloaded) " (reloaded)" else ""
                    it.copy(
                        proxyConnectionStatus = ProxyConnectionStatus.CONNECTED,
                        activeProxyNode = verifiedNode,
                        isMatchingCountryProxy = false,
                        proxyFailoverHint = null,
                        snackbarMessage = if (showSnackbar) {
                            "$failoverPrefix${verifiedNode.displayTitle}$pingPart$ipPart$reloadPart"
                        } else {
                            it.snackbarMessage
                        },
                    )
                }
            }.onFailure { err ->
                WebViewProxyManager.clearProxy(executor = executor)
                viewModelScope.launch {
                    preferencesRepository.setProxyRelayState(enabled = false, node = null)
                }
                _uiState.update {
                    it.copy(
                        proxyConnectionStatus = if (it.isProxySupported) ProxyConnectionStatus.DIRECT else ProxyConnectionStatus.UNSUPPORTED,
                        activeProxyNode = null,
                        isMatchingCountryProxy = false,
                        proxyFailoverHint = null,
                        proxyFetchError = err.message ?: "Unable to apply proxy routing.",
                        snackbarMessage = if (showSnackbar) (err.message ?: "Proxy routing failed") else it.snackbarMessage,
                    )
                }
            }
        }
    }

    fun disconnectProxy(onComplete: (() -> Unit)? = null) {
        proxyConnectJob?.cancel()
        proxyConnectJob = null
        val executor = ContextCompat.getMainExecutor(getApplication())
        WebViewProxyManager.clearProxy(executor = executor) {
            viewModelScope.launch {
                preferencesRepository.setProxyRelayState(enabled = false, node = null)
            }
            val reloaded = tabPool?.reloadActiveIfWebPage() == true
            _uiState.update {
                it.copy(
                    proxyConnectionStatus = if (it.isProxySupported) ProxyConnectionStatus.DIRECT else ProxyConnectionStatus.UNSUPPORTED,
                    activeProxyNode = null,
                    isMatchingCountryProxy = false,
                    proxyFailoverHint = null,
                    snackbarMessage = if (reloaded) "Switched to direct connection (reloaded)"
                    else "Switched back to direct connection",
                )
            }
            onComplete?.invoke()
        }
    }

    fun openMockLocationScreen() {
        _uiState.update { closeAllOverlaysCopy(it).copy(isMockLocationScreenVisible = true) }
    }

    fun closeMockLocationScreen() {
        _uiState.update { it.copy(isMockLocationScreenVisible = false) }
    }

    fun setMockLocationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val state = _uiState.value
            val activeId = latestPrefs.activeLocationPresetId ?: state.activeLocationPresetId
            if (enabled && activeId == null) {
                showSnackbar("Save or select a location preset first")
                return@launch
            }
            val activePreset = latestPrefs.activeLocationPreset
                ?: state.locationPresets.firstOrNull { it.id == activeId }
            preferencesRepository.setMockLocationEnabled(enabled)
            val script = if (enabled) {
                activePreset?.let { GeolocationOverrideProvider.buildOverrideScript(it) }
            } else {
                null
            }
            tabPool?.applyGeolocationOverride(script)
            val reloaded = tabPool?.reloadActiveIfWebPage() == true
            showSnackbar(
                when {
                    enabled && reloaded -> "Location ON (${activePreset?.name ?: "custom"}) — page reloaded"
                    enabled -> "Browser location override enabled"
                    reloaded -> "Location OFF — page reloaded"
                    else -> "Browser location override disabled"
                }
            )
        }
    }

    fun selectLocationPreset(preset: LocationPreset) {
        viewModelScope.launch {
            preferencesRepository.activateLocationPreset(preset.id)
            val script = GeolocationOverrideProvider.buildOverrideScript(preset)
            tabPool?.applyGeolocationOverride(script)
            val reloaded = tabPool?.reloadActiveIfWebPage() == true
            showSnackbar(
                if (reloaded) "Location active: ${preset.name} (page reloaded)"
                else "Location active: ${preset.name}"
            )
        }
    }

    fun saveLocationPreset(preset: LocationPreset, makeActive: Boolean = true) {
        viewModelScope.launch {
            preferencesRepository.saveLocationPreset(
                preset = preset,
                makeActive = makeActive,
                autoEnable = makeActive,
            )
            if (makeActive) {
                tabPool?.applyGeolocationOverride(GeolocationOverrideProvider.buildOverrideScript(preset))
                val reloaded = tabPool?.reloadActiveIfWebPage() == true
                showSnackbar(
                    if (reloaded) "Location active: ${preset.name} (page reloaded)"
                    else "Saved & activated \"${preset.name}\""
                )
            } else {
                showSnackbar("Saved location preset \"${preset.name}\"")
            }
        }
    }

    fun deleteLocationPreset(preset: LocationPreset) {
        viewModelScope.launch {
            val wasActive = latestPrefs.activeLocationPresetId == preset.id
            preferencesRepository.deleteLocationPreset(preset.id)
            if (wasActive) {
                tabPool?.applyGeolocationOverride(null)
                tabPool?.reloadActiveIfWebPage()
            }
            showSnackbar("Deleted \"${preset.name}\"")
        }
    }

    fun startEditingOmnibox() {
        _uiState.update { state ->
            val seedText = if (state.isHomeVisible) "" else state.currentUrl
            state.copy(
                isEditingOmnibox = true,
                omniboxText = seedText,
                omniboxSuggestions = computeSuggestions(seedText),
            )
        }
    }

    fun onOmniboxTextChanged(text: String) {
        _uiState.update { state ->
            state.copy(
                omniboxText = text,
                omniboxSuggestions = computeSuggestions(text),
            )
        }
    }

    fun cancelEditingOmnibox() {
        _uiState.update { state ->
            state.copy(
                isEditingOmnibox = false,
                omniboxText = if (state.isHomeVisible) "" else state.currentUrl,
                omniboxSuggestions = emptyList(),
            )
        }
    }

    private fun computeSuggestions(rawQuery: String): List<OmniboxSuggestion> {
        return OmniboxSuggestionEngine.buildSuggestions(
            rawQuery = rawQuery,
            searchEngine = latestPrefs.searchEngine,
            bookmarks = allBookmarksCache,
            history = recentHistoryCache,
            maxSuggestions = 8,
        )
    }

    fun toggleFullScreen() { _uiState.update { it.copy(isFullScreen = !it.isFullScreen, isMenuExpanded = false) } }
    fun exitFullScreen() { _uiState.update { it.copy(isFullScreen = false) } }

    fun openFindInPage() {
        _uiState.update {
            it.copy(isMenuExpanded = false, isFullScreen = false, findInPage = FindInPageState(isActive = true))
        }
    }

    fun updateFindQuery(query: String) {
        _uiState.update { it.copy(findInPage = it.findInPage.copy(query = query)) }
        activeEngine()?.findInPage(query)
    }

    fun findNext() { activeEngine()?.findNext(forward = true) }
    fun findPrevious() { activeEngine()?.findNext(forward = false) }

    fun closeFindInPage() {
        activeEngine()?.clearFindMatches()
        _uiState.update { it.copy(findInPage = FindInPageState()) }
    }

    fun openOverflowMenu() { _uiState.update { it.copy(isMenuExpanded = true) } }
    fun dismissOverflowMenu() { _uiState.update { it.copy(isMenuExpanded = false) } }
    fun showClearDataDialog() { _uiState.update { it.copy(isMenuExpanded = false, isClearDataDialogVisible = true) } }
    fun dismissClearDataDialog() { _uiState.update { it.copy(isClearDataDialogVisible = false) } }

    fun confirmClearBrowsingData(
        resetSiteOverrides: Boolean,
        showSnackbar: Boolean = true,
        onComplete: (() -> Unit)? = null,
    ) {
        clearAllBrowsingDataInternal {
            viewModelScope.launch {
                if (resetSiteOverrides) {
                    preferencesRepository.clearAllOverrides()
                    preferencesRepository.setDefaultSiteMode(SiteMode.DESKTOP)
                }
                _uiState.update {
                    it.copy(
                        isClearDataDialogVisible = false,
                        snackbarMessage = if (showSnackbar) "Browsing data cleared" else it.snackbarMessage,
                    )
                }
                onComplete?.invoke()
            }
        }
    }

    fun clearHistoryAndCacheOnly() {
        tabPool?.clearHistoryAndCacheOnAll()
        _uiState.update { it.copy(canGoBack = !it.isHomeVisible, canGoForward = false) }
    }

    fun clearAllBrowsingDataInternal(onComplete: (() -> Unit)? = null) {
        val activeId = _uiState.value.activeTabId
        recentlyClosedTabs.clear()
        tabPool?.clearBrowsingDataOnAll()
        if (activeId.isNotEmpty()) {
            tabPool?.retainOnly(setOf(activeId))
        }
        val clearedTabs = _uiState.value.tabs.map { tab ->
            tab.copy(
                url = HOME_URL,
                title = "",
                favicon = null,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                securityState = SecurityState.HOME,
                activeError = null,
                scrollY = 0,
            )
        }
        _uiState.update {
            it.copy(
                tabs = clearedTabs,
                canReopenClosedTab = false,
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
        persistAllTabsSnapshot()
        viewModelScope.launch {
            WebStorageSessionManager.clearAllCookiesAndWait()
            storedSiteRepository.clearAll()
            historyRepository.clearAll()
            preferencesRepository.setPendingExitClear(false)
            onComplete?.invoke()
        }
    }

    fun clearCookiesAndWebsiteDataOnly(onComplete: (() -> Unit)? = null) {
        WebStorageSessionManager.clearAllWebStorage()
        viewModelScope.launch {
            WebStorageSessionManager.clearAllCookiesAndWait()
            storedSiteRepository.clearAll()
            onComplete?.invoke()
        }
    }

    fun showShieldSheet() {
        _uiState.update {
            it.copy(isMenuExpanded = false, isShieldSheetVisible = true)
        }
        runLivePageDiagnostics()
    }

    fun dismissShieldSheet() {
        _uiState.update { it.copy(isShieldSheetVisible = false) }
    }

    fun openDetectionLogSheet() {
        _uiState.update {
            it.copy(
                isMenuExpanded = false,
                isShieldSheetVisible = false,
                isDetectionLogSheetVisible = true,
            )
        }
        runLivePageDiagnostics()
    }

    fun dismissDetectionLogSheet() {
        _uiState.update { it.copy(isDetectionLogSheetVisible = false) }
    }

    fun setDetectionLogFilter(filter: DetectionLogFilter) {
        _uiState.update { it.copy(detectionLogFilter = filter) }
    }

    fun clearCurrentDetectionLogs() {
        val activeId = _uiState.value.activeTabId
        updateTabSummary(activeId) { it.copy(detectionLogs = emptyList()) }
        _uiState.update { it.copy(currentTabDetectionLogs = emptyList()) }
    }

    fun buildRedactedDetectionReport(): String {
        val state = _uiState.value
        return LogRedactor.buildFormattedReport(
            currentUrl = state.currentUrl,
            isDesktopModeActive = state.isDesktopModeActive,
            isDesktopShellEnabled = state.isDesktopShellEnabled,
            rewrittenFromMobileHost = state.rewrittenFromMobileHost,
            engineInfo = state.engineInfo,
            diagnostics = state.liveDiagnostics,
            entries = state.currentTabDetectionLogs,
            blockedTrackers = state.currentTabBlockedTrackers,
            consoleLogs = state.currentTabConsoleLogs,
            identityLabel = state.activeIdentity.displayLabel,
        )
    }

    fun runLivePageDiagnostics() {
        val state = _uiState.value
        if (state.isHomeVisible) {
            _uiState.update { it.copy(liveDiagnostics = null, isRunningDiagnostics = false) }
            return
        }
        val engine = activeEngine() ?: return
        _uiState.update { it.copy(isRunningDiagnostics = true) }
        engine.runLiveDiagnostics { result ->
            _uiState.update {
                it.copy(
                    liveDiagnostics = result,
                    isRunningDiagnostics = false,
                )
            }
        }
    }

    fun clearSiteDataAndHardReload() {
        val state = _uiState.value
        val origin = UrlResolver.extractOrigin(state.currentUrl)
        val host = UrlResolver.extractHost(state.currentUrl)
        if (!origin.isNullOrBlank()) {
            WebStorageSessionManager.clearDataForOrigin(origin)
        }
        activeEngine()?.clearHistoryAndCache()
        updateTabSummary(state.activeTabId) {
            it.copy(consoleLogs = emptyList(), detectionLogs = emptyList())
        }
        _uiState.update {
            it.copy(
                isShieldSheetVisible = false,
                isDetectionLogSheetVisible = false,
                currentTabConsoleLogs = emptyList(),
                currentTabDetectionLogs = emptyList(),
                liveDiagnostics = null,
                snackbarMessage = if (!host.isNullOrBlank()) {
                    "Cleared cache & site data for $host — reloading"
                } else {
                    "Cleared cache & reloading"
                },
            )
        }
        tabPool?.reloadActiveIfWebPage()
    }

    fun dismissPopupWindow() {
        val close = _uiState.value.activePopupCloseCallback
        _uiState.update {
            it.copy(
                activePopupView = null,
                activePopupUrl = "",
                activePopupCloseCallback = null,
            )
        }
        close?.invoke()
    }

    fun openPopupInNewTab() {
        val popupUrl = _uiState.value.activePopupUrl
        dismissPopupWindow()
        if (popupUrl.startsWith("http")) {
            if (_uiState.value.isIncognitoActive) {
                createNewIncognitoTab(initialUrl = popupUrl, switchToIt = true)
            } else {
                createNewTab(initialUrl = popupUrl, switchToIt = true)
            }
        }
    }

    fun setTrackerBlockingForCurrentSite(enabled: Boolean) {
        val state = _uiState.value
        if (state.isHomeVisible) {
            viewModelScope.launch { preferencesRepository.setTrackerBlockingDefault(enabled) }
            _uiState.update {
                it.copy(
                    trackerBlockingDefault = enabled,
                    isTrackerBlockingEnabledForCurrentSite = enabled,
                    snackbarMessage = if (enabled) {
                        "Tracker blocking enabled by default"
                    } else {
                        "Tracker blocking disabled by default"
                    },
                )
            }
            return
        }
        val host = UrlResolver.extractHost(state.currentUrl) ?: return
        val updatedSnapshot = latestPrefs.copy(
            trackerHostOverrides = latestPrefs.trackerHostOverrides + (host to enabled)
        )
        latestPrefs = updatedSnapshot
        viewModelScope.launch {
            preferencesRepository.setTrackerHostOverride(host, enabled)
        }
        updateTabSummary(state.activeTabId) { it.copy(blockedTrackers = emptyList()) }
        _uiState.update {
            it.copy(
                isTrackerBlockingEnabledForCurrentSite = enabled,
                isCurrentTrackerHostOverridden = true,
                currentTabBlockedTrackers = emptyList(),
                snackbarMessage = if (enabled) {
                    "Blocking trackers on $host (reloading)"
                } else {
                    "Trackers allowed on $host (reloading)"
                },
            )
        }
        tabPool?.reloadActiveIfWebPage()
    }

    fun showEngineInfoSheet() {
        val freshInfo = activeEngine()?.getEngineInfo() ?: _uiState.value.engineInfo
        _uiState.update {
            it.copy(isMenuExpanded = false, isEngineInfoSheetVisible = true, engineInfo = freshInfo)
        }
    }

    fun dismissEngineInfoSheet() { _uiState.update { it.copy(isEngineInfoSheetVisible = false) } }
    fun dismissJsDialog() { _uiState.update { it.copy(jsDialog = null) } }
    fun showSnackbar(message: String) { _uiState.update { it.copy(snackbarMessage = message) } }
    fun consumeSnackbarMessage() { _uiState.update { it.copy(snackbarMessage = null) } }

    // --- Lightweight Desktop Emulator Shell ---

    fun setDesktopShellEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDesktopShellEnabled(enabled)
        }
        _uiState.update { state ->
            state.copy(
                isDesktopShellEnabled = enabled,
                isMenuExpanded = false,
                isStartLauncherOpen = false,
                isDesktopWindowMinimized = false,
                isVirtualTrackpadVisible = if (enabled) state.isVirtualTrackpadVisible else false,
                snackbarMessage = if (enabled) {
                    "Window Simulator layout enabled"
                } else {
                    "Switched to Phone layout"
                },
            )
        }
    }

    fun toggleDesktopWindowMinimized() {
        _uiState.update { state ->
            val nextMinimized = !state.isDesktopWindowMinimized
            state.copy(
                isDesktopWindowMinimized = nextMinimized,
                isStartLauncherOpen = false,
                isVirtualTrackpadVisible = if (nextMinimized) false else state.isVirtualTrackpadVisible,
            )
        }
    }

    fun setDesktopWindowMinimized(minimized: Boolean) {
        _uiState.update { state ->
            state.copy(
                isDesktopWindowMinimized = minimized,
                isStartLauncherOpen = false,
                isVirtualTrackpadVisible = if (minimized) false else state.isVirtualTrackpadVisible,
            )
        }
    }

    fun toggleDesktopWindowMaximized() {
        _uiState.update { state ->
            state.copy(
                isDesktopWindowMaximized = !state.isDesktopWindowMaximized,
                isDesktopWindowMinimized = false,
            )
        }
    }

    fun updateDesktopWindowBounds(
        offsetX: Float,
        offsetY: Float,
        widthFrac: Float,
        heightFrac: Float,
    ) {
        val clampedWidth = widthFrac.coerceIn(0.62f, 1.0f)
        val clampedHeight = heightFrac.coerceIn(0.45f, 1.0f)
        val maxOffsetX = (1f - clampedWidth).coerceAtLeast(0f) / 2f
        val maxOffsetY = (1f - clampedHeight).coerceAtLeast(0f) / 2f
        _uiState.update { state ->
            state.copy(
                desktopWindowWidthFraction = clampedWidth,
                desktopWindowHeightFraction = clampedHeight,
                desktopWindowOffsetXFraction = offsetX.coerceIn(-maxOffsetX - 0.12f, maxOffsetX + 0.12f),
                desktopWindowOffsetYFraction = offsetY.coerceIn(-maxOffsetY - 0.08f, maxOffsetY + 0.08f),
            )
        }
    }

    fun resetDesktopWindowLayout() {
        _uiState.update { state ->
            state.copy(
                isDesktopWindowMinimized = false,
                isDesktopWindowMaximized = true,
                desktopWindowOffsetXFraction = 0f,
                desktopWindowOffsetYFraction = 0f,
                desktopWindowWidthFraction = 0.90f,
                desktopWindowHeightFraction = 0.78f,
                isStartLauncherOpen = false,
                snackbarMessage = "Window & 1280×800 viewport reset",
            )
        }
        activeEngine()?.resetDesktopViewport()
    }

    fun resetDesktopViewportOnly() {
        activeEngine()?.resetDesktopViewport()
        _uiState.update { it.copy(snackbarMessage = "Reset desktop viewport to 1280×800") }
    }

    fun toggleStartLauncher() {
        _uiState.update { state ->
            state.copy(
                isStartLauncherOpen = !state.isStartLauncherOpen,
                isMenuExpanded = false,
            )
        }
    }

    fun dismissStartLauncher() {
        _uiState.update { it.copy(isStartLauncherOpen = false) }
    }

    fun toggleVirtualTrackpad() {
        _uiState.update { state ->
            val nextVisible = !state.isVirtualTrackpadVisible
            state.copy(
                isVirtualTrackpadVisible = nextVisible,
                isDesktopWindowMinimized = if (nextVisible) false else state.isDesktopWindowMinimized,
                isStartLauncherOpen = false,
            )
        }
    }

    fun dismissVirtualTrackpad() {
        _uiState.update { it.copy(isVirtualTrackpadVisible = false) }
    }

    fun swapTrackpadDockSide() {
        _uiState.update { it.copy(desktopTrackpadOnLeft = !it.desktopTrackpadOnLeft) }
    }

    fun moveVirtualCursor(dxFraction: Float, dyFraction: Float) {
        val current = _uiState.value
        val nextX = (current.virtualCursorX + dxFraction).coerceIn(0f, 1f)
        val nextY = (current.virtualCursorY + dyFraction).coerceIn(0f, 1f)
        _uiState.update { it.copy(virtualCursorX = nextX, virtualCursorY = nextY) }
        val now = System.currentTimeMillis()
        if (now - lastVirtualMoveDispatchMs >= 32L) {
            lastVirtualMoveDispatchMs = now
            activeEngine()?.dispatchVirtualPointer(nextX, nextY, VirtualPointerAction.MOVE)
        }
    }

    fun triggerVirtualLeftClick() {
        val current = _uiState.value
        _uiState.update {
            it.copy(
                virtualCursorClickPulse = System.currentTimeMillis(),
                isDesktopWindowMinimized = false,
            )
        }
        activeEngine()?.dispatchVirtualPointer(
            current.virtualCursorX,
            current.virtualCursorY,
            VirtualPointerAction.LEFT_CLICK,
        )
    }

    fun triggerVirtualRightClick() {
        val current = _uiState.value
        _uiState.update {
            it.copy(
                virtualCursorClickPulse = System.currentTimeMillis(),
                isDesktopWindowMinimized = false,
            )
        }
        activeEngine()?.dispatchVirtualPointer(
            current.virtualCursorX,
            current.virtualCursorY,
            VirtualPointerAction.RIGHT_CLICK,
        )
    }

    fun scrollVirtualTrackpad(deltaY: Float) {
        activeEngine()?.scrollByVirtualDelta(deltaY)
    }

    private fun mergeBlockedTracker(
        existing: List<BlockedTrackerEntry>,
        match: TrackerMatch,
    ): List<BlockedTrackerEntry> {
        val idx = existing.indexOfFirst { it.host == match.host && it.category == match.category }
        return if (idx >= 0) {
            existing.mapIndexed { i, entry ->
                if (i == idx) entry.copy(count = entry.count + 1) else entry
            }
        } else {
            (existing + BlockedTrackerEntry(host = match.host, category = match.category, count = 1))
                .sortedByDescending { it.count }
        }
    }

    fun saveEngineState(outState: Bundle) {
        tabPool?.flushAllCookies()
        activeEngine()?.saveState(outState)
        persistAllTabsSnapshot()
    }

    fun restoreEngineState(savedState: Bundle): Boolean = activeEngine()?.restoreState(savedState) ?: false

    fun onHostPause() {
        persistAllTabsSnapshot()
        tabPool?.onHostPause()
    }

    fun onHostResume() {
        tabPool?.onHostResume()
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (prefs.pendingExitClear) preferencesRepository.setPendingExitClear(false)
        }
    }

    fun onHostStop(isFinishing: Boolean) {
        persistAllTabsSnapshot()
        tabPool?.flushAllCookies()
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            latestPrefs = prefs
            when {
                !prefs.keepMeLoggedIn && isFinishing -> {
                    WebStorageSessionManager.clearAllCookiesAndWait()
                    preferencesRepository.setPendingExitClear(false)
                }
                !prefs.keepMeLoggedIn -> {
                    preferencesRepository.setPendingExitClear(true)
                }
            }
        }
    }

    fun onTrimMemory() {
        tabPool?.hibernateBackgroundTabs()
    }

    private fun activeEngine() = tabPool?.getActiveEngine()

    private fun findTab(tabId: String): BrowserTabSummary? = _uiState.value.tabs.find { it.id == tabId }

    private fun updateTabSummary(tabId: String, transform: (BrowserTabSummary) -> BrowserTabSummary) {
        if (tabId.isEmpty()) return
        _uiState.update { state ->
            val updated = state.tabs.map { if (it.id == tabId) transform(it) else it }
            state.copy(tabs = updated)
        }
    }

    private fun persistTabById(tabId: String) {
        val regularTabs = _uiState.value.regularTabs
        val index = regularTabs.indexOfFirst { it.id == tabId }
        if (index == -1) return
        val tab = regularTabs[index]
        if (tab.isIncognito) return
        val scrollY = tabPool?.getExistingEngine(tabId)?.getScrollY() ?: tab.scrollY
        val isActive = tab.id == _uiState.value.activeTabId
        viewModelScope.launch {
            tabRepository.upsertTab(tab.toEntity(position = index, isActive = isActive, scrollY = scrollY))
        }
    }

    private fun persistAllTabsSnapshot() {
        val state = _uiState.value
        val regularTabs = state.regularTabs
        if (regularTabs.isEmpty()) return
        val entities = regularTabs.mapIndexed { idx, tab ->
            val scrollY = tabPool?.getExistingEngine(tab.id)?.getScrollY() ?: tab.scrollY
            tab.toEntity(position = idx, isActive = tab.id == state.activeTabId, scrollY = scrollY)
        }
        viewModelScope.launch { tabRepository.replaceAll(entities) }
    }

    private fun BrowserTabEntity.toSummary() = BrowserTabSummary(
        id = id,
        url = url,
        title = title,
        favicon = favicon,
        securityState = securityForUrl(url),
        canGoBack = url != HOME_URL,
        scrollY = scrollY,
        lastAccessedAt = lastAccessedAt,
    )

    private fun BrowserTabSummary.toEntity(position: Int, isActive: Boolean, scrollY: Int) = BrowserTabEntity(
        id = id,
        url = url,
        title = title,
        favicon = favicon,
        position = position,
        isActive = isActive,
        scrollY = scrollY,
        lastAccessedAt = lastAccessedAt,
    )

    private fun securityForUrl(url: String): SecurityState = when {
        url == HOME_URL -> SecurityState.HOME
        UrlResolver.isSecureUrl(url) -> SecurityState.SECURE
        else -> SecurityState.INSECURE
    }

    private fun findBookmarkMatch(url: String?): BookmarkEntity? {
        if (url.isNullOrBlank() || url == HOME_URL) return null
        val normalized = UrlResolver.normalizeBookmarkUrl(url)
        return allBookmarksCache.find { it.url == normalized }
    }

    override fun onCleared() {
        proxyFetchJob?.cancel()
        proxyFetchJob = null
        proxyConnectJob?.cancel()
        proxyConnectJob = null
        thumbnailVersionJob?.cancel()
        thumbnailVersionJob = null
        tabPool?.destroyAll()
        tabPool = null
        super.onCleared()
    }

    companion object {
        fun shouldRecordVisit(
            url: String,
            securityState: SecurityState,
            isIncognito: Boolean = false,
        ): Boolean =
            !isIncognito && url.startsWith("http") && securityState != SecurityState.ERROR
    }
}
