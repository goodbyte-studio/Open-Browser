package com.example

import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.HOME_URL
import com.example.core.model.ProxyLatencyFilter
import com.example.core.model.ProxyRelayNode
import com.example.core.model.SearchEngine
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.db.BookmarkEntity
import com.example.data.db.HistoryEntity
import com.example.data.db.TopSiteRecord
import com.example.data.preferences.SitePreferencesSnapshot
import com.example.engine.DesktopIdentityProvider
import com.example.engine.LivePageDiagnostics
import com.example.engine.VirtualPointerAction
import com.example.engine.diagnostics.CssMediaRewriterScript
import com.example.engine.diagnostics.DetectionCategory
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.diagnostics.DetectionLogFilter
import com.example.engine.diagnostics.DetectionLogMerger
import com.example.engine.diagnostics.DetectionSeverity
import com.example.engine.diagnostics.LogRedactor
import com.example.engine.privacy.MobileSubdomainRewriter
import com.example.engine.privacy.SubdomainRewriteLoopGuard
import com.example.engine.privacy.TrackerBlockerEngine
import com.example.engine.privacy.TrackerCategory
import com.example.ui.browser.BrowserUiState
import com.example.ui.browser.BrowserViewModel
import com.example.ui.browser.OmniboxSuggestionEngine
import com.example.ui.browser.OmniboxSuggestionKind
import com.example.ui.browser.buildStartPageShortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserCoreLogicTest {

    @Test
    fun resolve_handlesUrlsDomainsLocalhostAndSearch() {
        assertEquals(HOME_URL, UrlResolver.resolve("   "))
        assertEquals("https://github.com", UrlResolver.resolve("github.com"))
        assertEquals("https://example.com/path", UrlResolver.resolve("https://example.com/path"))
        assertEquals("http://example.com", UrlResolver.resolve("http://example.com"))
        assertEquals("http://localhost:8080/app", UrlResolver.resolve("localhost:8080/app"))
        assertEquals("http://192.168.1.10", UrlResolver.resolve("192.168.1.10"))
        assertEquals(
            "https://duckduckgo.com/?q=desktop+browser+android",
            UrlResolver.resolve("desktop browser android"),
        )
    }

    @Test
    fun extractHost_normalizesWwwAndCase() {
        assertEquals("github.com", UrlResolver.extractHost("https://www.GitHub.com/features"))
        assertEquals("example.com", UrlResolver.extractHost("http://example.com"))
        assertNull(UrlResolver.extractHost(HOME_URL))
    }

    @Test
    fun sitePreferences_defaultsToDesktopAndHonorsHostOverride() {
        val prefs = SitePreferencesSnapshot(
            hostOverrides = mapOf("m.example.com" to SiteMode.MOBILE),
        )
        assertEquals(SiteMode.DESKTOP, prefs.defaultSiteMode)
        assertEquals(SearchEngine.DUCKDUCKGO, prefs.searchEngine)
        assertTrue(prefs.keepMeLoggedIn)
        assertEquals(SiteMode.DESKTOP, prefs.resolveModeForHost("github.com"))
        assertFalse(prefs.isHostOverridden("github.com"))
        assertEquals(SiteMode.MOBILE, prefs.resolveModeForHost("m.example.com"))
        assertTrue(prefs.isHostOverridden("m.example.com"))
    }

    @Test
    fun resolve_supportsAllFourSelectableSearchEngines() {
        val query = "open browser desktop"
        assertEquals(
            "https://duckduckgo.com/?q=open+browser+desktop",
            UrlResolver.resolve(query, SearchEngine.DUCKDUCKGO),
        )
        assertEquals(
            "https://www.google.com/search?q=open+browser+desktop",
            UrlResolver.resolve(query, SearchEngine.GOOGLE),
        )
        assertEquals(
            "https://www.bing.com/search?q=open+browser+desktop",
            UrlResolver.resolve(query, SearchEngine.BING),
        )
        assertEquals(
            "https://search.brave.com/search?q=open+browser+desktop",
            UrlResolver.resolve(query, SearchEngine.BRAVE),
        )
        assertEquals(4, SearchEngine.entries.size)
        assertTrue(SearchEngine.entries.all { it.searchUrlPrefix.startsWith("https://") })
    }

    @Test
    fun desktopIdentity_matchesWebViewMajorVersionAndDisablesMobileFlag() {
        val profile = DesktopIdentityProvider.buildDesktopProfile("138.0.7204.46")
        assertEquals("138", profile.chromiumMajor)
        assertTrue(profile.userAgent.contains("Windows NT 10.0; Win64; x64"))
        assertTrue(profile.userAgent.contains("Chrome/138.0.0.0"))
        assertFalse(profile.userAgent.contains("Mobile"))
        val metadata = requireNotNull(profile.userAgentMetadata)
        assertFalse(metadata.isMobile)
        assertEquals("Windows", metadata.platform)
        assertTrue(profile.documentStartScript.contains("mobile: false"))
        assertTrue(profile.documentStartScript.contains("Win32"))
        assertTrue(profile.documentStartScript.contains("maxTouchPoints"))
        assertTrue(profile.documentStartScript.contains("matchMedia"))
        assertTrue(profile.documentStartScript.contains("WebGLRenderingContext"))
        assertTrue(profile.documentStartScript.contains("plugins"))
        assertTrue(profile.documentStartScript.contains("1920"))
        assertTrue(profile.documentStartScript.contains("effectiveType"))
        assertTrue(profile.documentStartScript.contains("width=1280"))
        assertTrue(profile.documentStartScript.contains("innerWidth"))
        assertTrue(profile.documentStartScript.contains("visualViewport"))
        assertTrue(profile.documentStartScript.contains("PointerEvent"))
        assertTrue(profile.documentStartScript.contains("pointerType"))
        assertTrue(profile.documentStartScript.contains("getBattery"))
        assertTrue(profile.documentStartScript.contains("speechSynthesis"))
        assertTrue(profile.documentStartScript.contains("MutationObserver"))
        assertTrue(profile.documentStartScript.contains("ondevicemotion"))
        assertTrue(profile.documentStartScript.contains("ontouchstart"))
        assertTrue(profile.documentStartScript.contains("Window.prototype"))
        assertTrue(profile.documentStartScript.contains("TouchEvent"))
        assertTrue(profile.documentStartScript.contains("Document.prototype"))
        assertTrue(profile.documentStartScript.contains("Element.prototype"))
        assertTrue(profile.documentStartScript.contains("clientWidth"))
        assertTrue(profile.documentStartScript.contains("PluginArray"))
        assertTrue(profile.documentStartScript.contains("MediaQueryList"))
        assertTrue(profile.documentStartScript.contains("nativeFnMap"))
        assertTrue(profile.documentStartScript.contains("NavigatorUAData.prototype"))
        assertTrue(profile.documentStartScript.contains("window.chrome"))
        assertTrue(profile.documentStartScript.contains("delete connProto.type"))
        assertFalse(profile.documentStartScript.contains("defineGetter(connProto, 'type', 'wifi')"))
        assertTrue(profile.documentStartScript.contains("firesTouchEvents"))
        assertTrue(profile.documentStartScript.contains("blockedTouchEv"))
        assertTrue(profile.documentStartScript.contains("PatchedWorker"))
        assertTrue(profile.documentStartScript.contains("isTopFrame"))
        assertTrue(DesktopIdentityProvider.buildViewportNormalizationScript().contains("width=1280"))
        val diagScript = DesktopIdentityProvider.buildLiveDiagnosticsScript()
        assertTrue(diagScript.contains("hasOntouchstart"))
        assertTrue(diagScript.contains("clientWidth"))
        assertTrue(diagScript.contains("hasVercelLive"))
        assertTrue(diagScript.contains("hasWindowChrome"))
        assertTrue(diagScript.contains("connectionType"))
        assertTrue(diagScript.contains("nativeToStringOk"))
        assertTrue(diagScript.contains("cssPointerCoarse"))
    }

    @Test
    fun extractOrigin_andNormalizeBookmarkUrl_handleTrailingSlashesAndPorts() {
        assertEquals("https://github.com", UrlResolver.extractOrigin("https://github.com/login?next=/"))
        assertEquals("http://localhost:3000", UrlResolver.extractOrigin("http://localhost:3000/dashboard"))
        assertEquals(
            "https://github.com/openai",
            UrlResolver.normalizeBookmarkUrl("https://GITHUB.com/openai/"),
        )
        assertEquals(
            "https://example.com",
            UrlResolver.normalizeBookmarkUrl("example.com/"),
        )
    }

    @Test
    fun shouldRecordVisit_excludesErrorPagesAndNonHttpUrls() {
        assertTrue(BrowserViewModel.shouldRecordVisit("https://example.com", SecurityState.SECURE))
        assertTrue(BrowserViewModel.shouldRecordVisit("http://example.com", SecurityState.INSECURE))
        assertFalse(BrowserViewModel.shouldRecordVisit("https://example.com", SecurityState.ERROR))
        assertFalse(BrowserViewModel.shouldRecordVisit(HOME_URL, SecurityState.HOME))
        assertFalse(BrowserViewModel.shouldRecordVisit("about:blank", SecurityState.SECURE))
    }

    @Test
    fun buildStartPageShortcuts_deduplicatesByDomainAndCapsAtMaxItems() {
        val pinned = listOf(
            BookmarkEntity(
                id = 1,
                title = "GitHub",
                url = "https://www.github.com/features",
                isPinned = true,
            ),
            BookmarkEntity(
                id = 2,
                title = "MDN",
                url = "https://developer.mozilla.org",
                isPinned = true,
            ),
        )
        val topSites = listOf(
            TopSiteRecord(
                domain = "github.com",
                url = "https://github.com",
                title = "GitHub Duplicate",
                favicon = null,
                visitCount = 12,
                lastVisitedAt = 500L,
            ),
            TopSiteRecord(
                domain = "wikipedia.org",
                url = "https://en.wikipedia.org",
                title = "Wikipedia",
                favicon = null,
                visitCount = 8,
                lastVisitedAt = 400L,
            ),
            TopSiteRecord(
                domain = "example.com",
                url = "https://example.com",
                title = "",
                favicon = null,
                visitCount = 3,
                lastVisitedAt = 300L,
            ),
        )

        val shortcuts = buildStartPageShortcuts(pinned, topSites, maxItems = 4)
        assertEquals(4, shortcuts.size)
        assertEquals(listOf("GitHub", "MDN", "Wikipedia", "example.com"), shortcuts.map { it.title })
        assertTrue(shortcuts[0].isPinned)
        assertTrue(shortcuts[1].isPinned)
        assertFalse(shortcuts[2].isPinned)
        assertFalse(shortcuts[3].isPinned)
    }

    @Test
    fun shouldRecordVisit_excludesIncognitoTabs() {
        assertFalse(
            BrowserViewModel.shouldRecordVisit(
                url = "https://example.com",
                securityState = SecurityState.SECURE,
                isIncognito = true,
            )
        )
        assertTrue(
            BrowserViewModel.shouldRecordVisit(
                url = "https://example.com",
                securityState = SecurityState.SECURE,
                isIncognito = false,
            )
        )
    }

    @Test
    fun omniboxSuggestions_directUrlAndSearchFallback() {
        val suggestions = OmniboxSuggestionEngine.buildSuggestions(
            rawQuery = "example.com",
            searchEngine = SearchEngine.GOOGLE,
            bookmarks = emptyList(),
            history = emptyList(),
        )
        assertEquals(2, suggestions.size)
        assertEquals(OmniboxSuggestionKind.DIRECT_URL, suggestions[0].kind)
        assertEquals("https://example.com", suggestions[0].targetUrl)
        assertEquals(OmniboxSuggestionKind.SEARCH_QUERY, suggestions[1].kind)
        assertEquals("https://www.google.com/search?q=example.com", suggestions[1].targetUrl)

        val searchOnly = OmniboxSuggestionEngine.buildSuggestions(
            rawQuery = "kotlin coroutines",
            searchEngine = SearchEngine.BRAVE,
            bookmarks = emptyList(),
            history = emptyList(),
        )
        assertEquals(1, searchOnly.size)
        assertEquals(OmniboxSuggestionKind.SEARCH_QUERY, searchOnly[0].kind)
        assertEquals("https://search.brave.com/search?q=kotlin+coroutines", searchOnly[0].targetUrl)
    }

    @Test
    fun omniboxSuggestions_prioritizesBookmarksOverHistoryAndDeduplicates() {
        val bookmarks = listOf(
            BookmarkEntity(id = 1, title = "GitHub Home", url = "https://github.com/", isPinned = true, visitCount = 5),
        )
        val history = listOf(
            HistoryEntity(id = 10, url = "https://github.com", title = "GitHub Duplicate", domain = "github.com", visitedAt = 900L),
            HistoryEntity(id = 11, url = "https://github.com/explore", title = "GitHub Explore", domain = "github.com", visitedAt = 800L),
            HistoryEntity(id = 12, url = HOME_URL, title = "Home", domain = "", visitedAt = 950L),
        )

        val suggestions = OmniboxSuggestionEngine.buildSuggestions(
            rawQuery = "github",
            searchEngine = SearchEngine.DUCKDUCKGO,
            bookmarks = bookmarks,
            history = history,
        )
        assertEquals(OmniboxSuggestionKind.SEARCH_QUERY, suggestions[0].kind)
        assertEquals(OmniboxSuggestionKind.BOOKMARK, suggestions[1].kind)
        assertEquals("GitHub Home", suggestions[1].title)
        assertEquals(OmniboxSuggestionKind.HISTORY, suggestions[2].kind)
        assertEquals("GitHub Explore", suggestions[2].title)
        assertEquals(3, suggestions.size)
    }

    @Test
    fun omniboxSuggestions_emptyQueryOrdersPinnedBookmarksThenHistory() {
        val bookmarks = listOf(
            BookmarkEntity(id = 1, title = "Unpinned High", url = "https://high.example", isPinned = false, visitCount = 50),
            BookmarkEntity(id = 2, title = "Pinned Low", url = "https://pinned.example", isPinned = true, visitCount = 1),
        )
        val history = listOf(
            HistoryEntity(id = 20, url = "https://pinned.example/", title = "Pinned History Dup", domain = "pinned.example", visitedAt = 500L),
            HistoryEntity(id = 21, url = "https://recent.example", title = "Recent Site", domain = "recent.example", visitedAt = 400L),
        )

        val suggestions = OmniboxSuggestionEngine.buildSuggestions(
            rawQuery = "   ",
            searchEngine = SearchEngine.DUCKDUCKGO,
            bookmarks = bookmarks,
            history = history,
        )
        assertEquals(
            listOf("Pinned Low", "Unpinned High", "Recent Site"),
            suggestions.map { it.title },
        )
    }

    @Test
    fun trackerBlockerEngine_blocksThirdPartyTrackersAndPreservesFirstPartyAuthAndCaptcha() {
        val fpMatch = TrackerBlockerEngine.classifyRequest(
            requestUrl = "https://cdn.fpjs.io/v4/loader.js",
            mainFrameUrl = "https://portal.example.com/login",
        )
        assertEquals(TrackerCategory.FINGERPRINTING, fpMatch?.category)

        val branchMatch = TrackerBlockerEngine.classifyRequest(
            requestUrl = "https://api2.branch.io/v1/open",
            mainFrameUrl = "https://portal.example.com/login",
        )
        assertEquals(TrackerCategory.MOBILE_ATTRIBUTION, branchMatch?.category)

        val gaMatch = TrackerBlockerEngine.classifyRequest(
            requestUrl = "https://www.google-analytics.com/g/collect?v=2",
            mainFrameUrl = "https://portal.example.com/login",
        )
        assertEquals(TrackerCategory.ANALYTICS, gaMatch?.category)

        val cdnPathMatch = TrackerBlockerEngine.classifyRequest(
            requestUrl = "https://cdn.jsdelivr.net/npm/@fingerprintjs/fingerprintjs@4/dist/fp.min.js",
            mainFrameUrl = "https://portal.example.com/login",
        )
        assertEquals(TrackerCategory.FINGERPRINTING, cdnPathMatch?.category)

        // Never block main-frame navigations
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://portal.example.com/login",
                mainFrameUrl = "https://portal.example.com/login",
                isForMainFrame = true,
            )
        )

        // Never block first-party or same-site subdomains
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://static.example.com/js/fingerprintjs-polyfill.js",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )

        // Never block CAPTCHA or SSO login widgets
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://challenges.cloudflare.com/turnstile/v0/api.js",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://accounts.google.com/gsi/client",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://www.recaptcha.net/recaptcha/api.js",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        // Never block Vercel debugger, GitHub OAuth, Google gstatic, or APM error reporters
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://vercel.live/_next-live/feedback/feedback.js",
                mainFrameUrl = "https://my-app.vercel.app/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://my-app.vercel.app/api/auth/session",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://github.com/login/oauth/authorize",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://www.gstatic.com/recaptcha/releases/v1/recaptcha.js",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
        assertNull(
            TrackerBlockerEngine.classifyRequest(
                requestUrl = "https://o123.ingest.sentry.io/api/1/envelope/",
                mainFrameUrl = "https://portal.example.com/login",
            )
        )
    }

    @Test
    fun mobileSubdomainRewriter_rewritesMobileHostsAndBreaksRedirectLoops() {
        val mRewrite = MobileSubdomainRewriter.rewriteIfMobile("https://m.example.com/login?next=%2Fapp#top")
        assertEquals("https://example.com/login?next=%2Fapp#top", mRewrite?.rewrittenUrl)
        assertEquals("m.example.com", mRewrite?.originalHost)
        assertEquals("example.com", mRewrite?.desktopHost)

        val wikiRewrite = MobileSubdomainRewriter.rewriteIfMobile("https://en.m.wikipedia.org/wiki/Desktop_environment")
        assertEquals("https://en.wikipedia.org/wiki/Desktop_environment", wikiRewrite?.rewrittenUrl)

        val mobileSubRewrite = MobileSubdomainRewriter.rewriteIfMobile("https://mobile.bank.example.com/signin")
        assertEquals("https://bank.example.com/signin", mobileSubRewrite?.rewrittenUrl)

        // Guard short root domains, 2-part public suffixes, and OAuth/SAML endpoints
        assertNull(MobileSubdomainRewriter.rewriteIfMobile("https://m.com/home"))
        assertNull(MobileSubdomainRewriter.rewriteIfMobile("https://m.co.uk/home"))
        assertNull(MobileSubdomainRewriter.rewriteIfMobile("https://example.com/login"))
        assertNull(MobileSubdomainRewriter.rewriteIfMobile("https://m.example.com/oauth/authorize?client_id=1"))
        assertNull(MobileSubdomainRewriter.rewriteIfMobile("https://m.example.com/login?redirect_uri=https://app.example.com"))

        // Redirect-loop guard bypasses after immediate bounce back within 15s and recovers after 60s
        var nowMs = 1_000L
        val guard = SubdomainRewriteLoopGuard(timeProviderMs = { nowMs })
        assertEquals("https://example.com/login", guard.tryRewrite("https://m.example.com/login")?.rewrittenUrl)
        nowMs += 2_000L
        assertNull(guard.tryRewrite("https://m.example.com/login"))
        nowMs += 30_000L
        assertNull(guard.tryRewrite("https://m.example.com/login"))
        nowMs += 35_000L
        assertEquals("https://example.com/login", guard.tryRewrite("https://m.example.com/login")?.rewrittenUrl)
    }

    @Test
    fun desktopShell_defaultsAndVirtualPointerActions() {
        val prefs = SitePreferencesSnapshot()
        assertTrue(prefs.desktopShellEnabled)

        val state = BrowserUiState()
        assertTrue(state.isDesktopShellEnabled)
        assertTrue(state.isDesktopWindowMaximized)
        assertFalse(state.isDesktopWindowMinimized)
        assertFalse(state.isStartLauncherOpen)
        assertFalse(state.isVirtualTrackpadVisible)
        assertFalse(state.desktopTrackpadOnLeft)

        val actions = VirtualPointerAction.entries.map { it.name }.toSet()
        assertEquals(setOf("MOVE", "LEFT_CLICK", "RIGHT_CLICK"), actions)
    }

    @Test
    fun desktopIdentity_includesIframeGuardsCssRewriterAndTelemetry() {
        val profile = DesktopIdentityProvider.buildDesktopProfile("138.0.7204.46")
        assertTrue(profile.documentStartScript.contains("patchWindow"))
        assertTrue(profile.documentStartScript.contains("HTMLIFrameElement"))
        assertTrue(profile.documentStartScript.contains("contentWindow"))
        assertTrue(profile.documentStartScript.contains("contentDocument"))
        assertTrue(profile.documentStartScript.contains("OffscreenCanvas"))
        assertTrue(profile.documentStartScript.contains("serviceWorker.register"))
        assertTrue(profile.documentStartScript.contains("__obDumpTelemetry"))
        assertTrue(profile.documentStartScript.contains("__obRewriteCssMedia"))

        val cssScript = CssMediaRewriterScript.buildCssRewriterScript()
        assertTrue(cssScript.contains("pointer"))
        assertTrue(cssScript.contains("coarse"))
        assertTrue(cssScript.contains("(max-width: 0px)"))
        assertTrue(cssScript.contains("(min-width: 1px)"))
        assertTrue(cssScript.contains("MutationObserver"))
        assertTrue(cssScript.contains("CORS stylesheet"))

        val diagScript = DesktopIdentityProvider.buildLiveDiagnosticsScript()
        assertTrue(diagScript.contains("cssRulesRewrittenCount"))
        assertTrue(diagScript.contains("corsBlockedStylesheetCount"))
        assertTrue(diagScript.contains("iframeCount"))
        assertTrue(diagScript.contains("detectedBlockSignals"))
        assertTrue(diagScript.contains("telemetry"))
    }

    @Test
    fun logRedactor_sanitizesUrlsHeadersJwtAndFormattedReports() {
        val dirtyUrl = "https://auth.example.com/callback?code=oauth_secret_123&state=xyz99&view=dashboard&token=abc12345#access_token=frag999"
        val cleanUrl = LogRedactor.sanitizeUrl(dirtyUrl)
        assertFalse(cleanUrl.contains("oauth_secret_123"))
        assertFalse(cleanUrl.contains("xyz99"))
        assertFalse(cleanUrl.contains("abc12345"))
        assertFalse(cleanUrl.contains("frag999"))
        assertTrue(cleanUrl.contains("view=dashboard"))
        assertTrue(cleanUrl.contains("code=[REDACTED]"))
        assertTrue(cleanUrl.contains("#[REDACTED_FRAGMENT]"))

        val sanitizedHeaders = LogRedactor.sanitizeHeaderMap(
            mapOf(
                "Cookie" to "session=secretcookie999",
                "Authorization" to "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig12345",
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                "Sec-CH-UA-Mobile" to "?0",
            )
        )
        assertEquals("[REDACTED]", sanitizedHeaders["Cookie"])
        assertEquals("[REDACTED]", sanitizedHeaders["Authorization"])
        assertEquals("?0", sanitizedHeaders["Sec-CH-UA-Mobile"])

        val freeText = LogRedactor.redactFreeText("Bearer super_secret_token_99 and jwt eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig12345")
        assertFalse(freeText.contains("super_secret_token_99"))
        assertFalse(freeText.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(freeText.contains("Bearer [REDACTED]"))
        assertTrue(freeText.contains("[REDACTED_JWT]"))

        val report = LogRedactor.buildFormattedReport(
            currentUrl = dirtyUrl,
            isDesktopModeActive = true,
            isDesktopShellEnabled = true,
            rewrittenFromMobileHost = null,
            engineInfo = EngineInfoSnapshot(versionName = "138.0.0.0"),
            diagnostics = LivePageDiagnostics(
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                platform = "Win32",
                maxTouchPoints = 0,
                hasOntouchstart = false,
                hasTouchEvent = false,
                innerWidth = 1280,
                innerHeight = 800,
                clientWidth = 1280,
                pointerFine = true,
                hoverHover = true,
                uaMobile = false,
                viewport = "width=1280",
                hasVercelLive = false,
                cssRulesRewrittenCount = 4,
                iframeCount = 2,
                detectedBlockSignals = listOf("[iframe#0] Mobile not allowed"),
            ),
            entries = listOf(
                DetectionLogEntry(
                    key = "k1",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.SPOOFED,
                    frame = "iframe:dash",
                    target = "navigator.platform",
                    observedValue = "Win32",
                    hitCount = 3,
                )
            ),
            blockedTrackers = emptyList(),
            consoleLogs = emptyList(),
        )
        assertFalse(report.contains("oauth_secret_123"))
        assertTrue(report.contains("cssRulesRewritten=4"))
        assertTrue(report.contains("iframes=2"))
        assertTrue(report.contains("navigator.platform = Win32 (x3)"))
    }

    @Test
    fun detectionLogMerger_deduplicatesEscalatesAndCapsEntries() {
        val initial = listOf(
            DetectionLogEntry(
                key = "k_ua",
                category = DetectionCategory.JS_API,
                severity = DetectionSeverity.SPOOFED,
                frame = "top",
                target = "userAgent",
                observedValue = "Chrome",
                hitCount = 1,
                timestampMs = 100L,
            )
        )
        val merged = DetectionLogMerger.merge(
            existing = initial,
            incoming = listOf(
                DetectionLogEntry(
                    key = "k_ua",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.LEAK,
                    frame = "top",
                    target = "userAgent",
                    observedValue = "Chrome",
                    detail = "escalated",
                    hitCount = 2,
                    timestampMs = 200L,
                )
            ),
        )
        assertEquals(1, merged.size)
        assertEquals(3, merged.first().hitCount)
        assertEquals(DetectionSeverity.LEAK, merged.first().severity)
        assertEquals(200L, merged.first().timestampMs)

        val overflow = (1..300).map { i ->
            DetectionLogEntry(
                key = "k_$i",
                category = DetectionCategory.JS_API,
                severity = DetectionSeverity.SPOOFED,
                frame = "top",
                target = "t_$i",
                observedValue = "v",
            )
        }
        val capped = DetectionLogMerger.merge(emptyList(), overflow, maxEntries = 250)
        assertEquals(250, capped.size)
        assertEquals("k_51", capped.first().key)
        assertEquals("k_300", capped.last().key)
    }

    @Test
    fun desktopIdentity_clampsHeightCapturesCallerAndDrainsTelemetry() {
        val profile = DesktopIdentityProvider.buildDesktopProfile("138.0.7204.46")
        assertTrue(profile.documentStartScript.contains("clampDesktopHeight"))
        assertTrue(profile.documentStartScript.contains("captureCaller"))
        assertTrue(profile.documentStartScript.contains("__obGetRawViewport"))
        assertTrue(profile.documentStartScript.contains("st.list.length = 0"))
        assertTrue(profile.documentStartScript.contains("documentElement.clientHeight"))
        assertTrue(profile.documentStartScript.contains("window.innerHeight"))

        val diagScript = DesktopIdentityProvider.buildLiveDiagnosticsScript()
        assertTrue(diagScript.contains("clientHeight"))
        assertTrue(diagScript.contains("rawInnerWidth"))
        assertTrue(diagScript.contains("rawInnerHeight"))
        assertTrue(diagScript.contains("outerWidth"))
        assertTrue(diagScript.contains("outerHeight"))
        assertTrue(diagScript.contains("screenWidth"))
        assertTrue(diagScript.contains("screenHeight"))
        assertTrue(diagScript.contains("screenOrientation"))
    }

    @Test
    fun logRedactor_sanitizesCallerAndIncludesViewportAndCallerInReport() {
        assertEquals("inline:3470", LogRedactor.sanitizeCaller("inline:3470"))
        assertEquals("app.js:128", LogRedactor.sanitizeCaller("app.js?token=secret123#frag:128"))
        val sanitizedUrlCaller = LogRedactor.sanitizeCaller("https://example.com/static/app.js?auth=secret99#top:42")
        assertFalse(sanitizedUrlCaller.contains("secret99"))
        assertFalse(sanitizedUrlCaller.contains("#top"))

        val report = LogRedactor.buildFormattedReport(
            currentUrl = "https://portal.example.com/dashboard",
            isDesktopModeActive = true,
            isDesktopShellEnabled = false,
            rewrittenFromMobileHost = null,
            engineInfo = EngineInfoSnapshot(versionName = "159.0.0.0"),
            diagnostics = LivePageDiagnostics(
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                platform = "Win32",
                maxTouchPoints = 0,
                hasOntouchstart = false,
                hasTouchEvent = false,
                innerWidth = 1280,
                innerHeight = 800,
                clientWidth = 1280,
                clientHeight = 800,
                rawInnerWidth = 1280,
                rawInnerHeight = 2482,
                outerWidth = 1280,
                outerHeight = 1080,
                screenWidth = 1920,
                screenHeight = 1080,
                screenOrientation = "landscape-primary",
                pointerFine = true,
                hoverHover = true,
                uaMobile = false,
                viewport = "width=1280",
                hasVercelLive = false,
            ),
            entries = listOf(
                DetectionLogEntry(
                    key = "k_caller",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.SPOOFED,
                    frame = "top",
                    target = "window.innerHeight",
                    observedValue = "800",
                    caller = "inline:3470",
                    hitCount = 1,
                )
            ),
            blockedTrackers = emptyList(),
            consoleLogs = emptyList(),
        )
        assertTrue(report.contains("viewport=1280x800"))
        assertTrue(report.contains("raw=1280x2482 clamped"))
        assertTrue(report.contains("client=1280x800"))
        assertTrue(report.contains("outer=1280x1080"))
        assertTrue(report.contains("screen=1920x1080"))
        assertTrue(report.contains("orientation=landscape-primary"))
        assertTrue(report.contains("[at inline:3470]"))
    }

    @Test
    fun detectionLogMerger_preservesAndFillsCaller() {
        val existingWithCaller = listOf(
            DetectionLogEntry(
                key = "k1",
                category = DetectionCategory.JS_API,
                severity = DetectionSeverity.SPOOFED,
                frame = "top",
                target = "navigator.platform",
                observedValue = "Win32",
                caller = "app.js:91",
                hitCount = 1,
            )
        )
        val mergedKeep = DetectionLogMerger.merge(
            existing = existingWithCaller,
            incoming = listOf(
                DetectionLogEntry(
                    key = "k1",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.SPOOFED,
                    frame = "top",
                    target = "navigator.platform",
                    observedValue = "Win32",
                    caller = "",
                    hitCount = 1,
                )
            ),
        )
        assertEquals("app.js:91", mergedKeep.first().caller)

        val mergedFill = DetectionLogMerger.merge(
            existing = listOf(
                DetectionLogEntry(
                    key = "k2",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.SPOOFED,
                    frame = "top",
                    target = "window.innerHeight",
                    observedValue = "800",
                    caller = "",
                    hitCount = 1,
                )
            ),
            incoming = listOf(
                DetectionLogEntry(
                    key = "k2",
                    category = DetectionCategory.JS_API,
                    severity = DetectionSeverity.SPOOFED,
                    frame = "top",
                    target = "window.innerHeight",
                    observedValue = "800",
                    caller = "inline:3470",
                    hitCount = 1,
                )
            ),
        )
        assertEquals("inline:3470", mergedFill.first().caller)
    }

    @Test
    fun expandedTelemetry_includesNewJsApisFetchXhrCapAndProbeMetadata() {
        assertEquals(350, DetectionLogMerger.MAX_ENTRIES_PER_TAB)

        val profile = DesktopIdentityProvider.buildDesktopProfile("159.0.0.0")
        assertTrue(profile.documentStartScript.contains("navigator.language"))
        assertTrue(profile.documentStartScript.contains("navigator.languages"))
        assertTrue(profile.documentStartScript.contains("document.hasFocus"))
        assertTrue(profile.documentStartScript.contains("permissions.query"))
        assertTrue(profile.documentStartScript.contains("userAgentData.toJSON"))
        assertTrue(profile.documentStartScript.contains("navigator.vibrate"))
        assertTrue(profile.documentStartScript.contains("sanitizeNetUrl"))
        assertTrue(profile.documentStartScript.contains("wrappedFetch"))
        assertTrue(profile.documentStartScript.contains("__obXhrHooked"))
        assertTrue(profile.documentStartScript.contains("store.list.length < 320"))

        val diagScript = DesktopIdentityProvider.buildLiveDiagnosticsScript()
        assertTrue(diagScript.contains("colorDepth"))
        assertTrue(diagScript.contains("languages"))
        assertTrue(diagScript.contains("networkErrorCount"))
        assertTrue(diagScript.contains("telItems.slice(0, 320)"))

        val report = LogRedactor.buildFormattedReport(
            currentUrl = "https://portal.example.com/attendance/",
            isDesktopModeActive = true,
            isDesktopShellEnabled = false,
            rewrittenFromMobileHost = null,
            engineInfo = EngineInfoSnapshot(versionName = "159.0.0.0"),
            diagnostics = LivePageDiagnostics(
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                platform = "Win32",
                maxTouchPoints = 0,
                hasOntouchstart = false,
                hasTouchEvent = false,
                innerWidth = 1280,
                innerHeight = 800,
                clientWidth = 1280,
                clientHeight = 800,
                outerWidth = 1920,
                outerHeight = 1080,
                screenWidth = 1920,
                screenHeight = 1080,
                screenOrientation = "landscape-primary",
                colorDepth = 24,
                languages = "en-US,en",
                networkErrorCount = 2,
                pointerFine = true,
                hoverHover = true,
                uaMobile = false,
                viewport = "width=1280",
                hasVercelLive = false,
            ),
            entries = emptyList(),
            blockedTrackers = emptyList(),
            consoleLogs = emptyList(),
        )
        assertTrue(report.contains("colorDepth=24"))
        assertTrue(report.contains("languages=en-US,en"))
        assertTrue(report.contains("networkErrors=2"))
    }

    @Test
    fun locationTelemetry_categoryFilterCoordinateRedactionAndInstrumentation() {
        assertTrue(DetectionCategory.entries.contains(DetectionCategory.LOCATION))
        assertTrue(DetectionLogFilter.entries.contains(DetectionLogFilter.LOCATION))

        val rawEntry = DetectionLogEntry(
            key = "loc_1",
            category = DetectionCategory.LOCATION,
            severity = DetectionSeverity.SPOOFED,
            frame = "top",
            target = "geolocation.getCurrentPosition",
            observedValue = "lat=17.385044 lng=78.486671",
            detail = "coords 17.3850, 78.4867 accuracy=15m",
            caller = "app.js?token=secret#top:88",
        )
        val cleanEntry = LogRedactor.sanitizeEntry(rawEntry)
        assertFalse(cleanEntry.observedValue.contains("17.385044"))
        assertFalse(cleanEntry.observedValue.contains("78.486671"))
        assertFalse(cleanEntry.detail.contains("17.3850"))
        assertFalse(cleanEntry.detail.contains("78.4867"))
        assertTrue(cleanEntry.detail.contains("accuracy=15m"))
        assertEquals("app.js:88", cleanEntry.caller)

        val preset = com.example.core.model.LocationPreset(
            id = "p1",
            name = "Test",
            latitude = 17.385,
            longitude = 78.486,
            accuracyMeters = 20f,
        )
        val geoScript = com.example.engine.geolocation.GeolocationOverrideProvider.buildOverrideScript(preset)!!
        assertTrue(geoScript.contains("pushGeoTel"))
        assertTrue(geoScript.contains("captureGeoCaller"))
        assertTrue(geoScript.contains("permissions.query(geolocation)"))
        assertTrue(geoScript.contains("geolocation.getCurrentPosition"))
        assertTrue(geoScript.contains("geolocation.watchPosition"))
        assertTrue(geoScript.contains("geolocation.clearWatch"))

        val disableScript = com.example.engine.geolocation.GeolocationOverrideProvider.buildDisableScript()
        assertTrue(disableScript.contains("enabled=false"))

        val diagScript = DesktopIdentityProvider.buildLiveDiagnosticsScript()
        assertTrue(diagScript.contains("__obGeoFallbackTel"))
        assertTrue(diagScript.contains("mockLocationActive"))

        val report = LogRedactor.buildFormattedReport(
            currentUrl = "https://portal.example.com/attendance/",
            isDesktopModeActive = true,
            isDesktopShellEnabled = false,
            rewrittenFromMobileHost = null,
            engineInfo = EngineInfoSnapshot(versionName = "159.0.0.0"),
            diagnostics = LivePageDiagnostics(
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                platform = "Win32",
                maxTouchPoints = 0,
                hasOntouchstart = false,
                hasTouchEvent = false,
                innerWidth = 1280,
                innerHeight = 800,
                clientWidth = 1280,
                clientHeight = 800,
                mockLocationActive = true,
                pointerFine = true,
                hoverHover = true,
                uaMobile = false,
                viewport = "width=1280",
                hasVercelLive = false,
            ),
            entries = listOf(rawEntry),
            blockedTrackers = emptyList(),
            consoleLogs = emptyList(),
        )
        assertTrue(report.contains("mockLocationActive=true"))
        assertTrue(report.contains("[Location]"))
        assertFalse(report.contains("17.385044"))
    }

    @Test
    fun browserIdentityPresets_generateDistinctPlatformUserAgentAndViewportProfiles() {
        val chromeVersion = "159.0.0.0"

        val winProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.WINDOWS),
            rawWebViewVersion = chromeVersion,
        )
        assertTrue(winProfile.userAgent.contains("Windows NT 10.0"))
        assertEquals("Windows", winProfile.userAgentMetadata?.platform)
        assertEquals(false, winProfile.userAgentMetadata?.isMobile)
        assertTrue(winProfile.desktopLayoutMode)
        assertTrue(winProfile.documentStartScript.contains("Win32"))

        val macProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.MACOS),
            rawWebViewVersion = chromeVersion,
        )
        assertTrue(macProfile.userAgent.contains("Macintosh"))
        assertEquals("macOS", macProfile.userAgentMetadata?.platform)
        assertEquals(false, macProfile.userAgentMetadata?.isMobile)
        assertTrue(macProfile.desktopLayoutMode)
        assertTrue(macProfile.documentStartScript.contains("MacIntel"))

        val linuxProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.LINUX),
            rawWebViewVersion = chromeVersion,
        )
        assertTrue(linuxProfile.userAgent.contains("X11; Linux x86_64"))
        assertEquals("Linux", linuxProfile.userAgentMetadata?.platform)
        assertEquals(false, linuxProfile.userAgentMetadata?.isMobile)
        assertTrue(linuxProfile.desktopLayoutMode)
        assertTrue(linuxProfile.documentStartScript.contains("Linux x86_64"))

        val androidProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.ANDROID),
            rawWebViewVersion = chromeVersion,
        )
        assertTrue(androidProfile.userAgent.contains("Android"))
        assertNull(androidProfile.userAgentMetadata)
        assertFalse(androidProfile.desktopLayoutMode)
        assertEquals("", androidProfile.documentStartScript)

        val iphoneProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.IPHONE),
            rawWebViewVersion = chromeVersion,
        )
        assertTrue(iphoneProfile.userAgent.contains("iPhone"))
        assertEquals("iOS", iphoneProfile.userAgentMetadata?.platform)
        assertEquals(true, iphoneProfile.userAgentMetadata?.isMobile)
        assertFalse(iphoneProfile.desktopLayoutMode)
        assertFalse(iphoneProfile.exposeChromiumClientHints)
        assertTrue(iphoneProfile.documentStartScript.contains("iPhone"))

        val customSelection = BrowserIdentitySelection(
            preset = BrowserIdentityPreset.CUSTOM,
            customUserAgent = "Mozilla/5.0 (CustomOS; x64) Firefox/131.0",
            customUsesDesktopLayout = true,
        )
        val customProfile = DesktopIdentityProvider.buildIdentityProfile(
            selection = customSelection,
            rawWebViewVersion = chromeVersion,
        )
        assertEquals("Mozilla/5.0 (CustomOS; x64) Firefox/131.0", customProfile.userAgent)
        assertTrue(customProfile.desktopLayoutMode)
        assertEquals(false, customProfile.userAgentMetadata?.isMobile)

        val serialized = customSelection.toStorageString()
        val parsed = BrowserIdentitySelection.fromStorageString(serialized)
        assertEquals(customSelection, parsed)
        assertFalse(BrowserIdentitySelection.isValidCustomUserAgent("short"))
        assertTrue(BrowserIdentitySelection.isValidCustomUserAgent("Mozilla/5.0 TestBrowser/1.0"))
    }

    @Test
    fun browserUiState_filtersProxyLocationsByLatencyThreshold() {
        val nodes = listOf(
            ProxyRelayNode("1", "socks5", "198.51.100.1", 1080, "DE", "Germany", latencyMs = 180, isReachable = true),
            ProxyRelayNode("2", "socks5", "198.51.100.2", 1080, "NL", "Netherlands", latencyMs = 620, isReachable = true),
            ProxyRelayNode("3", "https", "198.51.100.3", 8080, "US", "United States", latencyMs = 1450, isReachable = true),
        )
        val fastState = BrowserUiState(proxyLocations = nodes, proxyLatencyFilter = ProxyLatencyFilter.FAST_400)
        assertEquals(listOf("1"), fastState.filteredProxyLocations.map { it.id })

        val balancedState = BrowserUiState(proxyLocations = nodes, proxyLatencyFilter = ProxyLatencyFilter.BALANCED_900)
        assertEquals(listOf("1", "2"), balancedState.filteredProxyLocations.map { it.id })

        val allState = BrowserUiState(proxyLocations = nodes, proxyLatencyFilter = ProxyLatencyFilter.ALL)
        assertEquals(listOf("1", "2", "3"), allState.filteredProxyLocations.map { it.id })
    }
}
