package com.example.engine.diagnostics

import com.example.core.model.EngineInfoSnapshot
import com.example.engine.LivePageDiagnostics
import com.example.engine.PageConsoleEntry
import com.example.engine.privacy.BlockedTrackerEntry
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Redacts cookies, bearer tokens, JWTs, OAuth codes, and sensitive query/header values
 * before detection logs are displayed or copied/exported by the user.
 */
object LogRedactor {

    private val SENSITIVE_HEADER_KEYS = setOf(
        "cookie",
        "cookie2",
        "set-cookie",
        "set-cookie2",
        "authorization",
        "proxy-authorization",
        "x-auth-token",
        "x-csrf-token",
        "x-xsrf-token",
        "x-api-key",
        "x-session-id",
        "x-access-token",
    )

    private val SENSITIVE_QUERY_KEYS = setOf(
        "token",
        "access_token",
        "id_token",
        "refresh_token",
        "code",
        "state",
        "nonce",
        "session",
        "sessionid",
        "session_id",
        "sid",
        "auth",
        "secret",
        "client_secret",
        "password",
        "passwd",
        "pwd",
        "key",
        "api_key",
        "apikey",
        "sig",
        "signature",
        "jwt",
        "oauth_token",
        "ticket",
        "email",
    )

    private val JWT_REGEX = Regex("""eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]*""")
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val KV_SECRET_REGEX = Regex(
        """(?i)\b(cookie|set-cookie|authorization|token|access_token|id_token|refresh_token|code|state|session|sessionid|sid|secret|password|apikey|api_key)\s*([=:])\s*([^\s;,&"'`]{4,})"""
    )
    private val LABELED_COORD_REGEX = Regex(
        """(?i)\b(lat(?:itude)?|lng|lon(?:gitude)?)\s*([=:])\s*-?\d{1,3}(?:\.\d+)?"""
    )
    private val COORD_PAIR_REGEX = Regex(
        """(?<!\d)-?\d{1,2}\.\d{3,}\s*,\s*-?\d{1,3}\.\d{3,}(?!\d)"""
    )

