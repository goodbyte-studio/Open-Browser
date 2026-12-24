package com.example.engine.privacy

import java.net.URI

data class SubdomainRewriteResult(
    val rewrittenUrl: String,
    val originalHost: String,
    val desktopHost: String,
)

/**
 * Rewrites mobile-only subdomains (`m.*`, `mobile.*`, `wap.*`, `touch.*`, and localized
 * `<lang>.m.*` variants) to desktop URLs when Desktop mode is active, with a built-in
 * redirect-loop breaker so sites that forcibly bounce back do not loop indefinitely.
 */
object MobileSubdomainRewriter {

    private val MOBILE_LEADING_PREFIXES = setOf("m", "mobile", "wap", "touch")

    private val TWO_PART_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "gov.uk", "ac.uk",
        "co.in", "net.in", "org.in", "firm.in",
        "com.au", "net.au", "org.au",
        "com.br", "com.mx", "com.ar", "com.tr",
        "co.jp", "ne.jp", "or.jp",
        "co.kr", "or.kr",
        "co.za", "co.nz", "co.id",
    )

    private const val LOOP_WINDOW_MS = 15_000L

    /**
     * Pure helper returning a rewritten desktop URL if [rawUrl] targets a mobile subdomain,
     * or null when no rewrite applies. Preserves path, query parameters, and fragment.
     */
    fun rewriteIfMobile(rawUrl: String?): SubdomainRewriteResult? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.trim() ?: return null
        if (host.isEmpty()) return null

        val desktopHost = toDesktopHost(host) ?: return null
        if (desktopHost == host) return null
        val lowerPathAndQuery = "${uri.rawPath.orEmpty()}?${uri.rawQuery.orEmpty()}".lowercase()
        if (lowerPathAndQuery.contains("/oauth") ||
            lowerPathAndQuery.contains("/auth/callback") ||
            lowerPathAndQuery.contains("redirect_uri=") ||
            lowerPathAndQuery.contains("saml")
        ) {
            return null
        }

        val userInfoPart = uri.rawUserInfo?.let { "$it@" }.orEmpty()
        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        val pathPart = uri.rawPath.orEmpty()
        val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
        val fragmentPart = uri.rawFragment?.let { "#$it" }.orEmpty()
        val rebuilt = "$scheme://$userInfoPart$desktopHost$portPart$pathPart$queryPart$fragmentPart"

        return SubdomainRewriteResult(
            rewrittenUrl = rebuilt,
            originalHost = host,
            desktopHost = desktopHost,
        )
    }

    internal fun toDesktopHost(host: String): String? {
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size < 3) return null

        val first = labels[0]
        val second = labels[1]

        val candidateLabels = when {
            first in MOBILE_LEADING_PREFIXES -> labels.drop(1)
            // Localized Wikipedia-style pattern: en.m.wikipedia.org -> en.wikipedia.org
            second == "m" && first.length in 2..3 && labels.size >= 4 ->
                listOf(first) + labels.drop(2)
            else -> return null
        }

        if (candidateLabels.size < 2) return null
        val candidateHost = candidateLabels.joinToString(".")
        if (candidateHost in TWO_PART_PUBLIC_SUFFIXES) return null

        return candidateHost
    }
}

/**
 * Per-session redirect-loop guard tracking desktop targets recently rewritten from mobile
 * hosts. If a server redirects right back to the original mobile subdomain within 15 seconds,
 * further rewrites for that pair are temporarily bypassed to avoid infinite reload loops.
 */
class SubdomainRewriteLoopGuard(
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
) {
    private val recentRewritesMs = mutableMapOf<String, Long>()
    private val bypassedPairsUntilMs = mutableMapOf<String, Long>()

    fun tryRewrite(rawUrl: String?): SubdomainRewriteResult? {
        val match = MobileSubdomainRewriter.rewriteIfMobile(rawUrl) ?: return null
        val now = timeProviderMs()
        val key = "${match.originalHost}->${match.desktopHost}"

        val bypassUntil = bypassedPairsUntilMs[key]
        if (bypassUntil != null) {
            if (now < bypassUntil) return null
            bypassedPairsUntilMs.remove(key)
        }

        val lastAttempt = recentRewritesMs[key]
        if (lastAttempt != null && (now - lastAttempt) <= 15_000L) {
            // Site redirected back to m.* immediately after rewrite — bypass for 60s
            bypassedPairsUntilMs[key] = now + 60_000L
            recentRewritesMs.remove(key)
            return null
        }

        recentRewritesMs[key] = now
        return match
    }

    fun reset() {
        recentRewritesMs.clear()
        bypassedPairsUntilMs.clear()
    }
}
