package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.model.ALLOWED_TEXT_ZOOM_PERCENTAGES
import com.example.core.model.AppThemeMode
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.SearchEngine
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onClearCookiesAndWebsiteData: (onComplete: () -> Unit) -> Unit,
    onClearAllEngineData: (resetOverrides: Boolean, onComplete: () -> Unit) -> Unit,
    onOpenProxy: () -> Unit = {},
    onOpenMockLocation: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    proxySummary: String? = null,
    mockLocationSummary: String? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDefaultIdentityDialog by remember { mutableStateOf(false) }
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showTextSizeDialog by remember { mutableStateOf(false) }
    var showClearCookiesDataDialog by remember { mutableStateOf(false) }
    var showClearAllDataDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            )
        },
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title_simple),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsGroupHeader(stringResource(R.string.settings_section_browsing_display))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 0. Start in Desktop Emulator Shell
                    SettingsSwitchRow(
                        icon = Icons.Rounded.DesktopWindows,
                        title = stringResource(R.string.settings_desktop_shell_title),
                        subtitle = stringResource(R.string.settings_desktop_shell_desc),
                        checked = state.desktopShellEnabled,
                        onCheckedChange = { viewModel.setDesktopShellEnabled(it) },
                        testTag = "settings_desktop_shell_switch",
                    )
                    SettingsDivider()

                    // 1. Default browser identity (Windows / macOS / Linux / Android / iPhone / Custom)
                    SettingsActionRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_default_identity_title),
                        subtitle = "${state.defaultIdentity.displayLabel} · " + if (state.defaultIdentity.effectiveDesktopLayout) {
                            stringResource(R.string.shield_layout_desktop)
                        } else {
                            stringResource(R.string.shield_layout_mobile)
                        },
                        onClick = { showDefaultIdentityDialog = true },
                        testTag = "settings_default_identity_row",
                    )
                    SettingsDivider()

                    // 2. Search engine
                    SettingsActionRow(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.settings_search_engine_title),
                        subtitle = state.searchEngine.displayName,
                        onClick = { showSearchEngineDialog = true },
                        testTag = "settings_search_engine_row",
                    )
                    SettingsDivider()

                    // 3. Appearance (System / Light / Dark)
                    SettingsActionRow(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.settings_appearance_title),
                        subtitle = state.appThemeMode.displayName,
                        onClick = { showAppearanceDialog = true },
                        testTag = "settings_appearance_row",
                    )
                    SettingsDivider()

                    // 4. Page text size / zoom (90% - 150%)
                    SettingsActionRow(
                        icon = Icons.Rounded.FormatSize,
                        title = stringResource(R.string.settings_text_size_title),
                        subtitle = "${state.pageTextZoomPercent}%",
                        onClick = { showTextSizeDialog = true },
                        testTag = "settings_text_size_row",
                    )
                    SettingsDivider()

                    // 5. Pull to refresh
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.settings_pull_refresh_title),
                        subtitle = stringResource(R.string.settings_pull_refresh_desc),
                        checked = state.pullToRefreshEnabled,
                        onCheckedChange = { viewModel.setPullToRefreshEnabled(it) },
                        testTag = "settings_pull_refresh_switch",
                    )
                }
            }

            SettingsGroupHeader(stringResource(R.string.settings_section_privacy_data))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 6. Keep login sessions enabled
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Security,
                        title = stringResource(R.string.settings_keep_sessions_title),
                        subtitle = stringResource(R.string.settings_keep_sessions_desc),
                        checked = state.keepMeLoggedIn,
                        onCheckedChange = { viewModel.setKeepMeLoggedIn(it) },
                        testTag = "settings_keep_logged_in_switch",
                    )
                    SettingsDivider()

                    // VPN / Proxy (live verified locations)
                    SettingsActionRow(
                        icon = Icons.Rounded.VpnKey,
                        title = stringResource(R.string.settings_proxy_vpn_title),
                        subtitle = proxySummary ?: stringResource(R.string.settings_proxy_vpn_desc),
                        onClick = onOpenProxy,
                        testTag = "settings_proxy_vpn_row",
                    )
                    SettingsDivider()

                    // Mock location override
                    SettingsActionRow(
                        icon = Icons.Rounded.LocationOn,
                        title = stringResource(R.string.settings_mock_location_title),
                        subtitle = mockLocationSummary ?: stringResource(R.string.settings_mock_location_desc),
                        onClick = onOpenMockLocation,
                        testTag = "settings_mock_location_row",
                    )
                    SettingsDivider()

                    // 7. Clear cookies and website data
                    SettingsActionRow(
                        icon = Icons.Rounded.Cookie,
                        title = stringResource(R.string.settings_clear_cookies_site_data_title),
                        subtitle = stringResource(R.string.settings_clear_cookies_site_data_desc),
                        onClick = { showClearCookiesDataDialog = true },
                        testTag = "settings_clear_cookies_row",
                    )
                    SettingsDivider()

                    // 8. Clear browsing data
                    SettingsActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        title = stringResource(R.string.settings_clear_browsing_data_title),
                        subtitle = stringResource(R.string.settings_clear_browsing_data_desc),
                        isDestructive = true,
                        onClick = { showClearAllDataDialog = true },
                        testTag = "settings_clear_all_data_row",
                    )
                    SettingsDivider()

                    // 9. About Open browser
                    SettingsActionRow(
                        icon = Icons.Rounded.Info,
                        title = stringResource(R.string.settings_about_title),
                        subtitle = stringResource(R.string.settings_about_desc),
                        onClick = onOpenAbout,
                        testTag = "settings_about_row",
                    )
                }
            }

            Text(
                text = stringResource(R.string.settings_session_disclaimer_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }

    if (showDefaultIdentityDialog) {
        DefaultIdentityPickerDialog(
            current = state.defaultIdentity,
            onSave = { selection ->
                showDefaultIdentityDialog = false
                viewModel.setDefaultIdentity(selection)
            },
            onDismiss = { showDefaultIdentityDialog = false },
        )
    }

    if (showSearchEngineDialog) {
        SearchEnginePickerDialog(
            selected = state.searchEngine,
            onSelect = { engine ->
                showSearchEngineDialog = false
                viewModel.setSearchEngine(engine)
            },
            onDismiss = { showSearchEngineDialog = false },
        )
    }

    if (showAppearanceDialog) {
        AppearancePickerDialog(
            selected = state.appThemeMode,
            onSelect = { mode ->
                showAppearanceDialog = false
                viewModel.setAppThemeMode(mode)
            },
            onDismiss = { showAppearanceDialog = false },
        )
    }

    if (showTextSizeDialog) {
        TextSizePickerDialog(
            selectedPercent = state.pageTextZoomPercent,
            onSelect = { percent ->
                showTextSizeDialog = false
                viewModel.setPageTextZoomPercent(percent)
            },
            onDismiss = { showTextSizeDialog = false },
        )
    }

    if (showClearCookiesDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearCookiesDataDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.settings_clear_cookies_site_data_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_cookies_site_data_confirm_body)) },
            dismissButton = {
                TextButton(onClick = { showClearCookiesDataDialog = false }) {
                    Text(stringResource(R.string.clear_dialog_cancel))
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    onClick = {
                        showClearCookiesDataDialog = false
                        viewModel.clearCookiesAndWebsiteData(onClearCookiesAndWebsiteData)
                    },
                    modifier = Modifier.testTag("settings_confirm_clear_cookies"),
                ) {
                    Text(stringResource(R.string.clear_dialog_confirm))
                }
            },
        )
    }

    if (showClearAllDataDialog) {
        var resetOverrides by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showClearAllDataDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.clear_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.clear_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { resetOverrides = !resetOverrides }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = resetOverrides,
                            onCheckedChange = { resetOverrides = it },
                            modifier = Modifier.testTag("settings_reset_overrides_checkbox"),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.clear_dialog_reset_overrides),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDataDialog = false }) {
                    Text(stringResource(R.string.clear_dialog_cancel))
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    onClick = {
                        showClearAllDataDialog = false
                        viewModel.clearAllBrowsingData(resetOverrides, onClearAllEngineData)
                    },
                    modifier = Modifier.testTag("settings_confirm_clear_all_data"),
                ) {
                    Text(stringResource(R.string.clear_dialog_confirm))
                }
            },
        )
    }
}

