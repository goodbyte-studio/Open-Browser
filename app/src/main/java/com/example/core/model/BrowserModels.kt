package com.example.core.model

import androidx.compose.runtime.Immutable

const val HOME_URL = "about:home"

enum class SiteMode {
    DESKTOP,
    MOBILE,
}

enum class BrowserIdentityPreset(
    val displayName: String,
    val shortCode: String,
    val subtitle: String,
    val defaultUsesDesktopLayout: Boolean,
) {
    WINDOWS(
        displayName = "Windows",
        shortCode = "WIN",
        subtitle = "Chrome on Windows 11 · Desktop 1280×800",
        defaultUsesDesktopLayout = true,
    ),
    MACOS(
        displayName = "macOS",
        shortCode = "MAC",
        subtitle = "Chrome on macOS · Desktop 1280×800",
        defaultUsesDesktopLayout = true,
    ),
    LINUX(
        displayName = "Linux",
        shortCode = "LNX",
        subtitle = "Chrome on Linux · Desktop 1280×800",
        defaultUsesDesktopLayout = true,
    ),
    ANDROID(
        displayName = "Android",
        shortCode = "AND",
        subtitle = "Chrome on Android · Mobile layout",
        defaultUsesDesktopLayout = false,
    ),
    IPHONE(
        displayName = "iPhone",
        shortCode = "iOS",
        subtitle = "Safari on iOS · Mobile layout",
        defaultUsesDesktopLayout = false,
    ),
    CUSTOM(
        displayName = "Custom",
        shortCode = "CST",
        subtitle = "Custom User-Agent string",
        defaultUsesDesktopLayout = true,
    ),
}

@Immutable
data class BrowserIdentitySelection(
    val preset: BrowserIdentityPreset = BrowserIdentityPreset.WINDOWS,
    val customUserAgent: String = "",
    val customUsesDesktopLayout: Boolean = true,
) {
    val effectiveDesktopLayout: Boolean
        get() = when (preset) {
            BrowserIdentityPreset.CUSTOM -> customUsesDesktopLayout
            else -> preset.defaultUsesDesktopLayout
        }

    val effectiveSiteMode: SiteMode
        get() = if (effectiveDesktopLayout) SiteMode.DESKTOP else SiteMode.MOBILE

    val compactBadge: String
        get() = preset.shortCode

    val displayLabel: String
        get() = when (preset) {
            BrowserIdentityPreset.CUSTOM ->
                if (customUsesDesktopLayout) "Custom · Desktop" else "Custom · Mobile"
            else -> preset.displayName
        }

    fun toStorageString(): String {
        val cleanUa = sanitizeCustomUserAgent(customUserAgent)
        return "${preset.name}|$customUsesDesktopLayout|$cleanUa"
    }

    companion object {
        fun fromSiteMode(mode: SiteMode): BrowserIdentitySelection =
            if (mode == SiteMode.DESKTOP) {
                BrowserIdentitySelection(preset = BrowserIdentityPreset.WINDOWS)
            } else {
                BrowserIdentitySelection(preset = BrowserIdentityPreset.ANDROID)
            }

        fun sanitizeCustomUserAgent(raw: String): String =
            raw.replace('\r', ' ')
                .replace('\n', ' ')
                .trim()
                .take(512)

        fun isValidCustomUserAgent(raw: String): Boolean {
            val clean = sanitizeCustomUserAgent(raw)
            return clean.length >= 8 && clean.none { it.isISOControl() }
        }

        fun fromStorageString(raw: String?): BrowserIdentitySelection? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split('|', limit = 3)
            val preset = runCatching { BrowserIdentityPreset.valueOf(parts[0].trim()) }.getOrNull()
                ?: return null
            val desktopFlag = parts.getOrNull(1)?.toBooleanStrictOrNull()
                ?: preset.defaultUsesDesktopLayout
            val ua = sanitizeCustomUserAgent(parts.getOrNull(2).orEmpty())
            return BrowserIdentitySelection(
                preset = preset,
                customUserAgent = ua,
                customUsesDesktopLayout = desktopFlag,
            )
        }
    }
}

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

val ALLOWED_TEXT_ZOOM_PERCENTAGES = listOf(90, 100, 110, 125, 150)

enum class SecurityState {
    HOME,
    SECURE,
    INSECURE,
    ERROR,
}

enum class SearchEngine(
    val displayName: String,
    val searchUrlPrefix: String,
) {
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        searchUrlPrefix = "https://duckduckgo.com/?q=",
    ),
    GOOGLE(
        displayName = "Google",
        searchUrlPrefix = "https://www.google.com/search?q=",
    ),
    BING(
        displayName = "Bing",
        searchUrlPrefix = "https://www.bing.com/search?q=",
    ),
    BRAVE(
        displayName = "Brave",
        searchUrlPrefix = "https://search.brave.com/search?q=",
    ),
}

@Immutable
data class QuickLink(
    val title: String,
    val subtitle: String,
    val url: String,
    val monogram: String,
)

val DefaultQuickLinks = listOf(
    QuickLink("DuckDuckGo", "Private search", "https://duckduckgo.com", "D"),
    QuickLink("Wikipedia", "Encyclopedia", "https://www.wikipedia.org", "W"),
    QuickLink("GitHub", "Desktop code web", "https://github.com", "G"),
    QuickLink("MDN Docs", "Web standards", "https://developer.mozilla.org", "M"),
    QuickLink("Hacker News", "Tech & dev news", "https://news.ycombinator.com", "Y"),
    QuickLink("Example", "Test layout", "https://example.com", "E"),
)

@Immutable
data class BrowserError(
    val title: String,
    val description: String,
    val failingUrl: String,
    val isSslError: Boolean = false,
)

@Immutable
data class FindInPageState(
    val isActive: Boolean = false,
    val query: String = "",
    val activeMatchIndex: Int = 0,
    val totalMatches: Int = 0,
)

@Immutable
data class EngineInfoSnapshot(
    val engineName: String = "Android System WebView (Chromium)",
    val packageName: String = "Unknown",
    val versionName: String = "Unknown",
    val desktopUserAgent: String = "",
    val supportsUserAgentMetadata: Boolean = false,
    val supportsDocumentStartScript: Boolean = false,
    val supportsAlgorithmicDarkening: Boolean = false,
    val supportsMultiWindowPopupRouting: Boolean = true,
    val supportsScopedUserscripts: Boolean = false,
    val supportsMultiProfile: Boolean = false,
)

@Immutable
data class DownloadRequest(
    val url: String,
    val userAgent: String?,
    val contentDisposition: String?,
    val mimeType: String?,
)

sealed interface JsDialogState {
    val message: String

    data class Alert(
        override val message: String,
        val onDismiss: () -> Unit,
    ) : JsDialogState

    data class Confirm(
        override val message: String,
        val onResult: (Boolean) -> Unit,
    ) : JsDialogState

    data class Prompt(
        override val message: String,
        val defaultValue: String,
        val onResult: (String?) -> Unit,
    ) : JsDialogState
}
