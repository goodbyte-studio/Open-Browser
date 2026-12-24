package com.example.ui.extensions

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.OpenBrowserDatabase
import com.example.data.db.UserscriptEntity
import com.example.data.extensions.InstallUserscriptResult
import com.example.data.extensions.UserscriptRepository
import com.example.engine.extensions.ExtensionCompatibilityProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class ExtensionsUiState(
    val scripts: List<UserscriptEntity> = emptyList(),
    val compatibility: ExtensionCompatibilityProfile = defaultProfile(),
    val snackbarMessage: String? = null,
) {
    val enabledCount: Int get() = scripts.count { it.isEnabled }
}

private fun defaultProfile() = ExtensionCompatibilityProfile(
    engineName = "Android System WebView (Chromium)",
    supportsFullChromeExtensions = false,
    supportsManifestV2 = false,
    supportsManifestV3 = false,
    supportsChromeWebStore = false,
    supportsBackgroundServiceWorkers = false,
    supportsScopedUserscripts = true,
    usesDocumentStartInjection = true,
    summaryNote = "Scoped userscripts only. Chrome Web Store (.crx) extensions are not supported on Android System WebView.",
)

class ExtensionsViewModel(
    application: Application,
    private val repository: UserscriptRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = UserscriptRepository(OpenBrowserDatabase.getInstance(application).userscriptDao()),
    )

    private val compatibilityFlow = MutableStateFlow(defaultProfile())
    private val snackbarFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ExtensionsUiState> = combine(
        repository.allScripts,
        compatibilityFlow,
        snackbarFlow,
    ) { scripts, profile, message ->
        ExtensionsUiState(
            scripts = scripts,
            compatibility = profile,
            snackbarMessage = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExtensionsUiState(),
    )

    fun updateCompatibilityProfile(profile: ExtensionCompatibilityProfile) {
        compatibilityFlow.value = profile
    }

    fun toggleScript(script: UserscriptEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(script.id, enabled)
            snackbarFlow.value = if (enabled) {
                "Enabled ${script.name} — reload matching pages to apply"
            } else {
                "Disabled ${script.name}"
            }
        }
    }

    fun uninstallScript(script: UserscriptEntity) {
        viewModelScope.launch {
            repository.uninstall(script.id)
            snackbarFlow.value = "Removed ${script.name}"
        }
    }

    fun installBuiltIn(key: String) {
        viewModelScope.launch {
            when (val res = repository.installBuiltInCatalogItem(key)) {
                is InstallUserscriptResult.Installed ->
                    snackbarFlow.value = "Installed template (disabled — review permissions to enable)"
                is InstallUserscriptResult.Invalid ->
                    snackbarFlow.value = res.message
            }
        }
    }

    fun installFromPaste(
        rawScript: String,
        overrideMatchPatterns: String?,
        onResult: (InstallUserscriptResult) -> Unit,
    ) {
        viewModelScope.launch {
            val res = repository.installFromSource(
                rawScript = rawScript,
                sourceType = UserscriptRepository.SOURCE_PASTED,
                sourceLabel = "Pasted by user",
                enableImmediately = false,
                overrideMatchPatterns = overrideMatchPatterns,
            )
            if (res is InstallUserscriptResult.Installed) {
                snackbarFlow.value = "Script installed (review and toggle on to activate)"
            }
            onResult(res)
        }
    }

    fun installFromDocumentUri(uri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val context = getApplication<Application>()
                    val maxBytes = 131_072
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readNBytes(maxBytes + 1)
                        if (bytes.size > maxBytes) {
                            throw IllegalArgumentException("File exceeds the 128 KB safety limit")
                        }
                        bytes.toString(Charsets.UTF_8)
                    } ?: throw IllegalStateException("Unable to open selected file")
                }
            }
            readResult.onSuccess { content ->
                val label = uri.lastPathSegment?.substringAfterLast('/') ?: "Local file"
                when (val res = repository.installFromSource(
                    rawScript = content,
                    sourceType = UserscriptRepository.SOURCE_LOCAL_FILE,
                    sourceLabel = label,
                    enableImmediately = false,
                )) {
                    is InstallUserscriptResult.Installed ->
                        snackbarFlow.value = "Imported $label (disabled until enabled)"
                    is InstallUserscriptResult.Invalid ->
                        snackbarFlow.value = res.message
                }
            }.onFailure { err ->
                snackbarFlow.value = err.message ?: "Could not read script file"
            }
        }
    }

    fun consumeSnackbar() {
        snackbarFlow.value = null
    }
}