@Composable
private fun SearchEnginePickerDialog(
    selected: SearchEngine,
    onSelect: (SearchEngine) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(stringResource(R.string.settings_search_engine_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SearchEngine.entries.forEach { engine ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(engine) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("search_engine_option_${engine.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = engine == selected,
                            onClick = { onSelect(engine) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = engine.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
    )
}

@Composable
private fun DefaultIdentityPickerDialog(
    current: BrowserIdentitySelection,
    onSave: (BrowserIdentitySelection) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedPreset by remember(current) { mutableStateOf(current.preset) }
    var customUa by remember(current) { mutableStateOf(current.customUserAgent) }
    var customDesktop by remember(current) { mutableStateOf(current.customUsesDesktopLayout) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val customUaInvalidMsg = stringResource(R.string.identity_custom_ua_error)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(stringResource(R.string.settings_default_identity_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BrowserIdentityPreset.entries.forEach { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedPreset = preset
                                validationError = null
                                if (preset != BrowserIdentityPreset.CUSTOM) {
                                    onSave(
                                        BrowserIdentitySelection(
                                            preset = preset,
                                            customUserAgent = customUa,
                                            customUsesDesktopLayout = preset.defaultUsesDesktopLayout,
                                        )
                                    )
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("default_identity_option_${preset.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = preset == selectedPreset,
                            onClick = {
                                selectedPreset = preset
                                validationError = null
                                if (preset != BrowserIdentityPreset.CUSTOM) {
                                    onSave(
                                        BrowserIdentitySelection(
                                            preset = preset,
                                            customUserAgent = customUa,
                                            customUsesDesktopLayout = preset.defaultUsesDesktopLayout,
                                        )
                                    )
                                }
                            },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (selectedPreset == BrowserIdentityPreset.CUSTOM) {
                    Spacer(modifier = Modifier.size(6.dp))
                    OutlinedTextField(
                        value = customUa,
                        onValueChange = {
                            customUa = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.identity_custom_ua_label)) },
                        placeholder = { Text(stringResource(R.string.identity_custom_ua_placeholder)) },
                        singleLine = false,
                        maxLines = 3,
                        isError = validationError != null,
                        supportingText = validationError?.let { msg -> { Text(msg) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_custom_ua_input"),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { customDesktop = !customDesktop }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.identity_custom_desktop_toggle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = customDesktop,
                            onCheckedChange = { customDesktop = it },
                            modifier = Modifier.testTag("settings_custom_ua_desktop_switch"),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
        confirmButton = {
            if (selectedPreset == BrowserIdentityPreset.CUSTOM) {
                Button(
                    onClick = {
                        if (!BrowserIdentitySelection.isValidCustomUserAgent(customUa)) {
                            validationError = customUaInvalidMsg
                        } else {
                            onSave(
                                BrowserIdentitySelection(
                                    preset = BrowserIdentityPreset.CUSTOM,
                                    customUserAgent = BrowserIdentitySelection.sanitizeCustomUserAgent(customUa),
                                    customUsesDesktopLayout = customDesktop,
                                )
                            )
                        }
                    },
                    modifier = Modifier.testTag("settings_custom_ua_save_button"),
                ) {
                    Text(stringResource(R.string.identity_save_action))
                }
            }
        },
    )
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp),
    )
}

@Composable
private fun AppearancePickerDialog(
    selected: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(stringResource(R.string.settings_appearance_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(mode) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("appearance_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = mode == selected,
                            onClick = { onSelect(mode) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
    )
}

@Composable
private fun TextSizePickerDialog(
    selectedPercent: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(stringResource(R.string.settings_text_size_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ALLOWED_TEXT_ZOOM_PERCENTAGES.forEach { percent ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(percent) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("text_size_option_$percent"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = percent == selectedPercent,
                            onClick = { onSelect(percent) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (percent == 100) "100% (Default)" else "$percent%",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_text_size_preview),
                                fontSize = (13f * (percent / 100f)).sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp, end = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false,
) {
    val tint = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val containerColor = if (isDestructive) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isDestructive) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
