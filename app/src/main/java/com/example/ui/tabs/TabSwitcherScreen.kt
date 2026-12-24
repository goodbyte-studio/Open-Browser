package com.example.ui.tabs

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.HOME_URL
import com.example.core.model.SecurityState
import com.example.core.url.UrlResolver
import com.example.ui.bookmarks.components.FaviconBadge
import com.example.ui.browser.BrowserTabSummary
import kotlin.math.abs
import kotlin.math.roundToInt

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.example.ui.theme.OpenBrowserMotion
import com.example.ui.theme.OpenBrowserTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSwitcherScreen(
    regularTabs: List<BrowserTabSummary>,
    incognitoTabs: List<BrowserTabSummary>,
    showIncognito: Boolean,
    baseDarkTheme: Boolean,
    activeTabId: String,
    thumbnailVersion: Int,
    thumbnailProvider: (tabId: String) -> Bitmap?,
    canReopenClosedTab: Boolean,
    onSwitchMode: (showIncognito: Boolean) -> Unit,
    onSelectTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onCloseTab: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onReloadTab: (String) -> Unit,
    onReopenClosedTab: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onCloseAllIncognitoTabs: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayedTabs = if (showIncognito) incognitoTabs else regularTabs
    val activeNewAction = if (showIncognito) onNewIncognitoTab else onNewTab
    var showMenu by remember { mutableStateOf(false) }
    var showCloseAllDialog by remember { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    BackHandler { onBack() }

    OpenBrowserTheme(isIncognito = showIncognito, darkTheme = baseDarkTheme) {
        val animatedBg by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.background,
            animationSpec = OpenBrowserMotion.colorSpring(),
            label = "tabs_bg_color",
        )
        val animatedSurface by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.surface,
            animationSpec = OpenBrowserMotion.colorSpring(),
            label = "tabs_surface_color",
        )

        Scaffold(
            modifier = modifier
                .fillMaxSize()
                .testTag("tab_switcher_screen"),
            containerColor = animatedBg,
            contentWindowInsets = WindowInsets.statusBars,
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = activeNewAction,
                    shape = RoundedCornerShape(28.dp),
                    icon = {
                        Icon(
                            imageVector = if (showIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Add,
                            contentDescription = null,
                        )
                    },
                    text = {
                        Text(
                            stringResource(
                                if (showIncognito) R.string.tabs_incognito_new else R.string.tabs_new_tab
                            )
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .testTag(if (showIncognito) "tabs_new_incognito_fab" else "tabs_new_tab_fab"),
                )
            },
            topBar = {
                Column(modifier = Modifier.background(animatedSurface)) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = animatedSurface,
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("tabs_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_back_cd),
                                )
                            }
                        },
                        title = {
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                            ) {
                                SegmentedButton(
                                    selected = !showIncognito,
                                    onClick = { onSwitchMode(false) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    modifier = Modifier.testTag("tabs_segment_regular"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.tabs_segment_regular, regularTabs.size),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                SegmentedButton(
                                    selected = showIncognito,
                                    onClick = { onSwitchMode(true) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    modifier = Modifier.testTag("tabs_segment_incognito"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.tabs_segment_incognito, incognitoTabs.size),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = activeNewAction,
                                modifier = Modifier.testTag("tabs_header_new_tab_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(
                                        if (showIncognito) R.string.tabs_incognito_new else R.string.tabs_new_tab
                                    ),
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { showMenu = true },
                                    modifier = Modifier.testTag("tabs_menu_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.nav_menu_cd),
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                    shape = RoundedCornerShape(24.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.tabs_new_tab)) },
                                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onNewTab()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_new_incognito_tab)) },
                                        leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onNewIncognitoTab()
                                        },
                                    )
                                    if (!showIncognito) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.tabs_reopen_closed)) },
                                            leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null) },
                                            enabled = canReopenClosedTab,
                                            onClick = {
                                                showMenu = false
                                                onReopenClosedTab()
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (showIncognito) R.string.tabs_close_all_incognito
                                                    else R.string.tabs_close_all
                                                )
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteSweep,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        enabled = displayedTabs.isNotEmpty(),
                                        onClick = {
                                            showMenu = false
                                            showCloseAllDialog = true
                                        },
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            },
        ) { innerPadding ->
            if (showIncognito && incognitoTabs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.tabs_incognito_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.tabs_incognito_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = onNewIncognitoTab,
                        modifier = Modifier.testTag("tabs_empty_new_incognito_button"),
                    ) {
                        Text(stringResource(R.string.tabs_incognito_new))
                    }
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    val columns = when {
                        maxWidth >= 900.dp -> 4
                        maxWidth >= 600.dp -> 3
                        else -> 2
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 12.dp,
                            bottom = 96.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(displayedTabs, key = { it.id }) { tab ->
                            val thumbnail = remember(tab.id, thumbnailVersion) {
                                if (tab.url == HOME_URL) null else thumbnailProvider(tab.id)
                            }
                            TabPreviewCard(
                                tab = tab,
                                isActive = tab.id == activeTabId,
                                thumbnail = thumbnail,
                                onSelect = { onSelectTab(tab.id) },
                                onClose = { onCloseTab(tab.id) },
                                onDuplicate = { onDuplicateTab(tab.id) },
                                onReload = { onReloadTab(tab.id) },
                                onCopyUrl = {
                                    if (tab.url.startsWith("http")) {
                                        @Suppress("DEPRECATION")
                                        clipboard.setText(AnnotatedString(tab.url))
                                    }
                                },
                                modifier = Modifier.animateItem(
                                    placementSpec = OpenBrowserMotion.intOffsetSpring(),
                                ),
                            )
                        }
                    }
                }
            }
        }

        if (showCloseAllDialog) {
            AlertDialog(
                onDismissRequest = { showCloseAllDialog = false },
                shape = RoundedCornerShape(24.dp),
                title = {
                    Text(
                        stringResource(
                            if (showIncognito) R.string.tabs_close_all_incognito_confirm_title
                            else R.string.tabs_close_all_confirm_title
                        )
                    )
                },
                text = {
                    Text(
                        stringResource(
                            if (showIncognito) R.string.tabs_close_all_incognito_confirm_body
                            else R.string.tabs_close_all_confirm_body
                        )
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showCloseAllDialog = false }) {
                        Text(stringResource(R.string.clear_dialog_cancel))
                    }
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            showCloseAllDialog = false
                            if (showIncognito) onCloseAllIncognitoTabs() else onCloseAllTabs()
                        },
                        modifier = Modifier.testTag("tabs_confirm_close_all_button"),
                    ) {
                        Text(
                            stringResource(
                                if (showIncognito) R.string.tabs_close_all_incognito
                                else R.string.tabs_close_all
                            )
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabPreviewCard(
    tab: BrowserTabSummary,
    isActive: Boolean,
    thumbnail: Bitmap?,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onDuplicate: () -> Unit,
    onReload: () -> Unit,
    onCopyUrl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var rawDragOffsetX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var showContextMenu by remember { mutableStateOf(false) }

    val animatedOffsetX by animateFloatAsState(
        targetValue = rawDragOffsetX,
        animationSpec = if (isDragging) {
            androidx.compose.animation.core.snap()
        } else {
            OpenBrowserMotion.floatSpring()
        },
        label = "tab_card_swipe_x",
    )

    val isHome = tab.url == HOME_URL
    val isError = tab.securityState == SecurityState.ERROR
    val displayTitle = when {
        isHome -> stringResource(R.string.tabs_new_tab_title)
        tab.title.isNotBlank() -> tab.title
        else -> UrlResolver.formatDisplayHost(tab.url).ifBlank { tab.url }
    }
    val displayHost = if (isHome) stringResource(R.string.app_name) else UrlResolver.formatDisplayHost(tab.url)
    val dismissThreshold = 220f
    val cardAlpha = (1f - (abs(animatedOffsetX) / (dismissThreshold * 1.6f))).coerceIn(0.32f, 1f)
    val borderWidth by animateDpAsState(
        targetValue = if (isActive) 2.5.dp else 1.dp,
        animationSpec = OpenBrowserMotion.dpSpring(),
        label = "tab_card_border_w",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "tab_card_border_color",
    )

    Box(
        modifier = modifier
            .offset { IntOffset(animatedOffsetX.roundToInt(), 0) }
            .alpha(cardAlpha)
            .pointerInput(tab.id) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        if (abs(rawDragOffsetX) >= dismissThreshold) {
                            onClose()
                        } else {
                            rawDragOffsetX = 0f
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        rawDragOffsetX = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        rawDragOffsetX += dragAmount
                    },
                )
            },
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = if (isActive) 3.dp else 1.dp,
            border = BorderStroke(
                width = borderWidth,
                color = borderColor,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(214.dp)
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    onClick = onSelect,
                    onLongClick = { showContextMenu = true },
                )
                .testTag("tab_card_${tab.id}"),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Chrome-style tab card header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        )
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isHome) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    } else {
                        FaviconBadge(
                            faviconBytes = tab.favicon,
                            title = displayTitle,
                            url = tab.url,
                            size = 22.dp,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("tab_close_${tab.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.tabs_close_cd),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }

                if (tab.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // Live thumbnail preview or clean fallback surface
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    if (thumbnail != null && !thumbnail.isRecycled) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                        )
                                    )
                                ),
                        )
                        Text(
                            text = displayHost,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    } else if (isHome) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopWindows,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.tab_preview_start_page),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (isError) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.tab_preview_error),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            FaviconBadge(
                                faviconBytes = tab.favicon,
                                title = displayTitle,
                                url = tab.url,
                                size = 32.dp,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = displayHost,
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

        DropdownMenu(
            expanded = showContextMenu,
            onDismissRequest = { showContextMenu = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tabs_action_duplicate)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                onClick = {
                    showContextMenu = false
                    onDuplicate()
                },
            )
            if (!isHome) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.nav_reload_cd)) },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = {
                        showContextMenu = false
                        onReload()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tabs_action_copy_url)) },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                    onClick = {
                        showContextMenu = false
                        onCopyUrl()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tabs_close_cd)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    showContextMenu = false
                    onClose()
                },
            )
        }
    }
}
