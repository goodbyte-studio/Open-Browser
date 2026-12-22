package com.example.core.url

import com.example.core.model.HOME_URL
import com.example.core.model.SearchEngine
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object UrlResolver {

    private val ipv4Regex = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d+)?(/.*)?$""")
    private val localhostRegex = Regex("""^localhost(:\d+)?(/.*)?$""", RegexOption.IGNORE_CASE)
    private val domainRegex = Regex(
        """^([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(:\d+)?(/.*)?$"""
    )

    fun resolve(rawInput: String, searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return HOME_URL
        if (trimmed.equals(HOME_URL, ignoreCase = true)) return HOME_URL

        val lower = trimmed.lowercase()
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return trimmed
        }

        val hasWhitespace = trimmed.any { it.isWhitespace() }
        if (!hasWhitespace) {
            if (localhostRegex.matches(trimmed) || ipv4Regex.matches(trimmed)) {
                return "http://$trimmed"
            }
            if (domainRegex.matches(trimmed)) {
                return "https://$trimmed"
            }
        }

        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return "${searchEngine.searchUrlPrefix}$encoded"
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank() || url.equals(HOME_URL, ignoreCase = true)) return null
        return try {
            val normalized = if (url.contains("://")) url else "https://$url"
            val host = URI(normalized).host?.lowercase()?.trim()
            if (host.isNullOrEmpty()) null else host.removePrefix("www.")
        } catch (_: Exception) {
            null
        }
    }

    fun formatDisplayHost(url: String): String {
        if (url.equals(HOME_URL, ignoreCase = true)) return ""
        return extractHost(url) ?: url
    }

    fun extractOrigin(url: String?): String? {
        if (url.isNullOrBlank() || url.equals(HOME_URL, ignoreCase = true)) return null
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase() ?: return null
            val port = if (uri.port != -1 &&
                !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
            ) {
                ":${uri.port}"
            } else {
                ""
            }
            "$scheme://$host$port"
        } catch (_: Exception) {
            null
        }
    }

    fun normalizeBookmarkUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase() ?: return withScheme
            val host = uri.host?.lowercase() ?: return withScheme
            val port = if (uri.port != -1 &&
                !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
            ) {
                ":${uri.port}"
            } else {
                ""
            }
            val rawPath = uri.rawPath.orEmpty().let {
                if (it == "/") "" else it.trimEnd('/')
            }
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            "$scheme://$host$port$rawPath$query"
        } catch (_: Exception) {
            withScheme.trimEnd('/')
        }
    }

    fun isSecureUrl(url: String?): Boolean =
        url?.startsWith("https://", ignoreCase = true) == true
}
