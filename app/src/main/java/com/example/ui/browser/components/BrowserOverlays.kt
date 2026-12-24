package com.example.ui.browser.components

import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.R
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SecurityState
import com.example.core.url.UrlResolver
import com.example.ui.browser.BrowserUiState
import com.example.ui.theme.LocalBrowserStatusColors
import com.example.ui.theme.OpenBrowserMotion

@Composable
fun BrowserOverflowMenuItems(
    state: BrowserUiState,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onBookmarkClick: () -> Unit,
    onSharePage: () -> Unit,
    onOpenAbout: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDocument: () -> Unit,
    onOpenProxy: () -> Unit,
    onOpenMockLocation: () -> Unit,
    onOpenShield: () -> Unit = {},
    onOpenIdentitySheet: () -> Unit,
    onToggleWorkspaceShell: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenClearData: () -> Unit,
) {
    val quickStarScale by animateFloatAsState(
        targetValue = if (state.isCurrentPageBookmarked) 1.1f else 1f,
        animationSpec = OpenBrowserMotion.bouncyIconSpring(),
        label = "quick_star_scale",
    )

    // Chrome-style top quick-action icon row with subtle tonal circular pills
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            enabled = state.canGoBack,
            modifier = Modifier
                .weight(1f)
                .testTag("menu_quick_back"),
        ) {
            QuickActionCircle(enabled = state.canGoBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.nav_back_cd),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        IconButton(
            onClick = onForward,
            enabled = state.canGoForward,
            modifier = Modifier
                .weight(1f)
                .testTag("menu_quick_forward"),
        ) {
            QuickActionCircle(enabled = state.canGoForward) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(R.string.nav_forward_cd),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        IconButton(
            onClick = onBookmarkClick,
            enabled = !state.isHomeVisible,
            modifier = Modifier
                .weight(1f)
                .testTag("menu_quick_bookmark"),
        ) {
            QuickActionCircle(
                enabled = !state.isHomeVisible,
                highlighted = state.isCurrentPageBookmarked && !state.isHomeVisible,
            ) {
                Icon(
                    imageVector = if (state.isCurrentPageBookmarked) {
                        Icons.Rounded.Star
                    } else {
                        Icons.Rounded.StarOutline
                    },
                    contentDescription = stringResource(
                        if (state.isCurrentPageBookmarked) R.string.nav_bookmark_edit_cd
                        else R.string.nav_bookmark_add_cd
                    ),
                    tint = when {
                        state.isHomeVisible -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
                        state.isCurrentPageBookmarked -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            scaleX = quickStarScale
                            scaleY = quickStarScale
                        },
                )
            }
        }
        IconButton(
            onClick = onSharePage,
            enabled = state.isShareAvailable,
            modifier = Modifier
                .weight(1f)
                .testTag("menu_quick_share"),
        ) {
            QuickActionCircle(enabled = state.isShareAvailable) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = stringResource(R.string.menu_share),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        IconButton(
            onClick = onOpenAbout,
            modifier = Modifier
                .weight(1f)
                .testTag("menu_quick_info"),
        ) {
            QuickActionCircle(enabled = true) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = stringResource(R.string.menu_about),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_new_tab)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onNewTab,
        modifier = Modifier.testTag("menu_new_tab_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_new_incognito_tab)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.VisibilityOff,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onNewIncognitoTab,
        modifier = Modifier.testTag("menu_new_incognito_tab_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_bookmarks)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenBookmarks,
        modifier = Modifier.testTag("menu_bookmarks_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_history)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenHistory,
        modifier = Modifier.testTag("menu_history_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_downloads)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenDownloads,
        modifier = Modifier.testTag("menu_downloads_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_open_document)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenDocument,
        modifier = Modifier.testTag("menu_open_document_item"),
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_proxy_vpn)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.VpnKey,
                contentDescription = null,
                tint = if (state.isProxyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = if (state.isProxyActive && state.activeProxyNode != null) {
            {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = state.activeProxyNode.countryCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        } else null,
        onClick = onOpenProxy,
        modifier = Modifier.testTag("menu_proxy_vpn_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_mock_location)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = if (state.isMockLocationBadgeVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = if (state.isMockLocationBadgeVisible) {
            {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string.location_active_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        } else null,
        onClick = onOpenMockLocation,
        modifier = Modifier.testTag("menu_mock_location_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_site_shield)) },
        leadingIcon = {
            val blockingOn = state.isTrackerBlockingEnabledForCurrentSite
            Icon(
                imageVector = if (blockingOn) Icons.Rounded.Shield else Icons.Rounded.GppMaybe,
                contentDescription = null,
                tint = if (blockingOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = if (state.blockedTrackersCount > 0 && state.isTrackerBlockingEnabledForCurrentSite) {
            {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = state.blockedTrackersCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        } else null,
        onClick = onOpenShield,
        modifier = Modifier.testTag("menu_site_shield_item"),
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_identity_title)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = state.activeIdentity.displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        },
        onClick = onOpenIdentitySheet,
        modifier = Modifier.testTag("menu_identity_item"),
    )

    DropdownMenuItem(
        text = {
            Text(
                stringResource(
                    if (state.isDesktopShellEnabled) R.string.menu_workspace_to_phone
                    else R.string.menu_workspace_to_desktop
                )
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (state.isDesktopShellEnabled) {
                    Icons.Rounded.Smartphone
                } else {
                    Icons.Rounded.DesktopWindows
                },
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onToggleWorkspaceShell,
        modifier = Modifier.testTag("menu_workspace_toggle_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_find_in_page)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        enabled = !state.isHomeVisible,
        onClick = onOpenFindInPage,
        modifier = Modifier.testTag("menu_find_item"),
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_settings_simple)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenSettings,
        modifier = Modifier.testTag("menu_settings_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_clear_data)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenClearData,
        modifier = Modifier.testTag("menu_clear_data_item"),
    )
}

@Composable
fun ClearBrowsingDataDialog(
    onConfirm: (resetOverrides: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var resetOverrides by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = stringResource(R.string.clear_dialog_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.clear_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(14.dp))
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
                        modifier = Modifier.testTag("clear_overrides_checkbox"),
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
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("clear_data_cancel_button"),
            ) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(resetOverrides) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.testTag("clear_data_confirm_button"),
            ) {
                Text(stringResource(R.string.clear_dialog_confirm))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineInfoBottomSheet(
    engineInfo: EngineInfoSnapshot,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalBrowserStatusColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("engine_info_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text(
                    text = stringResource(R.string.about_sheet_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.about_sheet_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            InfoBlock(title = stringResource(R.string.engine_label_runtime)) {
                Text(
                    text = "${engineInfo.engineName}\n${engineInfo.packageName} · v${engineInfo.versionName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            InfoBlock(title = stringResource(R.string.engine_label_identity)) {
                Text(
                    text = engineInfo.desktopUserAgent.ifBlank { "Windows Chrome (dynamic)" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                CapabilityRow(
                    label = "User-Agent Client Hints (Sec-CH-UA-Mobile: ?0)",
                    supported = engineInfo.supportsUserAgentMetadata,
                )
                CapabilityRow(
                    label = "Document-Start JS Identity Script",
                    supported = engineInfo.supportsDocumentStartScript,
                )
            }

            InfoBlock(title = stringResource(R.string.about_sheet_sessions_title)) {
                Text(
                    text = stringResource(R.string.about_sheet_sessions_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = statusColors.warning.copy(alpha = 0.1f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = statusColors.warning,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.about_sheet_limitations_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.about_sheet_limitations_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("engine_info_close_button"),
            ) {
                Text(stringResource(R.string.engine_sheet_close))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteShieldBottomSheet(
    state: BrowserUiState,
    onToggleTrackerBlocking: (Boolean) -> Unit,
    onOpenIdentitySheet: () -> Unit,
    onRefreshDiagnostics: () -> Unit = {},
    onClearSiteDataAndReload: () -> Unit = {},
    onOpenDetectionLog: () -> Unit = {},
    onCopyDetectionReport: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalBrowserStatusColors.current
    val currentHost = remember(state.currentUrl, state.isHomeVisible) {
        if (state.isHomeVisible) null else UrlResolver.extractHost(state.currentUrl)
    }
    val displayHost = currentHost
        ?: if (state.isHomeVisible) {
            stringResource(R.string.shield_start_page_host)
        } else {
            UrlResolver.formatDisplayHost(state.currentUrl).ifBlank { state.currentUrl }
        }
    val blockingOn = state.isTrackerBlockingEnabledForCurrentSite
    val blockedCount = state.blockedTrackersCount

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("site_shield_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header with Shield icon + site host + security & mode chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (blockingOn) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (blockingOn) Icons.Rounded.Shield else Icons.Rounded.GppMaybe,
                            contentDescription = null,
                            tint = if (blockingOn) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shield_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = displayHost,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("shield_host_label"),
                    )
                }
            }

            // Security & Desktop Mode pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val (secLabel, secBg, secFg) = when (state.securityState) {
                    SecurityState.SECURE -> Triple(
                        stringResource(R.string.shield_status_secure),
                        statusColors.secure.copy(alpha = 0.14f),
                        statusColors.secure,
                    )
                    SecurityState.INSECURE -> Triple(
                        stringResource(R.string.shield_status_insecure),
                        statusColors.warning.copy(alpha = 0.14f),
                        statusColors.warning,
                    )
                    SecurityState.ERROR -> Triple(
                        stringResource(R.string.shield_status_error),
                        statusColors.error.copy(alpha = 0.14f),
                        statusColors.error,
                    )
                    SecurityState.HOME -> Triple(
                        stringResource(R.string.shield_status_secure),
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = secBg,
                ) {
                    Text(
                        text = secLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = secFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                val layoutChipLabel = stringResource(
                    if (state.activeIdentity.effectiveDesktopLayout) R.string.shield_layout_desktop
                    else R.string.shield_layout_mobile
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (state.activeIdentity.effectiveDesktopLayout) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenIdentitySheet)
                        .testTag("shield_identity_chip"),
                ) {
                    Text(
                        text = stringResource(
                            R.string.shield_identity_active_chip,
                            state.activeIdentity.displayLabel,
                            layoutChipLabel,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.activeIdentity.effectiveDesktopLayout) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            // Subdomain rewrite banner if redirected from m.* -> desktop
            val rewrittenFrom = state.rewrittenFromMobileHost
            if (!rewrittenFrom.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shield_subdomain_rewrite_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.shield_subdomain_rewritten_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = stringResource(
                                    R.string.shield_subdomain_rewritten_body,
                                    rewrittenFrom,
                                    displayHost,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }

            // Blocked Counter + Per-Site Tracker Toggle Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.shield_toggle_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (currentHost != null) {
                                    stringResource(R.string.shield_toggle_site_desc, currentHost)
                                } else {
                                    stringResource(R.string.shield_toggle_global_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = blockingOn,
                            onCheckedChange = onToggleTrackerBlocking,
                            modifier = Modifier.testTag("shield_tracker_toggle"),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                    val summaryText = when {
                        !blockingOn -> stringResource(R.string.shield_protection_paused)
                        blockedCount == 0 -> stringResource(R.string.shield_blocked_none)
                        blockedCount == 1 -> stringResource(R.string.shield_blocked_count_one)
                        else -> stringResource(R.string.shield_blocked_count_many, blockedCount)
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (blockingOn && blockedCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.testTag("shield_blocked_summary"),
                    )
                }
            }

            // Blocked Tracker Breakdown List
            InfoBlock(title = stringResource(R.string.shield_blocked_list_title)) {
                when {
                    !blockingOn -> {
                        Text(
                            text = stringResource(R.string.shield_trackers_allowed_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.currentTabBlockedTrackers.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.shield_no_trackers_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.currentTabBlockedTrackers.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.host,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = entry.category.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = "×${entry.count}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Page Debugger & Desktop Signals
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shield_live_diagnostics_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.shield_diagnostics_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (!state.isHomeVisible) {
                            IconButton(
                                onClick = onRefreshDiagnostics,
                                modifier = Modifier.testTag("shield_refresh_diagnostics"),
                            ) {
                                if (state.isRunningDiagnostics) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.shield_diagnostics_refresh),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    when {
                        state.isHomeVisible -> {
                            Text(
                                text = stringResource(R.string.shield_diagnostics_home_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        state.isRunningDiagnostics && state.liveDiagnostics == null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.shield_diagnostics_probing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        state.liveDiagnostics != null -> {
                            val diag = state.liveDiagnostics
                            val expectDesktop = state.activeIdentity.effectiveDesktopLayout
                            val platformMatch = when (state.activeIdentity.preset) {
                                BrowserIdentityPreset.WINDOWS ->
                                    diag.platform.contains("Win", ignoreCase = true) && diag.maxTouchPoints == 0
                                BrowserIdentityPreset.MACOS ->
                                    diag.platform.contains("Mac", ignoreCase = true) && diag.maxTouchPoints == 0
                                BrowserIdentityPreset.LINUX ->
                                    diag.platform.contains("Linux", ignoreCase = true) && diag.maxTouchPoints == 0
                                BrowserIdentityPreset.ANDROID ->
                                    diag.maxTouchPoints > 0
                                BrowserIdentityPreset.IPHONE ->
                                    diag.platform.contains("iPhone", ignoreCase = true) && diag.maxTouchPoints > 0
                                BrowserIdentityPreset.CUSTOM ->
                                    if (expectDesktop) diag.maxTouchPoints == 0 else diag.maxTouchPoints > 0
                            }
                            CapabilityRow(
                                label = "platform: ${diag.platform} · maxTouchPoints: ${diag.maxTouchPoints}",
                                supported = platformMatch,
                            )
                            CapabilityRow(
                                label = "ontouchstart: ${diag.hasOntouchstart} · TouchEvent: ${diag.hasTouchEvent}",
                                supported = if (expectDesktop) {
                                    !diag.hasOntouchstart && !diag.hasTouchEvent
                                } else {
                                    diag.hasOntouchstart || diag.hasTouchEvent
                                },
                            )
                            val isClamped = diag.rawInnerHeight > 0 && diag.rawInnerHeight != diag.innerHeight ||
                                (diag.rawInnerWidth > 0 && diag.rawInnerWidth != diag.innerWidth)
                            val rawViewportNote = if (isClamped) {
                                " (raw ${diag.rawInnerWidth}×${diag.rawInnerHeight} clamped)"
                            } else {
                                ""
                            }
                            CapabilityRow(
                                label = "viewport: ${diag.innerWidth}×${diag.innerHeight} · client: ${diag.clientWidth}×${diag.clientHeight}$rawViewportNote",
                                supported = if (expectDesktop) {
                                    diag.innerWidth >= 1024 && diag.clientWidth >= 1024 && diag.innerHeight <= diag.innerWidth
                                } else {
                                    diag.innerWidth in 300..900
                                },
                            )
                            CapabilityRow(
                                label = "outer: ${diag.outerWidth}×${diag.outerHeight} · screen: ${diag.screenWidth}×${diag.screenHeight} (${diag.screenOrientation})",
                                supported = if (expectDesktop) {
                                    diag.outerWidth >= 1024 && diag.screenWidth >= 1024 && diag.screenOrientation.startsWith("landscape", ignoreCase = true)
                                } else {
                                    diag.screenWidth > 0 && diag.screenHeight > 0
                                },
                            )
                            if (diag.colorDepth > 0 || diag.languages.isNotBlank() || diag.networkErrorCount > 0) {
                                CapabilityRow(
                                    label = "colorDepth: ${diag.colorDepth} · lang: ${diag.languages.ifBlank { "default" }} · net errs: ${diag.networkErrorCount}",
                                    supported = diag.networkErrorCount == 0,
                                )
                            }
                            CapabilityRow(
                                label = "pointer:fine=${diag.pointerFine} · hover:hover=${diag.hoverHover} · uaMobile=${diag.uaMobile}",
                                supported = if (expectDesktop) {
                                    diag.pointerFine && diag.hoverHover && diag.uaMobile == false
                                } else {
                                    !diag.pointerFine
                                },
                            )
                            val expectChromeObject = state.activeIdentity.preset != BrowserIdentityPreset.IPHONE
                            CapabilityRow(
                                label = "window.chrome: ${diag.hasWindowChrome} · connection.type: ${diag.connectionType}",
                                supported = (diag.hasWindowChrome == expectChromeObject) &&
                                    (!expectDesktop || (diag.connectionType != "wifi" && diag.connectionType != "cellular")),
                            )
                            CapabilityRow(
                                label = "native toString: ${diag.nativeToStringOk} · ${diag.uaDataClassName}",
                                supported = diag.nativeToStringOk && (
                                    state.activeIdentity.preset == BrowserIdentityPreset.IPHONE ||
                                        diag.uaDataClassName == "[object NavigatorUAData]"
                                    ),
                            )
                            CapabilityRow(
                                label = if (diag.cssPointerCoarse) {
                                    "CSS @media (pointer: coarse): true (WebView C++ limit)"
                                } else {
                                    "CSS @media (pointer: coarse): false"
                                },
                                supported = !diag.cssPointerCoarse,
                            )
                            CapabilityRow(
                                label = "CSS rewritten: ${diag.cssRulesRewrittenCount} · CORS locked: ${diag.corsBlockedStylesheetCount} · iframes: ${diag.iframeCount}",
                                supported = diag.corsBlockedStylesheetCount == 0,
                            )
                            if (diag.detectedBlockSignals.isNotEmpty()) {
                                CapabilityRow(
                                    label = "DOM block banner detected (${diag.detectedBlockSignals.size})",
                                    supported = false,
                                )
                            }
                            CapabilityRow(
                                label = stringResource(
                                    if (diag.hasVercelLive) R.string.shield_vercel_detected
                                    else R.string.shield_vercel_not_detected
                                ),
                                supported = true,
                            )
                            Text(
                                text = "meta viewport: ${diag.viewport.ifBlank { "(none)" }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "UA: ${diag.userAgent}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onOpenDetectionLog,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("shield_open_detection_log_button"),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.detection_log_open_button,
                                    state.currentTabDetectionLogs.size,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onCopyDetectionReport,
                            modifier = Modifier.testTag("shield_copy_detection_log_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.detection_log_quick_copy_cd),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    if (!state.isHomeVisible) {
                        Text(
                            text = stringResource(R.string.shield_cache_refresh_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onClearSiteDataAndReload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shield_clear_site_reload_button"),
                        ) {
                            Text(stringResource(R.string.shield_clear_reload_action))
                        }
                    }
                }
            }

            // Page Console logs from WebChromeClient
            InfoBlock(title = stringResource(R.string.shield_console_title)) {
                val logs = state.currentTabConsoleLogs
                if (logs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.shield_console_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        logs.asReversed().take(15).forEach { entry ->
                            val isErr = entry.level.equals("ERROR", ignoreCase = true)
                            val isWarn = entry.level.equals("WARNING", ignoreCase = true)
                            val badgeBg = when {
                                isErr -> statusColors.error.copy(alpha = 0.14f)
                                isWarn -> statusColors.warning.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                            val badgeFg = when {
                                isErr -> statusColors.error
                                isWarn -> statusColors.warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeBg,
                                ) {
                                    Text(
                                        text = entry.level.take(5),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.message,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val src = entry.source.substringAfterLast('/').ifBlank { entry.source }
                                    if (src.isNotBlank()) {
                                        Text(
                                            text = "$src:${entry.lineNumber}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Active Identity & Guard Checklist
            InfoBlock(title = stringResource(R.string.shield_desktop_guard_title)) {
                val desktopOn = state.activeIdentity.effectiveDesktopLayout
                CapabilityRow(
                    label = "${state.activeIdentity.displayLabel} User-Agent & Client Hints",
                    supported = true,
                )
                CapabilityRow(
                    label = "1280px Viewport, clientWidth & matchMedia Breakpoints",
                    supported = desktopOn,
                )
                CapabilityRow(
                    label = "Mouse PointerEvents & Touch / Window.prototype Guard",
                    supported = desktopOn,
                )
                CapabilityRow(
                    label = "Desktop WebGL GPU, AC Battery & Desktop Voices",
                    supported = desktopOn,
                )
                CapabilityRow(
                    label = "X-Requested-With Stripped & m.* Subdomain Rewrite",
                    supported = desktopOn,
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onOpenIdentitySheet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shield_switch_desktop_button"),
                ) {
                    Text(stringResource(R.string.identity_sheet_title))
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = statusColors.warning.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = statusColors.warning,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.shield_limitations_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shield_close_button"),
            ) {
                Text(stringResource(R.string.shield_close))
            }
        }
    }
}

@Composable
fun PopupBrowserWindowOverlay(
    popupView: View,
    url: String,
    onOpenInTab: () -> Unit,
    onClose: () -> Unit,
) {
    val safeHost = remember(url) {
        UrlResolver.formatDisplayHost(url).ifBlank { url }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars))
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .testTag("popup_browser_overlay"),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (url.startsWith("https://")) {
                            Icons.Rounded.Lock
                        } else {
                            Icons.Rounded.Public
                        },
                        contentDescription = null,
                        tint = if (url.startsWith("https://")) {
                            LocalBrowserStatusColors.current.secure
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.popup_window_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (safeHost.isNotBlank()) {
                            Text(
                                text = safeHost,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (url.startsWith("http")) {
                        TextButton(
                            onClick = onOpenInTab,
                            modifier = Modifier.testTag("popup_open_in_tab_button"),
                        ) {
                            Text(stringResource(R.string.popup_open_in_tab))
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("popup_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.popup_close_cd),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                key(popupView) {
                    AndroidView(
                        factory = {
                            (popupView.parent as? ViewGroup)?.removeView(popupView)
                            popupView
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("popup_webview_container"),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionCircle(
    enabled: Boolean,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                when {
                    highlighted -> MaterialTheme.colorScheme.primaryContainer
                    enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.3f)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun InfoBlock(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun CapabilityRow(
    label: String,
    supported: Boolean,
) {
    val statusColors = LocalBrowserStatusColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = if (supported) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (supported) statusColors.secure else statusColors.warning,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun JsDialogOverlay(
    dialog: JsDialogState,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        is JsDialogState.Alert -> {
            AlertDialog(
                onDismissRequest = {
                    dialog.onDismiss()
                    onDismiss()
                },
                text = { Text(dialog.message, style = MaterialTheme.typography.bodyMedium) },
                confirmButton = {
                    TextButton(onClick = {
                        dialog.onDismiss()
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.js_dialog_ok))
                    }
                },
            )
        }
        is JsDialogState.Confirm -> {
            AlertDialog(
                onDismissRequest = {
                    dialog.onResult(false)
                    onDismiss()
                },
                text = { Text(dialog.message, style = MaterialTheme.typography.bodyMedium) },
                dismissButton = {
                    TextButton(onClick = {
                        dialog.onResult(false)
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog.onResult(true)
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.js_dialog_ok))
                    }
                },
            )
        }
        is JsDialogState.Prompt -> {
            var input by remember(dialog) { mutableStateOf(dialog.defaultValue) }
            AlertDialog(
                onDismissRequest = {
                    dialog.onResult(null)
                    onDismiss()
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(dialog.message, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dialog.onResult(null)
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog.onResult(input)
                        onDismiss()
                    }) {
                        Text(stringResource(R.string.js_dialog_ok))
                    }
                },
            )
        }
    }
}
