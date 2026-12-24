package com.example.engine

import androidx.webkit.UserAgentMetadata
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.engine.diagnostics.CssMediaRewriterScript

/**
 * Coordinates multi-layer browser identity so websites receive consistent signals across
 * User-Agent, Client Hints (Sec-CH-UA-*), and early read-only JavaScript APIs for each OS preset.
 */
data class DesktopIdentityProfile(
    val chromiumMajor: String,
    val chromiumFullVersion: String,
    val userAgent: String,
    val userAgentMetadata: UserAgentMetadata?,
    val documentStartScript: String,
    val preset: BrowserIdentityPreset = BrowserIdentityPreset.WINDOWS,
    val desktopLayoutMode: Boolean = true,
    val exposeChromiumClientHints: Boolean = true,
)

private data class OsIdentitySpec(
    val preset: BrowserIdentityPreset,
    val userAgent: String,
    val desktopLayoutMode: Boolean,
    val exposeChromiumClientHints: Boolean,
    val exposeWindowChrome: Boolean,
    val hintPlatform: String,
    val hintPlatformVersion: String,
    val architecture: String,
    val bitness: Int,
    val mobileHint: Boolean,
    val modelHint: String,
    val jsPlatform: String,
    val oscpu: String,
    val vendor: String,
    val webglVendor: String,
    val webglRenderer: String,
    val speechVoicesJson: String,
    val touchPoints: Int = if (desktopLayoutMode) 0 else 5,
)

object DesktopIdentityProvider {

    private const val DESKTOP_PLATFORM_UA = "Windows NT 10.0; Win64; x64"
    private const val DESKTOP_PLATFORM_HINT = "Windows"
    private const val DESKTOP_PLATFORM_VERSION = "15.0.0"
    private const val DESKTOP_JS_PLATFORM = "Win32"
    private const val FALLBACK_MAJOR = "136"
    private const val FALLBACK_FULL = "136.0.0.0"
    private const val DESKTOP_WEBGL_VENDOR = "Google Inc. (Intel)"
    private const val DESKTOP_WEBGL_RENDERER =
        "ANGLE (Intel, Intel(R) UHD Graphics 630 (0x00003E92) Direct3D11 vs_5_0 ps_5_0, D3D11)"

    private const val MAC_PLATFORM_UA = "Macintosh; Intel Mac OS X 10_15_7"
    private const val MAC_WEBGL_VENDOR = "Google Inc. (Apple)"
    private const val MAC_WEBGL_RENDERER =
        "ANGLE (Apple, ANGLE Metal Renderer: Apple M2, Unspecified Version)"

    private const val LINUX_PLATFORM_UA = "X11; Linux x86_64"
    private const val LINUX_WEBGL_VENDOR = "Google Inc. (Mesa)"
    private const val LINUX_WEBGL_RENDERER =
        "ANGLE (Intel, Mesa Intel(R) UHD Graphics 630 (CFL GT2), OpenGL 4.6)"

    private const val IPHONE_SAFARI_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1"

    private const val WINDOWS_VOICES_JS = "[" +
        "{ voiceURI: 'Microsoft David - English (United States)', name: 'Microsoft David - English (United States)', lang: 'en-US', localService: true, default: true }," +
        "{ voiceURI: 'Microsoft Zira - English (United States)', name: 'Microsoft Zira - English (United States)', lang: 'en-US', localService: true, default: false }," +
        "{ voiceURI: 'Google US English', name: 'Google US English', lang: 'en-US', localService: false, default: false }" +
        "]"

    private const val MAC_VOICES_JS = "[" +
        "{ voiceURI: 'Samantha', name: 'Samantha', lang: 'en-US', localService: true, default: true }," +
        "{ voiceURI: 'Alex', name: 'Alex', lang: 'en-US', localService: true, default: false }," +
        "{ voiceURI: 'Google US English', name: 'Google US English', lang: 'en-US', localService: false, default: false }" +
        "]"

    private const val LINUX_VOICES_JS = "[" +
        "{ voiceURI: 'English (America)', name: 'English (America)', lang: 'en-US', localService: true, default: true }," +
        "{ voiceURI: 'Google US English', name: 'Google US English', lang: 'en-US', localService: false, default: false }" +
        "]"

    fun buildDesktopProfile(rawWebViewVersion: String?): DesktopIdentityProfile {
        return buildIdentityProfile(
            selection = BrowserIdentitySelection(preset = BrowserIdentityPreset.WINDOWS),
            rawWebViewVersion = rawWebViewVersion,
        )
    }

    fun buildIdentityProfile(
        selection: BrowserIdentitySelection,
        rawWebViewVersion: String?,
        defaultMobileUserAgent: String = "",
    ): DesktopIdentityProfile {
        val fullVersion = sanitizeFullVersion(rawWebViewVersion)
        val majorVersion = fullVersion.substringBefore('.').ifBlank { FALLBACK_MAJOR }
        val uaVersion = "$majorVersion.0.0.0"

        val spec = resolveOsSpec(
            selection = selection,
            uaVersion = uaVersion,
            defaultMobileUserAgent = defaultMobileUserAgent,
        )

        val metadata = if (spec.preset == BrowserIdentityPreset.ANDROID) {
            null
        } else {
            buildUserAgentMetadata(spec, majorVersion, fullVersion)
        }

        val script = when {
            spec.preset == BrowserIdentityPreset.ANDROID -> ""
            spec.desktopLayoutMode -> buildDocumentStartScript(majorVersion, fullVersion, spec)
            else -> buildMobileIdentityScript(majorVersion, fullVersion, spec)
        }

        return DesktopIdentityProfile(
            chromiumMajor = majorVersion,
            chromiumFullVersion = fullVersion,
            userAgent = spec.userAgent,
            userAgentMetadata = metadata,
            documentStartScript = script,
            preset = spec.preset,
            desktopLayoutMode = spec.desktopLayoutMode,
            exposeChromiumClientHints = spec.exposeChromiumClientHints,
        )
    }

    private fun resolveOsSpec(
        selection: BrowserIdentitySelection,
        uaVersion: String,
        defaultMobileUserAgent: String,
    ): OsIdentitySpec {
        return when (selection.preset) {
            BrowserIdentityPreset.WINDOWS -> OsIdentitySpec(
                preset = BrowserIdentityPreset.WINDOWS,
                userAgent = "Mozilla/5.0 ($DESKTOP_PLATFORM_UA) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/$uaVersion Safari/537.36",
                desktopLayoutMode = true,
                exposeChromiumClientHints = true,
                exposeWindowChrome = true,
                hintPlatform = DESKTOP_PLATFORM_HINT,
                hintPlatformVersion = DESKTOP_PLATFORM_VERSION,
                architecture = "x86",
                bitness = 64,
                mobileHint = false,
                modelHint = "",
                jsPlatform = DESKTOP_JS_PLATFORM,
                oscpu = DESKTOP_PLATFORM_UA,
                vendor = "Google Inc.",
                webglVendor = DESKTOP_WEBGL_VENDOR,
                webglRenderer = DESKTOP_WEBGL_RENDERER,
                speechVoicesJson = WINDOWS_VOICES_JS,
                touchPoints = 0,
            )

            BrowserIdentityPreset.MACOS -> OsIdentitySpec(
                preset = BrowserIdentityPreset.MACOS,
                userAgent = "Mozilla/5.0 ($MAC_PLATFORM_UA) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/$uaVersion Safari/537.36",
                desktopLayoutMode = true,
                exposeChromiumClientHints = true,
                exposeWindowChrome = true,
                hintPlatform = "macOS",
                hintPlatformVersion = "14.6.0",
                architecture = "arm",
                bitness = 64,
                mobileHint = false,
                modelHint = "",
                jsPlatform = "MacIntel",
                oscpu = "Intel Mac OS X 10_15_7",
                vendor = "Google Inc.",
                webglVendor = MAC_WEBGL_VENDOR,
                webglRenderer = MAC_WEBGL_RENDERER,
                speechVoicesJson = MAC_VOICES_JS,
                touchPoints = 0,
            )

            BrowserIdentityPreset.LINUX -> OsIdentitySpec(
                preset = BrowserIdentityPreset.LINUX,
                userAgent = "Mozilla/5.0 ($LINUX_PLATFORM_UA) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/$uaVersion Safari/537.36",
                desktopLayoutMode = true,
                exposeChromiumClientHints = true,
                exposeWindowChrome = true,
                hintPlatform = "Linux",
                hintPlatformVersion = "6.8.0",
                architecture = "x86",
                bitness = 64,
                mobileHint = false,
                modelHint = "",
                jsPlatform = LINUX_PLATFORM_UA.removePrefix("X11; "),
                oscpu = LINUX_PLATFORM_UA.removePrefix("X11; "),
                vendor = "Google Inc.",
                webglVendor = LINUX_WEBGL_VENDOR,
                webglRenderer = LINUX_WEBGL_RENDERER,
                speechVoicesJson = LINUX_VOICES_JS,
                touchPoints = 0,
            )

            BrowserIdentityPreset.ANDROID -> {
                val mobileUa = defaultMobileUserAgent.ifBlank {
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/$uaVersion Mobile Safari/537.36"
                }
                OsIdentitySpec(
                    preset = BrowserIdentityPreset.ANDROID,
                    userAgent = mobileUa,
                    desktopLayoutMode = false,
                    exposeChromiumClientHints = true,
                    exposeWindowChrome = false,
                    hintPlatform = "Android",
                    hintPlatformVersion = "14.0.0",
                    architecture = "arm",
                    bitness = 64,
                    mobileHint = true,
                    modelHint = "Pixel 8",
                    jsPlatform = "Linux armv81",
                    oscpu = "Linux armv81",
                    vendor = "Google Inc.",
                    webglVendor = "Google Inc. (Qualcomm)",
                    webglRenderer = "ANGLE (Qualcomm, Adreno)",
                    speechVoicesJson = LINUX_VOICES_JS,
                    touchPoints = 5,
                )
            }

            BrowserIdentityPreset.IPHONE -> OsIdentitySpec(
                preset = BrowserIdentityPreset.IPHONE,
                userAgent = IPHONE_SAFARI_UA,
                desktopLayoutMode = false,
                exposeChromiumClientHints = false,
                exposeWindowChrome = false,
                hintPlatform = "iOS",
                hintPlatformVersion = "17.6.0",
                architecture = "arm",
                bitness = 64,
                mobileHint = true,
                modelHint = "iPhone",
                jsPlatform = "iPhone",
                oscpu = "iPhone OS 17_6",
                vendor = "Apple Computer, Inc.",
                webglVendor = "Apple Inc.",
                webglRenderer = "Apple GPU",
                speechVoicesJson = MAC_VOICES_JS,
                touchPoints = 5,
            )

            BrowserIdentityPreset.CUSTOM -> {
                val fallbackUa = if (selection.customUsesDesktopLayout) {
                    "Mozilla/5.0 ($DESKTOP_PLATFORM_UA) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/$uaVersion Safari/537.36"
                } else {
                    defaultMobileUserAgent.ifBlank { IPHONE_SAFARI_UA }
                }
                val cleanUa = BrowserIdentitySelection.sanitizeCustomUserAgent(selection.customUserAgent)
                    .ifBlank { fallbackUa }
                val lower = cleanUa.lowercase()
                val isDesktop = selection.customUsesDesktopLayout
                val looksChromium = (lower.contains("chrome/") || lower.contains("crios") || lower.contains("edg/")) &&
                    !lower.contains("firefox/")
                val looksFirefox = lower.contains("firefox/") || lower.contains("gecko/") && !lower.contains("like gecko")
                val looksApple = lower.contains("iphone") || lower.contains("ipad") ||
                    (lower.contains("macintosh") && !looksChromium && !looksFirefox)

                val jsPlatform = when {
                    lower.contains("iphone") -> "iPhone"
                    lower.contains("ipad") -> "iPad"
                    lower.contains("macintosh") || lower.contains("mac os x") -> "MacIntel"
                    lower.contains("android") -> "Linux armv81"
                    lower.contains("linux") -> "Linux x86_64"
                    else -> DESKTOP_JS_PLATFORM
                }
                val hintPlatform = when {
                    lower.contains("iphone") || lower.contains("ipad") -> "iOS"
                    lower.contains("macintosh") || lower.contains("mac os x") -> "macOS"
                    lower.contains("android") -> "Android"
                    lower.contains("linux") -> "Linux"
                    else -> DESKTOP_PLATFORM_HINT
                }
                val vendor = when {
                    looksFirefox -> ""
                    looksApple -> "Apple Computer, Inc."
                    else -> "Google Inc."
                }
                val (glVendor, glRenderer) = when {
                    hintPlatform == "macOS" -> MAC_WEBGL_VENDOR to MAC_WEBGL_RENDERER
                    hintPlatform == "iOS" -> "Apple Inc." to "Apple GPU"
                    hintPlatform == "Linux" -> LINUX_WEBGL_VENDOR to LINUX_WEBGL_RENDERER
                    else -> DESKTOP_WEBGL_VENDOR to DESKTOP_WEBGL_RENDERER
                }
                OsIdentitySpec(
                    preset = BrowserIdentityPreset.CUSTOM,
                    userAgent = cleanUa,
                    desktopLayoutMode = isDesktop,
                    exposeChromiumClientHints = looksChromium,
                    exposeWindowChrome = looksChromium && isDesktop,
                    hintPlatform = hintPlatform,
                    hintPlatformVersion = when (hintPlatform) {
                        "macOS" -> "14.6.0"
                        "Linux" -> "6.8.0"
                        "iOS" -> "17.6.0"
                        "Android" -> "14.0.0"
                        else -> DESKTOP_PLATFORM_VERSION
                    },
                    architecture = if (hintPlatform == "macOS" || hintPlatform == "iOS" || hintPlatform == "Android") "arm" else "x86",
                    bitness = 64,
                    mobileHint = !isDesktop,
                    modelHint = if (lower.contains("iphone")) "iPhone" else "",
                    jsPlatform = jsPlatform,
                    oscpu = jsPlatform,
                    vendor = vendor,
                    webglVendor = glVendor,
                    webglRenderer = glRenderer,
                    speechVoicesJson = when (hintPlatform) {
                        "macOS", "iOS" -> MAC_VOICES_JS
                        "Linux" -> LINUX_VOICES_JS
                        else -> WINDOWS_VOICES_JS
                    },
                    touchPoints = if (isDesktop) 0 else 5,
                )
            }
        }
    }

