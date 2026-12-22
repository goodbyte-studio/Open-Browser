package com.example.ui.browser.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.EngineInfoSnapshot
import com.example.core.model.JsDialogState
import com.example.core.model.SiteMode
import com.example.ui.browser.BrowserUiState
import com.example.ui.theme.LocalBrowserStatusColors

@Composable
fun BrowserOverflowMenuItems(
    state: BrowserUiState,
    onOpenBookmarks: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleGlobalDesktopDefault: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onSharePage: () -> Unit,
    onOpenClearData: () -> Unit,
    onOpenEngineInfo: () -> Unit,
) {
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
        text = { Text(stringResource(R.string.menu_settings)) },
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

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_desktop_site)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.DesktopWindows,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            Icon(
                imageVector = if (state.isDesktopModeActive) {
                    Icons.Rounded.CheckBox
                } else {
                    Icons.Rounded.CheckBoxOutlineBlank
                },
                contentDescription = null,
                tint = if (state.isDesktopModeActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onToggleDesktopSite,
        modifier = Modifier.testTag("menu_desktop_site_item"),
    )

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_desktop_default)) },
        leadingIcon = { Spacer(modifier = Modifier.size(20.dp)) },
        trailingIcon = {
            val isDefaultDesktop = state.defaultSiteMode == SiteMode.DESKTOP
            Icon(
                imageVector = if (isDefaultDesktop) {
                    Icons.Rounded.CheckBox
                } else {
                    Icons.Rounded.CheckBoxOutlineBlank
                },
                contentDescription = null,
                tint = if (isDefaultDesktop) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onToggleGlobalDesktopDefault,
        modifier = Modifier.testTag("menu_default_desktop_item"),
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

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

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_share)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        enabled = state.isShareAvailable,
        onClick = onSharePage,
        modifier = Modifier.testTag("menu_share_item"),
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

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

    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_engine_info)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenEngineInfo,
        modifier = Modifier.testTag("menu_engine_info_item"),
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
        containerColor = MaterialTheme.colorScheme.surface,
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
                    text = stringResource(R.string.engine_sheet_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.engine_sheet_phase),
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
            }

            InfoBlock(title = stringResource(R.string.engine_label_features)) {
                CapabilityRow(
                    label = "User-Agent Client Hints (Sec-CH-UA-Mobile: ?0)",
                    supported = engineInfo.supportsUserAgentMetadata,
                )
                CapabilityRow(
                    label = "Document-Start JS Identity Script",
                    supported = engineInfo.supportsDocumentStartScript,
                )
                CapabilityRow(
                    label = "Algorithmic Darkening",
                    supported = engineInfo.supportsAlgorithmicDarkening,
                )
                CapabilityRow(
                    label = "Login Popup Routing (Single-Window)",
                    supported = engineInfo.supportsMultiWindowPopupRouting,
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
                            text = stringResource(R.string.engine_label_extensions),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.engine_ext_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            InfoBlock(title = stringResource(R.string.engine_label_boundaries)) {
                Text(
                    text = stringResource(R.string.engine_desktop_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            InfoBlock(title = stringResource(R.string.engine_label_roadmap)) {
                Text(
                    text = stringResource(R.string.engine_roadmap_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

@Composable
private fun InfoBlock(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
