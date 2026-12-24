package com.example.ui.browser

import android.view.View
import androidx.compose.runtime.Immutable
import com.example.core.model.AppThemeMode
import com.example.core.model.BrowserError
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DocumentViewerRequest
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.FindInPageState
import com.example.core.model.HOME_URL
import com.example.core.model.JsDialogState
import com.example.core.model.LocationPreset
import com.example.core.model.ProxyConnectionStatus
import com.example.core.model.ProxyLatencyFilter
import com.example.core.model.ProxyRelayNode
import com.example.core.model.SearchEngine
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderEntity
import com.example.data.db.TopSiteRecord
import com.example.engine.LivePageDiagnostics
import com.example.engine.PageConsoleEntry
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.diagnostics.DetectionLogFilter
import com.example.engine.privacy.BlockedTrackerEntry
import com.example.ui.bookmarks.components.BookmarkEditorRequest

@Immutable
data class StartPageShortcut(
    val id: String,
    val title: String,
    val url: String,
    val favicon: ByteArray? = null,
    val isPinned: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StartPageShortcut) return false
        return id == other.id &&
            title == other.title &&
            url == other.url &&
            favicon.contentEquals(other.favicon) &&
            isPinned == other.isPinned
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + isPinned.hashCode()
        return result
    }
}

/**
 * Combines pinned bookmarks (priority order) with top visited sites, deduplicating by host/domain
 * so the Start Page shows up to [maxItems] clean circular shortcuts with no duplicates.
 */
fun buildStartPageShortcuts(
    pinnedBookmarks: List<BookmarkEntity>,
    topSites: List<TopSiteRecord>,
    maxItems: Int = 8,
): List<StartPageShortcut> {
    val result = mutableListOf<StartPageShortcut>()
    val seenDomains = mutableSetOf<String>()

    for (bookmark in pinnedBookmarks) {
        if (result.size >= maxItems) break
        val key = UrlResolver.extractHost(bookmark.url)
            ?.removePrefix("www.")
            ?.lowercase()
            ?: UrlResolver.normalizeBookmarkUrl(bookmark.url).lowercase()
        if (seenDomains.add(key)) {
            result.add(
                StartPageShortcut(
                    id = "bm_${bookmark.id}",
                    title = bookmark.title.ifBlank { UrlResolver.formatDisplayHost(bookmark.url) },
                    url = bookmark.url,
                    favicon = bookmark.favicon,
                    isPinned = true,
                )
            )
        }
    }

    for (site in topSites) {
        if (result.size >= maxItems) break
        val key = site.domain.removePrefix("www.").lowercase().ifBlank {
            UrlResolver.extractHost(site.url)?.removePrefix("www.")?.lowercase() ?: site.url.lowercase()
        }
        if (seenDomains.add(key)) {
            val label = site.title.takeIf { it.isNotBlank() }
                ?: UrlResolver.formatDisplayHost(site.url).ifBlank { site.domain }
            result.add(
                StartPageShortcut(
                    id = "top_${key}",
                    title = label,
                    url = site.url,
                    favicon = site.favicon,
                    isPinned = false,
                )
            )
        }
    }

    return result
}

