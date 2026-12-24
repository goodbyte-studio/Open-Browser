package com.example.engine.privacy

import android.webkit.WebResourceResponse
import androidx.compose.runtime.Immutable
import com.example.core.url.UrlResolver
import java.io.ByteArrayInputStream
import java.net.URI

enum class TrackerCategory(val label: String) {
    FINGERPRINTING("Fingerprinting"),
    MOBILE_ATTRIBUTION("Mobile attribution"),
    ANALYTICS("Analytics & telemetry"),
    AD_TRACKER("Ad & cross-site tracker"),
}

@Immutable
data class TrackerMatch(
    val host: String,
    val matchedDomain: String,
    val category: TrackerCategory,
)

@Immutable
data class BlockedTrackerEntry(
    val host: String,
    val category: TrackerCategory,
    val count: Int = 1,
)

/**
 * Classifies and blocks third-party tracking, mobile-attribution, behavioral analytics, and
 * device-fingerprinting requests inside WebView while keeping primary page navigations,
 * first-party login scripts, OAuth providers, and CAPTCHA widgets untouched.
 */
object TrackerBlockerEngine {

    private val DOMAIN_RULES: Map<String, TrackerCategory> = linkedMapOf(
        // Device & browser fingerprinting telemetry
        "fpjs.io" to TrackerCategory.FINGERPRINTING,
        "fpnpmcdn.net" to TrackerCategory.FINGERPRINTING,
        "fingerprintjs.com" to TrackerCategory.FINGERPRINTING,
        "fingerprint.com" to TrackerCategory.FINGERPRINTING,
        "openfpcdn.io" to TrackerCategory.FINGERPRINTING,
        "online-metrix.net" to TrackerCategory.FINGERPRINTING,
        "threatmetrix.com" to TrackerCategory.FINGERPRINTING,
        "iovation.com" to TrackerCategory.FINGERPRINTING,
        "iesnare.com" to TrackerCategory.FINGERPRINTING,
        "clientjs.org" to TrackerCategory.FINGERPRINTING,
        "deviceinfo.me" to TrackerCategory.FINGERPRINTING,

        // Mobile attribution & app-detection SDKs
        "branch.io" to TrackerCategory.MOBILE_ATTRIBUTION,
        "app.link" to TrackerCategory.MOBILE_ATTRIBUTION,
        "bnc.lt" to TrackerCategory.MOBILE_ATTRIBUTION,
        "adjust.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "adjust.io" to TrackerCategory.MOBILE_ATTRIBUTION,
        "appsflyer.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "onelink.me" to TrackerCategory.MOBILE_ATTRIBUTION,
        "kochava.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "singular.net" to TrackerCategory.MOBILE_ATTRIBUTION,
        "tenjin.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "appmetrica.yandex.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "app-measurement.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "firebase-settings.crashlytics.com" to TrackerCategory.MOBILE_ATTRIBUTION,
        "page.link" to TrackerCategory.MOBILE_ATTRIBUTION,
        "smart.link" to TrackerCategory.MOBILE_ATTRIBUTION,

        // Behavioral analytics & session replay
        "google-analytics.com" to TrackerCategory.ANALYTICS,
        "googletagmanager.com" to TrackerCategory.ANALYTICS,
        "analytics.google.com" to TrackerCategory.ANALYTICS,
        "mixpanel.com" to TrackerCategory.ANALYTICS,
        "mxpnl.com" to TrackerCategory.ANALYTICS,
        "segment.io" to TrackerCategory.ANALYTICS,
        "segment.com" to TrackerCategory.ANALYTICS,
        "amplitude.com" to TrackerCategory.ANALYTICS,
        "hotjar.com" to TrackerCategory.ANALYTICS,
        "hotjar.io" to TrackerCategory.ANALYTICS,
        "fullstory.com" to TrackerCategory.ANALYTICS,
        "clarity.ms" to TrackerCategory.ANALYTICS,
        "mouseflow.com" to TrackerCategory.ANALYTICS,
        "crazyegg.com" to TrackerCategory.ANALYTICS,
        "heap.io" to TrackerCategory.ANALYTICS,
        "heapanalytics.com" to TrackerCategory.ANALYTICS,
        "logrocket.com" to TrackerCategory.ANALYTICS,
        "logrocket.io" to TrackerCategory.ANALYTICS,
        "matomo.cloud" to TrackerCategory.ANALYTICS,
        "mc.yandex.ru" to TrackerCategory.ANALYTICS,
        "connect.facebook.net" to TrackerCategory.ANALYTICS,
        "pixel.facebook.com" to TrackerCategory.ANALYTICS,
        "ads.linkedin.com" to TrackerCategory.ANALYTICS,
        "px.ads.linkedin.com" to TrackerCategory.ANALYTICS,
        "analytics.twitter.com" to TrackerCategory.ANALYTICS,
        "analytics.tiktok.com" to TrackerCategory.ANALYTICS,
        "sc-static.net" to TrackerCategory.ANALYTICS,
        "bat.bing.com" to TrackerCategory.ANALYTICS,

        // Ad & cross-site tracking networks
        "doubleclick.net" to TrackerCategory.AD_TRACKER,
        "googlesyndication.com" to TrackerCategory.AD_TRACKER,
        "googleadservices.com" to TrackerCategory.AD_TRACKER,
        "adnxs.com" to TrackerCategory.AD_TRACKER,
        "criteo.com" to TrackerCategory.AD_TRACKER,
        "criteo.net" to TrackerCategory.AD_TRACKER,
        "taboola.com" to TrackerCategory.AD_TRACKER,
        "outbrain.com" to TrackerCategory.AD_TRACKER,
        "pubmatic.com" to TrackerCategory.AD_TRACKER,
        "rubiconproject.com" to TrackerCategory.AD_TRACKER,
        "openx.net" to TrackerCategory.AD_TRACKER,
        "quantserve.com" to TrackerCategory.AD_TRACKER,
        "scorecardresearch.com" to TrackerCategory.AD_TRACKER,
        "demdex.net" to TrackerCategory.AD_TRACKER,
        "omtrdc.net" to TrackerCategory.AD_TRACKER,
        "krxd.net" to TrackerCategory.AD_TRACKER,
        "bluekai.com" to TrackerCategory.AD_TRACKER,
        "adsrvr.org" to TrackerCategory.AD_TRACKER,
        "moatads.com" to TrackerCategory.AD_TRACKER,
    )

