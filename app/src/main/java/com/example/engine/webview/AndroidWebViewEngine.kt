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
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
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
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.BuildConfig
import com.example.core.model.BrowserError
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DownloadRequest
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.engine.BrowserEngine
import com.example.engine.BrowserEngineCallbacks
import com.example.engine.DesktopIdentityProfile
import com.example.engine.DesktopIdentityProvider
import com.example.engine.LivePageDiagnostics
import com.example.engine.PageConsoleEntry
import com.example.engine.VirtualPointerAction
import com.example.engine.diagnostics.DetectionCategory
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.diagnostics.DetectionSeverity
import com.example.engine.diagnostics.LogRedactor
import com.example.engine.extensions.ActiveUserscript
import com.example.engine.extensions.ExtensionCompatibilityProfile
import com.example.engine.extensions.UserscriptParser
import com.example.engine.geolocation.DeviceLocationCapture
import com.example.engine.geolocation.GeolocationOverrideProvider
import com.example.engine.privacy.SubdomainRewriteLoopGuard
import com.example.engine.privacy.TrackerBlockerEngine
import com.example.engine.proxy.WebViewProxyManager
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Chromium-backed Android System WebView implementation of [BrowserEngine].
 * Coordinates multi-layer browser identity across desktop and mobile OS presets.
 */
