package com.example.ui.settings

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.AppThemeMode
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.SearchEngine
import com.example.core.model.SiteMode
import com.example.data.bookmarks.StoredSiteRepository
import com.example.data.db.OpenBrowserDatabase
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.data.preferences.SitePreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class SettingsUiState(
    val desktopShellEnabled: Boolean = true,
    val defaultDesktopMode: Boolean = true,
    val defaultIdentity: BrowserIdentitySelection = BrowserIdentitySelection(),
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val pageTextZoomPercent: Int = 100,
    val pullToRefreshEnabled: Boolean = true,
    val keepMeLoggedIn: Boolean = true,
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
                        desktopShellEnabled = prefs.desktopShellEnabled,
                        defaultDesktopMode = prefs.defaultSiteMode == SiteMode.DESKTOP,
                        defaultIdentity = prefs.defaultIdentitySelection,
                        searchEngine = prefs.searchEngine,
                        appThemeMode = prefs.appThemeMode,
                        pageTextZoomPercent = prefs.pageTextZoomPercent,
                        pullToRefreshEnabled = prefs.pullToRefreshEnabled,
                        keepMeLoggedIn = prefs.keepMeLoggedIn,
                    )
                }
            }
        }
    }

    fun setDesktopShellEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDesktopShellEnabled(enabled)
            _uiState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Window Simulator layout enabled"
                    } else {
                        "Switched to Phone layout"
                    }
                )
            }
        }
    }

    fun setDefaultIdentity(selection: BrowserIdentitySelection) {
        viewModelScope.launch {
            preferencesRepository.setDefaultIdentity(selection)
            _uiState.update {
                it.copy(
                    snackbarMessage = "Default browser identity set to ${selection.displayLabel}"
                )
            }
        }
    }

    fun setDefaultDesktopMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDefaultSiteMode(
                if (enabled) SiteMode.DESKTOP else SiteMode.MOBILE
            )
            _uiState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Default mode set to Desktop"
                    } else {
                        "Default mode set to Mobile"
                    }
                )
            }
        }
    }

    fun setSearchEngine(engine: SearchEngine) {
        viewModelScope.launch {
            preferencesRepository.setSearchEngine(engine)
            _uiState.update {
                it.copy(snackbarMessage = "Search engine set to ${engine.displayName}")
            }
        }
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setAppThemeMode(mode)
            _uiState.update {
                it.copy(snackbarMessage = "Appearance set to ${mode.displayName}")
            }
        }
    }

    fun setPageTextZoomPercent(percent: Int) {
        viewModelScope.launch {
            preferencesRepository.setPageTextZoomPercent(percent)
            _uiState.update {
                it.copy(snackbarMessage = "Page text size set to $percent%")
            }
        }
    }

    fun setPullToRefreshEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPullToRefreshEnabled(enabled)
        }
    }

    fun setKeepMeLoggedIn(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setKeepMeLoggedIn(enabled)
            if (enabled) {
                preferencesRepository.setPendingExitClear(false)
                com.example.engine.webview.WebStorageSessionManager.ensurePersistentCookiesEnabled()
                com.example.engine.webview.WebStorageSessionManager.flushCookies()
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "Cookies will be cleared when exiting Open browser")
                }
            }
        }
    }

    fun clearCookiesAndWebsiteData(onClearCookiesAndSiteData: (onComplete: () -> Unit) -> Unit) {
        onClearCookiesAndSiteData {
            viewModelScope.launch {
                storedSiteRepository.clearAll()
                _uiState.update {
                    it.copy(snackbarMessage = "Cookies and website data cleared")
                }
            }
        }
    }

    fun clearAllBrowsingData(
        resetOverrides: Boolean,
        onClearAllEngineData: (resetOverrides: Boolean, onComplete: () -> Unit) -> Unit,
    ) {
        onClearAllEngineData(resetOverrides) {
            viewModelScope.launch {
                storedSiteRepository.clearAll()
                _uiState.update {
                    it.copy(snackbarMessage = "Browsing data cleared")
                }
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
