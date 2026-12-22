package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.SiteMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sitePrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "open_browser_site_prefs"
)

data class SitePreferencesSnapshot(
    val defaultSiteMode: SiteMode = SiteMode.DESKTOP,
    val hostOverrides: Map<String, SiteMode> = emptyMap(),
    val keepMeLoggedIn: Boolean = true,
    val clearDataOnExit: Boolean = false,
    val pendingExitClear: Boolean = false,
) {
    fun resolveModeForHost(host: String?): SiteMode {
        if (host.isNullOrBlank()) return defaultSiteMode
        return hostOverrides[host.lowercase()] ?: defaultSiteMode
    }

    fun isHostOverridden(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return hostOverrides.containsKey(host.lowercase())
    }
}

interface SitePreferencesRepository {
    val preferences: Flow<SitePreferencesSnapshot>
    suspend fun setDefaultSiteMode(mode: SiteMode)
    suspend fun setHostOverride(host: String, mode: SiteMode)
    suspend fun clearHostOverride(host: String)
    suspend fun clearAllOverrides()
    suspend fun setKeepMeLoggedIn(enabled: Boolean)
    suspend fun setClearDataOnExit(enabled: Boolean)
    suspend fun setPendingExitClear(pending: Boolean)
}

class DataStoreSitePreferencesRepository(
    private val context: Context,
) : SitePreferencesRepository {

    private val defaultDesktopKey = booleanPreferencesKey("default_desktop_mode")
    private val hostOverridesKey = stringSetPreferencesKey("host_site_mode_overrides")
    private val keepMeLoggedInKey = booleanPreferencesKey("keep_me_logged_in")
    private val clearDataOnExitKey = booleanPreferencesKey("clear_data_on_exit")
    private val pendingExitClearKey = booleanPreferencesKey("pending_exit_clear")

    override val preferences: Flow<SitePreferencesSnapshot> =
        context.sitePrefsDataStore.data.map { prefs ->
            val isDefaultDesktop = prefs[defaultDesktopKey] ?: true
            val rawSet = prefs[hostOverridesKey] ?: emptySet()
            val parsedMap = buildMap {
                for (entry in rawSet) {
                    val parts = entry.split('|', limit = 2)
                    if (parts.size == 2) {
                        val host = parts[0].trim().lowercase()
                        val mode = runCatching { SiteMode.valueOf(parts[1]) }.getOrNull()
                        if (host.isNotEmpty() && mode != null) {
                            put(host, mode)
                        }
                    }
                }
            }
            SitePreferencesSnapshot(
                defaultSiteMode = if (isDefaultDesktop) SiteMode.DESKTOP else SiteMode.MOBILE,
                hostOverrides = parsedMap,
                keepMeLoggedIn = prefs[keepMeLoggedInKey] ?: true,
                clearDataOnExit = prefs[clearDataOnExitKey] ?: false,
                pendingExitClear = prefs[pendingExitClearKey] ?: false,
            )
        }

    override suspend fun setDefaultSiteMode(mode: SiteMode) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[defaultDesktopKey] = (mode == SiteMode.DESKTOP)
        }
    }

    override suspend fun setHostOverride(host: String, mode: SiteMode) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updated = (prefs[hostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toMutableSet()
            updated.add("$cleanHost|${mode.name}")
            prefs[hostOverridesKey] = updated
        }
    }

    override suspend fun clearHostOverride(host: String) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updated = (prefs[hostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toSet()
            prefs[hostOverridesKey] = updated
        }
    }

    override suspend fun clearAllOverrides() {
        context.sitePrefsDataStore.edit { prefs ->
            prefs.remove(hostOverridesKey)
        }
    }

    override suspend fun setKeepMeLoggedIn(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[keepMeLoggedInKey] = enabled
        }
    }

    override suspend fun setClearDataOnExit(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[clearDataOnExitKey] = enabled
        }
    }

    override suspend fun setPendingExitClear(pending: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[pendingExitClearKey] = pending
        }
    }
}
