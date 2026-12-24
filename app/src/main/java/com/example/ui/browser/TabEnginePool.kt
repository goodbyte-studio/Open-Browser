package com.example.ui.browser

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.SiteMode
import com.example.engine.BrowserEngineCallbacks
import com.example.engine.extensions.ActiveUserscript
import com.example.engine.webview.AndroidWebViewEngine
import com.example.engine.webview.WebStorageSessionManager

/**
 * Manages a pool of independent [AndroidWebViewEngine] instances (one per open tab) inside a
 * single shared Android [FrameLayout] viewport so switching tabs preserves live DOM state,
 * scroll position, and navigation history while sharing cookies and WebStorage.
 *
 * Supports hibernation on Android memory pressure by saving [Bundle] state and releasing
 * idle background WebViews without losing the tab's URL/history.
 */
class TabEnginePool(
    private val context: Context,
    private val container: FrameLayout,
    private val callbacksFactory: (tabId: String) -> BrowserEngineCallbacks,
    private val defaultModeProvider: () -> SiteMode,
    private val defaultIdentityProvider: () -> BrowserIdentitySelection = {
        BrowserIdentitySelection.fromSiteMode(defaultModeProvider())
    },
    val thumbnailCache: TabThumbnailCache = TabThumbnailCache(),
) {
    private val engines = linkedMapOf<String, AndroidWebViewEngine>()
    private val incognitoTabIds = mutableSetOf<String>()
    private val savedTabStates = mutableMapOf<String, Bundle>()
    private var activeTabId: String? = null
    private var isDarkModeEnabled: Boolean = false
    private var textZoomPercent: Int = 100
    private var latestUserscripts: List<ActiveUserscript> = emptyList()
    private var latestGeolocationScript: String? = null

    fun getOrCreateEngine(tabId: String, isIncognito: Boolean = tabId in incognitoTabIds): AndroidWebViewEngine {
        engines[tabId]?.let { return it }
        if (isIncognito) {
            incognitoTabIds.add(tabId)
        }

        val initialIdentity = defaultIdentityProvider()
        val engine = AndroidWebViewEngine(
            context = context,
            callbacks = callbacksFactory(tabId),
            initialSiteMode = initialIdentity.effectiveSiteMode,
            initialIdentity = initialIdentity,
            isIncognito = isIncognito,
            initialTextZoomPercent = textZoomPercent,
        ).apply {
            setDarkModeEnabled(isDarkModeEnabled)
            applyGeolocationOverride(latestGeolocationScript)
            if (latestUserscripts.isNotEmpty() && !isIncognito) {
                applyUserscripts(latestUserscripts)
            }
            webView.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            webView.visibility = View.GONE
        }

        // Restore hibernated regular tab state if available
        if (!isIncognito) {
            savedTabStates.remove(tabId)?.let { bundle ->
                engine.restoreState(bundle)
            }
        }

        container.addView(engine.webView)
        engines[tabId] = engine
        return engine
    }

    fun getExistingEngine(tabId: String): AndroidWebViewEngine? = engines[tabId]

    fun getActiveEngine(): AndroidWebViewEngine? = activeTabId?.let { engines[it] }

    fun canActiveTabScrollUp(): Boolean = getActiveEngine()?.canScrollUp() ?: false

    fun captureTabThumbnail(tabId: String) {
        val engine = engines[tabId] ?: return
        if (engine.webView.visibility != View.VISIBLE) return
        val bitmap = engine.captureThumbnail() ?: return
        thumbnailCache.put(tabId, bitmap)
    }

    fun captureActiveThumbnail() {
        val currentId = activeTabId ?: return
        captureTabThumbnail(currentId)
    }

    fun activateTab(tabId: String, isIncognito: Boolean = tabId in incognitoTabIds): AndroidWebViewEngine {
        val previousId = activeTabId
        if (previousId != null && previousId != tabId) {
            engines[previousId]?.let { prev ->
                captureTabThumbnail(previousId)
                prev.flushCookies()
                prev.onPause()
                prev.webView.visibility = View.GONE
            }
        }
        activeTabId = tabId
        val next = getOrCreateEngine(tabId, isIncognito = isIncognito)
        next.webView.visibility = View.VISIBLE
        next.onResume()
        return next
    }

    fun setDarkModeEnabled(enabled: Boolean) {
        isDarkModeEnabled = enabled
        engines.values.forEach { it.setDarkModeEnabled(enabled) }
    }

    fun setTextZoomPercent(percent: Int) {
        textZoomPercent = percent
        engines.values.forEach { it.setTextZoom(percent) }
    }

    fun applyUserscripts(scripts: List<ActiveUserscript>) {
        latestUserscripts = scripts
        engines.values.forEach { engine ->
            if (!engine.isIncognito) {
                engine.applyUserscripts(scripts)
            }
        }
    }

    fun applyGeolocationOverride(script: String?) {
        latestGeolocationScript = script
        engines.values.forEach { engine ->
            engine.applyGeolocationOverride(script)
        }
    }

    fun reloadActiveIfWebPage(): Boolean = getActiveEngine()?.reloadIfWebPage() ?: false

    fun closeTab(tabId: String) {
        savedTabStates.remove(tabId)
        thumbnailCache.remove(tabId)
        val wasIncognito = incognitoTabIds.remove(tabId)
        engines.remove(tabId)?.let { engine ->
            container.removeView(engine.webView)
            engine.destroy()
        }
        if (activeTabId == tabId) {
            activeTabId = null
        }
        if (wasIncognito && incognitoTabIds.isEmpty()) {
            AndroidWebViewEngine.clearIncognitoProfileData()
        }
    }

    fun closeAllIncognitoTabs() {
        val toRemove = incognitoTabIds.toList()
        toRemove.forEach { closeTab(it) }
        AndroidWebViewEngine.clearIncognitoProfileData()
    }

    fun retainOnly(openTabIds: Set<String>) {
        val toRemove = engines.keys.filter { it !in openTabIds }
        toRemove.forEach { closeTab(it) }
        savedTabStates.keys.retainAll(openTabIds)
        thumbnailCache.retainOnly(openTabIds)
    }

    fun flushAllCookies() {
        WebStorageSessionManager.flushCookies()
    }

    fun clearHistoryAndCacheOnAll() {
        engines.values.forEach { it.clearHistoryAndCache() }
    }

    /**
     * Clears per-tab history/cache, saved hibernation bundles, thumbnails, and global
     * WebStorage once. Callers should invoke [WebStorageSessionManager.clearAllCookiesAndWait]
     * once to avoid concurrent duplicate cookie wipes across multiple tabs.
     */
    fun clearBrowsingDataOnAll() {
        savedTabStates.clear()
        thumbnailCache.clear()
        engines.values.forEach { it.clearHistoryAndCache() }
        WebStorageSessionManager.clearAllWebStorage()
    }

    fun onHostPause() {
        captureActiveThumbnail()
        flushAllCookies()
        activeTabId?.let { engines[it]?.onPause() }
    }

    fun onHostResume() {
        activeTabId?.let { engines[it]?.onResume() }
    }

    /**
     * Hibernates idle background tabs under memory pressure to avoid OOM kills while keeping
     * their back/forward history in an in-memory [Bundle]. Incognito tabs are also paused
     * gracefully without writing any state to disk.
     */
    fun hibernateBackgroundTabs(clearThumbnails: Boolean = true): Int {
        val active = activeTabId
        val candidates = engines.keys.filter { it != active && it !in incognitoTabIds }
        for (id in candidates) {
            val engine = engines.remove(id) ?: continue
            val bundle = Bundle()
            engine.saveState(bundle)
            savedTabStates[id] = bundle
            container.removeView(engine.webView)
            engine.destroy()
        }
        if (clearThumbnails) {
            thumbnailCache.clear()
        }
        return candidates.size
    }

    fun destroyAll() {
        flushAllCookies()
        savedTabStates.clear()
        thumbnailCache.clear()
        val hadIncognito = incognitoTabIds.isNotEmpty()
        incognitoTabIds.clear()
        engines.values.forEach { engine ->
            runCatching {
                container.removeView(engine.webView)
                engine.destroy()
            }
        }
        engines.clear()
        activeTabId = null
        if (hadIncognito) {
            AndroidWebViewEngine.clearIncognitoProfileData()
        }
    }
}
