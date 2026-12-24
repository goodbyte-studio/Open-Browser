package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.ALLOWED_TEXT_ZOOM_PERCENTAGES
import com.example.core.model.AppThemeMode
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.LocationPreset
import com.example.core.model.ProxyRelayNode
import com.example.core.model.SearchEngine
import com.example.core.model.SiteMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.sitePrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "open_browser_site_prefs"
)

data class SitePreferencesSnapshot(
    val defaultSiteMode: SiteMode = SiteMode.DESKTOP,
    val hostOverrides: Map<String, SiteMode> = emptyMap(),
    val defaultIdentityPreset: BrowserIdentityPreset = BrowserIdentityPreset.WINDOWS,
    val customUserAgent: String = "",
    val customUsesDesktopLayout: Boolean = true,
    val hostIdentityOverrides: Map<String, BrowserIdentitySelection> = emptyMap(),
    val keepMeLoggedIn: Boolean = true,
    val clearDataOnExit: Boolean = false,
    val pendingExitClear: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val pageTextZoomPercent: Int = 100,
    val pullToRefreshEnabled: Boolean = true,
    val mockLocationEnabled: Boolean = false,
    val activeLocationPresetId: String? = null,
    val locationPresets: List<LocationPreset> = emptyList(),
    val proxyRelayEnabled: Boolean = false,
    val selectedProxyNode: ProxyRelayNode? = null,
    val cachedProxyNodes: List<ProxyRelayNode> = emptyList(),
    val customProxyNodes: List<ProxyRelayNode> = emptyList(),
    val trackerBlockingEnabled: Boolean = true,
    val trackerHostOverrides: Map<String, Boolean> = emptyMap(),
    val desktopShellEnabled: Boolean = true,
) {
    val activeLocationPreset: LocationPreset?
        get() = activeLocationPresetId?.let { id ->
            locationPresets.firstOrNull { it.id == id }
        }

    val defaultIdentitySelection: BrowserIdentitySelection
        get() = BrowserIdentitySelection(
            preset = defaultIdentityPreset,
            customUserAgent = customUserAgent,
            customUsesDesktopLayout = customUsesDesktopLayout,
        )

    fun resolveIdentityForHost(host: String?): BrowserIdentitySelection {
        val cleanHost = host?.trim()?.lowercase().orEmpty()
        if (cleanHost.isNotEmpty()) {
            hostIdentityOverrides[cleanHost]?.let { overrideSel ->
                return if (overrideSel.preset == BrowserIdentityPreset.CUSTOM && overrideSel.customUserAgent.isBlank()) {
                    overrideSel.copy(
                        customUserAgent = customUserAgent,
                        customUsesDesktopLayout = customUsesDesktopLayout,
                    )
                } else {
                    overrideSel
                }
            }
            hostOverrides[cleanHost]?.let { legacyMode ->
                return if (legacyMode == SiteMode.DESKTOP) {
                    if (defaultIdentityPreset.defaultUsesDesktopLayout) {
                        defaultIdentitySelection
                    } else {
                        BrowserIdentitySelection(BrowserIdentityPreset.WINDOWS)
                    }
                } else {
                    if (!defaultIdentityPreset.defaultUsesDesktopLayout) {
                        defaultIdentitySelection
                    } else {
                        BrowserIdentitySelection(BrowserIdentityPreset.ANDROID)
                    }
                }
            }
        }
        return defaultIdentitySelection
    }

    fun resolveModeForHost(host: String?): SiteMode {
        return resolveIdentityForHost(host).effectiveSiteMode
    }

    fun isHostOverridden(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val clean = host.trim().lowercase()
        return hostIdentityOverrides.containsKey(clean) || hostOverrides.containsKey(clean)
    }

    fun resolveTrackerBlockingForHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return trackerBlockingEnabled
        return trackerHostOverrides[host.lowercase()] ?: trackerBlockingEnabled
    }

    fun isTrackerHostOverridden(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return trackerHostOverrides.containsKey(host.lowercase())
    }
}