class AndroidWebViewEngine(
    private val context: Context,
    private val callbacks: BrowserEngineCallbacks,
    initialSiteMode: SiteMode = SiteMode.DESKTOP,
    initialIdentity: BrowserIdentitySelection = BrowserIdentitySelection.fromSiteMode(initialSiteMode),
    override val isIncognito: Boolean = false,
    initialTextZoomPercent: Int = 100,
) : BrowserEngine {

    val webView: WebView = WebView(context)

    private val supportsMultiProfile =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    private var incognitoProfile: Profile? = null

    private val webViewPackageInfo = WebViewCompat.getCurrentWebViewPackage(context)
    private val defaultMobileUserAgent: String = webView.settings.userAgentString.orEmpty()
    private val rawWebViewVersion: String? =
        webViewPackageInfo?.versionName ?: defaultMobileUserAgent.extractChromeVersion()

    private var activeProfile: DesktopIdentityProfile = DesktopIdentityProvider.buildIdentityProfile(
        selection = initialIdentity,
        rawWebViewVersion = rawWebViewVersion,
        defaultMobileUserAgent = defaultMobileUserAgent,
    )

    private val supportsUserAgentMetadata =
        WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)
    private val supportsDocumentStartScript =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    private val supportsAlgorithmicDarkening =
        WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)
    private val supportsRequestedWithAllowList =
        WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)

    private var desktopScriptHandler: ScriptHandler? = null
    private var appliedDocumentStartScript: String = ""
    private var geolocationScriptHandler: ScriptHandler? = null
    private var activeGeolocationOverrideScript: String? = null
    private val userscriptHandlers = mutableListOf<ScriptHandler>()
    private var activeUserscripts: List<ActiveUserscript> = emptyList()
    private var pendingRestoreScrollY: Int = 0
    private var defaultMobileMetadata: UserAgentMetadata? = null
    private var hasLastErrorForCurrentPage = false
    private var lastLoadedPageUrl: String = ""
    @Volatile
    private var currentMainFrameUrl: String = ""
    private val subdomainLoopGuard = SubdomainRewriteLoopGuard()
    private var isDestroyed = false
    private var currentCustomViewCallback: WebChromeClient.CustomViewCallback? = null
    private val proxyAuthAttempts = mutableMapOf<String, Int>()

    override var activeIdentity: BrowserIdentitySelection = initialIdentity
        private set

    override val activeSiteMode: SiteMode
        get() = activeIdentity.effectiveSiteMode

    init {
        if (BuildConfig.DEBUG) {
            runCatching { WebView.setWebContentsDebuggingEnabled(true) }
        }
        if (isIncognito && supportsMultiProfile) {
            runCatching {
                val store = ProfileStore.getInstance()
                val profile = store.getOrCreateProfile(INCOGNITO_PROFILE_NAME)
                WebViewCompat.setProfile(webView, INCOGNITO_PROFILE_NAME)
                incognitoProfile = profile
            }
        }
        configureBaseSettings(webView, initialTextZoomPercent)
        if (supportsUserAgentMetadata) {
            defaultMobileMetadata = runCatching {
                WebSettingsCompat.getUserAgentMetadata(webView.settings)
            }.getOrNull()
        }
        applyIdentityInternal(initialIdentity)
        attachClients()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureBaseSettings(targetWebView: WebView, initialTextZoomPercent: Int) {
        val settings = targetWebView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.setGeolocationEnabled(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.textZoom = initialTextZoomPercent.coerceIn(75, 175)
        settings.mediaPlaybackRequiresUserGesture = true
        settings.cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        @Suppress("DEPRECATION")
        settings.saveFormData = !isIncognito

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

        if (isIncognito) {
            val profileCookies = incognitoProfile?.cookieManager
            if (profileCookies != null) {
                profileCookies.setAcceptCookie(true)
                profileCookies.setAcceptThirdPartyCookies(targetWebView, true)
            }
        } else {
            // Persist cookies across app closure, force-stops, and device restarts (never clear on init)
            WebStorageSessionManager.ensurePersistentCookiesEnabled()
            CookieManager.getInstance().setAcceptThirdPartyCookies(targetWebView, true)
        }

        targetWebView.isVerticalScrollBarEnabled = true
        targetWebView.isHorizontalScrollBarEnabled = true
        targetWebView.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        targetWebView.isFocusable = true
        targetWebView.isFocusableInTouchMode = true
        targetWebView.setOnTouchListener { view, event ->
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
        applyIdentityInternal(BrowserIdentitySelection.fromSiteMode(mode))
    }

    private fun applyIdentityInternal(identity: BrowserIdentitySelection) {
        activeIdentity = identity
        activeProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = identity,
            rawWebViewVersion = rawWebViewVersion,
            defaultMobileUserAgent = defaultMobileUserAgent,
        )
        val settings = webView.settings
        val isDesktopLayout = activeProfile.desktopLayoutMode

        settings.userAgentString = activeProfile.userAgent
        settings.useWideViewPort = isDesktopLayout
        settings.loadWithOverviewMode = isDesktopLayout
        settings.layoutAlgorithm = if (isDesktopLayout) {
            WebSettings.LayoutAlgorithm.NORMAL
        } else {
            WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
        }

        if (supportsUserAgentMetadata) {
            runCatching {
                val metaToApply = activeProfile.userAgentMetadata ?: defaultMobileMetadata
                if (metaToApply != null) {
                    WebSettingsCompat.setUserAgentMetadata(settings, metaToApply)
                } else {
                    val fallbackMobileMeta = UserAgentMetadata.Builder()
                        .setMobile(true)
                        .setPlatform("Android")
                        .build()
                    WebSettingsCompat.setUserAgentMetadata(settings, fallbackMobileMeta)
                }
            }
        }

        if (supportsRequestedWithAllowList) {
            runCatching {
                // Empty allow-list strips X-Requested-With so servers cannot fingerprint the app package
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            }
        }

        if (supportsDocumentStartScript) {
            runCatching {
                val nextScript = activeProfile.documentStartScript
                if (nextScript != appliedDocumentStartScript || (nextScript.isNotBlank() && desktopScriptHandler == null)) {
                    desktopScriptHandler?.remove()
                    desktopScriptHandler = null
                    appliedDocumentStartScript = nextScript
                    if (nextScript.isNotBlank()) {
                        desktopScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                            webView,
                            nextScript,
                            setOf("*"),
                        )
                    }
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
                    val rawUrl = uri.toString()
                    emitNavigationRedirectTelemetry(request, rawUrl, isPopup = false)
                    if (request.isForMainFrame) {
                        val targetIdentity = callbacks.resolveIdentityForUrl(rawUrl)
                        if (targetIdentity != activeIdentity) {
                            applyIdentityInternal(targetIdentity)
                        }
                        if (targetIdentity.effectiveSiteMode == SiteMode.DESKTOP) {
                            val rewrite = subdomainLoopGuard.tryRewrite(rawUrl)
                            if (rewrite != null) {
                                currentMainFrameUrl = rewrite.rewrittenUrl
                                callbacks.onMobileSubdomainRewritten(rewrite.originalHost, rewrite.desktopHost)
                                emitTelemetryEntry(
                                    category = DetectionCategory.HEADER_REDIRECT,
                                    severity = DetectionSeverity.REWRITTEN,
                                    frame = "top",
                                    target = "mobile subdomain rewrite",
                                    observedValue = "${rewrite.originalHost} -> ${rewrite.desktopHost}",
                                    detail = LogRedactor.sanitizeUrl(rewrite.rewrittenUrl),
                                )
                                view.loadUrl(rewrite.rewrittenUrl)
                                return true
                            }
                        }
                        currentMainFrameUrl = rawUrl
                    }
                    return false
                }

                // Hand off non-web schemes (mailto:, tel:, market:) safely
                return tryLaunchExternalIntent(uri)
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                if (isDestroyed) {
                    return super.shouldInterceptRequest(view, request)
                }
                emitRequestHeaderTelemetry(request, isPopup = false)
                if (request.isForMainFrame) {
                    return super.shouldInterceptRequest(view, request)
                }
                val requestUrl = request.url?.toString() ?: return null
                val mainUrl = currentMainFrameUrl.ifBlank {
                    request.requestHeaders["Referer"].orEmpty()
                }
                if (mainUrl.isNotBlank() && !callbacks.isTrackerBlockingEnabledForUrl(mainUrl)) {
                    return null
                }
                val match = TrackerBlockerEngine.classifyRequest(
                    requestUrl = requestUrl,
                    mainFrameUrl = mainUrl,
                    isForMainFrame = false,
                )
                if (match != null) {
                    callbacks.onTrackerBlocked(match)
                    return TrackerBlockerEngine.buildEmptyBlockedResponse(requestUrl)
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (isDestroyed) return
                hasLastErrorForCurrentPage = false
                proxyAuthAttempts.clear()
                val safeUrl = url.orEmpty()
                if (safeUrl != lastLoadedPageUrl && lastLoadedPageUrl.isNotEmpty()) {
                    pendingRestoreScrollY = 0
                }
                lastLoadedPageUrl = safeUrl
                if (safeUrl.startsWith("http")) {
                    currentMainFrameUrl = safeUrl
                }
                val secState = if (UrlResolver.isSecureUrl(safeUrl)) {
                    SecurityState.SECURE
                } else {
                    SecurityState.INSECURE
                }
                callbacks.onPageStarted(safeUrl, secState)
                if (safeUrl.startsWith("http")) {
                    val profileScript = activeProfile.documentStartScript
                    if (!supportsDocumentStartScript && profileScript.isNotBlank()) {
                        runCatching { view.evaluateJavascript(profileScript, null) }
                    }
                    if (activeProfile.desktopLayoutMode) {
                        runCatching { view.evaluateJavascript(DesktopIdentityProvider.buildViewportNormalizationScript(), null) }
                    }
                }
                activeGeolocationOverrideScript?.takeIf { safeUrl.startsWith("http") }?.let { geoJs ->
                    runCatching { view.evaluateJavascript(geoJs, null) }
                }
                emitNavigationState(view)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (isDestroyed) return
                val safeUrl = url.orEmpty()
                lastLoadedPageUrl = safeUrl
                val secState = when {
                    hasLastErrorForCurrentPage -> SecurityState.ERROR
                    UrlResolver.isSecureUrl(safeUrl) -> SecurityState.SECURE
                    else -> SecurityState.INSECURE
                }
                callbacks.onPageFinished(safeUrl, view.title, secState)
                if (safeUrl.startsWith("http")) {
                    val profileScript = activeProfile.documentStartScript
                    if (!supportsDocumentStartScript && profileScript.isNotBlank()) {
                        runCatching { view.evaluateJavascript(profileScript, null) }
                    }
                    if (activeProfile.desktopLayoutMode) {
                        runCatching { view.evaluateJavascript(DesktopIdentityProvider.buildViewportNormalizationScript(), null) }
                    }
                }
                activeGeolocationOverrideScript?.takeIf { safeUrl.startsWith("http") }?.let { geoJs ->
                    runCatching { view.evaluateJavascript(geoJs, null) }
                }
                if (!supportsDocumentStartScript && activeUserscripts.isNotEmpty() && safeUrl.startsWith("http")) {
                    injectFallbackUserscripts(view, safeUrl)
                }
                if (pendingRestoreScrollY > 0) {
                    val targetY = pendingRestoreScrollY
                    val expectedUrl = safeUrl
                    pendingRestoreScrollY = 0
                    view.postDelayed({
                        if (!isDestroyed && view.url == expectedUrl) {
                            runCatching { view.scrollTo(0, targetY) }
                        }
                    }, 120L)
                }
                if (!isIncognito) {
                    WebStorageSessionManager.flushCookies()
                }
                if (safeUrl.startsWith("http")) {
                    val expectedUrl = safeUrl
                    view.postDelayed({
                        if (!isDestroyed && view.url == expectedUrl) {
                            runLiveDiagnostics { diag ->
                                if (diag != null) {
                                    callbacks.onLiveDiagnosticsCaptured(diag)
                                }
                            }
                        }
                    }, 750L)
                }
                emitNavigationState(view)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                super.onReceivedError(view, request, error)
                if (isDestroyed || !request.isForMainFrame) return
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
                if (isDestroyed) return
                val reqUrl = request.url?.toString().orEmpty()
                val headers = request.requestHeaders ?: emptyMap()
                val dest = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value.orEmpty()
                val isDocOrFrame = request.isForMainFrame ||
                    dest.equals("iframe", ignoreCase = true) ||
                    dest.equals("frame", ignoreCase = true) ||
                    dest.equals("document", ignoreCase = true)
                val isApiOrWorker = dest.equals("empty", ignoreCase = true) ||
                    dest.equals("worker", ignoreCase = true) ||
                    dest.equals("sharedworker", ignoreCase = true) ||
                    dest.equals("script", ignoreCase = true)
                if (isDocOrFrame || isApiOrWorker) {
                    val frameLabel = when {
                        request.isForMainFrame || dest.equals("document", ignoreCase = true) -> "top"
                        dest.equals("iframe", ignoreCase = true) || dest.equals("frame", ignoreCase = true) -> "iframe"
                        dest.equals("empty", ignoreCase = true) -> "xhr"
                        dest.equals("worker", ignoreCase = true) || dest.equals("sharedworker", ignoreCase = true) -> "worker"
                        else -> "script"
                    }
                    emitTelemetryEntry(
                        category = DetectionCategory.HEADER_REDIRECT,
                        severity = DetectionSeverity.WARNING,
                        frame = frameLabel,
                        target = "HTTP ${errorResponse.statusCode}",
                        observedValue = LogRedactor.sanitizeUrl(reqUrl),
                        detail = errorResponse.reasonPhrase.orEmpty(),
                    )
                }
                // Let the site's actual HTTP error page render normally (common for auth/login walls)
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError,
            ) {
                // Strictly cancel untrusted certificates instead of silently bypassing security
                handler.cancel()
                if (isDestroyed) return
                val failingUrl = error.url.orEmpty()
                val mainFrameUrl = view.url?.takeIf { it.isNotBlank() } ?: lastLoadedPageUrl
                // Subresource SSL errors (ads, trackers, images) must still be cancelled above,
                // but should not replace an otherwise valid main page with a full-screen error.
                if (!isMainFrameSslError(failingUrl, mainFrameUrl)) return
                hasLastErrorForCurrentPage = true
                callbacks.onPageError(
                    BrowserError(
                        title = "Connection blocked for security",
                        description = describeSslError(error.primaryError),
                        failingUrl = failingUrl,
                        isSslError = true,
                    )
                )
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String,
                realm: String,
            ) {
                val creds = WebViewProxyManager.matchCredentialsForHost(host)
                val cleanHost = host.trim().lowercase()
                val attempts = proxyAuthAttempts[cleanHost] ?: 0
                if (creds != null && attempts < 2) {
                    proxyAuthAttempts[cleanHost] = attempts + 1
                    handler.proceed(creds.username, creds.password)
                } else {
                    super.onReceivedHttpAuthRequest(view, handler, host, realm)
                }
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

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage != null && !isDestroyed) {
                    val level = consoleMessage.messageLevel()?.name ?: "LOG"
                    val msg = consoleMessage.message().orEmpty()
                    if (msg.isNotBlank()) {
                        callbacks.onConsoleMessage(
                            PageConsoleEntry(
                                level = level,
                                message = msg.take(360),
                                source = consoleMessage.sourceId().orEmpty().substringAfterLast('/').take(48),
                                lineNumber = consoleMessage.lineNumber(),
                            )
                        )
                    }
                }
                return super.onConsoleMessage(consoleMessage)
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                if (isDestroyed) return false
                var transportDestroyed = false
                var routedToTab = false
                lateinit var transportWebView: WebView

                val cleanupRunnable = Runnable {
                    if (transportDestroyed) return@Runnable
                    transportDestroyed = true
                    runCatching {
                        transportWebView.stopLoading()
                        transportWebView.webViewClient = WebViewClient()
                        transportWebView.webChromeClient = null
                        transportWebView.destroy()
                    }
                }

                fun scheduleDestroy() {
                    if (transportDestroyed) return
                    view.removeCallbacks(cleanupRunnable)
                    view.post(cleanupRunnable)
                }

                fun routeToNewTab(rawTarget: String) {
                    if (routedToTab || isDestroyed || rawTarget.isBlank() || rawTarget == "about:blank") return
                    routedToTab = true
                    emitTelemetryEntry(
                        category = DetectionCategory.HEADER_REDIRECT,
                        severity = DetectionSeverity.SPOOFED,
                        frame = "top",
                        target = "Popup opened in new tab",
                        observedValue = LogRedactor.sanitizeUrl(rawTarget),
                        detail = if (isDialog) "Dialog window routed to full tab" else "window.open / target=_blank routed to tab",
                    )
                    callbacks.onNewTabRequested(rawTarget)
                    scheduleDestroy()
                }

                transportWebView = WebView(context)
                if (isIncognito && supportsMultiProfile) {
                    runCatching { WebViewCompat.setProfile(transportWebView, INCOGNITO_PROFILE_NAME) }
                }
                transportWebView.settings.apply {
                    javaScriptEnabled = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    loadsImagesAutomatically = false
                    userAgentString = activeProfile.userAgent
                }

                transportWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        popupView: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val targetUri = request.url ?: return true
                        val scheme = targetUri.scheme?.lowercase().orEmpty()
                        if (scheme == "http" || scheme == "https") {
                            val rawTarget = targetUri.toString()
                            emitNavigationRedirectTelemetry(request, rawTarget, isPopup = true)
                            routeToNewTab(rawTarget)
                            return true
                        }
                        if (scheme != "about") {
                            tryLaunchExternalIntent(targetUri)
                            scheduleDestroy()
                        }
                        return true
                    }

                    override fun onPageStarted(popupView: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(popupView, url, favicon)
                        val safeUrl = url.orEmpty()
                        if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
                            popupView.stopLoading()
                            routeToNewTab(safeUrl)
                        }
                    }

                    override fun shouldInterceptRequest(
                        popupView: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? {
                        if (request.isForMainFrame) {
                            return super.shouldInterceptRequest(popupView, request)
                        }
                        return TrackerBlockerEngine.buildEmptyBlockedResponse(request.url?.toString().orEmpty())
                    }

                    override fun onReceivedSslError(
                        popupView: WebView,
                        handler: SslErrorHandler,
                        error: SslError,
                    ) {
                        handler.cancel()
                        scheduleDestroy()
                    }
                }

                transportWebView.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView?) {
                        scheduleDestroy()
                    }
                }

                view.postDelayed(cleanupRunnable, 10_000L)
                transport.webView = transportWebView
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

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?,
            ) {
                if (origin.isNullOrBlank()) {
                    emitTelemetryEntry(
                        category = DetectionCategory.LOCATION,
                        severity = DetectionSeverity.WARNING,
                        frame = "top",
                        target = "WebView location prompt",
                        observedValue = "denied (empty origin)",
                        detail = "retain=false",
                    )
                    callback?.invoke(origin, false, false)
                    return
                }
                val cleanOrigin = LogRedactor.sanitizeUrl(origin)
                if (activeGeolocationOverrideScript != null) {
                    emitTelemetryEntry(
                        category = DetectionCategory.LOCATION,
                        severity = DetectionSeverity.SPOOFED,
                        frame = "top",
                        target = "WebView location prompt",
                        observedValue = "granted (mock active)",
                        detail = "origin=$cleanOrigin | retain=false",
                    )
                    // Grant only for the active request (not retained) so overridden JS coordinates fire cleanly
                    callback?.invoke(origin, true, false)
                } else {
                    val hasPermission = DeviceLocationCapture.hasLocationPermission(context)
                    emitTelemetryEntry(
                        category = DetectionCategory.LOCATION,
                        severity = if (hasPermission) DetectionSeverity.SPOOFED else DetectionSeverity.WARNING,
                        frame = "top",
                        target = "WebView location prompt",
                        observedValue = if (hasPermission) "granted (Android permission)" else "denied (no Android permission)",
                        detail = "origin=$cleanOrigin | retain=false",
                    )
                    callback?.invoke(origin, hasPermission, false)
                }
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

        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            if (!url.isNullOrBlank()) {
                callbacks.onDownloadRequested(
                    DownloadRequest(
                        url = url,
                        userAgent = userAgent?.takeIf { it.isNotBlank() } ?: webView.settings.userAgentString,
                        contentDisposition = contentDisposition,
                        mimeType = mimetype,
                    )
                )
            }
        }
    }

    private fun injectFallbackUserscripts(view: WebView, url: String) {
        for (script in activeUserscripts) {
            if (UserscriptParser.matchesUrl(url, script.matchPatterns)) {
                runCatching {
                    view.evaluateJavascript(script.wrappedCode, null)
                }
            }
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
        val targetIdentity = if (siteMode == activeIdentity.effectiveSiteMode) {
            activeIdentity
        } else {
            BrowserIdentitySelection.fromSiteMode(siteMode)
        }
        loadUrl(url, targetIdentity)
    }

    override fun loadUrl(url: String, identity: BrowserIdentitySelection) {
        if (activeIdentity != identity) {
            applyIdentityInternal(identity)
        }
        val finalUrl = if (identity.effectiveSiteMode == SiteMode.DESKTOP) {
            val rewrite = subdomainLoopGuard.tryRewrite(url)
            if (rewrite != null) {
                callbacks.onMobileSubdomainRewritten(rewrite.originalHost, rewrite.desktopHost)
                rewrite.rewrittenUrl
            } else {
                url
            }
        } else {
            url
        }
        currentMainFrameUrl = finalUrl
        hasLastErrorForCurrentPage = false
        webView.loadUrl(finalUrl)
    }

    override fun applySiteMode(siteMode: SiteMode, reloadIfLoaded: Boolean) {
        val target = BrowserIdentitySelection.fromSiteMode(siteMode)
        applyIdentity(target, reloadIfLoaded)
    }

    override fun applyIdentity(identity: BrowserIdentitySelection, reloadIfLoaded: Boolean) {
        applyIdentityInternal(identity)
        if (reloadIfLoaded && !webView.url.isNullOrBlank()) {
            webView.reload()
        }
    }

    override fun reload() {
        hasLastErrorForCurrentPage = false
        webView.reload()
    }

    fun reloadIfWebPage(): Boolean {
        if (isDestroyed) return false
        val current = webView.url ?: return false
        if (!current.startsWith("http")) return false
        hasLastErrorForCurrentPage = false
        webView.reload()
        return true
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

    override fun canGoBack(): Boolean = !isDestroyed && webView.canGoBack()

    override fun canGoForward(): Boolean = !isDestroyed && webView.canGoForward()

    override fun canScrollUp(): Boolean = !isDestroyed && webView.canScrollVertically(-1)

    override fun findInPage(query: String) {
        if (isDestroyed) return
        if (query.isEmpty()) {
            webView.clearMatches()
            callbacks.onFindResult(0, 0, true)
        } else {
            webView.findAllAsync(query)
        }
    }

    override fun findNext(forward: Boolean) {
        if (!isDestroyed) webView.findNext(forward)
    }

    override fun clearFindMatches() {
        if (!isDestroyed) webView.clearMatches()
    }

    override fun getScrollY(): Int = if (isDestroyed) 0 else webView.scrollY.coerceAtLeast(0)

    override fun restoreScrollY(scrollY: Int) {
        pendingRestoreScrollY = scrollY.coerceAtLeast(0)
        if (!isDestroyed && pendingRestoreScrollY > 0 && !webView.url.isNullOrBlank()) {
            val targetY = pendingRestoreScrollY
            webView.post {
                if (!isDestroyed) {
                    runCatching { webView.scrollTo(0, targetY) }
                }
            }
        }
    }

    override fun setTextZoom(percent: Int) {
        if (isDestroyed) return
        webView.settings.textZoom = percent.coerceIn(75, 175)
    }

    override fun runLiveDiagnostics(onResult: (LivePageDiagnostics?) -> Unit) {
        if (isDestroyed) {
            onResult(null)
            return
        }
        runCatching {
            webView.evaluateJavascript(DesktopIdentityProvider.buildLiveDiagnosticsScript()) { raw ->
                val parsed = runCatching {
                    val token = JSONTokener(raw ?: return@runCatching null).nextValue()
                    val jsonStr = token as? String ?: return@runCatching null
                    val obj = JSONObject(jsonStr)
                    if (obj.has("error")) return@runCatching null

                    val blockSignals = parseStringArray(obj.optJSONArray("detectedBlockSignals"))
                        .map { LogRedactor.redactFreeText(it) }
                    val jsTelemetry = parseTelemetryArray(obj.optJSONArray("telemetry"))
                    val blockEntries = blockSignals.mapIndexed { idx, snippet ->
                        val framePart = snippet.substringAfter('[', "").substringBefore(']', "dom")
                        LogRedactor.sanitizeEntry(
                            DetectionLogEntry(
                                key = "DOM_BLOCK|$framePart|${snippet.hashCode()}|$idx",
                                category = DetectionCategory.DOM_BLOCK_SIGNAL,
                                severity = DetectionSeverity.LEAK,
                                frame = framePart.ifBlank { "top" },
                                target = "Mobile restriction message",
                                observedValue = snippet.take(140),
                                detail = "Page DOM contains mobile-restriction copy",
                            )
                        )
                    }
                    val combinedTelemetry = jsTelemetry + blockEntries
                    if (combinedTelemetry.isNotEmpty()) {
                        callbacks.onDetectionLogs(combinedTelemetry)
                    }

                    LivePageDiagnostics(
                        userAgent = obj.optString("userAgent"),
                        platform = obj.optString("platform"),
                        maxTouchPoints = obj.optInt("maxTouchPoints", -1),
                        hasOntouchstart = obj.optBoolean("hasOntouchstart", true),
                        hasTouchEvent = obj.optBoolean("hasTouchEvent", true),
                        innerWidth = obj.optInt("innerWidth", 0),
                        innerHeight = obj.optInt("innerHeight", 0),
                        clientWidth = obj.optInt("clientWidth", 0),
                        clientHeight = obj.optInt("clientHeight", 0),
                        rawInnerWidth = obj.optInt("rawInnerWidth", 0),
                        rawInnerHeight = obj.optInt("rawInnerHeight", 0),
                        outerWidth = obj.optInt("outerWidth", 0),
                        outerHeight = obj.optInt("outerHeight", 0),
                        screenWidth = obj.optInt("screenWidth", 0),
                        screenHeight = obj.optInt("screenHeight", 0),
                        screenOrientation = obj.optString("screenOrientation", ""),
                        colorDepth = obj.optInt("colorDepth", 0),
                        languages = obj.optString("languages", ""),
                        networkErrorCount = obj.optInt("networkErrorCount", 0),
                        mockLocationActive = obj.optBoolean("mockLocationActive", activeGeolocationOverrideScript != null),
                        pointerFine = obj.optBoolean("pointerFine", false),
                        hoverHover = obj.optBoolean("hoverHover", false),
                        uaMobile = if (obj.isNull("uaMobile")) null else obj.optBoolean("uaMobile"),
                        viewport = obj.optString("viewport", "none"),
                        hasVercelLive = obj.optBoolean("hasVercelLive", false),
                        hasWindowChrome = obj.optBoolean("hasWindowChrome", false),
                        connectionType = obj.optString("connectionType", "undefined"),
                        nativeToStringOk = obj.optBoolean("nativeToStringOk", false),
                        uaDataClassName = obj.optString("uaDataClassName", "none"),
                        cssPointerCoarse = obj.optBoolean("cssPointerCoarse", false),
                        cssRulesRewrittenCount = obj.optInt("cssRulesRewrittenCount", 0),
                        corsBlockedStylesheetCount = obj.optInt("corsBlockedStylesheetCount", 0),
                        iframeCount = obj.optInt("iframeCount", 0),
                        detectedBlockSignals = blockSignals,
                        telemetryEntries = combinedTelemetry,
                    )
                }.getOrNull()
                onResult(parsed)
            }
        }.onFailure {
            onResult(null)
        }
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optString(i)
            if (!item.isNullOrBlank()) out.add(item)
        }
        return out
    }

    private fun parseTelemetryArray(arr: JSONArray?): List<DetectionLogEntry> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<DetectionLogEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val category = when (item.optString("category")) {
                "IFRAME_GUARD" -> DetectionCategory.IFRAME_GUARD
                "CSS_MEDIA" -> DetectionCategory.CSS_MEDIA
                "HEADER_REDIRECT" -> DetectionCategory.HEADER_REDIRECT
                "DOM_BLOCK_SIGNAL" -> DetectionCategory.DOM_BLOCK_SIGNAL
                "LOCATION" -> DetectionCategory.LOCATION
                else -> DetectionCategory.JS_API
            }
            val severity = when (item.optString("severity")) {
                "REWRITTEN" -> DetectionSeverity.REWRITTEN
                "WARNING" -> DetectionSeverity.WARNING
                "LEAK" -> DetectionSeverity.LEAK
                else -> DetectionSeverity.SPOOFED
            }
            val frame = item.optString("frame", "top").ifBlank { "top" }
            val target = item.optString("target", "probe")
            val observedValue = item.optString("value", "")
            val detail = item.optString("detail", "")
            val caller = LogRedactor.sanitizeCaller(item.optString("caller", ""))
            val hits = item.optInt("hits", 1).coerceAtLeast(1)
            val key = "${category.name}|$frame|$target|$observedValue|$caller"
            out.add(
                LogRedactor.sanitizeEntry(
                    DetectionLogEntry(
                        key = key,
                        category = category,
                        severity = severity,
                        frame = frame,
                        target = target,
                        observedValue = observedValue,
                        detail = detail,
                        caller = caller,
                        hitCount = hits,
                    )
                )
            )
        }
        return out
    }

    private fun emitNavigationRedirectTelemetry(
        request: WebResourceRequest,
        rawUrl: String,
        isPopup: Boolean,
    ) {
        if (!rawUrl.startsWith("http")) return
        val isRedirect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && request.isRedirect
        val frameTag = when {
            isPopup -> "popup"
            request.isForMainFrame -> "top"
            else -> "iframe"
        }
        val cleanUrl = LogRedactor.sanitizeUrl(rawUrl)
        val hasMobileHintUrl = MOBILE_URL_HINT_REGEX.containsMatchIn(rawUrl)
        if (!isRedirect && !hasMobileHintUrl && request.isForMainFrame) return
        val severity = when {
            hasMobileHintUrl -> DetectionSeverity.WARNING
            isRedirect -> DetectionSeverity.WARNING
            else -> DetectionSeverity.SPOOFED
        }
        val targetLabel = when {
            isRedirect -> "Navigation redirect"
            hasMobileHintUrl -> "Mobile URL pattern"
            else -> "Subframe navigation"
        }
        emitTelemetryEntry(
            category = DetectionCategory.HEADER_REDIRECT,
            severity = severity,
            frame = frameTag,
            target = targetLabel,
            observedValue = cleanUrl,
            detail = if (isRedirect) "HTTP server/JS redirect hop" else "",
        )
    }

    private fun emitRequestHeaderTelemetry(
        request: WebResourceRequest,
        isPopup: Boolean,
    ) {
        val rawUrl = request.url?.toString().orEmpty()
        if (!rawUrl.startsWith("http")) return
        val headers = request.requestHeaders ?: emptyMap()
        val secFetchDest = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value.orEmpty()
        val secFetchMode = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Mode", ignoreCase = true) }?.value.orEmpty()
        val secFetchSite = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Site", ignoreCase = true) }?.value.orEmpty()
        val isRealIframe = secFetchDest.equals("iframe", ignoreCase = true) ||
            secFetchDest.equals("frame", ignoreCase = true)
        val isDocOrFrame = request.isForMainFrame ||
            secFetchDest.equals("document", ignoreCase = true) ||
            isRealIframe
        val isCss = rawUrl.substringBefore('?').endsWith(".css", ignoreCase = true) ||
            secFetchDest.equals("style", ignoreCase = true)
        val isApiFetch = secFetchDest.equals("empty", ignoreCase = true)
        val isWorker = secFetchDest.equals("worker", ignoreCase = true) ||
            secFetchDest.equals("sharedworker", ignoreCase = true)
        val isScript = secFetchDest.equals("script", ignoreCase = true)
        val isAuthEndpoint = AUTH_PATH_HINT_REGEX.containsMatchIn(rawUrl)
        if (!isDocOrFrame && !isCss && !isAuthEndpoint && !isApiFetch && !isWorker && !isScript) return

        val sanitizedHeaders = LogRedactor.sanitizeHeaderMap(headers)
        val frameLabel = when {
            isPopup -> "popup"
            isRealIframe -> "iframe"
            isCss -> "stylesheet"
            request.isForMainFrame || secFetchDest.equals("document", ignoreCase = true) -> "top"
            isApiFetch -> "xhr"
            isWorker -> "worker"
            isScript -> "script"
            else -> "subresource"
        }
        val entries = mutableListOf<DetectionLogEntry>()

        if (isCss && !isDocOrFrame) {
            entries.add(
                LogRedactor.sanitizeEntry(
                    DetectionLogEntry(
                        key = "CSS_MEDIA|$frameLabel|external-css|${LogRedactor.sanitizeUrl(rawUrl)}",
                        category = DetectionCategory.CSS_MEDIA,
                        severity = DetectionSeverity.SPOOFED,
                        frame = frameLabel,
                        target = "Stylesheet request",
                        observedValue = LogRedactor.sanitizeUrl(rawUrl),
                        detail = "Checked by live CSS @media rewriter",
                    )
                )
            )
        } else {
            val xReqWith = sanitizedHeaders.entries.firstOrNull { it.key.equals("X-Requested-With", ignoreCase = true) }?.value
            if (!xReqWith.isNullOrBlank()) {
                entries.add(
                    LogRedactor.sanitizeEntry(
                        DetectionLogEntry(
                            key = "HEADER_REDIRECT|$frameLabel|X-Requested-With|$xReqWith",
                            category = DetectionCategory.HEADER_REDIRECT,
                            severity = DetectionSeverity.LEAK,
                            frame = frameLabel,
                            target = "Header X-Requested-With",
                            observedValue = xReqWith,
                            detail = "WebView package header leaked on request",
                        )
                    )
                )
            }
            val ua = sanitizedHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
            val uaLeaksMobile = !ua.isNullOrBlank() &&
                (ua.contains("Android", ignoreCase = true) || ua.contains("Mobile", ignoreCase = true))
            val shouldLogUa = !ua.isNullOrBlank() && (isDocOrFrame || isAuthEndpoint || isWorker || uaLeaksMobile)
            if (shouldLogUa) {
                entries.add(
                    LogRedactor.sanitizeEntry(
                        DetectionLogEntry(
                            key = "HEADER_REDIRECT|$frameLabel|User-Agent|$ua",
                            category = DetectionCategory.HEADER_REDIRECT,
                            severity = if (uaLeaksMobile) DetectionSeverity.LEAK else DetectionSeverity.SPOOFED,
                            frame = frameLabel,
                            target = "Header User-Agent",
                            observedValue = ua.orEmpty(),
                            detail = LogRedactor.sanitizeUrl(rawUrl),
                        )
                    )
                )
            }
            val chMobile = sanitizedHeaders.entries.firstOrNull { it.key.equals("Sec-CH-UA-Mobile", ignoreCase = true) }?.value
            val chPlatform = sanitizedHeaders.entries.firstOrNull { it.key.equals("Sec-CH-UA-Platform", ignoreCase = true) }?.value
            val leaksClientHints = chMobile?.contains("1") == true || chPlatform?.contains("Android", ignoreCase = true) == true
            if ((!chMobile.isNullOrBlank() || !chPlatform.isNullOrBlank()) &&
                (isDocOrFrame || isAuthEndpoint || isWorker || leaksClientHints)
            ) {
                val summary = "mobile=${chMobile ?: "?"} platform=${chPlatform ?: "?"}"
                entries.add(
                    LogRedactor.sanitizeEntry(
                        DetectionLogEntry(
                            key = "HEADER_REDIRECT|$frameLabel|Sec-CH-UA|$summary",
                            category = DetectionCategory.HEADER_REDIRECT,
                            severity = if (leaksClientHints) DetectionSeverity.LEAK else DetectionSeverity.SPOOFED,
                            frame = frameLabel,
                            target = "Client Hints headers",
                            observedValue = summary,
                            detail = LogRedactor.sanitizeUrl(rawUrl),
                        )
                    )
                )
            }
            if ((isDocOrFrame || isAuthEndpoint || isApiFetch) && (secFetchMode.isNotBlank() || secFetchSite.isNotBlank())) {
                val fetchSummary = "dest=${secFetchDest.ifBlank { "?" }} mode=${secFetchMode.ifBlank { "?" }} site=${secFetchSite.ifBlank { "?" }}"
                entries.add(
                    LogRedactor.sanitizeEntry(
                        DetectionLogEntry(
                            key = "HEADER_REDIRECT|$frameLabel|Sec-Fetch|$fetchSummary",
                            category = DetectionCategory.HEADER_REDIRECT,
                            severity = DetectionSeverity.SPOOFED,
                            frame = frameLabel,
                            target = "Sec-Fetch context",
                            observedValue = fetchSummary,
                            detail = LogRedactor.sanitizeUrl(rawUrl),
                        )
                    )
                )
            }
            if (isDocOrFrame || isAuthEndpoint) {
                val referer = sanitizedHeaders.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
                val origin = sanitizedHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
                if (!referer.isNullOrBlank() || !origin.isNullOrBlank()) {
                    val refSummary = buildString {
                        if (!origin.isNullOrBlank()) append("origin=").append(origin)
                        if (!referer.isNullOrBlank()) {
                            if (isNotEmpty()) append(" ")
                            append("referer=").append(referer)
                        }
                    }
                    entries.add(
                        LogRedactor.sanitizeEntry(
                            DetectionLogEntry(
                                key = "HEADER_REDIRECT|$frameLabel|OriginReferer|$refSummary",
                                category = DetectionCategory.HEADER_REDIRECT,
                                severity = DetectionSeverity.SPOOFED,
                                frame = frameLabel,
                                target = "Origin / Referer",
                                observedValue = refSummary,
                                detail = LogRedactor.sanitizeUrl(rawUrl),
                            )
                        )
                    )
                }
            }
            if (entries.isEmpty() && isDocOrFrame) {
                entries.add(
                    LogRedactor.sanitizeEntry(
                        DetectionLogEntry(
                            key = "HEADER_REDIRECT|$frameLabel|doc-request|${LogRedactor.sanitizeUrl(rawUrl)}",
                            category = DetectionCategory.HEADER_REDIRECT,
                            severity = DetectionSeverity.SPOOFED,
                            frame = frameLabel,
                            target = if (frameLabel == "iframe") "Embedded iframe document" else "Document request",
                            observedValue = LogRedactor.sanitizeUrl(rawUrl),
                            detail = "Desktop UA & Client Hints configured",
                        )
                    )
                )
            }
        }
        if (entries.isNotEmpty()) {
            callbacks.onDetectionLogs(entries)
        }
    }

    private fun emitTelemetryEntry(
        category: DetectionCategory,
        severity: DetectionSeverity,
        frame: String,
        target: String,
        observedValue: String,
        detail: String,
    ) {
        val entry = LogRedactor.sanitizeEntry(
            DetectionLogEntry(
                key = "${category.name}|$frame|$target|$observedValue",
                category = category,
                severity = severity,
                frame = frame,
                target = target,
                observedValue = observedValue,
                detail = detail,
            )
        )
        callbacks.onDetectionLogs(listOf(entry))
    }

    override fun dispatchVirtualPointer(xRatio: Float, yRatio: Float, action: VirtualPointerAction) {
        if (isDestroyed) return
        val safeX = xRatio.coerceIn(0f, 1f)
        val safeY = yRatio.coerceIn(0f, 1f)
        val mode = when (action) {
            VirtualPointerAction.MOVE -> "move"
            VirtualPointerAction.LEFT_CLICK -> "left"
            VirtualPointerAction.RIGHT_CLICK -> "right"
        }
        val js = """
            (function() {
              try {
                var vw = window.innerWidth || document.documentElement.clientWidth || 1;
                var vh = window.innerHeight || document.documentElement.clientHeight || 1;
                var cx = Math.round($safeX * vw);
                var cy = Math.round($safeY * vh);
                var el = document.elementFromPoint(cx, cy) || document.body || document.documentElement;
                if (!el) return;
                var last = window.__obLastHoverEl;
                var init = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, screenX: cx, screenY: cy, button: 0 };
                if (last && last !== el) {
                  try { last.dispatchEvent(new PointerEvent('pointerout', Object.assign({ pointerType: 'mouse' }, init))); } catch (_) {}
                  try { last.dispatchEvent(new MouseEvent('mouseout', init)); } catch (_) {}
                  try { last.dispatchEvent(new MouseEvent('mouseleave', Object.assign({}, init, { bubbles: false }))); } catch (_) {}
                }
                if (last !== el) {
                  window.__obLastHoverEl = el;
                  try { el.dispatchEvent(new PointerEvent('pointerover', Object.assign({ pointerType: 'mouse' }, init))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mouseover', init)); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mouseenter', Object.assign({}, init, { bubbles: false }))); } catch (_) {}
                }
                try { el.dispatchEvent(new PointerEvent('pointermove', Object.assign({ pointerType: 'mouse' }, init))); } catch (_) {}
                try { el.dispatchEvent(new MouseEvent('mousemove', init)); } catch (_) {}
                var mode = '$mode';
                if (mode === 'left') {
                  try { el.dispatchEvent(new PointerEvent('pointerdown', Object.assign({ pointerType: 'mouse', buttons: 1 }, init))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mousedown', Object.assign({ buttons: 1 }, init))); } catch (_) {}
                  if (typeof el.focus === 'function' && /INPUT|TEXTAREA|SELECT|BUTTON|A/.test(el.tagName || '')) {
                    try { el.focus({ preventScroll: true }); } catch (_) { try { el.focus(); } catch (_) {} }
                  }
                  try { el.dispatchEvent(new PointerEvent('pointerup', Object.assign({ pointerType: 'mouse', buttons: 0 }, init))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mouseup', Object.assign({ buttons: 0 }, init))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('click', init)); } catch (_) {}
                } else if (mode === 'right') {
                  var rInit = Object.assign({}, init, { button: 2, buttons: 2 });
                  try { el.dispatchEvent(new PointerEvent('pointerdown', Object.assign({ pointerType: 'mouse' }, rInit))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mousedown', rInit)); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('contextmenu', rInit)); } catch (_) {}
                  try { el.dispatchEvent(new PointerEvent('pointerup', Object.assign({ pointerType: 'mouse', buttons: 0 }, rInit))); } catch (_) {}
                  try { el.dispatchEvent(new MouseEvent('mouseup', Object.assign({ buttons: 0 }, rInit))); } catch (_) {}
                }
              } catch (_) {}
            })();
        """.trimIndent()
        runCatching { webView.evaluateJavascript(js, null) }
    }

    override fun scrollByVirtualDelta(deltaY: Float) {
        if (isDestroyed) return
        val dy = deltaY.toInt().coerceIn(-600, 600)
        if (dy == 0) return
        runCatching {
            webView.scrollBy(0, dy)
            webView.evaluateJavascript(
                "(function(){try{window.scrollBy(0,$dy);}catch(_){}})();",
                null,
            )
        }
    }

    override fun resetDesktopViewport() {
        if (isDestroyed) return
        val isDesktop = activeSiteMode == SiteMode.DESKTOP
        webView.settings.useWideViewPort = isDesktop
        webView.settings.loadWithOverviewMode = isDesktop
        if (isDesktop) {
            runCatching {
                webView.zoomOut()
                webView.setInitialScale(0)
                if (webView.url?.startsWith("http") == true) {
                    webView.evaluateJavascript(DesktopIdentityProvider.buildViewportNormalizationScript(), null)
                }
            }
        }
    }

    override fun getCompatibilityProfile(): ExtensionCompatibilityProfile {
        return ExtensionCompatibilityProfile(
            engineName = "Android System WebView (Chromium)",
            supportsFullChromeExtensions = false,
            supportsManifestV2 = false,
            supportsManifestV3 = false,
            supportsChromeWebStore = false,
            supportsBackgroundServiceWorkers = false,
            supportsScopedUserscripts = true,
            usesDocumentStartInjection = supportsDocumentStartScript,
            summaryNote = if (supportsDocumentStartScript) {
                "Scoped userscripts run via AndroidX WebKit DOCUMENT_START_SCRIPT with strict origin matching and no native Android bridge. Chrome Web Store extensions are not supported."
            } else {
                "Scoped userscripts run after page load with strict origin matching and no native Android bridge. Chrome Web Store extensions are not supported."
            },
        )
    }

    override fun applyUserscripts(scripts: List<ActiveUserscript>) {
        activeUserscripts = scripts
        // Remove previous document-start script handlers safely before attaching updated rules
        userscriptHandlers.forEach { handler ->
            runCatching { handler.remove() }
        }
        userscriptHandlers.clear()

        if (!supportsDocumentStartScript) return
        for (script in scripts) {
            if (script.allowedOriginRules.isEmpty()) continue
            runCatching {
                val handler = WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    script.wrappedCode,
                    script.allowedOriginRules,
                )
                userscriptHandlers.add(handler)
            }
        }
    }

    fun applyGeolocationOverride(overrideScript: String?) {
        activeGeolocationOverrideScript = overrideScript
        runCatching { geolocationScriptHandler?.remove() }
        geolocationScriptHandler = null
        if (isDestroyed) return

        if (overrideScript != null) {
            emitTelemetryEntry(
                category = DetectionCategory.LOCATION,
                severity = DetectionSeverity.SPOOFED,
                frame = "top",
                target = "Mock location state",
                observedValue = "enabled=true",
                detail = "Browser geolocation override active (coordinates redacted)",
            )
            if (supportsDocumentStartScript) {
                runCatching {
                    geolocationScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        webView,
                        overrideScript,
                        setOf("*"),
                    )
                }
            }
            if (webView.url?.startsWith("http") == true) {
                runCatching { webView.evaluateJavascript(overrideScript, null) }
            }
        } else {
            emitTelemetryEntry(
                category = DetectionCategory.LOCATION,
                severity = DetectionSeverity.SPOOFED,
                frame = "top",
                target = "Mock location state",
                observedValue = "enabled=false",
                detail = "Native browser geolocation active",
            )
            if (webView.url?.startsWith("http") == true) {
                runCatching {
                    webView.evaluateJavascript(GeolocationOverrideProvider.buildDisableScript(), null)
                }
            }
        }
    }

    override fun flushCookies() {
        if (!isIncognito) {
            WebStorageSessionManager.flushCookies()
        }
    }

    override fun clearCookiesOnly() {
        if (isIncognito) {
            incognitoProfile?.cookieManager?.removeAllCookies(null)
        } else {
            WebStorageSessionManager.clearAllCookies()
        }
    }

    override fun clearHistoryAndCache() {
        if (isDestroyed) return
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
        webView.clearMatches()
    }

    override fun clearBrowsingData() {
        clearHistoryAndCache()
        if (isIncognito) {
            incognitoProfile?.webStorage?.deleteAllData()
            incognitoProfile?.cookieManager?.removeAllCookies(null)
        } else {
            WebStorageSessionManager.clearAllWebStorage()
            WebStorageSessionManager.clearAllCookies()
        }
    }

    /**
     * Captures a lightweight low-memory RGB_565 thumbnail bitmap of the visible WebView viewport
     * for the in-memory tab switcher preview. Returns null if unlaid-out or destroyed.
     */
    fun captureThumbnail(targetWidthPx: Int = 360, targetHeightPx: Int = 460): Bitmap? {
        if (isDestroyed) return null
        val srcW = webView.width
        val srcH = webView.height
        if (srcW <= 0 || srcH <= 0 || webView.url.isNullOrBlank()) return null
        return runCatching {
            val scale = targetWidthPx.toFloat() / srcW.toFloat()
            val outH = (srcH * scale).toInt().coerceIn(120, targetHeightPx)
            val bitmap = Bitmap.createBitmap(targetWidthPx, outH, Bitmap.Config.RGB_565)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.scale(scale, scale)
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(canvas)
            bitmap
        }.getOrNull()
    }

    override fun setDarkModeEnabled(enabled: Boolean) {
        if (isDestroyed) return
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
            versionName = webViewPackageInfo?.versionName ?: activeProfile.chromiumFullVersion,
            desktopUserAgent = activeProfile.userAgent,
            supportsUserAgentMetadata = supportsUserAgentMetadata,
            supportsDocumentStartScript = supportsDocumentStartScript,
            supportsAlgorithmicDarkening = supportsAlgorithmicDarkening,
            supportsMultiWindowPopupRouting = true,
            supportsScopedUserscripts = true,
            supportsMultiProfile = supportsMultiProfile,
        )
    }

    override fun saveState(outState: Bundle) {
        if (!isDestroyed) {
            runCatching { webView.saveState(outState) }
        }
    }

    override fun restoreState(savedState: Bundle): Boolean {
        if (isDestroyed) return false
        return runCatching { webView.restoreState(savedState) != null }.getOrDefault(false)
    }

    override fun onPause() {
        if (!isIncognito) {
            WebStorageSessionManager.flushCookies()
        }
        if (!isDestroyed) {
            runCatching { webView.onPause() }
        }
    }

    override fun onResume() {
        if (!isDestroyed) {
            runCatching { webView.onResume() }
        }
    }

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        if (!isIncognito) {
            WebStorageSessionManager.flushCookies()
        }
        runCatching {
            desktopScriptHandler?.remove()
            desktopScriptHandler = null
            geolocationScriptHandler?.remove()
            geolocationScriptHandler = null
            userscriptHandlers.forEach { runCatching { it.remove() } }
            userscriptHandlers.clear()
            webView.stopLoading()
            webView.webViewClient = WebViewClient()
            webView.webChromeClient = null
            webView.setFindListener(null)
            webView.setDownloadListener(null)
            webView.setOnTouchListener(null)
            webView.removeAllViews()
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    private fun String.extractChromeVersion(): String? {
        return Regex("""Chrome/(\d+\.\d+\.\d+\.\d+)""").find(this)?.groupValues?.getOrNull(1)
    }

    companion object {
        const val INCOGNITO_PROFILE_NAME = "open_browser_incognito"

        private val MOBILE_URL_HINT_REGEX = Regex(
            """(?i)(?:^https?://(?:m|mobile|wap)\.|[?&/](?:mobile|is_mobile|device=mobile|view=mobile)\b|/mobile-blocked|/use-desktop|/desktop-only)"""
        )

        private val AUTH_PATH_HINT_REGEX = Regex(
            """(?i)/(?:login|signin|sign-in|auth|oauth|sso|session|dashboard)(?:[/?#]|$)"""
        )

        fun isMultiProfileSupported(): Boolean =
            runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }
                .getOrDefault(false)

        fun isMainFrameSslError(failingUrl: String, mainFrameUrl: String): Boolean {
            if (failingUrl.isBlank()) return true
            if (mainFrameUrl.isBlank()) return true
            val failingNorm = failingUrl.trim().trimEnd('/').lowercase()
            val mainNorm = mainFrameUrl.trim().trimEnd('/').lowercase()
            if (failingNorm == mainNorm) return true
            val failingHost = UrlResolver.extractHost(failingUrl)?.lowercase()
            val mainHost = UrlResolver.extractHost(mainFrameUrl)?.lowercase()
            return failingHost != null && mainHost != null && failingHost == mainHost &&
                failingNorm.substringBefore('?') == mainNorm.substringBefore('?')
        }

        fun describeSslError(primaryError: Int): String = when (primaryError) {
            SslError.SSL_UNTRUSTED ->
                "The certificate authority is not trusted (ERR_CERT_AUTHORITY_INVALID). " +
                    "If a public proxy relay is active, disconnect it and retry."
            SslError.SSL_EXPIRED ->
                "This site's security certificate has expired (ERR_CERT_DATE_INVALID). " +
                    "Check your device date and time."
            SslError.SSL_IDMISMATCH ->
                "The security certificate hostname does not match this website."
            SslError.SSL_NOTYETVALID ->
                "This site's security certificate is not valid yet (ERR_CERT_DATE_INVALID). " +
                    "Check your device date and time."
            SslError.SSL_DATE_INVALID ->
                "The certificate date is invalid (ERR_CERT_DATE_INVALID). " +
                    "Verify your device clock is set to the correct date and time."
            else ->
                "SSL certificate verification failed (code $primaryError). Open browser blocks untrusted connections."
        }

        fun clearIncognitoProfileData() {
            if (!isMultiProfileSupported()) return
            runCatching {
                val store = ProfileStore.getInstance()
                val profile = store.getProfile(INCOGNITO_PROFILE_NAME) ?: return@runCatching
                profile.cookieManager.removeAllCookies(null)
                profile.cookieManager.flush()
                profile.webStorage.deleteAllData()
                // Attempt to delete the profile outright once all incognito WebViews are gone
                runCatching { store.deleteProfile(INCOGNITO_PROFILE_NAME) }
            }
        }
    }
}