    private fun buildUserAgentMetadata(
        spec: OsIdentitySpec,
        majorVersion: String,
        fullVersion: String,
    ): UserAgentMetadata {
        val builder = UserAgentMetadata.Builder()
            .setPlatform(spec.hintPlatform)
            .setPlatformVersion(spec.hintPlatformVersion)
            .setArchitecture(spec.architecture)
            .setBitness(spec.bitness)
            .setModel(spec.modelHint)
            .setMobile(spec.mobileHint)
            .setWow64(false)

        if (spec.exposeChromiumClientHints) {
            val notABrand = UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Not.A/Brand")
                .setMajorVersion("99")
                .setFullVersion("99.0.0.0")
                .build()
            val chromiumBrand = UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Chromium")
                .setMajorVersion(majorVersion)
                .setFullVersion(fullVersion)
                .build()
            val chromeBrand = UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Google Chrome")
                .setMajorVersion(majorVersion)
                .setFullVersion(fullVersion)
                .build()
            builder.setBrandVersionList(listOf(notABrand, chromiumBrand, chromeBrand))
            builder.setFullVersion(fullVersion)
        }
        return builder.build()
    }

    /**
     * Parses a safe major.minor.build.patch version string from WebView package metadata.
     */
    fun sanitizeFullVersion(rawVersion: String?): String {
        val trimmed = rawVersion?.trim().orEmpty()
        val match = Regex("""\d+\.\d+\.\d+\.\d+""").find(trimmed)
        if (match != null) return match.value
        val majorOnly = Regex("""^\d+""").find(trimmed)?.value
        return if (!majorOnly.isNullOrBlank()) "$majorOnly.0.0.0" else FALLBACK_FULL
    }

    /**
     * Normalizes mobile <meta name="viewport"> tags to a desktop layout width while keeping
     * pinch-to-zoom enabled so users can inspect dense desktop UIs on phones.
     */
    fun buildViewportNormalizationScript(): String = """
        (function() {
          try {
            if (!document || !document.head) return;
            var DESKTOP_VP = 'width=1280, user-scalable=yes';
            var apply = function() {
              var metas = document.querySelectorAll('meta[name="viewport" i]');
              if (metas.length === 0) {
                var m = document.createElement('meta');
                m.setAttribute('name', 'viewport');
                m.setAttribute('content', DESKTOP_VP);
                document.head.appendChild(m);
              } else {
                for (var i = 0; i < metas.length; i++) {
                  var current = (metas[i].getAttribute('content') || '').toLowerCase();
                  if (current.indexOf('device-width') !== -1 || current.indexOf('width=1280') === -1) {
                    metas[i].setAttribute('content', DESKTOP_VP);
                  }
                }
              }
            };
            apply();
          } catch (_) {}
        })();
    """.trimIndent()

    /**
     * Collects live runtime identity, embedded iframe status, CSS audit counters, block-banner
     * text scans, and buffered JS API read telemetry from the currently loaded page.
     */
    fun buildLiveDiagnosticsScript(): String = """
        (function() {
          try {
            window.__obProbing = true;
            try {
              if (typeof window.__obRewriteCssMedia === 'function') {
                window.__obRewriteCssMedia();
              }
            } catch (_) {}
            var vp = document.querySelector('meta[name="viewport" i]');
            var hasVercel = !!(document.querySelector('vercel-live-feedback, script[src*="vercel.live"], iframe[src*="vercel.live"]'));
            var connType = 'none';
            if (navigator.connection) {
              connType = ('type' in navigator.connection) ? String(navigator.connection.type) : 'undefined';
            }
            var uaClass = 'none';
            try {
              if (navigator.userAgentData) uaClass = Object.prototype.toString.call(navigator.userAgentData);
            } catch (_) {}
            var nativeOk = false;
            try {
              nativeOk = Function.prototype.toString.call(window.matchMedia).indexOf('[native code]') !== -1;
            } catch (_) {}
            var cssCoarse = false;
            var st = null;
            var dv = null;
            try {
              if (document.head && document.body && window.getComputedStyle) {
                st = document.createElement('style');
                st.textContent = '@media (pointer: coarse) { #__ob_css_probe { width: 7px !important; } }';
                dv = document.createElement('div');
                dv.id = '__ob_css_probe';
                dv.style.cssText = 'position:fixed;top:-9999px;left:-9999px;width:3px;height:1px;pointer-events:none;visibility:hidden;';
                document.head.appendChild(st);
                document.body.appendChild(dv);
                cssCoarse = window.getComputedStyle(dv).width === '7px';
              }
            } catch (_) {} finally {
              try { if (dv && dv.parentNode) dv.parentNode.removeChild(dv); } catch (_) {}
              try { if (st && st.parentNode) st.parentNode.removeChild(st); } catch (_) {}
            }

            var cssAudit = (typeof window.__obGetCssAudit === 'function')
              ? window.__obGetCssAudit()
              : { rewritten: 0, corsBlocked: 0 };
            var rewrittenCount = Number(cssAudit.rewritten || 0);
            var corsBlockedCount = Number(cssAudit.corsBlocked || 0);

            var telItems = [];
            try {
              if (typeof window.__obDumpTelemetry === 'function') {
                telItems = window.__obDumpTelemetry() || [];
              }
            } catch (_) {}
            try {
              if (window.__obGeoFallbackTel && window.__obGeoFallbackTel.length) {
                var geoFb = window.__obGeoFallbackTel.splice(0, 120);
                for (var g = 0; g < geoFb.length; g++) {
                  telItems.push(geoFb[g]);
                }
              }
            } catch (_) {}

            var blockPhrases = [
              'mobile is not allowed',
              'mobile not allowed',
              'login via mobile',
              'use a laptop',
              'use your laptop',
              'use a desktop',
              'desktop browser required',
              'not supported on mobile',
              'access from mobile'
            ];
            var detectedBlocks = [];
            var scanText = function(doc, frameLabel) {
              try {
                if (!doc || !doc.body) return;
                var txt = (doc.body.innerText || doc.body.textContent || '').replace(/\s+/g, ' ').trim();
                if (!txt) return;
                var lower = txt.toLowerCase();
                for (var p = 0; p < blockPhrases.length; p++) {
                  var idx = lower.indexOf(blockPhrases[p]);
                  if (idx !== -1) {
                    var start = Math.max(0, idx - 30);
                    var end = Math.min(txt.length, idx + 80);
                    var snippet = '[' + frameLabel + '] ' + txt.slice(start, end);
                    if (detectedBlocks.indexOf(snippet) === -1 && detectedBlocks.length < 6) {
                      detectedBlocks.push(snippet);
                    }
                    break;
                  }
                }
              } catch (_) {}
            };
            scanText(document, 'top');

            var frames = document.querySelectorAll ? document.querySelectorAll('iframe') : [];
            var iframeCount = frames ? frames.length : 0;
            for (var f = 0; f < iframeCount && f < 16; f++) {
              var fr = frames[f];
              var fSrc = '';
              try { fSrc = fr.getAttribute('src') || 'inline/about:blank'; } catch (_) { fSrc = 'iframe'; }
              var rectStr = '';
              try {
                var r = fr.getBoundingClientRect();
                rectStr = Math.round(r.width) + 'x' + Math.round(r.height);
              } catch (_) {}
              try {
                var cw = fr.contentWindow;
                var cd = fr.contentDocument;
                if (cw && typeof cw.__obRewriteCssMedia === 'function') {
                  cw.__obRewriteCssMedia();
                }
                if (cw && typeof cw.__obGetCssAudit === 'function') {
                  var fa = cw.__obGetCssAudit();
                  rewrittenCount += Number(fa.rewritten || 0);
                  corsBlockedCount += Number(fa.corsBlocked || 0);
                }
                if (cw && typeof cw.__obDumpTelemetry === 'function') {
                  var childTel = cw.__obDumpTelemetry() || [];
                  for (var ct = 0; ct < childTel.length; ct++) {
                    if (telItems.length < 240) telItems.push(childTel[ct]);
                  }
                }
                scanText(cd, 'iframe#' + f);
                telItems.push({
                  category: 'IFRAME_GUARD',
                  severity: 'SPOOFED',
                  frame: 'iframe#' + f,
                  target: 'same-origin iframe',
                  value: (cw ? (cw.innerWidth + 'x' + cw.innerHeight) : rectStr),
                  detail: fSrc.slice(0, 120),
                  hits: 1
                });
              } catch (xErr) {
                telItems.push({
                  category: 'IFRAME_GUARD',
                  severity: 'WARNING',
                  frame: 'iframe#' + f,
                  target: 'cross-origin iframe',
                  value: rectStr || 'unknown',
                  detail: fSrc.slice(0, 120),
                  hits: 1
                });
              }
            }

            var rawVp = (typeof window.__obGetRawViewport === 'function')
              ? window.__obGetRawViewport()
              : { w: Number(window.innerWidth || 0), h: Number(window.innerHeight || 0) };
            var scrOrient = '';
            var scrColorDepth = 0;
            try {
              scrOrient = (screen && screen.orientation && screen.orientation.type) ? String(screen.orientation.type) : '';
              scrColorDepth = screen ? Number(screen.colorDepth || 0) : 0;
            } catch (_) {}
            var navLangs = '';
            try {
              if (navigator.languages && navigator.languages.length) {
                navLangs = Array.prototype.slice.call(navigator.languages, 0, 5).join(',');
              } else if (navigator.language) {
                navLangs = String(navigator.language);
              }
            } catch (_) {}
            var netErrs = Number(window.__obNetErrorCount || 0);
            var mockGeoOn = !!(window.__openBrowserMockGeoState && window.__openBrowserMockGeoState.enabled);

            return JSON.stringify({
              userAgent: navigator.userAgent || '',
              platform: navigator.platform || '',
              maxTouchPoints: Number(navigator.maxTouchPoints || 0),
              hasOntouchstart: ('ontouchstart' in window),
              hasTouchEvent: ('TouchEvent' in window && !!window.TouchEvent),
              innerWidth: Number(window.innerWidth || 0),
              innerHeight: Number(window.innerHeight || 0),
              clientWidth: document.documentElement ? Number(document.documentElement.clientWidth || 0) : 0,
              clientHeight: document.documentElement ? Number(document.documentElement.clientHeight || 0) : 0,
              rawInnerWidth: Number(rawVp.w || 0),
              rawInnerHeight: Number(rawVp.h || 0),
              outerWidth: Number(window.outerWidth || 0),
              outerHeight: Number(window.outerHeight || 0),
              screenWidth: screen ? Number(screen.width || 0) : 0,
              screenHeight: screen ? Number(screen.height || 0) : 0,
              screenOrientation: scrOrient,
              colorDepth: scrColorDepth,
              languages: navLangs,
              networkErrorCount: netErrs,
              mockLocationActive: mockGeoOn,
              pointerFine: !!(window.matchMedia && window.matchMedia('(pointer: fine)').matches),
              hoverHover: !!(window.matchMedia && window.matchMedia('(hover: hover)').matches),
              uaMobile: navigator.userAgentData ? navigator.userAgentData.mobile : null,
              viewport: vp ? (vp.getAttribute('content') || '') : 'none',
              hasVercelLive: hasVercel,
              hasWindowChrome: (typeof window.chrome === 'object' && !!window.chrome),
              connectionType: connType,
              nativeToStringOk: nativeOk,
              uaDataClassName: uaClass,
              cssPointerCoarse: cssCoarse,
              cssRulesRewrittenCount: rewrittenCount,
              corsBlockedStylesheetCount: corsBlockedCount,
              iframeCount: iframeCount,
              detectedBlockSignals: detectedBlocks,
              telemetry: telItems.slice(0, 320)
            });
          } catch (e) {
            return JSON.stringify({ error: String(e) });
          } finally {
            try { window.__obProbing = false; } catch (_) {}
          }
        })();
    """.trimIndent()

