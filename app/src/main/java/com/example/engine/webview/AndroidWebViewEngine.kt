package com.example.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.model.BrowserError
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.engine.BrowserEngine
import com.example.engine.BrowserEngineCallbacks
import com.example.engine.DesktopIdentityProvider

/**
 * Chromium-backed Android System WebView implementation of [BrowserEngine].
 * Defaults to multi-layer Desktop browser identity on initialization.
 */
class AndroidWebViewEngine(
    private val context: Context,
    private val callbacks: BrowserEngineCallbacks,
    initialSiteMode: SiteMode = SiteMode.DESKTOP,
) : BrowserEngine {

    val webView: WebView = WebView(context)

    private val webViewPackageInfo = WebViewCompat.getCurrentWebViewPackage(context)
    private val defaultMobileUserAgent: String = webView.settings.userAgentString.orEmpty()
    private val desktopProfile = DesktopIdentityProvider.buildDesktopProfile(
        webViewPackageInfo?.versionName ?: defaultMobileUserAgent.extractChromeVersion()
    )

    private val supportsUserAgentMetadata =
        WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)
    private val supportsDocumentStartScript =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    private val supportsAlgorithmicDarkening =
        WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)

    private var desktopScriptHandler: ScriptHandler? = null
    private var defaultMobileMetadata: UserAgentMetadata? = null
    private var hasLastErrorForCurrentPage = false
    private var currentCustomViewCallback: WebChromeClient.CustomViewCallback? = null

    override var activeSiteMode: SiteMode = initialSiteMode
        private set

    init {
        configureBaseSettings()
        if (supportsUserAgentMetadata) {
            defaultMobileMetadata = runCatching {
                WebSettingsCompat.getUserAgentMetadata(webView.settings)
            }.getOrNull()
        }
        applySiteModeInternal(initialSiteMode)
        attachClients()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureBaseSettings() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

        // Privacy & security hardening
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
        }

        // Persist cookies across app closure, force-stops, and device restarts (never clear on init)
        WebStorageSessionManager.ensurePersistentCookiesEnabled()
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.isVerticalScrollBarEnabled = true
        webView.isHorizontalScrollBarEnabled = true
        webView.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
        webView.setOnTouchListener { view, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN ||
                event.action == android.view.MotionEvent.ACTION_UP
            ) {
                if (!view.hasFocus()) {
                    view.requestFocus()
                }
            }
            false
        }
    }

    private fun applySiteModeInternal(mode: SiteMode) {
        activeSiteMode = mode
        val settings = webView.settings
        val isDesktop = (mode == SiteMode.DESKTOP)

        settings.userAgentString = if (isDesktop) desktopProfile.userAgent else defaultMobileUserAgent
        settings.useWideViewPort = isDesktop
        settings.loadWithOverviewMode = isDesktop

        if (supportsUserAgentMetadata) {
            runCatching {
                if (isDesktop) {
                    WebSettingsCompat.setUserAgentMetadata(settings, desktopProfile.userAgentMetadata)
                } else {
                    val mobileMeta = defaultMobileMetadata ?: UserAgentMetadata.Builder()
                        .setMobile(true)
                        .setPlatform("Android")
                        .build()
                    WebSettingsCompat.setUserAgentMetadata(settings, mobileMeta)
                }
            }
        }

        if (supportsDocumentStartScript) {
            runCatching {
                if (isDesktop) {
                    if (desktopScriptHandler == null) {
                        desktopScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                            webView,
                            desktopProfile.documentStartScript,
                            setOf("*"),
                        )
                    }
                } else {
                    desktopScriptHandler?.remove()
                    desktopScriptHandler = null
                }
            }
        }
    }

    private fun attachClients() {
        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val uri = request.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()

                if (scheme == "http" || scheme == "https") {
                    if (request.isForMainFrame) {
                        val targetMode = callbacks.resolveSiteModeForUrl(uri.toString())
                        if (targetMode != activeSiteMode) {
                            applySiteModeInternal(targetMode)
                        }
                    }
                    return false
                }

                // Hand off non-web schemes (mailto:, tel:, market:) safely
                return tryLaunchExternalIntent(uri)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                hasLastErrorForCurrentPage = false
                val safeUrl = url.orEmpty()
                val secState = if (UrlResolver.isSecureUrl(safeUrl)) {
                    SecurityState.SECURE
                } else {
                    SecurityState.INSECURE
                }
                callbacks.onPageStarted(safeUrl, secState)
                emitNavigationState(view)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                val safeUrl = url.orEmpty()
                val secState = when {
                    hasLastErrorForCurrentPage -> SecurityState.ERROR
                    UrlResolver.isSecureUrl(safeUrl) -> SecurityState.SECURE
                    else -> SecurityState.INSECURE
                }
                callbacks.onPageFinished(safeUrl, view.title, secState)
                WebStorageSessionManager.flushCookies()
                emitNavigationState(view)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                super.onReceivedError(view, request, error)
                if (!request.isForMainFrame) return
                hasLastErrorForCurrentPage = true
                callbacks.onPageError(
                    BrowserError(
                        title = "Unable to open this page",
                        description = error.description?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: "Check your internet connection or the website address.",
                        failingUrl = request.url?.toString().orEmpty(),
                        isSslError = false,
                    )
                )
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse,
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                // Let the site's actual HTTP error page render normally (common for auth/login walls)
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError,
            ) {
                // Strictly cancel untrusted certificates instead of silently bypassing security
                handler.cancel()
                hasLastErrorForCurrentPage = true
                callbacks.onPageError(
                    BrowserError(
                        title = "Connection blocked for security",
                        description = "SSL certificate verification failed (code ${error.primaryError}). " +
                            "Open browser blocks untrusted connections.",
                        failingUrl = error.url.orEmpty(),
                        isSslError = true,
                    )
                )
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                callbacks.onProgressChanged(newProgress)
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                if (!title.isNullOrBlank()) {
                    callbacks.onTitleChanged(title)
                }
            }

            override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
                val url = view.url ?: return
                val bitmap = icon ?: return
                val bytes = FaviconUtils.bitmapToCompressedBytes(bitmap) ?: return
                callbacks.onFaviconReceived(url, bytes)
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                // Route target="_blank" and desktop OAuth login popups safely into the active view
                // until Phase 2 introduces multi-tab window stacks.
                val tempWebView = WebView(context)
                tempWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        popupView: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val popupUrl = request.url?.toString()
                        if (!popupUrl.isNullOrBlank()) {
                            val mode = callbacks.resolveSiteModeForUrl(popupUrl)
                            applySiteModeInternal(mode)
                            webView.loadUrl(popupUrl)
                            callbacks.onPopupRouted(popupUrl)
                        }
                        popupView.post { popupView.destroy() }
                        return true
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onJsAlert(
                view: WebView,
                url: String?,
                message: String?,
                result: JsResult,
            ): Boolean {
                callbacks.onJsDialogRequested(
                    JsDialogState.Alert(
                        message = message.orEmpty(),
                        onDismiss = { result.confirm() },
                    )
                )
                return true
            }

            override fun onJsConfirm(
                view: WebView,
                url: String?,
                message: String?,
                result: JsResult,
            ): Boolean {
                callbacks.onJsDialogRequested(
                    JsDialogState.Confirm(
                        message = message.orEmpty(),
                        onResult = { confirmed ->
                            if (confirmed) result.confirm() else result.cancel()
                        },
                    )
                )
                return true
            }

            override fun onJsPrompt(
                view: WebView,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult,
            ): Boolean {
                callbacks.onJsDialogRequested(
                    JsDialogState.Prompt(
                        message = message.orEmpty(),
                        defaultValue = defaultValue.orEmpty(),
                        onResult = { input ->
                            if (input != null) result.confirm(input) else result.cancel()
                        },
                    )
                )
                return true
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                currentCustomViewCallback = callback
                callbacks.onCustomViewChanged(view) {
                    callback?.onCustomViewHidden()
                    currentCustomViewCallback = null
                }
            }

            override fun onHideCustomView() {
                currentCustomViewCallback?.onCustomViewHidden()
                currentCustomViewCallback = null
                callbacks.onCustomViewChanged(null, null)
            }
        }

        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            callbacks.onFindResult(activeMatchOrdinal, numberOfMatches, isDoneCounting)
        }
    }

    private fun tryLaunchExternalIntent(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()
        return runCatching {
            val intent = if (scheme == "intent") {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun emitNavigationState(view: WebView) {
        callbacks.onNavigationStateChanged(
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
        )
    }

    override fun loadUrl(url: String, siteMode: SiteMode) {
        if (activeSiteMode != siteMode) {
            applySiteModeInternal(siteMode)
        }
        hasLastErrorForCurrentPage = false
        webView.loadUrl(url)
    }

    override fun applySiteMode(siteMode: SiteMode, reloadIfLoaded: Boolean) {
        applySiteModeInternal(siteMode)
        if (reloadIfLoaded && !webView.url.isNullOrBlank()) {
            webView.reload()
        }
    }

    override fun reload() {
        hasLastErrorForCurrentPage = false
        webView.reload()
    }

    override fun stopLoading() {
        webView.stopLoading()
    }

    override fun goBack(): Boolean {
        return if (webView.canGoBack()) {
            webView.goBack()
            true
        } else {
            false
        }
    }

    override fun goForward(): Boolean {
        return if (webView.canGoForward()) {
            webView.goForward()
            true
        } else {
            false
        }
    }

    override fun canGoBack(): Boolean = webView.canGoBack()

    override fun canGoForward(): Boolean = webView.canGoForward()

    override fun findInPage(query: String) {
        if (query.isEmpty()) {
            webView.clearMatches()
            callbacks.onFindResult(0, 0, true)
        } else {
            webView.findAllAsync(query)
        }
    }

    override fun findNext(forward: Boolean) {
        webView.findNext(forward)
    }

    override fun clearFindMatches() {
        webView.clearMatches()
    }

    override fun flushCookies() {
        WebStorageSessionManager.flushCookies()
    }

    override fun clearCookiesOnly() {
        WebStorageSessionManager.clearAllCookies()
    }

    override fun clearBrowsingData() {
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
        webView.clearMatches()
        WebStorageSessionManager.clearAllWebStorage()
        WebStorageSessionManager.clearAllCookies()
    }

    override fun setDarkModeEnabled(enabled: Boolean) {
        if (supportsAlgorithmicDarkening) {
            runCatching {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, enabled)
            }
        }
    }

    override fun getEngineInfo(): EngineInfoSnapshot {
        return EngineInfoSnapshot(
            engineName = "Android System WebView (Chromium)",
            packageName = webViewPackageInfo?.packageName ?: "com.google.android.webview",
            versionName = webViewPackageInfo?.versionName ?: desktopProfile.chromiumFullVersion,
            desktopUserAgent = desktopProfile.userAgent,
            supportsUserAgentMetadata = supportsUserAgentMetadata,
            supportsDocumentStartScript = supportsDocumentStartScript,
            supportsAlgorithmicDarkening = supportsAlgorithmicDarkening,
            supportsMultiWindowPopupRouting = true,
        )
    }

    override fun saveState(outState: Bundle) {
        webView.saveState(outState)
    }

    override fun restoreState(savedState: Bundle): Boolean {
        return webView.restoreState(savedState) != null
    }

    override fun onPause() {
        WebStorageSessionManager.flushCookies()
        webView.onPause()
    }

    override fun onResume() {
        webView.onResume()
    }

    override fun destroy() {
        WebStorageSessionManager.flushCookies()
        runCatching {
            desktopScriptHandler?.remove()
            desktopScriptHandler = null
            webView.stopLoading()
            webView.destroy()
        }
    }

    private fun String.extractChromeVersion(): String? {
        return Regex("""Chrome/(\d+\.\d+\.\d+\.\d+)""").find(this)?.groupValues?.getOrNull(1)
    }
}