    // Never block CAPTCHA, SSO/OAuth, payment, or Vercel/developer debugger domains
    private val SAFE_AUTH_AND_CAPTCHA_DOMAINS = setOf(
        "recaptcha.net",
        "hcaptcha.com",
        "challenges.cloudflare.com",
        "cloudflare.com",
        "accounts.google.com",
        "gstatic.com",
        "googleapis.com",
        "appleid.apple.com",
        "login.microsoftonline.com",
        "github.com",
        "auth0.com",
        "okta.com",
        "duosecurity.com",
        "clerk.com",
        "clerk.accounts.dev",
        "supabase.co",
        "firebaseapp.com",
        "vercel.live",
        "vercel.com",
        "vercel.app",
        "nextjs.org",
    )

    private val FINGERPRINT_PATH_KEYWORDS = listOf(
        "/fingerprintjs",
        "/fpjs",
        "/botd.",
        "device-fingerprint",
        "mobile-detect",
    )

    fun classifyRequest(
        requestUrl: String?,
        mainFrameUrl: String?,
        isForMainFrame: Boolean = false,
    ): TrackerMatch? {
        if (isForMainFrame || requestUrl.isNullOrBlank()) return null
        val uri = runCatching { URI(requestUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return null

        val reqHost = uri.host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: return null

        // Allow CAPTCHA & SSO auth widgets cleanly
        if (matchesDomainSet(reqHost, SAFE_AUTH_AND_CAPTCHA_DOMAINS) != null) return null

        // Never block first-party resources sharing the current site's host/domain
        val mainHost = UrlResolver.extractHost(mainFrameUrl)
        if (mainHost != null && isSameSiteOrSubdomain(reqHost, mainHost)) {
            return null
        }

        // 1. Check curated tracker & fingerprinter domain table
        val matchedRule = matchDomainRule(reqHost)
        if (matchedRule != null) {
            return TrackerMatch(
                host = reqHost,
                matchedDomain = matchedRule.first,
                category = matchedRule.second,
            )
        }

        // 2. Catch third-party CDN fingerprint bundles by explicit path token
        val lowerPath = uri.rawPath?.lowercase().orEmpty()
        if (FINGERPRINT_PATH_KEYWORDS.any { lowerPath.contains(it) }) {
            return TrackerMatch(
                host = reqHost,
                matchedDomain = reqHost,
                category = TrackerCategory.FINGERPRINTING,
            )
        }

        return null
    }

    fun buildEmptyBlockedResponse(requestUrl: String?): WebResourceResponse {
        val lower = requestUrl?.lowercase().orEmpty().substringBefore('?')
        val mimeType = when {
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".css") -> "text/css"
            else -> "text/plain"
        }
        val payload = when (mimeType) {
            "application/javascript" -> "/* blocked by Open browser */"
            "application/json" -> "{}"
            else -> ""
        }
        return WebResourceResponse(
            mimeType,
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(payload.toByteArray(Charsets.UTF_8)),
        )
    }

    private fun matchDomainRule(host: String): Pair<String, TrackerCategory>? {
        DOMAIN_RULES[host]?.let { return host to it }
        var dotIdx = host.indexOf('.')
        while (dotIdx != -1 && dotIdx + 1 < host.length) {
            val parent = host.substring(dotIdx + 1)
            DOMAIN_RULES[parent]?.let { return parent to it }
            dotIdx = host.indexOf('.', dotIdx + 1)
        }
        return null
    }

    private fun matchesDomainSet(host: String, set: Set<String>): String? {
        if (host in set) return host
        var dotIdx = host.indexOf('.')
        while (dotIdx != -1 && dotIdx + 1 < host.length) {
            val parent = host.substring(dotIdx + 1)
            if (parent in set) return parent
            dotIdx = host.indexOf('.', dotIdx + 1)
        }
        return null
    }

    private val TWO_PART_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "gov.uk", "ac.uk",
        "co.in", "net.in", "org.in", "firm.in",
        "com.au", "net.au", "org.au",
        "com.br", "com.mx", "com.ar", "com.tr",
        "co.jp", "ne.jp", "or.jp",
        "co.kr", "or.kr",
        "co.za", "co.nz", "co.id",
    )

    private fun isSameSiteOrSubdomain(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.endsWith(".$b") || b.endsWith(".$a")) return true
        val regA = registrableDomain(a)
        val regB = registrableDomain(b)
        return regA != null && regA == regB
    }

    private fun registrableDomain(host: String): String? {
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size < 2) return null
        val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
        return if (lastTwo in TWO_PART_PUBLIC_SUFFIXES && labels.size >= 3) {
            "${labels[labels.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }
}
