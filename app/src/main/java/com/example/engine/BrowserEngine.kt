package com.example.engine

import android.os.Bundle
import android.view.View
import com.example.core.model.BrowserError
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.model.SiteMode

/**
 * Callback interface delivered from a [BrowserEngine] implementation back to presentation state.
 */
interface BrowserEngineCallbacks {
    fun onPageStarted(url: String, securityState: SecurityState)
    fun onPageFinished(url: String, title: String?, securityState: SecurityState)
    fun onTitleChanged(title: String)
    fun onFaviconReceived(url: String, faviconBytes: ByteArray)
    fun onProgressChanged(progress: Int)
    fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean)
    fun onPageError(error: BrowserError)
    fun onFindResult(activeMatchOrdinal: Int, numberOfMatches: Int, isDoneCounting: Boolean)
    fun onPopupRouted(url: String)
    fun onJsDialogRequested(dialog: JsDialogState)
    fun resolveSiteModeForUrl(url: String): SiteMode
    fun onCustomViewChanged(view: View?, onExitCustomView: (() -> Unit)?)
}

/**
 * Modular browser engine abstraction so UI and ViewModels never depend directly on WebView.
 * Future phases can plug in multi-tab controllers, userscript bridges, or alternative engines.
 */
interface BrowserEngine {
    val activeSiteMode: SiteMode

    fun loadUrl(url: String, siteMode: SiteMode)
    fun applySiteMode(siteMode: SiteMode, reloadIfLoaded: Boolean)
    fun reload()
    fun stopLoading()
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun canGoBack(): Boolean
    fun canGoForward(): Boolean

    fun findInPage(query: String)
    fun findNext(forward: Boolean)
    fun clearFindMatches()

    fun flushCookies()
    fun clearCookiesOnly()
    fun clearBrowsingData()
    fun setDarkModeEnabled(enabled: Boolean)
    fun getEngineInfo(): EngineInfoSnapshot

    fun saveState(outState: Bundle)
    fun restoreState(savedState: Bundle): Boolean
    fun onPause()
    fun onResume()
    fun destroy()
}