@Immutable
data class BrowserTabSummary(
    val id: String,
    val url: String = HOME_URL,
    val title: String = "",
    val favicon: ByteArray? = null,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val securityState: SecurityState = SecurityState.HOME,
    val activeError: BrowserError? = null,
    val scrollY: Int = 0,
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val isIncognito: Boolean = false,
    val blockedTrackers: List<BlockedTrackerEntry> = emptyList(),
    val rewrittenFromMobileHost: String? = null,
    val consoleLogs: List<PageConsoleEntry> = emptyList(),
    val detectionLogs: List<DetectionLogEntry> = emptyList(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BrowserTabSummary) return false
        return id == other.id &&
            url == other.url &&
            title == other.title &&
            favicon.contentEquals(other.favicon) &&
            isLoading == other.isLoading &&
            progress == other.progress &&
            canGoBack == other.canGoBack &&
            canGoForward == other.canGoForward &&
            securityState == other.securityState &&
            activeError == other.activeError &&
            scrollY == other.scrollY &&
            lastAccessedAt == other.lastAccessedAt &&
            isIncognito == other.isIncognito &&
            blockedTrackers == other.blockedTrackers &&
            rewrittenFromMobileHost == other.rewrittenFromMobileHost &&
            consoleLogs == other.consoleLogs &&
            detectionLogs == other.detectionLogs
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (favicon?.contentHashCode() ?: 0)
        result = 31 * result + isLoading.hashCode()
        result = 31 * result + progress
        result = 31 * result + canGoBack.hashCode()
        result = 31 * result + canGoForward.hashCode()
        result = 31 * result + securityState.hashCode()
        result = 31 * result + (activeError?.hashCode() ?: 0)
        result = 31 * result + scrollY
        result = 31 * result + lastAccessedAt.hashCode()
        result = 31 * result + isIncognito.hashCode()
        result = 31 * result + blockedTrackers.hashCode()
        result = 31 * result + (rewrittenFromMobileHost?.hashCode() ?: 0)
        result = 31 * result + consoleLogs.hashCode()
        result = 31 * result + detectionLogs.hashCode()
        return result
    }
}