interface SitePreferencesRepository {
    val preferences: Flow<SitePreferencesSnapshot>
    suspend fun setDefaultSiteMode(mode: SiteMode)
    suspend fun setDefaultIdentity(selection: BrowserIdentitySelection)
    suspend fun setHostOverride(host: String, mode: SiteMode)
    suspend fun setHostIdentityOverride(host: String, selection: BrowserIdentitySelection)
    suspend fun clearHostOverride(host: String)
    suspend fun clearAllOverrides()
    suspend fun setKeepMeLoggedIn(enabled: Boolean)
    suspend fun setClearDataOnExit(enabled: Boolean)
    suspend fun setPendingExitClear(pending: Boolean)
    suspend fun setSearchEngine(engine: SearchEngine)
    suspend fun setAppThemeMode(mode: AppThemeMode)
    suspend fun setPageTextZoomPercent(percent: Int)
    suspend fun setPullToRefreshEnabled(enabled: Boolean)
    suspend fun setMockLocationEnabled(enabled: Boolean)
    suspend fun setActiveLocationPresetId(id: String?)
    suspend fun activateLocationPreset(id: String)
    suspend fun saveLocationPreset(
        preset: LocationPreset,
        makeActive: Boolean = false,
        autoEnable: Boolean = false,
    )
    suspend fun deleteLocationPreset(id: String)
    suspend fun setProxyRelayState(enabled: Boolean, node: ProxyRelayNode?)
    suspend fun saveCachedProxyNodes(nodes: List<ProxyRelayNode>)
    suspend fun saveCustomProxyNode(node: ProxyRelayNode)
    suspend fun deleteCustomProxyNode(id: String)
    suspend fun setTrackerBlockingDefault(enabled: Boolean)
    suspend fun setTrackerHostOverride(host: String, enabled: Boolean)
    suspend fun clearTrackerHostOverride(host: String)
    suspend fun setDesktopShellEnabled(enabled: Boolean)
}

