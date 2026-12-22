package com.example.ui.settings

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.bookmarks.StoredSiteRepository
import com.example.data.db.OpenBrowserDatabase
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.data.preferences.SitePreferencesRepository
import com.example.engine.webview.StoredSiteInfo
import com.example.engine.webview.WebStorageSessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class SettingsUiState(
    val keepMeLoggedIn: Boolean = true,
    val clearDataOnExit: Boolean = false,
    val defaultDesktopMode: Boolean = true,
    val storedSites: List<StoredSiteInfo> = emptyList(),
    val isLoadingSites: Boolean = false,
    val isViewingSites: Boolean = false,
    val snackbarMessage: String? = null,
)

class SettingsViewModel(
    application: Application,
    private val preferencesRepository: SitePreferencesRepository,
    private val storedSiteRepository: StoredSiteRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        preferencesRepository = DataStoreSitePreferencesRepository(application),
        storedSiteRepository = StoredSiteRepository(
            OpenBrowserDatabase.getInstance(application).storedSiteDao()
        ),
    )

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { state ->
                    state.copy(
                        keepMeLoggedIn = prefs.keepMeLoggedIn,
                        clearDataOnExit = prefs.clearDataOnExit,
                        defaultDesktopMode = prefs.defaultSiteMode == SiteMode.DESKTOP,
                    )
                }
            }
        }
    }

    fun setKeepMeLoggedIn(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setKeepMeLoggedIn(enabled)
            if (enabled) {
                WebStorageSessionManager.ensurePersistentCookiesEnabled()
                WebStorageSessionManager.flushCookies()
            }
        }
    }

    fun setClearDataOnExit(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setClearDataOnExit(enabled)
        }
    }

    fun setDefaultDesktopMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDefaultSiteMode(
                if (enabled) SiteMode.DESKTOP else SiteMode.MOBILE
            )
        }
    }

    fun openStoredSitesView() {
        _uiState.update { it.copy(isViewingSites = true) }
        refreshStoredSites()
    }

    fun closeStoredSitesView() {
        _uiState.update { it.copy(isViewingSites = false) }
    }

    fun refreshStoredSites() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSites = true) }
            val visitedSites = storedSiteRepository.allSites.first().associateBy { it.origin.trimEnd('/') }
            val webStorageMap = WebStorageSessionManager.getWebStorageUsageByOrigin()

            val allOrigins = buildSet {
                addAll(visitedSites.keys)
                addAll(webStorageMap.keys)
            }

            val merged = allOrigins.mapNotNull { origin ->
                val host = visitedSites[origin]?.host ?: UrlResolver.extractHost(origin) ?: return@mapNotNull null
                val usage = webStorageMap[origin] ?: 0L
                val hasCookies = WebStorageSessionManager.hasCookies(origin)
                if (usage == 0L && !hasCookies && !visitedSites.containsKey(origin)) {
                    return@mapNotNull null
                }
                StoredSiteInfo(
                    origin = origin,
                    host = host,
                    storageUsageBytes = usage,
                    hasCookies = hasCookies,
                    lastVisitedAt = visitedSites[origin]?.lastVisitedAt ?: 0L,
                )
            }
                .filter { it.hasCookies || it.storageUsageBytes > 0L }
                .sortedWith(
                    compareByDescending<StoredSiteInfo> { it.hasCookies }
                        .thenByDescending { it.storageUsageBytes }
                        .thenByDescending { it.lastVisitedAt }
                )

            _uiState.update { it.copy(storedSites = merged, isLoadingSites = false) }
        }
    }

    fun clearDataForSite(site: StoredSiteInfo) {
        viewModelScope.launch {
            WebStorageSessionManager.clearDataForOrigin(site.origin)
            storedSiteRepository.removeOrigin(site.origin)
            refreshStoredSites()
            _uiState.update {
                it.copy(snackbarMessage = "Cleared data for ${site.host}")
            }
        }
    }

    fun clearAllCookies() {
        WebStorageSessionManager.clearAllCookies {
            viewModelScope.launch {
                _uiState.update {
                    it.copy(snackbarMessage = "All cookies cleared")
                }
                if (_uiState.value.isViewingSites) {
                    refreshStoredSites()
                }
            }
        }
    }

    fun clearAllWebsiteData(onClearEngineCache: () -> Unit) {
        viewModelScope.launch {
            onClearEngineCache()
            storedSiteRepository.clearAll()
            _uiState.update {
                it.copy(
                    storedSites = emptyList(),
                    snackbarMessage = "Browsing data cleared",
                )
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
