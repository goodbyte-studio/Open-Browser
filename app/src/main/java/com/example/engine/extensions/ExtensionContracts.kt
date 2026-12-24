package com.example.engine.extensions

import androidx.compose.runtime.Immutable

/**
 * Runtime contract decoupling the presentation layer from the underlying browser engine.
 * Allows future WebExtension-capable engines (e.g., GeckoView or custom Chromium builds)
 * to plug in without rewriting UI screens or Room repositories.
 */
interface BrowserExtensionHost {
    fun getCompatibilityProfile(): ExtensionCompatibilityProfile
    fun applyUserscripts(scripts: List<ActiveUserscript>)
}

@Immutable
data class ExtensionCompatibilityProfile(
    val engineName: String,
    val supportsFullChromeExtensions: Boolean,
    val supportsManifestV2: Boolean,
    val supportsManifestV3: Boolean,
    val supportsChromeWebStore: Boolean,
    val supportsBackgroundServiceWorkers: Boolean,
    val supportsScopedUserscripts: Boolean,
    val usesDocumentStartInjection: Boolean,
    val summaryNote: String,
)

@Immutable
data class ActiveUserscript(
    val id: Long,
    val name: String,
    val allowedOriginRules: Set<String>,
    val wrappedCode: String,
    val rawCode: String,
    val matchPatterns: List<String>,
)