class DataStoreSitePreferencesRepository(
    private val context: Context,
) : SitePreferencesRepository {

    private val defaultDesktopKey = booleanPreferencesKey("default_desktop_mode")
    private val hostOverridesKey = stringSetPreferencesKey("host_site_mode_overrides")
    private val defaultIdentityPresetKey = stringPreferencesKey("default_identity_preset")
    private val customUserAgentKey = stringPreferencesKey("custom_user_agent")
    private val customUsesDesktopLayoutKey = booleanPreferencesKey("custom_uses_desktop_layout")
    private val hostIdentityOverridesKey = stringSetPreferencesKey("host_identity_overrides")
    private val keepMeLoggedInKey = booleanPreferencesKey("keep_me_logged_in")
    private val clearDataOnExitKey = booleanPreferencesKey("clear_data_on_exit")
    private val pendingExitClearKey = booleanPreferencesKey("pending_exit_clear")
    private val searchEngineKey = stringPreferencesKey("search_engine")
    private val appThemeModeKey = stringPreferencesKey("app_theme_mode")
    private val pageTextZoomKey = intPreferencesKey("page_text_zoom_percent")
    private val pullToRefreshKey = booleanPreferencesKey("pull_to_refresh_enabled")
    private val mockLocationEnabledKey = booleanPreferencesKey("mock_location_enabled")
    private val activeLocationPresetIdKey = stringPreferencesKey("active_location_preset_id")
    private val locationPresetsJsonKey = stringPreferencesKey("location_presets_json")
    private val proxyRelayEnabledKey = booleanPreferencesKey("proxy_relay_enabled")
    private val selectedProxyNodeJsonKey = stringPreferencesKey("selected_proxy_node_json")
    private val cachedProxyNodesJsonKey = stringPreferencesKey("cached_proxy_nodes_json")
    private val customProxyNodesJsonKey = stringPreferencesKey("custom_proxy_nodes_json")
    private val trackerBlockingEnabledKey = booleanPreferencesKey("tracker_blocking_enabled")
    private val trackerHostOverridesKey = stringSetPreferencesKey("tracker_host_overrides")
    private val desktopShellEnabledKey = booleanPreferencesKey("desktop_shell_enabled")

    override val preferences: Flow<SitePreferencesSnapshot> =
        context.sitePrefsDataStore.data.map { prefs ->
            val isDefaultDesktop = prefs[defaultDesktopKey] ?: true
            val rawPreset = prefs[defaultIdentityPresetKey]
            val defaultPreset = rawPreset?.let { name ->
                runCatching { BrowserIdentityPreset.valueOf(name) }.getOrNull()
            } ?: if (isDefaultDesktop) BrowserIdentityPreset.WINDOWS else BrowserIdentityPreset.ANDROID
            val customUa = BrowserIdentitySelection.sanitizeCustomUserAgent(prefs[customUserAgentKey].orEmpty())
            val customDesktop = prefs[customUsesDesktopLayoutKey] ?: true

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
            val rawIdentitySet = prefs[hostIdentityOverridesKey] ?: emptySet()
            val parsedIdentityMap = buildMap {
                for (entry in rawIdentitySet) {
                    val parts = entry.split('|', limit = 2)
                    if (parts.size == 2) {
                        val host = parts[0].trim().lowercase()
                        val selection = BrowserIdentitySelection.fromStorageString(parts[1])
                        if (host.isNotEmpty() && selection != null) {
                            put(host, selection)
                        }
                    }
                }
            }

            val rawEngine = prefs[searchEngineKey]
            val parsedEngine = rawEngine?.let { name ->
                runCatching { SearchEngine.valueOf(name) }.getOrNull()
            } ?: SearchEngine.DUCKDUCKGO
            val rawTheme = prefs[appThemeModeKey]
            val parsedTheme = rawTheme?.let { name ->
                runCatching { AppThemeMode.valueOf(name) }.getOrNull()
            } ?: AppThemeMode.SYSTEM
            val rawZoom = prefs[pageTextZoomKey] ?: 100
            val clampedZoom = rawZoom.takeIf { it in ALLOWED_TEXT_ZOOM_PERCENTAGES } ?: 100
            val locationPresets = LocationPreset.fromJsonArrayString(prefs[locationPresetsJsonKey])
            val activePresetId = prefs[activeLocationPresetIdKey]
                ?.takeIf { id -> locationPresets.any { it.id == id } }
            val selectedProxy = prefs[selectedProxyNodeJsonKey]?.let { raw ->
                runCatching { ProxyRelayNode.fromJsonObject(JSONObject(raw)) }.getOrNull()
            }
            val cachedProxies = ProxyRelayNode.fromJsonArrayString(prefs[cachedProxyNodesJsonKey])
            val customProxies = ProxyRelayNode.fromJsonArrayString(prefs[customProxyNodesJsonKey])
                .map { it.copy(isCustom = true) }
            val trackerDefault = prefs[trackerBlockingEnabledKey] ?: true
            val rawTrackerSet = prefs[trackerHostOverridesKey] ?: emptySet()
            val trackerOverrides = buildMap {
                for (entry in rawTrackerSet) {
                    val parts = entry.split('|', limit = 2)
                    if (parts.size == 2) {
                        val host = parts[0].trim().lowercase()
                        val flag = parts[1].toBooleanStrictOrNull()
                        if (host.isNotEmpty() && flag != null) {
                            put(host, flag)
                        }
                    }
                }
            }
            SitePreferencesSnapshot(
                defaultSiteMode = if (isDefaultDesktop) SiteMode.DESKTOP else SiteMode.MOBILE,
                hostOverrides = parsedMap,
                defaultIdentityPreset = defaultPreset,
                customUserAgent = customUa,
                customUsesDesktopLayout = customDesktop,
                hostIdentityOverrides = parsedIdentityMap,
                keepMeLoggedIn = prefs[keepMeLoggedInKey] ?: true,
                clearDataOnExit = prefs[clearDataOnExitKey] ?: false,
                pendingExitClear = prefs[pendingExitClearKey] ?: false,
                searchEngine = parsedEngine,
                appThemeMode = parsedTheme,
                pageTextZoomPercent = clampedZoom,
                pullToRefreshEnabled = prefs[pullToRefreshKey] ?: true,
                mockLocationEnabled = (prefs[mockLocationEnabledKey] ?: false) && activePresetId != null,
                activeLocationPresetId = activePresetId,
                locationPresets = locationPresets,
                proxyRelayEnabled = (prefs[proxyRelayEnabledKey] ?: false) && selectedProxy != null,
                selectedProxyNode = selectedProxy,
                cachedProxyNodes = cachedProxies,
                customProxyNodes = customProxies,
                trackerBlockingEnabled = trackerDefault,
                trackerHostOverrides = trackerOverrides,
                desktopShellEnabled = prefs[desktopShellEnabledKey] ?: true,
            )
        }

    override suspend fun setDefaultSiteMode(mode: SiteMode) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[defaultDesktopKey] = (mode == SiteMode.DESKTOP)
            val currentPreset = prefs[defaultIdentityPresetKey]?.let {
                runCatching { BrowserIdentityPreset.valueOf(it) }.getOrNull()
            }
            if (currentPreset == BrowserIdentityPreset.CUSTOM) {
                prefs[customUsesDesktopLayoutKey] = (mode == SiteMode.DESKTOP)
            } else {
                prefs[defaultIdentityPresetKey] = if (mode == SiteMode.DESKTOP) {
                    if (currentPreset == BrowserIdentityPreset.MACOS || currentPreset == BrowserIdentityPreset.LINUX) {
                        currentPreset.name
                    } else {
                        BrowserIdentityPreset.WINDOWS.name
                    }
                } else {
                    if (currentPreset == BrowserIdentityPreset.IPHONE) {
                        BrowserIdentityPreset.IPHONE.name
                    } else {
                        BrowserIdentityPreset.ANDROID.name
                    }
                }
            }
        }
    }

    override suspend fun setDefaultIdentity(selection: BrowserIdentitySelection) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[defaultIdentityPresetKey] = selection.preset.name
            val sanitizedUa = BrowserIdentitySelection.sanitizeCustomUserAgent(selection.customUserAgent)
            if (selection.preset == BrowserIdentityPreset.CUSTOM || sanitizedUa.isNotEmpty()) {
                prefs[customUserAgentKey] = sanitizedUa
                prefs[customUsesDesktopLayoutKey] = selection.customUsesDesktopLayout
            }
            prefs[defaultDesktopKey] = selection.effectiveDesktopLayout
        }
    }

    override suspend fun setHostOverride(host: String, mode: SiteMode) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        val mapped = BrowserIdentitySelection.fromSiteMode(mode)
        setHostIdentityOverride(cleanHost, mapped)
    }

    override suspend fun setHostIdentityOverride(host: String, selection: BrowserIdentitySelection) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updatedLegacy = (prefs[hostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toMutableSet()
            updatedLegacy.add("$cleanHost|${selection.effectiveSiteMode.name}")
            prefs[hostOverridesKey] = updatedLegacy

            val updatedIdentity = (prefs[hostIdentityOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toMutableSet()
            updatedIdentity.add("$cleanHost|${selection.toStorageString()}")
            prefs[hostIdentityOverridesKey] = updatedIdentity
        }
    }

    override suspend fun clearHostOverride(host: String) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updatedLegacy = (prefs[hostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toSet()
            prefs[hostOverridesKey] = updatedLegacy

            val updatedIdentity = (prefs[hostIdentityOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toSet()
            prefs[hostIdentityOverridesKey] = updatedIdentity
        }
    }

    override suspend fun clearAllOverrides() {
        context.sitePrefsDataStore.edit { prefs ->
            prefs.remove(hostOverridesKey)
            prefs.remove(hostIdentityOverridesKey)
            prefs.remove(trackerHostOverridesKey)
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

    override suspend fun setSearchEngine(engine: SearchEngine) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[searchEngineKey] = engine.name
        }
    }

    override suspend fun setAppThemeMode(mode: AppThemeMode) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[appThemeModeKey] = mode.name
        }
    }

    override suspend fun setPageTextZoomPercent(percent: Int) {
        val safePercent = ALLOWED_TEXT_ZOOM_PERCENTAGES.minByOrNull { kotlin.math.abs(it - percent) } ?: 100
        context.sitePrefsDataStore.edit { prefs ->
            prefs[pageTextZoomKey] = safePercent
        }
    }

    override suspend fun setPullToRefreshEnabled(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[pullToRefreshKey] = enabled
        }
    }

    override suspend fun setMockLocationEnabled(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[mockLocationEnabledKey] = enabled
        }
    }

    override suspend fun setActiveLocationPresetId(id: String?) {
        context.sitePrefsDataStore.edit { prefs ->
            if (id.isNullOrBlank()) {
                prefs.remove(activeLocationPresetIdKey)
                prefs[mockLocationEnabledKey] = false
            } else {
                prefs[activeLocationPresetIdKey] = id
            }
        }
    }

    override suspend fun activateLocationPreset(id: String) {
        if (id.isBlank()) return
        context.sitePrefsDataStore.edit { prefs ->
            prefs[activeLocationPresetIdKey] = id
            prefs[mockLocationEnabledKey] = true
        }
    }

    override suspend fun saveLocationPreset(
        preset: LocationPreset,
        makeActive: Boolean,
        autoEnable: Boolean,
    ) {
        if (!preset.isValid()) return
        context.sitePrefsDataStore.edit { prefs ->
            val current = LocationPreset.fromJsonArrayString(prefs[locationPresetsJsonKey]).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == preset.id }
            if (existingIdx >= 0) {
                current[existingIdx] = preset
            } else {
                current.add(0, preset)
            }
            prefs[locationPresetsJsonKey] = LocationPreset.toJsonArrayString(current)
            if (makeActive) {
                prefs[activeLocationPresetIdKey] = preset.id
                if (autoEnable) {
                    prefs[mockLocationEnabledKey] = true
                }
            }
        }
    }

    override suspend fun deleteLocationPreset(id: String) {
        context.sitePrefsDataStore.edit { prefs ->
            val updated = LocationPreset.fromJsonArrayString(prefs[locationPresetsJsonKey])
                .filterNot { it.id == id }
            prefs[locationPresetsJsonKey] = LocationPreset.toJsonArrayString(updated)
            if (prefs[activeLocationPresetIdKey] == id) {
                prefs.remove(activeLocationPresetIdKey)
                prefs[mockLocationEnabledKey] = false
            }
        }
    }

    override suspend fun setProxyRelayState(enabled: Boolean, node: ProxyRelayNode?) {
        context.sitePrefsDataStore.edit { prefs ->
            if (enabled && node != null) {
                prefs[proxyRelayEnabledKey] = true
                prefs[selectedProxyNodeJsonKey] = node.toJsonObject().toString()
            } else {
                prefs[proxyRelayEnabledKey] = false
                if (node == null) {
                    prefs.remove(selectedProxyNodeJsonKey)
                } else {
                    prefs[selectedProxyNodeJsonKey] = node.toJsonObject().toString()
                }
            }
        }
    }

    override suspend fun saveCachedProxyNodes(nodes: List<ProxyRelayNode>) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[cachedProxyNodesJsonKey] = ProxyRelayNode.toJsonArrayString(
                nodes.take(15),
                includeCredentials = false,
            )
        }
    }

    override suspend fun saveCustomProxyNode(node: ProxyRelayNode) {
        if (!node.isStrictSecureProtocol) return
        val cleanNode = node.copy(isCustom = true)
        context.sitePrefsDataStore.edit { prefs ->
            val current = ProxyRelayNode.fromJsonArrayString(prefs[customProxyNodesJsonKey])
                .map { it.copy(isCustom = true) }
                .toMutableList()
            val idx = current.indexOfFirst { it.id == cleanNode.id }
            if (idx >= 0) {
                current[idx] = cleanNode
            } else {
                current.add(0, cleanNode)
            }
            prefs[customProxyNodesJsonKey] = ProxyRelayNode.toJsonArrayString(
                current.take(20),
                includeCredentials = true,
            )
        }
    }

    override suspend fun deleteCustomProxyNode(id: String) {
        if (id.isBlank()) return
        context.sitePrefsDataStore.edit { prefs ->
            val current = ProxyRelayNode.fromJsonArrayString(prefs[customProxyNodesJsonKey])
                .filterNot { it.id == id }
            prefs[customProxyNodesJsonKey] = ProxyRelayNode.toJsonArrayString(
                current,
                includeCredentials = true,
            )
            val selected = prefs[selectedProxyNodeJsonKey]?.let { raw ->
                runCatching { ProxyRelayNode.fromJsonObject(JSONObject(raw)) }.getOrNull()
            }
            if (selected?.id == id) {
                prefs[proxyRelayEnabledKey] = false
                prefs.remove(selectedProxyNodeJsonKey)
            }
        }
    }

    override suspend fun setTrackerBlockingDefault(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[trackerBlockingEnabledKey] = enabled
        }
    }

    override suspend fun setTrackerHostOverride(host: String, enabled: Boolean) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updated = (prefs[trackerHostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toMutableSet()
            updated.add("$cleanHost|$enabled")
            prefs[trackerHostOverridesKey] = updated
        }
    }

    override suspend fun clearTrackerHostOverride(host: String) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        context.sitePrefsDataStore.edit { prefs ->
            val updated = (prefs[trackerHostOverridesKey] ?: emptySet())
                .filterNot { it.startsWith("$cleanHost|") }
                .toSet()
            prefs[trackerHostOverridesKey] = updated
        }
    }

    override suspend fun setDesktopShellEnabled(enabled: Boolean) {
        context.sitePrefsDataStore.edit { prefs ->
            prefs[desktopShellEnabledKey] = enabled
        }
    }
}
