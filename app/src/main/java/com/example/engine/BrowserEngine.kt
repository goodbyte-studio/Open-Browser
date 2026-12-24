package com.example.engine

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Immutable
import com.example.core.model.BrowserError
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DownloadRequest
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.extensions.BrowserExtensionHost

enum class VirtualPointerAction {
    MOVE,
    LEFT_CLICK,
    RIGHT_CLICK,
}

@Immutable
data class PageConsoleEntry(
    val level: String,
    val message: String,
    val source: String,
    val lineNumber: Int,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Immutable
data class LivePageDiagnostics(
    val userAgent: String,
    val platform: String,
    val maxTouchPoints: Int,
    val hasOntouchstart: Boolean,
    val hasTouchEvent: Boolean,
    val innerWidth: Int,
    val innerHeight: Int,
    val clientWidth: Int,
    val clientHeight: Int = 0,
    val rawInnerWidth: Int = 0,
    val rawInnerHeight: Int = 0,
    val outerWidth: Int = 0,
    val outerHeight: Int = 0,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val screenOrientation: String = "",
    val colorDepth: Int = 0,
    val languages: String = "",
    val networkErrorCount: Int = 0,
    val mockLocationActive: Boolean = false,
    val pointerFine: Boolean,
    val hoverHover: Boolean,
    val uaMobile: Boolean?,
    val viewport: String,
    val hasVercelLive: Boolean,
    val hasWindowChrome: Boolean = false,
    val connectionType: String = "undefined",
    val nativeToStringOk: Boolean = false,
    val uaDataClassName: String = "none",
    val cssPointerCoarse: Boolean = false,
    val cssRulesRewrittenCount: Int = 0,
    val corsBlockedStylesheetCount: Int = 0,
    val iframeCount: Int = 0,
    val detectedBlockSignals: List<String> = emptyList(),
    val telemetryEntries: List<DetectionLogEntry> = emptyList(),
)

/**
 * Callback interface delivered from a [BrowserEngine] implementation back to presentation state.
 */
interface BrowserEngineCallbacks {
    fun onPageStarted(url: String, securityState: SecurityState)
    fun onPageFinished(url: String, title: String?, securityState: SecurityState)
    fun onTitleChanged(title: String)
    fun onFaviconReceived(url: String, faviconBytes: ByteArray)
    fun onProgressChanged(progress: Int)
    fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean)
    fun onPageError(error: BrowserError)
    fun onFindResult(activeMatchOrdinal: Int, numberOfMatches: Int, isDoneCounting: Boolean)
    fun onPopupRouted(url: String)
    fun onNewTabRequested(url: String)
    fun onPopupWindowRequested(popupView: View, url: String, onCloseRequested: () -> Unit)
    fun onPopupWindowUrlChanged(url: String)
    fun onPopupWindowClosed()
    fun onConsoleMessage(entry: PageConsoleEntry)
    fun onDetectionLogs(entries: List<DetectionLogEntry>)
    fun onLiveDiagnosticsCaptured(diagnostics: LivePageDiagnostics)
    fun onDownloadRequested(request: DownloadRequest)
    fun onJsDialogRequested(dialog: JsDialogState)
    fun resolveSiteModeForUrl(url: String): SiteMode
    fun resolveIdentityForUrl(url: String): BrowserIdentitySelection =
        BrowserIdentitySelection.fromSiteMode(resolveSiteModeForUrl(url))
    fun onCustomViewChanged(view: View?, onExitCustomView: (() -> Unit)?)
    fun isTrackerBlockingEnabledForUrl(url: String): Boolean
    fun onTrackerBlocked(match: com.example.engine.privacy.TrackerMatch)
    fun onMobileSubdomainRewritten(originalHost: String, desktopHost: String)
}

/**
 * Modular browser engine abstraction so UI and ViewModels never depend directly on WebView.
 * Extends [BrowserExtensionHost] so future WebExtension-capable engines can drop in cleanly.
 */
interface BrowserEngine : BrowserExtensionHost {
    val activeSiteMode: SiteMode
    val activeIdentity: BrowserIdentitySelection
    val isIncognito: Boolean

    fun loadUrl(url: String, siteMode: SiteMode)
    fun loadUrl(url: String, identity: BrowserIdentitySelection)
    fun applySiteMode(siteMode: SiteMode, reloadIfLoaded: Boolean)
    fun applyIdentity(identity: BrowserIdentitySelection, reloadIfLoaded: Boolean)
    fun reload()
    fun stopLoading()
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun canGoBack(): Boolean
    fun canGoForward(): Boolean
    fun canScrollUp(): Boolean

    fun findInPage(query: String)
    fun findNext(forward: Boolean)
    fun clearFindMatches()

    fun getScrollY(): Int
    fun restoreScrollY(scrollY: Int)
    fun setTextZoom(percent: Int)
    fun runLiveDiagnostics(onResult: (LivePageDiagnostics?) -> Unit)
    fun dispatchVirtualPointer(xRatio: Float, yRatio: Float, action: VirtualPointerAction)
    fun scrollByVirtualDelta(deltaY: Float)
    fun resetDesktopViewport()

    fun flushCookies()
    fun clearCookiesOnly()
    fun clearHistoryAndCache()
    fun clearBrowsingData()
    fun setDarkModeEnabled(enabled: Boolean)
    fun getEngineInfo(): EngineInfoSnapshot

    fun saveState(outState: Bundle)
    fun restoreState(savedState: Bundle): Boolean
    fun onPause()
    fun onResume()
    fun destroy()
}