    private fun escapeJsSingleQuoted(value: String): String = value
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\r", " ")
        .replace("\n", " ")

    /**
     * Mobile Safari / Custom Mobile identity script preserving touch events and mobile viewports
     * while aligning navigator properties, hiding Chromium-only globals on Safari/Firefox, and
     * keeping diagnostics telemetry active.
     */
    private fun buildMobileIdentityScript(
        majorVersion: String,
        fullVersion: String,
        spec: OsIdentitySpec,
    ): String {
        val escapedUa = escapeJsSingleQuoted(spec.userAgent)
        val appVersion = escapeJsSingleQuoted(spec.userAgent.removePrefix("Mozilla/"))
        val escapedPlatform = escapeJsSingleQuoted(spec.jsPlatform)
        val escapedVendor = escapeJsSingleQuoted(spec.vendor)
        val escapedOscpu = escapeJsSingleQuoted(spec.oscpu)
        val escapedHintPlatform = escapeJsSingleQuoted(spec.hintPlatform)
        val escapedHintVersion = escapeJsSingleQuoted(spec.hintPlatformVersion)
        val escapedModel = escapeJsSingleQuoted(spec.modelHint)
        val exposeClientHints = spec.exposeChromiumClientHints
        return """
            (function() {
              try {
                const getTelStore = function(w) {
                  try {
                    const host = (function() {
                      try { if (w.top && w.top.__obTelStore) return w.top; } catch (_) {}
                      return w;
                    })();
                    if (!host.__obTelStore) {
                      const store = { map: Object.create(null), list: [] };
                      try {
                        Object.defineProperty(host, '__obTelStore', { value: store, configurable: true, enumerable: false });
                      } catch (_) {
                        host.__obTelStore = store;
                      }
                    }
                    return host.__obTelStore;
                  } catch (_) { return null; }
                };
                const pushTelFor = function(w, cat, sev, target, val, detail) {
                  try {
                    if (w.__obProbing) return;
                    const st = getTelStore(w);
                    if (!st || st.list.length >= 320) return;
                    const key = cat + '|top|' + target + '|' + String(val).slice(0, 90);
                    const ex = st.map[key];
                    if (ex) { ex.hits++; }
                    else {
                      const item = { category: cat, severity: sev, frame: 'top', target: target, value: String(val).slice(0, 110), detail: String(detail || '').slice(0, 120), caller: '', hits: 1 };
                      st.map[key] = item;
                      st.list.push(item);
                    }
                  } catch (_) {}
                };
                const patchMobileWindow = function(w) {
                  if (!w || w.__openBrowserMobileApplied) return;
                  try { Object.defineProperty(w, '__openBrowserMobileApplied', { value: true, configurable: true, enumerable: false }); } catch (_) { w.__openBrowserMobileApplied = true; }
                  getTelStore(w);
                  try {
                    Object.defineProperty(w, '__obPushTelemetry', {
                      value: function(c, s, t, v, d) { pushTelFor(w, c, s, t, v, d); },
                      configurable: true, enumerable: false
                    });
                    Object.defineProperty(w, '__obDumpTelemetry', {
                      value: function() {
                        const st = getTelStore(w);
                        if (!st || st.list.length === 0) return [];
                        const snap = st.list.slice(0, 320);
                        st.list.length = 0;
                        st.map = Object.create(null);
                        return snap;
                      },
                      configurable: true, enumerable: false
                    });
                  } catch (_) {}
                  const defineGetter = function(target, prop, value, cat) {
                    if (!target) return;
                    try {
                      w.Object.defineProperty(target, prop, {
                        get: function() { if (cat) pushTelFor(w, cat, 'SPOOFED', prop, value, ''); return value; },
                        configurable: true, enumerable: true
                      });
                    } catch (_) {}
                  };
                  const navProto = w.Navigator && w.Navigator.prototype;
                  defineGetter(navProto, 'userAgent', '$escapedUa', 'JS_API');
                  defineGetter(navProto, 'appVersion', '$appVersion', 'JS_API');
                  defineGetter(navProto, 'platform', '$escapedPlatform', 'JS_API');
                  defineGetter(navProto, 'vendor', '$escapedVendor', 'JS_API');
                  defineGetter(navProto, 'oscpu', '$escapedOscpu', 'JS_API');
                  defineGetter(navProto, 'maxTouchPoints', ${spec.touchPoints}, 'JS_API');
                  if ($exposeClientHints) {
                    const mobileBrands = [
                      { brand: 'Not.A/Brand', version: '99' },
                      { brand: 'Chromium', version: '$majorVersion' },
                      { brand: 'Google Chrome', version: '$majorVersion' }
                    ];
                    const fullVerList = [
                      { brand: 'Not.A/Brand', version: '99.0.0.0' },
                      { brand: 'Chromium', version: '$fullVersion' },
                      { brand: 'Google Chrome', version: '$fullVersion' }
                    ];
                    if (typeof w.NavigatorUAData !== 'undefined' && w.NavigatorUAData.prototype) {
                      defineGetter(w.NavigatorUAData.prototype, 'brands', mobileBrands, 'JS_API');
                      defineGetter(w.NavigatorUAData.prototype, 'mobile', true, 'JS_API');
                      defineGetter(w.NavigatorUAData.prototype, 'platform', '$escapedHintPlatform', 'JS_API');
                      w.NavigatorUAData.prototype.getHighEntropyValues = function(hints) {
                        const out = { brands: mobileBrands, mobile: true, platform: '$escapedHintPlatform' };
                        if (Array.isArray(hints)) {
                          if (hints.includes('architecture')) out.architecture = 'arm';
                          if (hints.includes('bitness')) out.bitness = '64';
                          if (hints.includes('model')) out.model = '$escapedModel';
                          if (hints.includes('platformVersion')) out.platformVersion = '$escapedHintVersion';
                          if (hints.includes('uaFullVersion')) out.uaFullVersion = '$fullVersion';
                          if (hints.includes('fullVersionList')) out.fullVersionList = fullVerList;
                        }
                        return Promise.resolve(out);
                      };
                      w.NavigatorUAData.prototype.toJSON = function() {
                        return { brands: mobileBrands, mobile: true, platform: '$escapedHintPlatform' };
                      };
                    }
                  } else {
                    try { delete navProto.userAgentData; } catch (_) {}
                    defineGetter(navProto, 'userAgentData', undefined, 'JS_API');
                    try { delete w.chrome; } catch (_) {}
                    if ('chrome' in w) defineGetter(w, 'chrome', undefined, 'JS_API');
                  }
                };
                patchMobileWindow(window);
              } catch (_) {}
            })();
        """.trimIndent()
    }

