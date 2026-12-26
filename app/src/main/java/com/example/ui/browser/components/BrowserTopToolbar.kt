package com.example.ui.browser.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.SecurityState
import com.example.core.url.UrlResolver
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.browser.BrowserUiState
import com.example.ui.theme.LocalBrowserStatusColors
import com.example.ui.theme.OpenBrowserMotion

@Composable
fun BrowserTopToolbar(
    state: BrowserUiState,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onOmniboxFocus: () -> Unit,
    onOmniboxTextChange: (String) -> Unit,
    onOmniboxSubmit: (String) -> Unit,
    onOmniboxCancel: () -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onOpenIdentitySheet: () -> Unit,
    onBookmarkClick: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onOpenProxy: () -> Unit = {},
    onOpenMockLocation: () -> Unit = {},
    onOpenShield: () -> Unit = {},
    onToggleWorkspaceShell: () -> Unit = {},
    applyTopInsets: Boolean = true,
    overflowMenuContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val toolbarColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface,
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "toolbar_surface_color",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = toolbarColor,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyTopInsets) Modifier.windowInsetsPadding(topInsets) else Modifier),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isExpanded = maxWidth >= 600.dp

                // Compact navigation and address controls occupy separate rows.
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isExpanded) {
                            NavButton(
                                onClick = onBack,
                                enabled = state.canGoBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                                testTag = "nav_back_button",
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            NavButton(
                                onClick = onForward,
                                enabled = state.canGoForward,
                                contentDescription = stringResource(R.string.nav_forward_cd),
                                testTag = "nav_forward_button",
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        // On phones the URL gets priority; navigation is in the row below.
                        if (isExpanded) {
                            NavButton(
                                onClick = onHome,
                                enabled = true,
                                contentDescription = stringResource(R.string.nav_home_cd),
                                testTag = "nav_home_button",
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Home,
                                    contentDescription = null,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        } else if (state.isEditingOmnibox) {
                            NavButton(
                                onClick = onOmniboxCancel,
                                enabled = true,
                                contentDescription = stringResource(R.string.nav_back_cd),
                                testTag = "omnibox_cancel_button",
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        OmniboxBar(
                            state = state,
                            onFocus = onOmniboxFocus,
                            onTextChange = onOmniboxTextChange,
                            onSubmit = onOmniboxSubmit,
                            onCopyUrl = onCopyUrl,
                            onShareUrl = onShareUrl,
                            onOpenShield = onOpenShield,
                            onOpenIdentitySheet = onOpenIdentitySheet,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = if (state.isEditingOmnibox && !isExpanded) 4.dp else 2.dp),
                        )

                        if (isExpanded) {
                            BookmarkStarButton(
                                isBookmarked = state.isCurrentPageBookmarked,
                                enabled = !state.isHomeVisible,
                                onClick = onBookmarkClick,
                            )
                        }

                        if (isExpanded) {
                            NavButton(
                                onClick = onReloadOrStop,
                                enabled = !state.isHomeVisible,
                                contentDescription = stringResource(
                                    if (state.isLoading) R.string.nav_stop_cd else R.string.nav_reload_cd
                                ),
                                testTag = "nav_reload_button",
                            ) {
                                Crossfade(
                                    targetState = state.isLoading,
                                    animationSpec = tween(OpenBrowserMotion.QuickDurationMs),
                                    label = "reload_stop_crossfade",
                                ) { loading ->
                                    Icon(
                                        imageVector = if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            WorkspaceShellToggleButton(
                                isDesktopShellEnabled = state.isDesktopShellEnabled,
                                onClick = onToggleWorkspaceShell,
                            )

                        }

                        if (isExpanded || !state.isEditingOmnibox) {
                            TabCountButton(
                                count = state.tabCount,
                                onClick = onOpenTabs,
                            )

                            OverflowMenuAnchor(
                                expanded = state.isMenuExpanded,
                                onOpen = onOpenMenu,
                                onDismiss = onDismissMenu,
                                content = overflowMenuContent,
                            )
                        }
                    }
                    if (!isExpanded && !state.isEditingOmnibox) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NavButton(onBack, state.canGoBack, stringResource(R.string.nav_back_cd), "nav_back_button") {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                            NavButton(onForward, state.canGoForward, stringResource(R.string.nav_forward_cd), "nav_forward_button") {
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                            NavButton(onHome, true, stringResource(R.string.nav_home_cd), "nav_home_button") {
                                Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(21.dp))
                            }
                            NavButton(
                                onReloadOrStop, !state.isHomeVisible,
                                stringResource(if (state.isLoading) R.string.nav_stop_cd else R.string.nav_reload_cd),
                                "nav_reload_button",
                            ) {
                                Icon(if (state.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                    contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                            BookmarkStarButton(
                                isBookmarked = state.isCurrentPageBookmarked,
                                enabled = !state.isHomeVisible,
                                onClick = onBookmarkClick,
                            )
                            WorkspaceShellToggleButton(
                                isDesktopShellEnabled = state.isDesktopShellEnabled,
                                onClick = onToggleWorkspaceShell,
                            )
                        }
                    }
                }
            }

            // Collapsible active VPN / Mock Location status strip so the omnibox stays clean
            val showStatusStrip = !state.isEditingOmnibox && (
                state.isProxyActive ||
                    state.proxyConnectionStatus == com.example.core.model.ProxyConnectionStatus.CONNECTING ||
                    state.isMockLocationBadgeVisible
                )
            androidx.compose.animation.AnimatedVisibility(visible = showStatusStrip) {
                ActiveStatusStrip(
                    state = state,
                    onOpenProxy = onOpenProxy,
                    onOpenMockLocation = onOpenMockLocation,
                )
            }

            // Progress rail hugging bottom edge of top toolbar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                )
                val animatedProgress by animateFloatAsState(
                    targetValue = (state.progress / 100f).coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 160),
                    label = "load_progress",
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isLoading && state.progress in 1..99,
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(220)),
                ) {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .testTag("page_progress_bar"),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )
                }
            }
        }
    }
}

