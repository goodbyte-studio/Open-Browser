package com.example.core.model

import androidx.compose.runtime.Immutable

const val HOME_URL = "about:home"

enum class SiteMode {
    DESKTOP,
    MOBILE,
}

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
