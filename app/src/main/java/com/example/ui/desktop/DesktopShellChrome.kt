package com.example.ui.desktop

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.HOME_URL
import com.example.core.url.UrlResolver
import com.example.ui.browser.BrowserTabSummary
import com.example.ui.browser.BrowserUiState
import com.example.ui.browser.StartPageShortcut
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopWallpaperCanvas(
    shortcuts: List<StartPageShortcut>,
    isWindowMinimized: Boolean,
    onShortcutClick: (String) -> Unit,
    onResumeBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgTop = MaterialTheme.colorScheme.surfaceContainerLowest
    val bgMid = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val bgBottom = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    val glowAccent = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
    val primaryGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val gridDotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(bgTop, bgMid, bgBottom),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.22f, size.height * 0.20f),
                        radius = size.minDimension * 0.78f,
                    ),
                    radius = size.minDimension * 0.78f,
                    center = Offset(size.width * 0.22f, size.height * 0.20f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowAccent, Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.76f),
                        radius = size.minDimension * 0.72f,
                    ),
                    radius = size.minDimension * 0.72f,
                    center = Offset(size.width * 0.82f, size.height * 0.76f),
                )
                val step = 36.dp.toPx()
                var x = step * 0.5f
                while (x < size.width) {
                    var y = step * 0.5f
                    while (y < size.height) {
                        drawCircle(color = gridDotColor, radius = 1.2.dp.toPx(), center = Offset(x, y))
                        y += step
                    }
                    x += step
                }
            }
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("desktop_wallpaper_canvas"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.desktop_shell_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.desktop_resolution_badge),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Desktop icon grid (pinned bookmarks & top sites)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                DesktopIconTile(
                    title = stringResource(R.string.app_name),
                    subtitle = if (isWindowMinimized) "Minimized" else "Open",
                    onClick = onResumeBrowser,
                    testTag = "desktop_icon_browser",
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }

                shortcuts.forEach { shortcut ->
                    val bitmap = remember(shortcut.favicon) {
                        shortcut.favicon?.let { bytes ->
                            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                                .getOrNull()
                        }
                    }
                    DesktopIconTile(
                        title = shortcut.title,
                        subtitle = null,
                        onClick = { onShortcutClick(shortcut.url) },
                        testTag = "desktop_shortcut_${shortcut.id}",
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        } else {
                            Text(
                                text = shortcut.title.trim().take(1).uppercase().ifEmpty { "•" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            if (shortcuts.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    modifier = Modifier.widthIn(max = 360.dp),
                ) {
                    Text(
                        text = stringResource(R.string.desktop_empty_shortcuts_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopIconTile(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    testTag: String,
    iconContent: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                iconContent()
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun DesktopWindowHeader(
    state: BrowserUiState,
    onSelectTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (String) -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onDragBy: (dxPx: Float, dyPx: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleTabs = if (state.isIncognitoActive) state.incognitoTabs else state.regularTabs
    val dragModifier = if (!state.isDesktopWindowMaximized) {
        Modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                onDragBy(dragAmount.x, dragAmount.y)
            }
        }
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(dragModifier)
            .testTag("desktop_window_header"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Scrollable desktop-style tab strip
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                visibleTabs.forEach { tab ->
                    DesktopTabChip(
                        tab = tab,
                        isActive = tab.id == state.activeTabId,
                        showClose = visibleTabs.size > 1,
                        onSelect = { onSelectTab(tab.id) },
                        onClose = { onCloseTab(tab.id) },
                    )
                }
                IconButton(
                    onClick = onNewTab,
                    modifier = Modifier.testTag("desktop_new_tab_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.desktop_new_tab_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Window controls: Minimize, Maximize/Restore
            IconButton(
                onClick = onMinimize,
                modifier = Modifier.testTag("desktop_minimize_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.desktop_minimize_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onToggleMaximize,
                modifier = Modifier.testTag("desktop_maximize_button"),
            ) {
                Icon(
                    imageVector = if (state.isDesktopWindowMaximized) {
                        Icons.Rounded.CloseFullscreen
                    } else {
                        Icons.Rounded.OpenInFull
                    },
                    contentDescription = stringResource(
                        if (state.isDesktopWindowMaximized) R.string.desktop_restore_cd
                        else R.string.desktop_maximize_cd
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun DesktopTabChip(
    tab: BrowserTabSummary,
    isActive: Boolean,
    showClose: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val label = remember(tab.title, tab.url) {
        when {
            tab.url == HOME_URL -> "Start Page"
            tab.title.isNotBlank() -> tab.title
            else -> UrlResolver.formatDisplayHost(tab.url).ifBlank { "Tab" }
        }
    }
    val bgColor = if (isActive) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    }
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.outlineVariant
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .widthIn(min = 96.dp, max = 180.dp)
            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = if (showClose) 2.dp else 10.dp)
            .testTag("desktop_tab_${tab.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (tab.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
            contentDescription = null,
            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showClose) {
            val closeCd = stringResource(R.string.desktop_close_tab_cd)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .semantics { contentDescription = closeCd }
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
fun DesktopWindowResizeGrip(
    onResizeBy: (dxPx: Float, dyPx: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cd = stringResource(R.string.desktop_resize_grip_cd)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics { contentDescription = cd }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onResizeBy(dragAmount.x, dragAmount.y)
                }
            }
            .testTag("desktop_window_resize_grip"),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 12.dp, bottomEnd = 16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val stroke = 2.dp.toPx()
                        val col = Color(0xFF7B8794).copy(alpha = 0.7f)
                        drawLine(
                            color = col,
                            start = Offset(size.width * 0.35f, size.height * 0.82f),
                            end = Offset(size.width * 0.82f, size.height * 0.35f),
                            strokeWidth = stroke,
                        )
                        drawLine(
                            color = col,
                            start = Offset(size.width * 0.60f, size.height * 0.82f),
                            end = Offset(size.width * 0.82f, size.height * 0.60f),
                            strokeWidth = stroke,
                        )
                    },
            )
        }
    }
}