    /**
     * Aligns read-only desktop JS, CSS matchMedia (pointer/hover/width/orientation),
     * live CSS @media rules, embedded & dynamic iframe windows, window/visualViewport
     * dimensions, PointerEvent mouse signals, screen/orientation, AC battery, OS
     * SpeechSynthesis voices, WebGL & OffscreenCanvas GPU strings, PDF plugins, and
     * privacy-safe JS API telemetry across top frames, subframes, and Blob Web Workers.
     */
    private fun buildDocumentStartScript(
        majorVersion: String,
        fullVersion: String,
        spec: OsIdentitySpec,
    ): String {
        val escapedUa = escapeJsSingleQuoted(spec.userAgent)
        val appVersion = escapeJsSingleQuoted(spec.userAgent.removePrefix("Mozilla/"))
        val escapedPlatformHint = escapeJsSingleQuoted(spec.hintPlatform)
        val escapedPlatformVersion = escapeJsSingleQuoted(spec.hintPlatformVersion)
        val escapedJsPlatform = escapeJsSingleQuoted(spec.jsPlatform)
        val escapedOscpu = escapeJsSingleQuoted(spec.oscpu)
        val escapedVendor = escapeJsSingleQuoted(spec.vendor)
        val escapedArch = escapeJsSingleQuoted(spec.architecture)
        val escapedGlVendor = escapeJsSingleQuoted(spec.webglVendor)
        val escapedGlRenderer = escapeJsSingleQuoted(spec.webglRenderer)
        val voicesJs = spec.speechVoicesJson
        val exposeClientHints = spec.exposeChromiumClientHints
        val exposeWindowChrome = spec.exposeWindowChrome
        val cssInstallerExpr = CssMediaRewriterScript.buildCssRewriterForTargetExpr()
        return """
            (function() {
              try {
                const DESKTOP_WIDTH = 1280;
                const DESKTOP_HEIGHT = 800;

                const getTelStore = function(w) {
                  try {
                    const host = (function() {
                      try { if (w.top && w.top.__obTelStore) return w.top; } catch (_) {}
                      return w;
                    })();
                    if (!host.__obTelStore) {
                      const store = { map: Object.create(null), list: [] };
                      try {
                        Object.defineProperty(host, '__obTelStore', { value: store, configurable: true, enumerable: false });
                      } catch (_) {
                        host.__obTelStore = store;
                      }
                    }
                    return host.__obTelStore;
                  } catch (_) {
                    return null;
                  }
                };

                const captureCaller = function(w) {
                  try {
                    const err = new w.Error();
                    const stack = err && typeof err.stack === 'string' ? err.stack : '';
                    if (!stack) return '';
                    const lines = stack.split('\n');
                    let pageBase = '';
                    try {
                      pageBase = (w.location && w.location.origin && w.location.pathname)
                        ? (w.location.origin + w.location.pathname)
                        : '';
                    } catch (_) {}
                    for (let i = 1; i < lines.length && i < 10; i++) {
                      const ln = lines[i].trim();
                      if (!ln) continue;
                      if (ln.indexOf('captureCaller') !== -1 ||
                          ln.indexOf('pushTelFor') !== -1 ||
                          ln.indexOf('patchWindow') !== -1 ||
                          ln.indexOf('desktopMatchMedia') !== -1 ||
                          ln.indexOf('__ob') !== -1 ||
                          ln.indexOf('<anonymous>') !== -1 ||
                          ln.indexOf('at get ') === 0) {
                        if (ln.indexOf('at get ') !== 0 && ln.indexOf('<anonymous>') === -1) continue;
                        if (ln.indexOf('pushTelFor') !== -1 || ln.indexOf('captureCaller') !== -1) continue;
                        if (ln.indexOf('<anonymous>') !== -1) continue;
                        continue;
                      }
                      const m = ln.match(/(https?:\/\/[^\s()]+):(\d+):\d+/);
                      if (m) {
                        const rawScriptUrl = m[1].split('?')[0].split('#')[0];
                        const lineNum = m[2];
                        if (pageBase && rawScriptUrl === pageBase) {
                          return 'inline:' + lineNum;
                        }
                        const parts = rawScriptUrl.split('/');
                        const file = parts[parts.length - 1] || rawScriptUrl;
                        return file.slice(0, 48) + ':' + lineNum;
                      }
                      const inlineM = ln.match(/\(?(?:inline|eval)[^:]*:(\d+):\d+/i);
                      if (inlineM) return 'inline:' + inlineM[1];
                    }
                    return '';
                  } catch (_) {
                    return '';
                  }
                };

                const pushTelFor = function(w, cat, sev, target, val, detail, explicitCaller) {
                  try {
                    if (w.__obProbing) return;
                    try { if (w.top && w.top.__obProbing) return; } catch (_) {}
                    const store = getTelStore(w);
                    if (!store) return;
                    let frameTag = 'top';
                    try {
                      if (w !== w.top) {
                        const h = (w.location && w.location.hostname) ? w.location.hostname : 'embedded';
                        frameTag = 'iframe:' + h;
                      }
                    } catch (_) { frameTag = 'iframe'; }
                    const valStr = String(val === undefined ? 'undefined' : val).slice(0, 110);
                    const detStr = String(detail || '').slice(0, 120);
                    const callerStr = (typeof explicitCaller === 'string')
                      ? explicitCaller.slice(0, 64)
                      : (cat === 'JS_API' ? captureCaller(w) : '');
                    const key = cat + '|' + frameTag + '|' + target + '|' + valStr + '|' + callerStr;
                    const existing = store.map[key];
                    if (existing) {
                      existing.hits++;
                      if (detStr && !existing.detail) existing.detail = detStr;
                    } else if (store.list.length < 320) {
                      const item = {
                        category: cat,
                        severity: sev,
                        frame: frameTag,
                        target: target,
                        value: valStr,
                        detail: detStr,
                        caller: callerStr,
                        hits: 1
                      };
                      store.map[key] = item;
                      store.list.push(item);
                    }
                  } catch (_) {}
                };

                const installCssInWindow = $cssInstallerExpr;

                const patchWindow = function(w) {
                  try {
                    if (!w || w.__openBrowserDesktopApplied) return;
                    try {
                      Object.defineProperty(w, '__openBrowserDesktopApplied', { value: true, configurable: true, enumerable: false });
                    } catch (_) {
                      w.__openBrowserDesktopApplied = true;
                    }

                    getTelStore(w);
                    try {
                      Object.defineProperty(w, '__obPushTelemetry', {
                        value: function(c, s, t, v, d, caller) { pushTelFor(w, c, s, t, v, d, caller); },
                        configurable: true,
                        enumerable: false
                      });
                      Object.defineProperty(w, '__obDumpTelemetry', {
                        value: function() {
                          const st = getTelStore(w);
                          if (!st || st.list.length === 0) return [];
                          // Drain buffer on each read so repeated probes never multiply old hit counts
                          const snapshot = st.list.slice(0, 320);
                          st.list.length = 0;
                          st.map = Object.create(null);
                          return snapshot;
                        },
                        configurable: true,
                        enumerable: false
                      });
                    } catch (_) {}

                    const nativeFnMap = (typeof w.WeakMap !== 'undefined') ? new w.WeakMap() : null;
                    const origFnToString = w.Function && w.Function.prototype ? w.Function.prototype.toString : Function.prototype.toString;
                    const markNative = function(fn, name) {
                      if (nativeFnMap && typeof fn === 'function') {
                        nativeFnMap.set(fn, 'function ' + (name || fn.name || '') + '() { [native code] }');
                      }
                      return fn;
                    };
                    try {
                      if (w.Function && w.Function.prototype) {
                        const patchedFnToString = function toString() {
                          if (nativeFnMap && nativeFnMap.has(this)) return nativeFnMap.get(this);
                          return origFnToString.call(this);
                        };
                        markNative(patchedFnToString, 'toString');
                        w.Object.defineProperty(w.Function.prototype, 'toString', {
                          value: patchedFnToString,
                          configurable: true,
                          writable: true
                        });
                      }
                    } catch (_) {}

                    const defineGetter = function(target, prop, value, logCategory) {
                      if (!target) return;
                      try {
                        const getter = function() {
                          if (logCategory) pushTelFor(w, logCategory, 'SPOOFED', prop, value, '');
                          return value;
                        };
                        markNative(getter, 'get ' + prop);
                        w.Object.defineProperty(target, prop, {
                          get: getter,
                          configurable: true,
                          enumerable: true
                        });
                      } catch (_) {}
                    };

                    const defineDynamicGetter = function(target, prop, getterFn) {
                      if (!target) return;
                      try {
                        markNative(getterFn, 'get ' + prop);
                        w.Object.defineProperty(target, prop, {
                          get: getterFn,
                          configurable: true,
                          enumerable: true
                        });
                      } catch (_) {}
                    };

                    const defineValue = function(target, prop, value) {
                      if (!target) return;
                      try {
                        if (typeof value === 'function') markNative(value, prop);
                        w.Object.defineProperty(target, prop, {
                          value: value,
                          configurable: true,
                          writable: true
                        });
                      } catch (_) {}
                    };

                    // 1. Core Navigator & Platform Identity
                    const navProto = w.Navigator && w.Navigator.prototype;
                    defineGetter(navProto, 'userAgent', '$escapedUa', 'JS_API');
                    defineGetter(navProto, 'appVersion', '$appVersion', 'JS_API');
                    defineGetter(navProto, 'platform', '$escapedJsPlatform', 'JS_API');
                    defineGetter(navProto, 'vendor', '$escapedVendor', 'JS_API');
                    defineGetter(navProto, 'oscpu', '$escapedOscpu', 'JS_API');
                    defineGetter(navProto, 'maxTouchPoints', 0, 'JS_API');
                    defineGetter(navProto, 'msMaxTouchPoints', 0, 'JS_API');
                    defineGetter(navProto, 'hardwareConcurrency', 8, 'JS_API');
                    defineGetter(navProto, 'deviceMemory', 8, 'JS_API');
                    defineGetter(navProto, 'pdfViewerEnabled', true, 'JS_API');
                    defineGetter(navProto, 'webdriver', false, 'JS_API');
                    defineGetter(navProto, 'standalone', undefined, 'JS_API');
                    if (navProto && typeof navProto.vibrate === 'function') {
                      defineValue(navProto, 'vibrate', function() {
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'navigator.vibrate', 'false', '');
                        return false;
                      });
                    }

                    // 1b. Read-only telemetry spies on languages, document.hasFocus & permissions.query
                    try {
                      if (navProto) {
                        const langDesc = w.Object.getOwnPropertyDescriptor(navProto, 'language');
                        if (langDesc && langDesc.get) {
                          defineDynamicGetter(navProto, 'language', function() {
                            const val = langDesc.get.call(this);
                            pushTelFor(w, 'JS_API', 'SPOOFED', 'navigator.language', String(val || ''), '');
                            return val;
                          });
                        }
                        const langsDesc = w.Object.getOwnPropertyDescriptor(navProto, 'languages');
                        if (langsDesc && langsDesc.get) {
                          defineDynamicGetter(navProto, 'languages', function() {
                            const val = langsDesc.get.call(this);
                            try {
                              const label = (val && val.length) ? Array.prototype.slice.call(val, 0, 4).join(',') : '';
                              pushTelFor(w, 'JS_API', 'SPOOFED', 'navigator.languages', label, '');
                            } catch (_) {}
                            return val;
                          });
                        }
                      }
                    } catch (_) {}
                    try {
                      if (w.Document && w.Document.prototype && typeof w.Document.prototype.hasFocus === 'function') {
                        const origHasFocus = w.Document.prototype.hasFocus;
                        defineValue(w.Document.prototype, 'hasFocus', function hasFocus() {
                          const focused = origHasFocus.apply(this, arguments);
                          pushTelFor(w, 'JS_API', 'SPOOFED', 'document.hasFocus', String(focused), '');
                          return focused;
                        });
                      }
                    } catch (_) {}
                    try {
                      if (w.Permissions && w.Permissions.prototype && typeof w.Permissions.prototype.query === 'function') {
                        const origPermQuery = w.Permissions.prototype.query;
                        defineValue(w.Permissions.prototype, 'query', function query(desc) {
                          const pName = (desc && desc.name) ? String(desc.name).slice(0, 40) : 'unknown';
                          const callerHint = captureCaller(w);
                          const isGeo = pName === 'geolocation';
                          if (isGeo) {
                            const mockOn = !!(w.__openBrowserMockGeoState && w.__openBrowserMockGeoState.enabled);
                            const p = origPermQuery.apply(this, arguments);
                            if (p && typeof p.then === 'function') {
                              p.then(function(res) {
                                const stVal = (res && res.state) ? String(res.state) : 'unknown';
                                pushTelFor(w, 'LOCATION', stVal === 'denied' ? 'WARNING' : 'SPOOFED', 'permissions.query(geolocation)', stVal + (mockOn ? ' (mock active)' : ' (native)'), '', callerHint);
                              }, function() {});
                            }
                            return p;
                          }
                          pushTelFor(w, 'JS_API', 'SPOOFED', 'permissions.query', pName, '', callerHint);
                          return origPermQuery.apply(this, arguments);
                        });
                      }
                    } catch (_) {}
                    try {
                      if (w.Geolocation && w.Geolocation.prototype && !w.Geolocation.prototype.__obGeoSpyApplied) {
                        const gProto = w.Geolocation.prototype;
                        try { Object.defineProperty(gProto, '__obGeoSpyApplied', { value: true, configurable: true, enumerable: false }); } catch (_) {}
                        const fmtOpts = function(opts) {
                          try {
                            if (!opts || typeof opts !== 'object') return 'default options';
                            const arr = [];
                            if ('enableHighAccuracy' in opts) arr.push('highAcc=' + Boolean(opts.enableHighAccuracy));
                            if ('timeout' in opts) arr.push('timeout=' + opts.timeout + 'ms');
                            if ('maximumAge' in opts) arr.push('maxAge=' + opts.maximumAge + 'ms');
                            return arr.length ? arr.join(', ') : 'default options';
                          } catch (_) { return 'default options'; }
                        };
                        if (typeof gProto.getCurrentPosition === 'function') {
                          const origGetPos = gProto.getCurrentPosition;
                          defineValue(gProto, 'getCurrentPosition', function getCurrentPosition(ok, err, opts) {
                            const callerHint = captureCaller(w);
                            const mockOn = !!(w.__openBrowserMockGeoState && w.__openBrowserMockGeoState.enabled);
                            if (!mockOn) {
                              pushTelFor(w, 'LOCATION', 'SPOOFED', 'geolocation.getCurrentPosition', 'mock=OFF (native)', fmtOpts(opts), callerHint);
                              const wOk = function(pos) {
                                const acc = (pos && pos.coords && typeof pos.coords.accuracy === 'number') ? (Math.round(pos.coords.accuracy) + 'm') : 'unknown';
                                pushTelFor(w, 'LOCATION', 'SPOOFED', 'getCurrentPosition result', 'native fix (accuracy=' + acc + ')', 'Coordinates redacted', callerHint);
                                if (typeof ok === 'function') ok(pos);
                              };
                              const wErr = function(e) {
                                const code = (e && typeof e.code === 'number') ? e.code : '?';
                                pushTelFor(w, 'LOCATION', 'WARNING', 'getCurrentPosition error', 'code=' + code + ' (native)', e && e.message ? String(e.message).slice(0, 80) : '', callerHint);
                                if (typeof err === 'function') err(e);
                              };
                              return origGetPos.call(this, wOk, wErr, opts);
                            }
                            return origGetPos.apply(this, arguments);
                          });
                        }
                        if (typeof gProto.watchPosition === 'function') {
                          const origWatchPos = gProto.watchPosition;
                          defineValue(gProto, 'watchPosition', function watchPosition(ok, err, opts) {
                            const callerHint = captureCaller(w);
                            const mockOn = !!(w.__openBrowserMockGeoState && w.__openBrowserMockGeoState.enabled);
                            if (!mockOn) {
                              pushTelFor(w, 'LOCATION', 'SPOOFED', 'geolocation.watchPosition', 'mock=OFF (native)', fmtOpts(opts), callerHint);
                              const wOk = function(pos) {
                                const acc = (pos && pos.coords && typeof pos.coords.accuracy === 'number') ? (Math.round(pos.coords.accuracy) + 'm') : 'unknown';
                                pushTelFor(w, 'LOCATION', 'SPOOFED', 'watchPosition update', 'native fix (accuracy=' + acc + ')', 'Coordinates redacted', callerHint);
                                if (typeof ok === 'function') ok(pos);
                              };
                              const wErr = function(e) {
                                const code = (e && typeof e.code === 'number') ? e.code : '?';
                                pushTelFor(w, 'LOCATION', 'WARNING', 'watchPosition error', 'code=' + code + ' (native)', e && e.message ? String(e.message).slice(0, 80) : '', callerHint);
                                if (typeof err === 'function') err(e);
                              };
                              return origWatchPos.call(this, wOk, wErr, opts);
                            }
                            return origWatchPos.apply(this, arguments);
                          });
                        }
                      }
                    } catch (_) {}

                    // 2. Client Hints (navigator.userAgentData)
                    if ($exposeClientHints) {
                      const desktopBrands = [
                        { brand: 'Not.A/Brand', version: '99' },
                        { brand: 'Chromium', version: '$majorVersion' },
                        { brand: 'Google Chrome', version: '$majorVersion' }
                      ];
                      const fullVersionList = [
                        { brand: 'Not.A/Brand', version: '99.0.0.0' },
                        { brand: 'Chromium', version: '$fullVersion' },
                        { brand: 'Google Chrome', version: '$fullVersion' }
                      ];
                      const buildHighEntropy = function(hints) {
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'userAgentData.getHighEntropyValues', Array.isArray(hints) ? hints.join(',') : '', 'mobile=false, platform=$escapedPlatformHint');
                        const out = {
                          brands: desktopBrands,
                          mobile: false,
                          platform: '$escapedPlatformHint'
                        };
                        if (Array.isArray(hints)) {
                          if (hints.includes('architecture')) out.architecture = '$escapedArch';
                          if (hints.includes('bitness')) out.bitness = '64';
                          if (hints.includes('model')) out.model = '';
                          if (hints.includes('platformVersion')) out.platformVersion = '$escapedPlatformVersion';
                          if (hints.includes('uaFullVersion')) out.uaFullVersion = '$fullVersion';
                          if (hints.includes('fullVersionList')) out.fullVersionList = fullVersionList;
                          if (hints.includes('wow64')) out.wow64 = false;
                          if (hints.includes('formFactors')) out.formFactors = ['Desktop'];
                        }
                        return Promise.resolve(out);
                      };
                      const uaDataToJson = function() {
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'userAgentData.toJSON', 'mobile=false, platform=$escapedPlatformHint', '');
                        return {
                          brands: desktopBrands,
                          mobile: false,
                          platform: '$escapedPlatformHint'
                        };
                      };
                      if (typeof w.NavigatorUAData !== 'undefined' && w.NavigatorUAData.prototype) {
                        defineGetter(w.NavigatorUAData.prototype, 'brands', desktopBrands, 'JS_API');
                        defineGetter(w.NavigatorUAData.prototype, 'mobile', false, 'JS_API');
                        defineGetter(w.NavigatorUAData.prototype, 'platform', '$escapedPlatformHint', 'JS_API');
                        defineValue(w.NavigatorUAData.prototype, 'getHighEntropyValues', buildHighEntropy);
                        defineValue(w.NavigatorUAData.prototype, 'toJSON', uaDataToJson);
                      } else {
                        const uaDataObj = {};
                        defineGetter(uaDataObj, 'brands', desktopBrands, 'JS_API');
                        defineGetter(uaDataObj, 'mobile', false, 'JS_API');
                        defineGetter(uaDataObj, 'platform', '$escapedPlatformHint', 'JS_API');
                        defineValue(uaDataObj, 'getHighEntropyValues', buildHighEntropy);
                        defineValue(uaDataObj, 'toJSON', uaDataToJson);
                        if (typeof w.Symbol !== 'undefined' && w.Symbol.toStringTag) {
                          try { w.Object.defineProperty(uaDataObj, w.Symbol.toStringTag, { value: 'NavigatorUAData' }); } catch (_) {}
                        }
                        defineGetter(navProto, 'userAgentData', uaDataObj, null);
                      }
                    } else {
                      try { delete navProto.userAgentData; } catch (_) {}
                      defineGetter(navProto, 'userAgentData', undefined, 'JS_API');
                    }

                    // 2b. Desktop Chrome window.chrome surface
                    if ($exposeWindowChrome) {
                      if (typeof w.chrome === 'undefined') {
                        try {
                          const chromeObj = {
                            app: {
                              isInstalled: false,
                              InstallState: { DISABLED: 'disabled', INSTALLED: 'installed', NOT_INSTALLED: 'not_installed' },
                              RunningState: { CANNOT_RUN: 'cannot_run', READY_TO_RUN: 'ready_to_run', RUNNING: 'running' },
                              getDetails: markNative(function() { return null; }, 'getDetails'),
                              getIsInstalled: markNative(function() { return false; }, 'getIsInstalled'),
                              runningState: markNative(function() { return 'cannot_run'; }, 'runningState')
                            },
                            csi: markNative(function() {
                              return { startE: Date.now(), onloadT: Date.now(), pageT: (w.performance && w.performance.now) ? w.performance.now() : 0, tran: 15 };
                            }, 'csi'),
                            loadTimes: markNative(function() {
                              const now = Date.now() / 1000;
                              return {
                                requestTime: now, startLoadTime: now, commitLoadTime: now,
                                finishDocumentLoadTime: now, finishLoadTime: now, firstPaintTime: now,
                                firstPaintAfterLoadTime: 0, navigationType: 'Other',
                                wasFetchedViaSpdy: true, wasNpnNegotiated: true,
                                npnNegotiatedProtocol: 'h2', wasAlternateProtocolAvailable: false,
                                connectionInfo: 'h2'
                              };
                            }, 'loadTimes')
                          };
                          w.Object.defineProperty(w, 'chrome', {
                            value: chromeObj,
                            configurable: true,
                            writable: true,
                            enumerable: true
                          });
                        } catch (_) {}
                      }
                    } else {
                      try { delete w.chrome; } catch (_) {}
                      if ('chrome' in w) defineGetter(w, 'chrome', undefined, 'JS_API');
                    }

                    // 3. Desktop Network Info, ServiceWorker audit & AC Battery
                    if (w.navigator && w.navigator.connection) {
                      const connProto = w.Object.getPrototypeOf(w.navigator.connection) || w.navigator.connection;
                      try { delete connProto.type; } catch (_) {}
                      try { delete w.navigator.connection.type; } catch (_) {}
                      if ('type' in w.navigator.connection) {
                        defineGetter(connProto, 'type', undefined, 'JS_API');
                      }
                      defineGetter(connProto, 'effectiveType', '4g', 'JS_API');
                      defineGetter(connProto, 'downlink', 10, 'JS_API');
                      defineGetter(connProto, 'rtt', 50, 'JS_API');
                      defineGetter(connProto, 'saveData', false, 'JS_API');
                    }
                    try {
                      if (w.ServiceWorkerContainer && w.ServiceWorkerContainer.prototype && typeof w.ServiceWorkerContainer.prototype.register === 'function') {
                        const origSwReg = w.ServiceWorkerContainer.prototype.register;
                        defineValue(w.ServiceWorkerContainer.prototype, 'register', function register(scriptUrl) {
                          pushTelFor(w, 'JS_API', 'WARNING', 'serviceWorker.register', String(scriptUrl || '').slice(0, 110), 'ServiceWorker navigator uses native WebView UA');
                          return origSwReg.apply(this, arguments);
                        });
                      }
                    } catch (_) {}
                    if (navProto && typeof navProto.getBattery === 'function') {
                      const desktopBattery = {
                        charging: true,
                        chargingTime: 0,
                        dischargingTime: Infinity,
                        level: 1.0,
                        onchargingchange: null,
                        onchargingtimechange: null,
                        ondischargingtimechange: null,
                        onlevelchange: null,
                        addEventListener: function() {},
                        removeEventListener: function() {},
                        dispatchEvent: function() { return true; }
                      };
                      defineValue(navProto, 'getBattery', function() {
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'navigator.getBattery', 'charging=true,level=1.0', '');
                        return Promise.resolve(desktopBattery);
                      });
                    }

                    // 4. Desktop Screen, Window, VisualViewport & Embedded Iframe Viewport Normalization
                    if (typeof w.Screen !== 'undefined' && w.Screen.prototype) {
                      defineGetter(w.Screen.prototype, 'width', 1920, 'JS_API');
                      defineGetter(w.Screen.prototype, 'height', 1080, 'JS_API');
                      defineGetter(w.Screen.prototype, 'availWidth', 1920, 'JS_API');
                      defineGetter(w.Screen.prototype, 'availHeight', 1040, 'JS_API');
                      defineGetter(w.Screen.prototype, 'availLeft', 0, null);
                      defineGetter(w.Screen.prototype, 'availTop', 0, null);
                      defineGetter(w.Screen.prototype, 'colorDepth', 24, 'JS_API');
                      defineGetter(w.Screen.prototype, 'pixelDepth', 24, 'JS_API');
                    }

                    let isTopFrame = true;
                    try { isTopFrame = (w === w.top); } catch (_) { isTopFrame = false; }

                    const innerWDesc = w.Object.getOwnPropertyDescriptor(w, 'innerWidth') ||
                      (w.Window && w.Window.prototype ? w.Object.getOwnPropertyDescriptor(w.Window.prototype, 'innerWidth') : null);
                    const innerHDesc = w.Object.getOwnPropertyDescriptor(w, 'innerHeight') ||
                      (w.Window && w.Window.prototype ? w.Object.getOwnPropertyDescriptor(w.Window.prototype, 'innerHeight') : null);

                    try {
                      Object.defineProperty(w, '__obGetRawViewport', {
                        value: function() {
                          let rw = 0;
                          let rh = 0;
                          try { rw = innerWDesc && innerWDesc.get ? Number(innerWDesc.get.call(w) || 0) : 0; } catch (_) {}
                          try { rh = innerHDesc && innerHDesc.get ? Number(innerHDesc.get.call(w) || 0) : 0; } catch (_) {}
                          return { w: rw, h: rh };
                        },
                        configurable: true,
                        enumerable: false
                      });
                    } catch (_) {}

                    const clampDesktopWidth = function(rawW) {
                      return (rawW && rawW >= 1024) ? rawW : DESKTOP_WIDTH;
                    };
                    // Lock tall portrait phone viewports (e.g. 1280x2482) to 800px (16:10 desktop ratio)
                    // so innerHeight <= innerWidth and innerHeight <= outerHeight/screen.height.
                    const clampDesktopHeight = function(rawH, reportedW) {
                      if (!rawH || rawH < 680 || rawH > 900 || rawH > reportedW) return DESKTOP_HEIGHT;
                      return rawH;
                    };

                    const shouldSpoofViewport = isTopFrame || (function() {
                      try {
                        const rw = innerWDesc && innerWDesc.get ? innerWDesc.get.call(w) : 0;
                        return rw === 0 || rw >= 260;
                      } catch (_) { return false; }
                    })();

                    if (shouldSpoofViewport) {
                      defineDynamicGetter(w, 'innerWidth', function() {
                        const realW = innerWDesc && innerWDesc.get ? innerWDesc.get.call(w) : DESKTOP_WIDTH;
                        const out = clampDesktopWidth(realW);
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'window.innerWidth', out, isTopFrame ? ('raw=' + realW) : ('embedded raw=' + realW));
                        return out;
                      });
                      defineDynamicGetter(w, 'innerHeight', function() {
                        const realW = innerWDesc && innerWDesc.get ? innerWDesc.get.call(w) : DESKTOP_WIDTH;
                        const realH = innerHDesc && innerHDesc.get ? innerHDesc.get.call(w) : DESKTOP_HEIGHT;
                        const repW = clampDesktopWidth(realW);
                        const out = clampDesktopHeight(realH, repW);
                        pushTelFor(w, 'JS_API', 'SPOOFED', 'window.innerHeight', out, realH !== out ? ('clamped from raw=' + realH) : ('raw=' + realH));
                        return out;
                      });
                      if (w.Element && w.Element.prototype) {
                        const clientWDesc = w.Object.getOwnPropertyDescriptor(w.Element.prototype, 'clientWidth');
                        const clientHDesc = w.Object.getOwnPropertyDescriptor(w.Element.prototype, 'clientHeight');
                        if (clientWDesc && clientWDesc.get) {
                          defineDynamicGetter(w.Element.prototype, 'clientWidth', function() {
                            const cw = clientWDesc.get.call(this);
                            if (w.document && this === w.document.documentElement) {
                              const outW = (cw === 0 || (cw > 0 && cw < DESKTOP_WIDTH)) ? DESKTOP_WIDTH : cw;
                              pushTelFor(w, 'JS_API', 'SPOOFED', 'documentElement.clientWidth', outW, cw !== outW ? ('clamped from raw=' + cw) : ('raw=' + cw));
                              return outW;
                            }
                            return cw;
                          });
                        }
                        if (clientHDesc && clientHDesc.get) {
                          defineDynamicGetter(w.Element.prototype, 'clientHeight', function() {
                            const ch = clientHDesc.get.call(this);
                            if (w.document && this === w.document.documentElement) {
                              const realW = innerWDesc && innerWDesc.get ? innerWDesc.get.call(w) : DESKTOP_WIDTH;
                              const outH = clampDesktopHeight(ch, clampDesktopWidth(realW));
                              pushTelFor(w, 'JS_API', 'SPOOFED', 'documentElement.clientHeight', outH, ch !== outH ? ('clamped from raw=' + ch) : ('raw=' + ch));
                              return outH;
                            }
                            return ch;
                          });
                        }
                      }
                      if (w.visualViewport) {
                        const vvProto = w.Object.getPrototypeOf(w.visualViewport) || w.visualViewport;
                        defineGetter(vvProto, 'width', DESKTOP_WIDTH, 'JS_API');
                        defineGetter(vvProto, 'height', DESKTOP_HEIGHT, 'JS_API');
                        defineGetter(vvProto, 'scale', 1, null);
                        defineGetter(vvProto, 'offsetLeft', 0, null);
                        defineGetter(vvProto, 'offsetTop', 0, null);
                        defineGetter(vvProto, 'pageLeft', 0, null);
                        defineGetter(vvProto, 'pageTop', 0, null);
                      }
                    }

                    if (!isTopFrame) {
                      const rawW = (function() { try { return innerWDesc && innerWDesc.get ? innerWDesc.get.call(w) : -1; } catch (_) { return -1; } })();
                      const rawH = (function() { try { return innerHDesc && innerHDesc.get ? innerHDesc.get.call(w) : -1; } catch (_) { return -1; } })();
                      pushTelFor(w, 'IFRAME_GUARD', 'SPOOFED', 'subframe init', shouldSpoofViewport ? '1280x800' : ('raw ' + rawW + 'x' + rawH), 'raw=' + rawW + 'x' + rawH);
                    }

                    defineGetter(w, 'outerWidth', 1920, 'JS_API');
                    defineGetter(w, 'outerHeight', 1080, 'JS_API');
                    defineGetter(w, 'screenX', 0, 'JS_API');
                    defineGetter(w, 'screenLeft', 0, 'JS_API');
                    defineGetter(w, 'screenY', 0, 'JS_API');
                    defineGetter(w, 'screenTop', 0, 'JS_API');
                    defineGetter(w, 'devicePixelRatio', 1, 'JS_API');
                    try {
                      delete w.orientation;
                      if (w.Window && w.Window.prototype) delete w.Window.prototype.orientation;
                    } catch (_) {}
                    if ('orientation' in w) {
                      defineGetter(w, 'orientation', undefined, null);
                    }

                    // Strip JS touch-detection hooks across window & DOM prototypes
                    const touchEvents = [
                      'ontouchstart', 'ontouchmove', 'ontouchend', 'ontouchcancel',
                      'ongesturestart', 'ongesturechange', 'ongestureend'
                    ];
                    const touchTargets = [
                      w,
                      w.Window ? w.Window.prototype : null,
                      w.Document ? w.Document.prototype : null,
                      w.HTMLElement ? w.HTMLElement.prototype : null,
                      w.Element ? w.Element.prototype : null,
                      w.SVGElement ? w.SVGElement.prototype : null,
                      w.MathMLElement ? w.MathMLElement.prototype : null
                    ];
                    for (let i = 0; i < touchEvents.length; i++) {
                      const ev = touchEvents[i];
                      for (let j = 0; j < touchTargets.length; j++) {
                        const t = touchTargets[j];
                        if (!t) continue;
                        try { delete t[ev]; } catch (_) {}
                      }
                    }
                    const touchGlobals = ['TouchEvent', 'Touch', 'TouchList', 'DocumentTouch'];
                    for (let i = 0; i < touchGlobals.length; i++) {
                      const g = touchGlobals[i];
                      try { delete w[g]; } catch (_) {}
                      try { if (w.Window && w.Window.prototype) delete w.Window.prototype[g]; } catch (_) {}
                      if (g in w) defineGetter(w, g, undefined, 'JS_API');
                    }
                    try {
                      if (w.Document && w.Document.prototype && typeof w.Document.prototype.createEvent === 'function') {
                        const origCreateEvent = w.Document.prototype.createEvent;
                        defineValue(w.Document.prototype, 'createEvent', function createEvent(type) {
                          if (String(type || '').toLowerCase() === 'touchevent') {
                            pushTelFor(w, 'JS_API', 'SPOOFED', 'document.createEvent(TouchEvent)', 'NotSupportedError', '');
                            throw new w.DOMException('Not supported on desktop', 'NotSupportedError');
                          }
                          return origCreateEvent.apply(this, arguments);
                        });
                      }
                    } catch (_) {}

                    try {
                      defineGetter(w, 'ondevicemotion', null, null);
                      defineGetter(w, 'ondeviceorientation', null, null);
                      defineGetter(w, 'ondeviceorientationabsolute', null, null);
                      if (w.Window && w.Window.prototype) {
                        defineGetter(w.Window.prototype, 'ondevicemotion', null, null);
                        defineGetter(w.Window.prototype, 'ondeviceorientation', null, null);
                        defineGetter(w.Window.prototype, 'ondeviceorientationabsolute', null, null);
                      }
                    } catch (_) {}

                    try {
                      const fakeOrientation = {
                        type: 'landscape-primary',
                        angle: 0,
                        onchange: null,
                        lock: function() { return Promise.resolve(); },
                        unlock: function() {},
                        addEventListener: function() {},
                        removeEventListener: function() {},
                        dispatchEvent: function() { return true; }
                      };
                      if (w.Screen && w.Screen.prototype) {
                        defineGetter(w.Screen.prototype, 'orientation', fakeOrientation, 'JS_API');
                      }
                    } catch (_) {}

                    // 5. Mouse PointerEvent, sourceCapabilities, touch-listener guard & Level 4 matchMedia
                    if (w.PointerEvent && w.PointerEvent.prototype) {
                      defineGetter(w.PointerEvent.prototype, 'pointerType', 'mouse', 'JS_API');
                      defineGetter(w.PointerEvent.prototype, 'width', 1, null);
                      defineGetter(w.PointerEvent.prototype, 'height', 1, null);
                      defineGetter(w.PointerEvent.prototype, 'twist', 0, null);
                      defineGetter(w.PointerEvent.prototype, 'tiltX', 0, null);
                      defineGetter(w.PointerEvent.prototype, 'tiltY', 0, null);
                      defineGetter(w.PointerEvent.prototype, 'tangentialPressure', 0, null);
                    }
                    if (w.InputDeviceCapabilities && w.InputDeviceCapabilities.prototype) {
                      defineGetter(w.InputDeviceCapabilities.prototype, 'firesTouchEvents', false, 'JS_API');
                    }
                    try {
                      if (w.UIEvent && w.UIEvent.prototype) {
                        const scDesc = w.Object.getOwnPropertyDescriptor(w.UIEvent.prototype, 'sourceCapabilities');
                        const desktopCaps = (typeof w.InputDeviceCapabilities === 'function')
                          ? new w.InputDeviceCapabilities({ firesTouchEvents: false })
                          : { firesTouchEvents: false };
                        defineDynamicGetter(w.UIEvent.prototype, 'sourceCapabilities', function() {
                          const realCaps = scDesc && scDesc.get ? scDesc.get.call(this) : null;
                          if (realCaps) pushTelFor(w, 'JS_API', 'SPOOFED', 'UIEvent.sourceCapabilities', 'firesTouchEvents=false', '');
                          return realCaps ? desktopCaps : null;
                        });
                      }
                    } catch (_) {}
                    try {
                      if (w.EventTarget && w.EventTarget.prototype && typeof w.EventTarget.prototype.addEventListener === 'function') {
                        const blockedTouchEv = {
                          touchstart: 1, touchmove: 1, touchend: 1, touchcancel: 1,
                          gesturestart: 1, gesturechange: 1, gestureend: 1
                        };
                        const origAdd = w.EventTarget.prototype.addEventListener;
                        const origRem = w.EventTarget.prototype.removeEventListener;
                        defineValue(w.EventTarget.prototype, 'addEventListener', function addEventListener(type, listener, options) {
                          if (typeof type === 'string' && blockedTouchEv[type.toLowerCase()]) {
                            pushTelFor(w, 'JS_API', 'SPOOFED', 'addEventListener(' + type + ')', 'blocked', '');
                            return;
                          }
                          return origAdd.call(this, type, listener, options);
                        });
                        defineValue(w.EventTarget.prototype, 'removeEventListener', function removeEventListener(type, listener, options) {
                          if (typeof type === 'string' && blockedTouchEv[type.toLowerCase()]) return;
                          return origRem.call(this, type, listener, options);
                        });
                      }
                    } catch (_) {}

                    if (typeof w.matchMedia === 'function') {
                      const origMatchMedia = w.matchMedia.bind(w);
                      const toPx = function(numStr, unit) {
                        const v = parseFloat(numStr);
                        return (unit === 'em' || unit === 'rem') ? v * 16 : v;
                      };
                      const compareRange = function(actual, op, target) {
                        if (op === '<') return actual < target;
                        if (op === '<=') return actual <= target;
                        if (op === '>') return actual > target;
                        if (op === '>=') return actual >= target;
                        if (op === '=') return actual === target;
                        return null;
                      };
                      const evalSingleClause = function(c) {
                        if (c === '(pointer:fine)' || c === '(any-pointer:fine)' ||
                            c === '(hover:hover)' || c === '(any-hover:hover)' ||
                            c === '(hover)' || c === '(any-hover)' ||
                            c === '(color)' || c === '(orientation:landscape)') {
                          return true;
                        }
                        if (c === '(pointer:coarse)' || c === '(any-pointer:coarse)' ||
                            c === '(pointer:none)' || c === '(any-pointer:none)' ||
                            c === '(hover:none)' || c === '(any-hover:none)' ||
                            c === '(orientation:portrait)') {
                          return false;
                        }
                        const minW = c.match(/^\((?:min-width|min-device-width):(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (minW) return DESKTOP_WIDTH >= toPx(minW[1], minW[2]);
                        const maxW = c.match(/^\((?:max-width|max-device-width):(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (maxW) return DESKTOP_WIDTH <= toPx(maxW[1], maxW[2]);
                        const minH = c.match(/^\((?:min-height|min-device-height):(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (minH) return DESKTOP_HEIGHT >= toPx(minH[1], minH[2]);
                        const maxH = c.match(/^\((?:max-height|max-device-height):(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (maxH) return DESKTOP_HEIGHT <= toPx(maxH[1], maxH[2]);
                        const rangeW = c.match(/^\((?:width|device-width)(<=|>=|<|>|=)(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (rangeW) return compareRange(DESKTOP_WIDTH, rangeW[1], toPx(rangeW[2], rangeW[3]));
                        const rangeH = c.match(/^\((?:height|device-height)(<=|>=|<|>|=)(\d+(?:\.\d+)?)(px|em|rem)\)$/);
                        if (rangeH) return compareRange(DESKTOP_HEIGHT, rangeH[1], toPx(rangeH[2], rangeH[3]));
                        const minDpr = c.match(/^\((?:-webkit-min-device-pixel-ratio|min-resolution):(\d+(?:\.\d+)?)(dppx|dpi|x)?\)$/);
                        if (minDpr) {
                          const val = parseFloat(minDpr[1]);
                          return minDpr[2] === 'dpi' ? (96 >= val) : (1 >= val);
                        }
                        const maxDpr = c.match(/^\((?:-webkit-max-device-pixel-ratio|max-resolution):(\d+(?:\.\d+)?)(dppx|dpi|x)?\)$/);
                        if (maxDpr) {
                          const val = parseFloat(maxDpr[1]);
                          return maxDpr[2] === 'dpi' ? (96 <= val) : (1 <= val);
                        }
                        const exactDpr = c.match(/^\((?:-webkit-device-pixel-ratio|resolution):(\d+(?:\.\d+)?)(dppx|dpi|x)?\)$/);
                        if (exactDpr) {
                          const val = parseFloat(exactDpr[1]);
                          return exactDpr[2] === 'dpi' ? (96 === val) : (1 === val);
                        }
                        return null;
                      };
                      const evalMediaQueryList = function(rawQuery) {
                        const branches = String(rawQuery || '').toLowerCase().replace(/\s+/g, '').split(',');
                        let anyKnown = false;
                        for (let b = 0; b < branches.length; b++) {
                          let branch = branches[b];
                          if (!branch) continue;
                          let negated = false;
                          if (branch.startsWith('not(') || branch.startsWith('notall') || branch.startsWith('notscreen')) {
                            negated = true;
                            branch = branch.slice(3);
                          }
                          const parts = branch.split('and');
                          let branchAllTrue = true;
                          let branchHasKnown = false;
                          for (let p = 0; p < parts.length; p++) {
                            const part = parts[p];
                            if (!part || part === 'screen' || part === 'all' || part === 'onlyscreen') continue;
                            const res = evalSingleClause(part);
                            if (res !== null) {
                              branchHasKnown = true;
                              anyKnown = true;
                              if (!res) {
                                branchAllTrue = false;
                                break;
                              }
                            } else {
                              branchAllTrue = false;
                            }
                          }
                          if (branchHasKnown) {
                            const branchMatched = negated ? !branchAllTrue : branchAllTrue;
                            if (branchMatched) return true;
                          }
                        }
                        return anyKnown ? false : null;
                      };
                      const desktopMatchMedia = function matchMedia(query) {
                        const real = origMatchMedia(query);
                        const forced = evalMediaQueryList(query);
                        if (forced !== null) {
                          pushTelFor(w, 'JS_API', 'SPOOFED', 'matchMedia', String(query || '').slice(0, 90), 'forced=' + forced);
                        } else if (real) {
                          pushTelFor(w, 'JS_API', 'SPOOFED', 'matchMedia', String(query || '').slice(0, 90), 'native=' + real.matches);
                        }
                        if (forced === null || !real) return real;
                        try {
                          const mGetter = function() { return forced; };
                          markNative(mGetter, 'get matches');
                          w.Object.defineProperty(real, 'matches', {
                            get: mGetter,
                            configurable: true
                          });
                          return real;
                        } catch (_) {
                          return {
                            matches: forced,
                            media: real.media || String(query || ''),
                            onchange: null,
                            addListener: function(cb) { try { real.addListener && real.addListener(cb); } catch (_) {} },
                            removeListener: function(cb) { try { real.removeListener && real.removeListener(cb); } catch (_) {} },
                            addEventListener: function(t, cb, o) { try { real.addEventListener && real.addEventListener(t, cb, o); } catch (_) {} },
                            removeEventListener: function(t, cb, o) { try { real.removeEventListener && real.removeEventListener(t, cb, o); } catch (_) {} },
                            dispatchEvent: function(e) { return real.dispatchEvent ? real.dispatchEvent(e) : false; }
                          };
                        }
                      };
                      defineValue(w, 'matchMedia', desktopMatchMedia);
                    }

                    // 5b. Dynamic & same-origin HTMLIFrameElement contentWindow/contentDocument guard
                    try {
                      if (w.HTMLIFrameElement && w.HTMLIFrameElement.prototype) {
                        const cwDesc = w.Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype, 'contentWindow');
                        const cdDesc = w.Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype, 'contentDocument');
                        if (cwDesc && cwDesc.get) {
                          defineDynamicGetter(w.HTMLIFrameElement.prototype, 'contentWindow', function() {
                            const childWin = cwDesc.get.call(this);
                            try {
                              if (childWin && !childWin.__openBrowserDesktopApplied) {
                                patchWindow(childWin);
                                installCssInWindow(childWin);
                                pushTelFor(w, 'IFRAME_GUARD', 'SPOOFED', 'iframe.contentWindow', 'patched dynamically', this.getAttribute ? (this.getAttribute('src') || 'about:blank').slice(0, 90) : '');
                              }
                            } catch (_) {}
                            return childWin;
                          });
                        }
                        if (cdDesc && cdDesc.get) {
                          defineDynamicGetter(w.HTMLIFrameElement.prototype, 'contentDocument', function() {
                            try {
                              const cw = cwDesc && cwDesc.get ? cwDesc.get.call(this) : null;
                              if (cw && !cw.__openBrowserDesktopApplied) {
                                patchWindow(cw);
                                installCssInWindow(cw);
                              }
                            } catch (_) {}
                            return cdDesc.get.call(this);
                          });
                        }
                      }
                    } catch (_) {}

                    // 5c. Lightweight Blob Web Worker desktop identity & OffscreenCanvas WebGL shim
                    try {
                      if (typeof w.Worker === 'function' && typeof w.Blob === 'function' && typeof w.URL !== 'undefined' && typeof w.URL.createObjectURL === 'function') {
                        const OrigWorker = w.Worker;
                        const workerShim = "(function(){try{var dg=function(t,p,v){try{Object.defineProperty(t,p,{get:function(){return v;},configurable:true,enumerable:true});}catch(_){}};var np=self.navigator&&Object.getPrototypeOf(self.navigator);if(np){dg(np,'userAgent','$escapedUa');dg(np,'appVersion','$appVersion');dg(np,'platform','$escapedJsPlatform');dg(np,'vendor','$escapedVendor');dg(np,'hardwareConcurrency',8);dg(np,'deviceMemory',8);dg(np,'maxTouchPoints',0);dg(np,'webdriver',false);}if($exposeClientHints&&typeof WorkerNavigator!=='undefined'&&self.navigator&&self.navigator.userAgentData){var up=Object.getPrototypeOf(self.navigator.userAgentData);if(up){var b=[{brand:'Not.A/Brand',version:'99'},{brand:'Chromium',version:'$majorVersion'},{brand:'Google Chrome',version:'$majorVersion'}];var f=[{brand:'Not.A/Brand',version:'99.0.0.0'},{brand:'Chromium',version:'$fullVersion'},{brand:'Google Chrome',version:'$fullVersion'}];dg(up,'brands',b);dg(up,'mobile',false);dg(up,'platform','$escapedPlatformHint');try{up.getHighEntropyValues=function(){return Promise.resolve({brands:b,mobile:false,platform:'$escapedPlatformHint',architecture:'$escapedArch',bitness:'64',model:'',platformVersion:'$escapedPlatformVersion',uaFullVersion:'$fullVersion',fullVersionList:f,wow64:false,formFactors:['Desktop']});};up.toJSON=function(){return {brands:b,mobile:false,platform:'$escapedPlatformHint'};};}catch(_){}}}else if(np){dg(np,'userAgentData',undefined);}if(typeof OffscreenCanvas!=='undefined'&&OffscreenCanvas.prototype&&OffscreenCanvas.prototype.getContext){var ogc=OffscreenCanvas.prototype.getContext;OffscreenCanvas.prototype.getContext=function(t,o){var c=ogc.apply(this,arguments);if(c&&(t==='webgl'||t==='webgl2'||t==='experimental-webgl')&&c.getParameter&&!c.__obGlPatched){try{c.__obGlPatched=true;var ogp=c.getParameter.bind(c);c.getParameter=function(p){if(p===37445)return '$escapedGlVendor';if(p===37446)return '$escapedGlRenderer';return ogp(p);};}catch(_){}}return c;};}}catch(_){}})();";
                        const PatchedWorker = function Worker(scriptUrl, options) {
                          const urlStr = String(scriptUrl || '');
                          if (urlStr.indexOf('blob:') === 0) {
                            pushTelFor(w, 'JS_API', 'SPOOFED', 'new Worker(blob)', 'shimmed desktop navigator + WebGL', '');
                            try {
                              const isModule = options && options.type === 'module';
                              const loaderLine = isModule
                                ? '\nimport ' + JSON.stringify(urlStr) + ';'
                                : '\nimportScripts(' + JSON.stringify(urlStr) + ');';
                              const wrappedBlob = new w.Blob([workerShim, loaderLine], { type: 'application/javascript' });
                              const wrappedUrl = w.URL.createObjectURL(wrappedBlob);
                              const worker = new OrigWorker(wrappedUrl, options);
                              setTimeout(function() { try { w.URL.revokeObjectURL(wrappedUrl); } catch (_) {} }, 10000);
                              return worker;
                            } catch (_) {}
                          } else {
                            pushTelFor(w, 'JS_API', 'WARNING', 'new Worker(external)', urlStr.slice(0, 110), 'External script worker uses native WebView navigator');
                          }
                          return new OrigWorker(scriptUrl, options);
                        };
                        PatchedWorker.prototype = OrigWorker.prototype;
                        defineValue(w, 'Worker', PatchedWorker);
                      }
                    } catch (_) {}

                    // 6. Standard Desktop Chrome PDF Plugins & MimeTypes
                    try {
                      const pluginNames = [
                        'PDF Viewer',
                        'Chrome PDF Viewer',
                        'Chromium PDF Viewer',
                        'Microsoft Edge PDF Viewer',
                        'WebKit built-in PDF'
                      ];
                      const fakeMime = {
                        type: 'application/pdf',
                        suffixes: 'pdf',
                        description: 'Portable Document Format'
                      };
                      const fakePlugins = pluginNames.map(function(name) {
                        const pProto = typeof w.Plugin !== 'undefined' ? w.Plugin.prototype : w.Object.prototype;
                        const p = w.Object.create(pProto);
                        defineGetter(p, 'name', name, null);
                        defineGetter(p, 'filename', 'internal-pdf-viewer', null);
                        defineGetter(p, 'description', 'Portable Document Format', null);
                        defineGetter(p, 'length', 1, null);
                        defineValue(p, 0, fakeMime);
                        defineValue(p, 'item', function(i) { return i === 0 ? fakeMime : null; });
                        defineValue(p, 'namedItem', function(n) { return n === 'application/pdf' ? fakeMime : null; });
                        return p;
                      });
                      const paProto = typeof w.PluginArray !== 'undefined' ? w.PluginArray.prototype : w.Object.prototype;
                      const pluginArray = w.Object.create(paProto);
                      fakePlugins.forEach(function(p, idx) {
                        defineValue(pluginArray, idx, p);
                        defineValue(pluginArray, p.name, p);
                      });
                      defineGetter(pluginArray, 'length', fakePlugins.length, null);
                      defineValue(pluginArray, 'item', function(i) { return fakePlugins[i] || null; });
                      defineValue(pluginArray, 'namedItem', function(n) { return pluginArray[n] || null; });
                      defineValue(pluginArray, 'refresh', function() {});
                      defineValue(pluginArray, w.Symbol.iterator, function() { return fakePlugins[w.Symbol.iterator](); });
                      defineGetter(navProto, 'plugins', pluginArray, 'JS_API');

                      const mimeProto = typeof w.MimeType !== 'undefined' ? w.MimeType.prototype : w.Object.prototype;
                      const makeMime = function(t) {
                        const m = w.Object.create(mimeProto);
                        defineGetter(m, 'type', t, null);
                        defineGetter(m, 'suffixes', 'pdf', null);
                        defineGetter(m, 'description', 'Portable Document Format', null);
                        defineGetter(m, 'enabledPlugin', fakePlugins[0], null);
                        return m;
                      };
                      const mimeTypes = [makeMime('application/pdf'), makeMime('text/pdf')];
                      const maProto = typeof w.MimeTypeArray !== 'undefined' ? w.MimeTypeArray.prototype : w.Object.prototype;
                      const mimeArray = w.Object.create(maProto);
                      mimeTypes.forEach(function(m, idx) {
                        defineValue(mimeArray, idx, m);
                        defineValue(mimeArray, m.type, m);
                      });
                      defineGetter(mimeArray, 'length', mimeTypes.length, null);
                      defineValue(mimeArray, 'item', function(i) { return mimeTypes[i] || null; });
                      defineValue(mimeArray, 'namedItem', function(n) { return mimeArray[n] || null; });
                      defineValue(mimeArray, w.Symbol.iterator, function() { return mimeTypes[w.Symbol.iterator](); });
                      defineGetter(navProto, 'mimeTypes', mimeArray, null);
                    } catch (_) {}

                    // 7. OS Desktop SpeechSynthesis Voices
                    try {
                      if (w.speechSynthesis && typeof w.speechSynthesis.getVoices === 'function') {
                        const osVoices = $voicesJs;
                        defineValue(w.speechSynthesis, 'getVoices', function() { return osVoices; });
                      }
                    } catch (_) {}

                    // 8. WebGL & OffscreenCanvas GPU Vendor / Renderer Masking
                    const patchWebGl = function(ctor, label) {
                      if (!ctor || !ctor.prototype || typeof ctor.prototype.getParameter !== 'function') return;
                      const origGetParam = ctor.prototype.getParameter;
                      defineValue(ctor.prototype, 'getParameter', function(param) {
                        if (param === 37445) {
                          pushTelFor(w, 'JS_API', 'SPOOFED', label + '.UNMASKED_VENDOR', '$escapedGlVendor', '');
                          return '$escapedGlVendor';
                        }
                        if (param === 37446) {
                          pushTelFor(w, 'JS_API', 'SPOOFED', label + '.UNMASKED_RENDERER', '$escapedGlRenderer', '');
                          return '$escapedGlRenderer';
                        }
                        return origGetParam.apply(this, arguments);
                      });
                    };
                    if (typeof w.WebGLRenderingContext !== 'undefined') patchWebGl(w.WebGLRenderingContext, 'WebGL');
                    if (typeof w.WebGL2RenderingContext !== 'undefined') patchWebGl(w.WebGL2RenderingContext, 'WebGL2');
                    try {
                      if (w.OffscreenCanvas && w.OffscreenCanvas.prototype && typeof w.OffscreenCanvas.prototype.getContext === 'function') {
                        const origOffGet = w.OffscreenCanvas.prototype.getContext;
                        defineValue(w.OffscreenCanvas.prototype, 'getContext', function getContext(type) {
                          const ctx = origOffGet.apply(this, arguments);
                          if (ctx && (type === 'webgl' || type === 'webgl2' || type === 'experimental-webgl') && ctx.getParameter && !ctx.__obOffGlPatched) {
                            try {
                              ctx.__obOffGlPatched = true;
                              const origP = ctx.getParameter.bind(ctx);
                              ctx.getParameter = markNative(function(param) {
                                if (param === 37445) {
                                  pushTelFor(w, 'JS_API', 'SPOOFED', 'OffscreenCanvas.UNMASKED_VENDOR', '$escapedGlVendor', '');
                                  return '$escapedGlVendor';
                                }
                                if (param === 37446) {
                                  pushTelFor(w, 'JS_API', 'SPOOFED', 'OffscreenCanvas.UNMASKED_RENDERER', '$escapedGlRenderer', '');
                                  return '$escapedGlRenderer';
                                }
                                return origP(param);
                              }, 'getParameter');
                            } catch (_) {}
                          }
                          return ctx;
                        });
                      }
                    } catch (_) {}

                    // 8b. Pass-through fetch & XMLHttpRequest status telemetry (zero payloads/headers/cookies)
                    try {
                      if (typeof w.__obNetErrorCount === 'undefined') {
                        try { Object.defineProperty(w, '__obNetErrorCount', { value: 0, writable: true, configurable: true, enumerable: false }); } catch (_) { w.__obNetErrorCount = 0; }
                      }
                      const sanitizeNetUrl = function(rawInput) {
                        try {
                          const s = String(rawInput || '').trim();
                          if (!s || /^data:/i.test(s) || /^blob:/i.test(s)) return '';
                          const base = (w.location && w.location.href) ? w.location.href : undefined;
                          const u = new w.URL(s, base);
                          return (u.origin + u.pathname).slice(0, 120);
                        } catch (_) {
                          const cleaned = String(rawInput || '').split('?')[0].split('#')[0];
                          return /^data:/i.test(cleaned) || /^blob:/i.test(cleaned) ? '' : cleaned.slice(0, 120);
                        }
                      };
                      const bumpNetError = function() {
                        try { w.__obNetErrorCount = Number(w.__obNetErrorCount || 0) + 1; } catch (_) {}
                      };
                      if (typeof w.fetch === 'function' && !w.fetch.__obWrapped) {
                        const origFetch = w.fetch;
                        const wrappedFetch = function fetch(input, init) {
                          const callerHint = captureCaller(w);
                          let reqUrl = '';
                          let method = 'GET';
                          try {
                            reqUrl = sanitizeNetUrl(typeof input === 'string' ? input : (input && input.url ? input.url : ''));
                            method = String((init && init.method) || (input && input.method) || 'GET').toUpperCase().slice(0, 12);
                          } catch (_) {}
                          const p = origFetch.apply(this, arguments);
                          if (reqUrl && p && typeof p.then === 'function') {
                            p.then(function(resp) {
                              try {
                                const code = resp ? Number(resp.status || 0) : 0;
                                const isErr = code >= 400 || code === 0;
                                if (isErr) bumpNetError();
                                pushTelFor(w, 'HEADER_REDIRECT', isErr ? 'WARNING' : 'SPOOFED', 'fetch ' + method + ' ' + code, reqUrl, isErr ? 'HTTP error response' : 'pass-through', callerHint);
                              } catch (_) {}
                            }, function() {
                              try {
                                bumpNetError();
                                pushTelFor(w, 'HEADER_REDIRECT', 'WARNING', 'fetch ' + method + ' ERR', reqUrl, 'network failure', callerHint);
                              } catch (_) {}
                            });
                          }
                          return p;
                        };
                        try { wrappedFetch.__obWrapped = true; } catch (_) {}
                        defineValue(w, 'fetch', wrappedFetch);
                      }
                      if (typeof w.XMLHttpRequest === 'function' && w.XMLHttpRequest.prototype && !w.XMLHttpRequest.prototype.__obXhrHooked) {
                        const xhrProto = w.XMLHttpRequest.prototype;
                        const origOpen = xhrProto.open;
                        const origSend = xhrProto.send;
                        defineValue(xhrProto, 'open', function open(method, url) {
                          try {
                            this.__obXhrMeta = {
                              method: String(method || 'GET').toUpperCase().slice(0, 12),
                              url: sanitizeNetUrl(url)
                            };
                          } catch (_) {}
                          return origOpen.apply(this, arguments);
                        });
                        defineValue(xhrProto, 'send', function send() {
                          try {
                            const meta = this.__obXhrMeta;
                            if (meta && meta.url) {
                              const callerHint = captureCaller(w);
                              this.addEventListener('loadend', function() {
                                try {
                                  const code = Number(this.status || 0);
                                  const isErr = code >= 400 || code === 0;
                                  if (isErr) bumpNetError();
                                  pushTelFor(w, 'HEADER_REDIRECT', isErr ? 'WARNING' : 'SPOOFED', 'XHR ' + meta.method + ' ' + code, meta.url, isErr ? 'HTTP error response' : 'pass-through', callerHint);
                                } catch (_) {}
                              }, { once: true });
                            }
                          } catch (_) {}
                          return origSend.apply(this, arguments);
                        });
                        try { Object.defineProperty(xhrProto, '__obXhrHooked', { value: true, configurable: true, enumerable: false }); } catch (_) {}
                      }
                    } catch (_) {}

                    // 9. Immediate <head> Viewport Injection + MutationObserver + Iframe Scanner
                    const ensureDesktopViewport = function() {
                      try {
                        const doc = w.document;
                        if (!doc || !doc.head) return false;
                        const DESKTOP_VP = 'width=1280, user-scalable=yes';
                        const metas = doc.querySelectorAll('meta[name="viewport" i]');
                        if (metas.length === 0) {
                          const m = doc.createElement('meta');
                          m.setAttribute('name', 'viewport');
                          m.setAttribute('content', DESKTOP_VP);
                          doc.head.appendChild(m);
                        } else {
                          for (let i = 0; i < metas.length; i++) {
                            const c = (metas[i].getAttribute('content') || '').toLowerCase();
                            if (c.indexOf('device-width') !== -1 || c.indexOf('width=1280') === -1) {
                              metas[i].setAttribute('content', DESKTOP_VP);
                            }
                          }
                        }
                        return true;
                      } catch (_) { return false; }
                    };
                    if (w.document) {
                      ensureDesktopViewport();
                      if (typeof w.MutationObserver !== 'undefined') {
                        const vpObserver = new w.MutationObserver(function(mutations) {
                          ensureDesktopViewport();
                          for (let i = 0; i < mutations.length; i++) {
                            const added = mutations[i].addedNodes;
                            if (!added) continue;
                            for (let j = 0; j < added.length; j++) {
                              const node = added[j];
                              if (node && node.tagName === 'IFRAME') {
                                try {
                                  const cw = node.contentWindow;
                                  if (cw) {
                                    if (!cw.__openBrowserDesktopApplied) patchWindow(cw);
                                    installCssInWindow(cw);
                                  }
                                } catch (_) {}
                                try {
                                  if (!node.__obLoadHooked) {
                                    node.__obLoadHooked = true;
                                    node.addEventListener('load', function() {
                                      try {
                                        const lcw = node.contentWindow;
                                        if (lcw) {
                                          if (!lcw.__openBrowserDesktopApplied) patchWindow(lcw);
                                          installCssInWindow(lcw);
                                        }
                                      } catch (_) {}
                                    });
                                  }
                                } catch (_) {}
                              }
                            }
                          }
                        });
                        const root = w.document.documentElement || w.document;
                        try {
                          vpObserver.observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
                        } catch (_) {}
                      }
                      if (w.document.readyState === 'loading') {
                        w.document.addEventListener('DOMContentLoaded', ensureDesktopViewport, { once: true });
                      }
                    }
                  } catch (_) {}
                };

                patchWindow(window);
                installCssInWindow(window);
              } catch (_) {}
            })();
        """.trimIndent()
    }
}

