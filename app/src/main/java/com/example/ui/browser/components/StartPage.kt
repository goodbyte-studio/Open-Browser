package com.example.ui.browser.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DefaultQuickLinks
import com.example.core.model.SearchEngine
import com.example.ui.bookmarks.components.FaviconBadge
import com.example.ui.browser.StartPageShortcut
import com.example.ui.theme.OpenBrowserMotion
import com.example.ui.theme.pressScale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartPage(
    activeIdentity: BrowserIdentitySelection,
    isDesktopShellEnabled: Boolean,
    searchEngine: SearchEngine,
    shortcuts: List<StartPageShortcut>,
    onSearchTap: () -> Unit,
    onQuickLinkClick: (String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenIdentitySheet: () -> Unit,
    onToggleWorkspaceShell: () -> Unit,
    onOpenEngineInfo: () -> Unit,
    onOpenShield: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Minimal brand emblem & wordmark (Open browser identity only)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DesktopWindows,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Centered Chrome-style tonal pill search/URL bar
            val searchInteraction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .pressScale(searchInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(28.dp))
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = androidx.compose.material3.ripple(),
                        onClick = onSearchTap,
                    )
                    .testTag("start_page_search_card"),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(28.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = stringResource(
                            R.string.start_page_search_hint_dynamic,
                            searchEngine.displayName,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 4-column circular shortcuts: pinned bookmarks + top visited sites (fallback to defaults when brand-new)
            val displayItems = if (shortcuts.isNotEmpty()) {
                shortcuts
            } else {
                DefaultQuickLinks.take(4).map { link ->
                    StartPageShortcut(
                        id = "default_${link.title.lowercase().replace(' ', '_')}",
                        title = link.title,
                        url = link.url,
                        favicon = null,
                        isPinned = false,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        if (shortcuts.isNotEmpty()) R.string.start_page_top_sites_label
                        else R.string.start_page_shortcuts_title
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.bookmarks_manage_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenBookmarks)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("start_page_manage_bookmarks_link"),
                    )
                    Text(
                        text = stringResource(R.string.start_page_about_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenEngineInfo)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("start_page_engine_info_link"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val rows = displayItems.chunked(4)
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                for (rowItems in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (item in rowItems) {
                            CircularShortcutTile(
                                shortcut = item,
                                onClick = { onQuickLinkClick(item.url) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(26.dp))
            // Library actions are secondary to the address field, but one tap away.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StartLibraryTile(Icons.Rounded.Bookmarks, stringResource(R.string.menu_bookmarks), onOpenBookmarks, Modifier.weight(1f))
                StartLibraryTile(Icons.Rounded.History, stringResource(R.string.menu_history), onOpenHistory, Modifier.weight(1f))
                StartLibraryTile(Icons.Rounded.Download, stringResource(R.string.menu_downloads), onOpenDownloads, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(22.dp))

            // Site mode, workspace and privacy settings remain reachable, below quick links.
            val isDesktopIdentity = activeIdentity.effectiveDesktopLayout
            val chipBg by animateColorAsState(
                targetValue = if (isDesktopIdentity) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = OpenBrowserMotion.colorSpring(),
                label = "start_mode_chip_bg",
            )
            val chipContent by animateColorAsState(
                targetValue = if (isDesktopIdentity) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = OpenBrowserMotion.colorSpring(),
                label = "start_mode_chip_content",
            )
            val chipInteraction = remember { MutableInteractionSource() }
            val workspaceInteraction = remember { MutableInteractionSource() }
            val shieldInteraction = remember { MutableInteractionSource() }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = chipBg,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .pressScale(chipInteraction, pressedScale = 0.96f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = chipInteraction,
                            indication = androidx.compose.material3.ripple(),
                            onClick = onOpenIdentitySheet,
                        )
                        .testTag("start_page_desktop_status_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Crossfade(
                            targetState = isDesktopIdentity,
                            animationSpec = tween(OpenBrowserMotion.QuickDurationMs),
                            label = "start_mode_icon",
                        ) { desktop ->
                            Icon(
                                imageVector = if (desktop) {
                                    Icons.Rounded.DesktopWindows
                                } else {
                                    Icons.Rounded.Smartphone
                                },
                                contentDescription = null,
                                tint = chipContent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = activeIdentity.displayLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = chipContent,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isDesktopShellEnabled) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .pressScale(workspaceInteraction, pressedScale = 0.96f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = workspaceInteraction,
                            indication = androidx.compose.material3.ripple(),
                            onClick = onToggleWorkspaceShell,
                        )
                        .testTag("start_page_workspace_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isDesktopShellEnabled) {
                                Icons.Rounded.DesktopWindows
                            } else {
                                Icons.Rounded.Smartphone
                            },
                            contentDescription = null,
                            tint = if (isDesktopShellEnabled) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isDesktopShellEnabled) R.string.menu_workspace_to_desktop
                                else R.string.menu_workspace_to_phone
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isDesktopShellEnabled) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .pressScale(shieldInteraction, pressedScale = 0.96f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = shieldInteraction,
                            indication = androidx.compose.material3.ripple(),
                            onClick = onOpenShield,
                        )
                        .testTag("start_page_shield_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.start_page_shield_action),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StartLibraryTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.minimumInteractiveComponentSize(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CircularShortcutTile(
    shortcut: StartPageShortcut,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.94f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag("start_page_shortcut_${shortcut.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                FaviconBadge(
                    faviconBytes = shortcut.favicon,
                    title = shortcut.title,
                    url = shortcut.url,
                    size = 34.dp,
                )
            }
            if (shortcut.isPinned) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.background,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