@Immutable
data class BrowserUiState(
    val activeTabId: String = "",
    val tabs: List<BrowserTabSummary> = emptyList(),
    val thumbnailVersion: Int = 0,
    val canReopenClosedTab: Boolean = false,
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
    val defaultIdentity: BrowserIdentitySelection = BrowserIdentitySelection(),
    val activeIdentity: BrowserIdentitySelection = BrowserIdentitySelection(),
    val isIdentitySheetVisible: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val pageTextZoomPercent: Int = 100,
    val pullToRefreshEnabled: Boolean = true,
    val isIncognitoActive: Boolean = false,
    val isMultiProfileSupported: Boolean = false,
    val tabSwitcherShowsIncognito: Boolean = false,
    val omniboxSuggestions: List<OmniboxSuggestion> = emptyList(),
    val isCurrentHostOverridden: Boolean = false,
    val isFullScreen: Boolean = false,
    val activeError: BrowserError? = null,
    val findInPage: FindInPageState = FindInPageState(),
    val isMenuExpanded: Boolean = false,
    val isClearDataDialogVisible: Boolean = false,
    val isEngineInfoSheetVisible: Boolean = false,
    val isShieldSheetVisible: Boolean = false,
    val trackerBlockingDefault: Boolean = true,
    val isTrackerBlockingEnabledForCurrentSite: Boolean = true,
    val isCurrentTrackerHostOverridden: Boolean = false,
    val currentTabBlockedTrackers: List<BlockedTrackerEntry> = emptyList(),
    val rewrittenFromMobileHost: String? = null,
    val currentTabConsoleLogs: List<PageConsoleEntry> = emptyList(),
    val currentTabDetectionLogs: List<DetectionLogEntry> = emptyList(),
    val isDetectionLogSheetVisible: Boolean = false,
    val detectionLogFilter: DetectionLogFilter = DetectionLogFilter.ALL,
    val liveDiagnostics: LivePageDiagnostics? = null,
    val isRunningDiagnostics: Boolean = false,
    val activePopupView: View? = null,
    val activePopupUrl: String = "",
    val activePopupCloseCallback: (() -> Unit)? = null,
    val isTabSwitcherVisible: Boolean = false,
    val isDesktopShellEnabled: Boolean = true,
    val isDesktopWindowMinimized: Boolean = false,
    val isDesktopWindowMaximized: Boolean = true,
    val desktopWindowOffsetXFraction: Float = 0f,
    val desktopWindowOffsetYFraction: Float = 0f,
    val desktopWindowWidthFraction: Float = 0.90f,
    val desktopWindowHeightFraction: Float = 0.78f,
    val isStartLauncherOpen: Boolean = false,
    val isVirtualTrackpadVisible: Boolean = false,
    val desktopTrackpadOnLeft: Boolean = false,
    val virtualCursorX: Float = 0.5f,
    val virtualCursorY: Float = 0.45f,
    val virtualCursorClickPulse: Long = 0L,
    val isBookmarksScreenVisible: Boolean = false,
    val isHistoryScreenVisible: Boolean = false,
    val isDownloadsScreenVisible: Boolean = false,
    val isExtensionsScreenVisible: Boolean = false,
    val isSettingsScreenVisible: Boolean = false,
    val isProxyScreenVisible: Boolean = false,
    val isMockLocationScreenVisible: Boolean = false,
    val activeDocumentRequest: DocumentViewerRequest? = null,
    val mockLocationEnabled: Boolean = false,
    val activeLocationPresetId: String? = null,
    val locationPresets: List<LocationPreset> = emptyList(),
    val isProxySupported: Boolean = true,
    val proxyConnectionStatus: ProxyConnectionStatus = ProxyConnectionStatus.DIRECT,
    val activeProxyNode: ProxyRelayNode? = null,
    val proxyLocations: List<ProxyRelayNode> = emptyList(),
    val customProxyNodes: List<ProxyRelayNode> = emptyList(),
    val proxyLatencyFilter: ProxyLatencyFilter = ProxyLatencyFilter.ALL,
    val retestingProxyNodeId: String? = null,
    val isRefreshingProxies: Boolean = false,
    val isMatchingCountryProxy: Boolean = false,
    val proxyFailoverHint: String? = null,
    val proxyFetchError: String? = null,
    val currentPageBookmark: BookmarkEntity? = null,
    val startPageBookmarks: List<BookmarkEntity> = emptyList(),
    val topSites: List<TopSiteRecord> = emptyList(),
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
    val blockedTrackersCount: Int get() = currentTabBlockedTrackers.sumOf { it.count }
    val regularTabs: List<BrowserTabSummary> get() = tabs.filterNot { it.isIncognito }
    val incognitoTabs: List<BrowserTabSummary> get() = tabs.filter { it.isIncognito }
    val regularTabCount: Int get() = regularTabs.size
    val incognitoTabCount: Int get() = incognitoTabs.size
    val tabCount: Int
        get() = if (isIncognitoActive) incognitoTabCount.coerceAtLeast(1) else regularTabCount.coerceAtLeast(1)
    val startPageShortcuts: List<StartPageShortcut>
        get() = buildStartPageShortcuts(startPageBookmarks, topSites, maxItems = 8)
    val isProxyActive: Boolean
        get() = proxyConnectionStatus == ProxyConnectionStatus.CONNECTED && activeProxyNode != null
    val filteredProxyLocations: List<ProxyRelayNode>
        get() {
            val maxMs = proxyLatencyFilter.maxLatencyMs ?: return proxyLocations
            return proxyLocations.filter { (it.latencyMs ?: Int.MAX_VALUE) <= maxMs }
        }
    val isMockLocationBadgeVisible: Boolean
        get() = mockLocationEnabled && activeLocationPresetId != null
    val activeLocationPreset: LocationPreset?
        get() = activeLocationPresetId?.let { id -> locationPresets.firstOrNull { it.id == id } }
    val hasAnyOverlayVisible: Boolean
        get() = isTabSwitcherVisible ||
            isBookmarksScreenVisible ||
            isHistoryScreenVisible ||
            isDownloadsScreenVisible ||
            isExtensionsScreenVisible ||
            isSettingsScreenVisible ||
            isProxyScreenVisible ||
            isMockLocationScreenVisible ||
            activeDocumentRequest != null
}
