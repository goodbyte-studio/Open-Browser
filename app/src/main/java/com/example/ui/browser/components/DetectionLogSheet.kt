package com.example.ui.browser.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.url.UrlResolver
import com.example.engine.diagnostics.DetectionCategory
import com.example.engine.diagnostics.DetectionLogEntry
import com.example.engine.diagnostics.DetectionLogFilter
import com.example.engine.diagnostics.DetectionSeverity
import com.example.ui.browser.BrowserUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBrowserStatusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetectionLogSheet(
    state: BrowserUiState,
    onSelectFilter: (DetectionLogFilter) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyReport: () -> Unit,
    onExportReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalBrowserStatusColors.current
    val hostLabel = remember(state.currentUrl, state.isHomeVisible) {
        if (state.isHomeVisible) {
            ""
        } else {
            UrlResolver.formatDisplayHost(state.currentUrl).ifBlank { state.currentUrl }
        }
    }

    val allLogs = state.currentTabDetectionLogs
    val riskCount by remember(allLogs) {
        derivedStateOf {
            allLogs.count {
                it.severity == DetectionSeverity.WARNING || it.severity == DetectionSeverity.LEAK
            }
        }
    }
    val locationCount by remember(allLogs) {
        derivedStateOf {
            allLogs.count { it.category == DetectionCategory.LOCATION }
        }
    }
    val filteredLogs by remember(allLogs, state.detectionLogFilter) {
        derivedStateOf {
            val base = when (state.detectionLogFilter) {
                DetectionLogFilter.ALL -> allLogs
                DetectionLogFilter.WARNINGS_LEAKS -> allLogs.filter {
                    it.severity == DetectionSeverity.WARNING || it.severity == DetectionSeverity.LEAK
                }
                DetectionLogFilter.JS_APIS -> allLogs.filter {
                    it.category == DetectionCategory.JS_API || it.category == DetectionCategory.DOM_BLOCK_SIGNAL
                }
                DetectionLogFilter.LOCATION -> allLogs.filter {
                    it.category == DetectionCategory.LOCATION
                }
                DetectionLogFilter.FRAMES_CSS -> allLogs.filter {
                    it.category == DetectionCategory.IFRAME_GUARD || it.category == DetectionCategory.CSS_MEDIA
                }
                DetectionLogFilter.HEADERS_REDIRECTS -> allLogs.filter {
                    it.category == DetectionCategory.HEADER_REDIRECT
                }
            }
            base.asReversed()
        }
    }

    val diag = state.liveDiagnostics
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("detection_log_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.detection_log_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (hostLabel.isNotBlank()) hostLabel else stringResource(R.string.detection_log_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!state.isHomeVisible) {
                    IconButton(
                        onClick = onRefreshDiagnostics,
                        modifier = Modifier.testTag("detection_log_refresh_button"),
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
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onClearLogs,
                    enabled = allLogs.isNotEmpty(),
                    modifier = Modifier.testTag("detection_log_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.detection_log_clear_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("detection_log_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.detection_log_close_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick metric pills
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    SummaryMetricPill(
                        label = stringResource(R.string.detection_log_stat_risks, riskCount),
                        bg = if (riskCount > 0) statusColors.warning.copy(alpha = 0.14f) else statusColors.secure.copy(alpha = 0.14f),
                        fg = if (riskCount > 0) statusColors.warning else statusColors.secure,
                    )
                }
                item {
                    SummaryMetricPill(
                        label = stringResource(
                            R.string.detection_log_stat_css,
                            diag?.cssRulesRewrittenCount ?: 0,
                        ),
                        bg = MaterialTheme.colorScheme.secondaryContainer,
                        fg = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                item {
                    SummaryMetricPill(
                        label = stringResource(
                            R.string.detection_log_stat_frames,
                            diag?.iframeCount ?: 0,
                        ),
                        bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                        fg = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (diag != null && diag.innerWidth > 0 && diag.innerHeight > 0) {
                    val isHeightClamped = diag.rawInnerHeight > 0 && diag.rawInnerHeight != diag.innerHeight
                    item {
                        SummaryMetricPill(
                            label = if (isHeightClamped) {
                                stringResource(
                                    R.string.detection_log_stat_viewport_clamped,
                                    diag.innerWidth,
                                    diag.innerHeight,
                                    diag.rawInnerHeight,
                                )
                            } else {
                                stringResource(
                                    R.string.detection_log_stat_viewport,
                                    diag.innerWidth,
                                    diag.innerHeight,
                                )
                            },
                            bg = if (isHeightClamped) {
                                statusColors.secure.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            fg = if (isHeightClamped) {
                                statusColors.secure
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (diag?.mockLocationActive == true || state.isMockLocationBadgeVisible) {
                    item {
                        SummaryMetricPill(
                            label = stringResource(R.string.detection_log_stat_mock_gps_on),
                            bg = MaterialTheme.colorScheme.tertiaryContainer,
                            fg = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
                if (locationCount > 0) {
                    item {
                        SummaryMetricPill(
                            label = stringResource(R.string.detection_log_stat_location, locationCount),
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            fg = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                if ((diag?.networkErrorCount ?: 0) > 0) {
                    item {
                        SummaryMetricPill(
                            label = stringResource(
                                R.string.detection_log_stat_net_errors,
                                diag?.networkErrorCount ?: 0,
                            ),
                            bg = statusColors.error.copy(alpha = 0.14f),
                            fg = statusColors.error,
                        )
                    }
                }
                if ((diag?.corsBlockedStylesheetCount ?: 0) > 0) {
                    item {
                        SummaryMetricPill(
                            label = stringResource(
                                R.string.detection_log_stat_cors,
                                diag?.corsBlockedStylesheetCount ?: 0,
                            ),
                            bg = statusColors.warning.copy(alpha = 0.14f),
                            fg = statusColors.warning,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Privacy redaction guarantee strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = statusColors.secure,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.detection_log_redaction_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Category filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(DetectionLogFilter.entries, key = { it.name }) { filter ->
                    FilterChip(
                        selected = state.detectionLogFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        modifier = Modifier.testTag("detection_filter_${filter.name.lowercase(Locale.US)}"),
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )

            // Main scrollable telemetry log list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("detection_log_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (diag != null && diag.detectedBlockSignals.isNotEmpty()) {
                    item(key = "dom_block_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = statusColors.error.copy(alpha = 0.10f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detection_dom_block_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = statusColors.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.detection_log_block_alert_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = statusColors.error,
                                    )
                                    diag.detectedBlockSignals.forEach { snippet ->
                                        Text(
                                            text = snippet,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredLogs.isEmpty()) {
                    item(key = "empty_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val emptyTitleRes = if (state.detectionLogFilter == DetectionLogFilter.LOCATION) {
                                    R.string.detection_log_location_empty_title
                                } else {
                                    R.string.detection_log_empty_title
                                }
                                val emptyBodyRes = if (state.detectionLogFilter == DetectionLogFilter.LOCATION) {
                                    R.string.detection_log_location_empty_body
                                } else {
                                    R.string.detection_log_empty_body
                                }
                                Text(
                                    text = stringResource(emptyTitleRes),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(emptyBodyRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(filteredLogs, key = { it.key }) { entry ->
                        DetectionLogRowCard(
                            entry = entry,
                            formattedTime = timeFormatter.format(Date(entry.timestampMs)),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Pinned copy + export footer bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onCopyReport,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_detection_log_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.detection_log_copy_button))
                }
                Button(
                    onClick = onExportReport,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_detection_log_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.detection_log_export_button))
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricPill(
    label: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun DetectionLogRowCard(
    entry: DetectionLogEntry,
    formattedTime: String,
) {
    val statusColors = LocalBrowserStatusColors.current
    val (sevBg, sevFg) = when (entry.severity) {
        DetectionSeverity.SPOOFED -> statusColors.secure.copy(alpha = 0.14f) to statusColors.secure
        DetectionSeverity.REWRITTEN -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        DetectionSeverity.WARNING -> statusColors.warning.copy(alpha = 0.14f) to statusColors.warning
        DetectionSeverity.LEAK -> statusColors.error.copy(alpha = 0.14f) to statusColors.error
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(shape = RoundedCornerShape(6.dp), color = sevBg) {
                    Text(
                        text = entry.severity.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = sevFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = entry.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                ) {
                    Text(
                        text = entry.frame,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (entry.hitCount > 1) {
                    Text(
                        text = "×${entry.hitCount}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = entry.target,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (entry.observedValue.isNotBlank()) {
                Text(
                    text = entry.observedValue,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (entry.caller.isNotBlank()) {
                Text(
                    text = "at ${entry.caller}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