@Composable
private fun OmniboxBar(
    state: BrowserUiState,
    onFocus: () -> Unit,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onOpenShield: () -> Unit,
    onOpenIdentitySheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val statusColors = LocalBrowserStatusColors.current

    val pillShape = RoundedCornerShape(28.dp)
    val borderColor by animateColorAsState(
        targetValue = if (state.isEditingOmnibox) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            Color.Transparent
        },
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "omnibox_border_color",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (state.isEditingOmnibox) 1.5.dp else 0.dp,
        animationSpec = OpenBrowserMotion.dpSpring(),
        label = "omnibox_border_width",
    )
    val containerColor by animateColorAsState(
        targetValue = if (state.isEditingOmnibox) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "omnibox_container_color",
    )
    val pillElevation by animateDpAsState(
        targetValue = if (state.isEditingOmnibox) 3.dp else 0.dp,
        animationSpec = OpenBrowserMotion.dpSpring(),
        label = "omnibox_elevation",
    )

    val displayText = when {
        state.isEditingOmnibox -> state.omniboxText
        state.isHomeVisible -> ""
        else -> UrlResolver.formatDisplayHost(state.currentUrl)
    }

    LaunchedEffect(state.isEditingOmnibox) {
        if (state.isEditingOmnibox) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val showInteractiveShield = !state.isEditingOmnibox && !state.isHomeVisible
    Row(
        modifier = modifier
            .height(48.dp)
            .shadow(
                elevation = pillElevation,
                shape = pillShape,
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            )
            .clip(pillShape)
            .background(containerColor)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(width = borderWidth, color = borderColor, shape = pillShape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = !state.isEditingOmnibox) { onFocus() }
            .padding(
                start = if (showInteractiveShield) 4.dp else 14.dp,
                end = if (state.isEditingOmnibox) 2.dp else 4.dp,
            )
            .testTag("omnibox_container"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (securityIcon, securityTint, securityCd) = when {
            state.securityState == SecurityState.HOME && state.isIncognitoActive -> Triple(
                Icons.Rounded.VisibilityOff,
                MaterialTheme.colorScheme.onSurfaceVariant,
                stringResource(R.string.incognito_badge_cd),
            )
            state.securityState == SecurityState.SECURE -> Triple(
                Icons.Rounded.Lock,
                statusColors.secure,
                stringResource(R.string.security_secure_cd),
            )
            state.securityState == SecurityState.INSECURE -> Triple(
                Icons.Rounded.WarningAmber,
                statusColors.warning,
                stringResource(R.string.security_insecure_cd),
            )
            state.securityState == SecurityState.ERROR -> Triple(
                Icons.Rounded.GppBad,
                statusColors.error,
                stringResource(R.string.security_error_cd),
            )
            else -> Triple(
                Icons.Rounded.Public,
                MaterialTheme.colorScheme.onSurfaceVariant,
                stringResource(R.string.security_home_cd),
            )
        }

        if (state.isIncognitoActive && state.securityState != SecurityState.HOME) {
            Spacer(modifier = Modifier.width(if (showInteractiveShield) 6.dp else 0.dp))
            Icon(
                imageVector = Icons.Rounded.VisibilityOff,
                contentDescription = stringResource(R.string.incognito_badge_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
        }

        if (showInteractiveShield) {
            val shieldCd = stringResource(R.string.omnibox_shield_cd)
            val blockedCount = state.blockedTrackersCount
            val blockingOn = state.isTrackerBlockingEnabledForCurrentSite
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenShield)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics { contentDescription = shieldCd }
                    .testTag("omnibox_shield_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AnimatedContent(
                    targetState = Triple(securityIcon, securityTint, securityCd),
                    transitionSpec = {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = OpenBrowserMotion.snappySpring()))
                            .togetherWith(fadeOut(tween(100)) + scaleOut(targetScale = 0.8f))
                    },
                    label = "security_icon_transition",
                ) { (icon, tint, _) ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (blockingOn) {
                            tint
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                }
                Icon(
                    imageVector = if (blockingOn) Icons.Rounded.Shield else Icons.Rounded.GppMaybe,
                    contentDescription = null,
                    tint = if (blockingOn) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(15.dp),
                )
                if (blockedCount > 0 && blockingOn) {
                    val countLabel = if (blockedCount > 99) "99+" else blockedCount.toString()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("omnibox_shield_count"),
                    ) {
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(2.dp))
        } else {
            AnimatedContent(
                targetState = Triple(securityIcon, securityTint, securityCd),
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = OpenBrowserMotion.snappySpring()))
                        .togetherWith(fadeOut(tween(100)) + scaleOut(targetScale = 0.8f))
                },
                label = "security_icon_transition",
            ) { (icon, tint, cd) ->
                Icon(
                    imageVector = icon,
                    contentDescription = cd,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (state.isEditingOmnibox) {
                val textFieldState = remember(state.isEditingOmnibox) {
                    mutableStateOf(
                        TextFieldValue(
                            text = state.omniboxText,
                            selection = TextRange(0, state.omniboxText.length),
                        )
                    )
                }
                LaunchedEffect(state.omniboxText) {
                    if (state.omniboxText != textFieldState.value.text) {
                        textFieldState.value = TextFieldValue(
                            text = state.omniboxText,
                            selection = TextRange(state.omniboxText.length),
                        )
                    }
                }
                BasicTextField(
                    value = textFieldState.value,
                    onValueChange = { updated ->
                        textFieldState.value = updated
                        if (updated.text != state.omniboxText) {
                            onTextChange(updated.text)
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onSubmit(textFieldState.value.text)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("omnibox_input"),
                    decorationBox = { innerTextField ->
                        if (textFieldState.value.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.omnibox_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    },
                )
            } else {
                Text(
                    text = displayText.ifEmpty { stringResource(R.string.omnibox_placeholder) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (displayText.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Active VPN & Mock Location chips now live cleanly in ActiveStatusStrip below the bar

        if (state.isEditingOmnibox) {
            if (state.isShareAvailable) {
                IconButton(
                    onClick = {
                        onCopyUrl()
                    },
                    modifier = Modifier.testTag("omnibox_copy_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.menu_copy_url),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onShareUrl()
                    },
                    modifier = Modifier.testTag("omnibox_share_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.menu_share),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (state.omniboxText.isNotEmpty()) {
                IconButton(
                    onClick = { onTextChange("") },
                    modifier = Modifier.testTag("omnibox_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.omnibox_clear_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            val identityCd = stringResource(R.string.toolbar_identity_cd, state.activeIdentity.displayLabel)
            val isDesktopIdentity = state.activeIdentity.effectiveDesktopLayout
            val badgeBg = if (state.isCurrentHostOverridden) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val badgeFg = if (state.isCurrentHostOverridden) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(badgeBg)
                    .then(
                        if (state.isCurrentHostOverridden) {
                            Modifier.border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(16.dp),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(onClick = onOpenIdentitySheet)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
                    .semantics { contentDescription = identityCd }
                    .testTag("toolbar_identity_badge_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = if (isDesktopIdentity) Icons.Rounded.DesktopWindows else Icons.Rounded.Smartphone,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = state.activeIdentity.compactBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WorkspaceShellToggleButton(
    isDesktopShellEnabled: Boolean,
    onClick: () -> Unit,
) {
    val activeBg by animateColorAsState(
        targetValue = if (isDesktopShellEnabled) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "workspace_toggle_bg",
    )
    val activeTint by animateColorAsState(
        targetValue = if (isDesktopShellEnabled) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "workspace_toggle_tint",
    )
    val cd = stringResource(
        if (isDesktopShellEnabled) R.string.toolbar_workspace_to_phone_cd
        else R.string.toolbar_workspace_to_desktop_cd
    )

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .semantics { contentDescription = cd }
            .testTag("toolbar_workspace_toggle_button"),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(activeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isDesktopShellEnabled) {
                    Icons.Rounded.DesktopWindows
                } else {
                    Icons.Rounded.Smartphone
                },
                contentDescription = null,
                tint = activeTint,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun NavButton(
    onClick: () -> Unit,
    enabled: Boolean,
    contentDescription: String,
    testTag: String,
    icon: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
            }
        ) {
            icon()
        }
    }
}

@Composable
private fun BookmarkStarButton(
    isBookmarked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
            isBookmarked -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = OpenBrowserMotion.colorSpring(),
        label = "bookmark_star_tint",
    )
    val starScale by animateFloatAsState(
        targetValue = if (isBookmarked) 1.08f else 1f,
        animationSpec = OpenBrowserMotion.bouncyIconSpring(),
        label = "bookmark_star_scale",
    )
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag("toolbar_bookmark_button"),
    ) {
        Icon(
            imageVector = if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = stringResource(
                if (isBookmarked) R.string.nav_bookmark_edit_cd
                else R.string.nav_bookmark_add_cd
            ),
            tint = tint,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    scaleX = starScale
                    scaleY = starScale
                },
        )
    }
}

@Composable
private fun TabCountButton(
    count: Int,
    onClick: () -> Unit,
) {
    val label = if (count > 99) "99+" else count.toString()
    val description = stringResource(R.string.tabs_count_badge_cd, count)
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .semantics { contentDescription = description }
            .testTag("toolbar_tabs_button"),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(
                    width = 1.75.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.testTag("toolbar_tabs_count"),
            )
        }
    }
}

@Composable
private fun OverflowMenuAnchor(
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box {
        IconButton(
            onClick = onOpen,
            modifier = Modifier.testTag("browser_menu_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.nav_menu_cd),
                modifier = Modifier.size(21.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.testTag("browser_overflow_menu"),
        ) {
            content()
        }
    }
}

@Composable
private fun ActiveStatusStrip(
    state: BrowserUiState,
    onOpenProxy: () -> Unit,
    onOpenMockLocation: () -> Unit,
) {
    val isConnectingProxy =
        state.proxyConnectionStatus == com.example.core.model.ProxyConnectionStatus.CONNECTING
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isConnectingProxy) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenProxy)
                    .testTag("toolbar_proxy_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(12.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.proxy_status_strip_connecting),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                    )
                }
            }
        } else if (state.isProxyActive && state.activeProxyNode != null) {
            val node = state.activeProxyNode
            val proxyCd = stringResource(R.string.proxy_badge_active_cd, node.countryName)
            val label = if (node.latencyMs != null) {
                stringResource(R.string.proxy_status_strip_ping, node.countryCode, node.latencyMs)
            } else {
                stringResource(R.string.proxy_status_strip_label, node.countryCode)
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenProxy)
                    .semantics { contentDescription = proxyCd }
                    .testTag("toolbar_proxy_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }

        if (state.isMockLocationBadgeVisible) {
            val locCd = stringResource(R.string.location_badge_active_cd)
            val presetLabel = state.activeLocationPreset?.name?.take(18) ?: "Custom"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenMockLocation)
                    .semantics { contentDescription = locCd }
                    .testTag("toolbar_mock_location_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(R.string.location_status_strip_label, presetLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