    fun sanitizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching { URI(trimmed) }.getOrNull()
        val rawQuery = parsed?.rawQuery
        if (parsed == null || rawQuery.isNullOrBlank()) {
            return redactFreeText(trimmed)
        }
        val redactedParams = rawQuery.split('&').joinToString("&") { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) {
                pair
            } else {
                val key = pair.substring(0, eqIdx)
                val normKey = key.lowercase(Locale.US)
                if (normKey in SENSITIVE_QUERY_KEYS ||
                    normKey.contains("token") ||
                    normKey.contains("secret") ||
                    normKey.contains("password") ||
                    normKey.contains("session")
                ) {
                    "$key=[REDACTED]"
                } else {
                    "$key=${redactFreeText(pair.substring(eqIdx + 1))}"
                }
            }
        }
        return buildString {
            if (!parsed.scheme.isNullOrBlank()) {
                append(parsed.scheme).append("://")
            }
            if (!parsed.rawAuthority.isNullOrBlank()) {
                append(parsed.rawAuthority)
            }
            append(parsed.rawPath.orEmpty())
            if (redactedParams.isNotEmpty()) {
                append('?').append(redactedParams)
            }
            if (!parsed.rawFragment.isNullOrBlank()) {
                append('#').append("[REDACTED_FRAGMENT]")
            }
        }
    }

    fun sanitizeHeaderMap(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(headers.size)
        for ((k, v) in headers) {
            val normKey = k.trim().lowercase(Locale.US)
            out[k] = when {
                normKey in SENSITIVE_HEADER_KEYS ||
                    normKey.contains("cookie") ||
                    normKey.contains("token") ||
                    normKey.contains("auth") ||
                    normKey.contains("secret") -> "[REDACTED]"
                normKey == "referer" || normKey == "origin" -> sanitizeUrl(v)
                else -> redactFreeText(v)
            }
        }
        return out
    }

    fun redactFreeText(raw: String): String {
        if (raw.isEmpty()) return ""
        var s = raw
        s = JWT_REGEX.replace(s, "[REDACTED_JWT]")
        s = BEARER_REGEX.replace(s, "Bearer [REDACTED]")
        s = KV_SECRET_REGEX.replace(s) { match ->
            val key = match.groupValues[1]
            val sep = match.groupValues[2]
            "$key$sep[REDACTED]"
        }
        return s
    }

    fun sanitizeCaller(rawCaller: String): String {
        val trimmed = rawCaller.trim()
        if (trimmed.isEmpty()) return ""
        // Strip any query string / fragment from script URLs inside caller labels (e.g. app.js?token=...:12)
        val noQuery = trimmed
            .replace(Regex("""\?[^:\s)]*"""), "")
            .replace(Regex("""#[^:\s)]*"""), "")
        return redactFreeText(noQuery).take(80)
    }

    fun redactCoordinates(raw: String): String {
        if (raw.isEmpty()) return ""
        var s = LABELED_COORD_REGEX.replace(raw) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED_COORD]"
        }
        s = COORD_PAIR_REGEX.replace(s, "[REDACTED_COORDS]")
        return s
    }

    fun sanitizeEntry(entry: DetectionLogEntry): DetectionLogEntry {
        val cleanValue = if (entry.target.contains("url", ignoreCase = true) ||
            entry.observedValue.startsWith("http", ignoreCase = true)
        ) {
            sanitizeUrl(entry.observedValue)
        } else {
            redactFreeText(entry.observedValue)
        }
        val cleanDetail = redactFreeText(entry.detail)
        val isLocation = entry.category == DetectionCategory.LOCATION
        return entry.copy(
            frame = redactFreeText(entry.frame),
            target = redactFreeText(entry.target),
            observedValue = if (isLocation) redactCoordinates(cleanValue) else cleanValue,
            detail = if (isLocation) redactCoordinates(cleanDetail) else cleanDetail,
            caller = sanitizeCaller(entry.caller),
        )
    }

    fun buildFormattedReport(
        currentUrl: String,
        isDesktopModeActive: Boolean,
        isDesktopShellEnabled: Boolean,
        rewrittenFromMobileHost: String?,
        engineInfo: EngineInfoSnapshot,
        diagnostics: LivePageDiagnostics?,
        entries: List<DetectionLogEntry>,
        blockedTrackers: List<BlockedTrackerEntry>,
        consoleLogs: List<PageConsoleEntry>,
        nowMs: Long = System.currentTimeMillis(),
        identityLabel: String? = null,
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("=== Open Browser Site Detection Log (Redacted) ===")
        sb.appendLine("Generated: ${fmt.format(Date(nowMs))}")
        sb.appendLine("URL: ${sanitizeUrl(currentUrl).ifBlank { "(Start Page)" }}")
        val modePart = if (isDesktopModeActive) "DESKTOP" else "MOBILE"
        val identityPart = identityLabel?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        sb.appendLine("Site Mode: $modePart$identityPart | Desktop Shell: ${if (isDesktopShellEnabled) "ON" else "OFF"}")
        if (!rewrittenFromMobileHost.isNullOrBlank()) {
            sb.appendLine("Subdomain Rewritten From: ${redactFreeText(rewrittenFromMobileHost)}")
        }
        sb.appendLine(
            "WebView: ${engineInfo.versionName} (${engineInfo.packageName}) | " +
                "UA-CH=${engineInfo.supportsUserAgentMetadata} | " +
                "DocStart=${engineInfo.supportsDocumentStartScript}"
        )
        sb.appendLine()

        if (diagnostics != null) {
            sb.appendLine("--- Live Runtime Probe ---")
            sb.appendLine("platform=${diagnostics.platform} | maxTouchPoints=${diagnostics.maxTouchPoints} | uaMobile=${diagnostics.uaMobile} (${diagnostics.uaDataClassName})")
            val clampedNote = if (diagnostics.rawInnerHeight > 0 && diagnostics.rawInnerHeight != diagnostics.innerHeight) {
                " [raw=${diagnostics.rawInnerWidth}x${diagnostics.rawInnerHeight} clamped]"
            } else {
                ""
            }
            sb.appendLine("viewport=${diagnostics.innerWidth}x${diagnostics.innerHeight}$clampedNote | client=${diagnostics.clientWidth}x${diagnostics.clientHeight} | meta=${diagnostics.viewport}")
            if (diagnostics.screenWidth > 0 || diagnostics.outerWidth > 0 || diagnostics.screenOrientation.isNotBlank()) {
                val depthSuffix = if (diagnostics.colorDepth > 0) " | colorDepth=${diagnostics.colorDepth}" else ""
                sb.appendLine("outer=${diagnostics.outerWidth}x${diagnostics.outerHeight} | screen=${diagnostics.screenWidth}x${diagnostics.screenHeight} | orientation=${diagnostics.screenOrientation.ifBlank { "unknown" }}$depthSuffix")
            }
            val mockSuffix = if (diagnostics.mockLocationActive) " | mockLocationActive=true" else " | mockLocationActive=false"
            if (diagnostics.languages.isNotBlank()) {
                sb.appendLine("languages=${redactFreeText(diagnostics.languages)} | networkErrors=${diagnostics.networkErrorCount}$mockSuffix")
            } else {
                sb.appendLine("networkErrors=${diagnostics.networkErrorCount}$mockSuffix")
            }
            sb.appendLine("ontouchstart=${diagnostics.hasOntouchstart} | TouchEvent=${diagnostics.hasTouchEvent} | matchMedia(pointer:fine)=${diagnostics.pointerFine} | matchMedia(hover:hover)=${diagnostics.hoverHover}")
            sb.appendLine("window.chrome=${diagnostics.hasWindowChrome} | connection.type=${diagnostics.connectionType} | nativeToStringOk=${diagnostics.nativeToStringOk}")
            sb.appendLine("cssPointerCoarse(Blink native)=${diagnostics.cssPointerCoarse} | cssRulesRewritten=${diagnostics.cssRulesRewrittenCount} | corsLockedCss=${diagnostics.corsBlockedStylesheetCount} | iframes=${diagnostics.iframeCount}")
            if (diagnostics.detectedBlockSignals.isNotEmpty()) {
                sb.appendLine("Block Signals Seen: ${diagnostics.detectedBlockSignals.joinToString(" | ") { redactFreeText(it) }}")
            }
            sb.appendLine("UA: ${redactFreeText(diagnostics.userAgent)}")
            sb.appendLine()
        }

        sb.appendLine("--- Detection Telemetry (${entries.size} entries) ---")
        if (entries.isEmpty()) {
            sb.appendLine("(No site detection events recorded yet)")
        } else {
            val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
            entries.forEach { raw ->
                val item = sanitizeEntry(raw)
                val ts = timeFmt.format(Date(item.timestampMs))
                val callerSuffix = if (item.caller.isNotBlank()) " [at ${item.caller}]" else ""
                val detailSuffix = if (item.detail.isNotBlank()) " — ${item.detail}" else ""
                sb.appendLine("[$ts] [${item.severity.label}] [${item.frame}] [${item.category.label}] ${item.target} = ${item.observedValue} (x${item.hitCount})$callerSuffix$detailSuffix")
            }
        }
        sb.appendLine()

        if (blockedTrackers.isNotEmpty()) {
            sb.appendLine("--- Blocked Trackers (${blockedTrackers.sumOf { it.count }}) ---")
            blockedTrackers.forEach { t ->
                sb.appendLine("- ${redactFreeText(t.host)} [${t.category.label}] x${t.count}")
            }
            sb.appendLine()
        }

        if (consoleLogs.isNotEmpty()) {
            sb.appendLine("--- Recent Page Console (${consoleLogs.size}) ---")
            consoleLogs.takeLast(20).forEach { c ->
                sb.appendLine("- [${c.level}] ${redactFreeText(c.source)}:${c.lineNumber} ${redactFreeText(c.message)}")
            }
        }
        return sb.toString().trimEnd()
    }
}
