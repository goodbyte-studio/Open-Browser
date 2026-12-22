package com.example.ui.browser.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.SecurityState
import com.example.core.url.UrlResolver
import com.example.ui.browser.BrowserUiState
import com.example.ui.theme.LocalBrowserStatusColors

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
    onToggleDesktopMode: () -> Unit,
    onBookmarkClick: () -> Unit,
    onEnterFullScreen: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    overflowMenuContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(topInsets),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useSingleDesktopRow = maxWidth >= 600.dp

                if (useSingleDesktopRow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                        NavButton(
                            onClick = onReloadOrStop,
                            enabled = !state.isHomeVisible,
                            contentDescription = stringResource(
                                if (state.isLoading) R.string.nav_stop_cd else R.string.nav_reload_cd
                            ),
                            testTag = "nav_reload_button",
                        ) {
                            Icon(
                                imageVector = if (state.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        NavButton(
                            onClick = onHome,
                            enabled = true,
                            contentDescription = stringResource(R.string.nav_home_cd),
                            testTag = "nav_home_button",
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        OmniboxBar(
                            state = state,
                            onFocus = onOmniboxFocus,
                            onTextChange = onOmniboxTextChange,
                            onSubmit = onOmniboxSubmit,
                            onCancel = onOmniboxCancel,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp),
                        )

                        BookmarkStarButton(
                            isBookmarked = state.isCurrentPageBookmarked,
                            enabled = !state.isHomeVisible,
                            onClick = onBookmarkClick,
                        )
                        DesktopModeToggleButton(
                            isDesktopMode = state.isDesktopModeActive,
                            isOverridden = state.isCurrentHostOverridden,
                            onClick = onToggleDesktopMode,
                        )
                        NavButton(
                            onClick = onEnterFullScreen,
                            enabled = true,
                            contentDescription = stringResource(R.string.nav_fullscreen_enter_cd),
                            testTag = "nav_fullscreen_button",
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = null,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        OverflowMenuAnchor(
                            expanded = state.isMenuExpanded,
                            onOpen = onOpenMenu,
                            onDismiss = onDismissMenu,
                            content = overflowMenuContent,
                        )
                    }
                } else {
                    // Compact portrait phone: generous omnibox row + razor-clean desktop action strip
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OmniboxBar(
                                state = state,
                                onFocus = onOmniboxFocus,
                                onTextChange = onOmniboxTextChange,
                                onSubmit = onOmniboxSubmit,
                                onCancel = onOmniboxCancel,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            DesktopModeToggleButton(
                                isDesktopMode = state.isDesktopModeActive,
                                isOverridden = state.isCurrentHostOverridden,
                                onClick = onToggleDesktopMode,
                            )
                            OverflowMenuAnchor(
                                expanded = state.isMenuExpanded,
                                onOpen = onOpenMenu,
                                onDismiss = onDismissMenu,
                                content = overflowMenuContent,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                NavButton(
                                    onClick = onReloadOrStop,
                                    enabled = !state.isHomeVisible,
                                    contentDescription = stringResource(
                                        if (state.isLoading) R.string.nav_stop_cd else R.string.nav_reload_cd
                                    ),
                                    testTag = "nav_reload_button",
                                ) {
                                    Icon(
                                        imageVector = if (state.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                NavButton(
                                    onClick = onHome,
                                    enabled = true,
                                    contentDescription = stringResource(R.string.nav_home_cd),
                                    testTag = "nav_home_button",
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Home,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SiteModeStatusPill(
                                    isDesktopMode = state.isDesktopModeActive,
                                    onClick = onToggleDesktopMode,
                                )
                                BookmarkStarButton(
                                    isBookmarked = state.isCurrentPageBookmarked,
                                    enabled = !state.isHomeVisible,
                                    onClick = onBookmarkClick,
                                )
                                NavButton(
                                    onClick = onEnterFullScreen,
                                    enabled = true,
                                    contentDescription = stringResource(R.string.nav_fullscreen_enter_cd),
                                    testTag = "nav_fullscreen_button",
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fullscreen,
                                        contentDescription = null,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Progress rail or subtle hairline divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                val animatedProgress by animateFloatAsState(
                    targetValue = (state.progress / 100f).coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 180),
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
                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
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
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val statusColors = LocalBrowserStatusColors.current

    val borderColor = if (state.isEditingOmnibox) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val containerColor = if (state.isEditingOmnibox) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    val displayText = when {
        state.isEditingOmnibox -> state.omniboxText
        state.isHomeVisible -> ""
        else -> UrlResolver.formatDisplayHost(state.currentUrl)
    }

    val hasGainedFocus = remember(state.isEditingOmnibox) {
        androidx.compose.runtime.mutableStateOf(false)
    }

    LaunchedEffect(state.isEditingOmnibox) {
        if (state.isEditingOmnibox) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .border(
                width = if (state.isEditingOmnibox) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(enabled = !state.isEditingOmnibox) { onFocus() }
            .padding(start = 10.dp, end = 4.dp)
            .testTag("omnibox_container"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (securityIcon, securityTint, securityCd) = when (state.securityState) {
            SecurityState.SECURE -> Triple(
                Icons.Rounded.Lock,
                statusColors.secure,
                stringResource(R.string.security_secure_cd),
            )
            SecurityState.INSECURE -> Triple(
                Icons.Rounded.WarningAmber,
                statusColors.warning,
                stringResource(R.string.security_insecure_cd),
            )
            SecurityState.ERROR -> Triple(
                Icons.Rounded.GppBad,
                statusColors.error,
                stringResource(R.string.security_error_cd),
            )
            SecurityState.HOME -> Triple(
                Icons.Rounded.Public,
                MaterialTheme.colorScheme.onSurfaceVariant,
                stringResource(R.string.security_home_cd),
            )
        }

        Icon(
            imageVector = securityIcon,
            contentDescription = securityCd,
            tint = securityTint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (state.isEditingOmnibox) {
                val textFieldState = remember(state.isEditingOmnibox) {
                    androidx.compose.runtime.mutableStateOf(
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
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                hasGainedFocus.value = true
                                keyboardController?.show()
                            } else if (hasGainedFocus.value && state.isEditingOmnibox) {
                                onCancel()
                            }
                        }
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
                    text = if (displayText.isEmpty()) {
                        stringResource(R.string.omnibox_placeholder)
                    } else {
                        displayText
                    },
                    style = if (displayText.isEmpty()) {
                        MaterialTheme.typography.bodyMedium
                    } else {
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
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

        if (state.isEditingOmnibox && state.omniboxText.isNotEmpty()) {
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
    }
}

@Composable
private fun DesktopModeToggleButton(
    isDesktopMode: Boolean,
    isOverridden: Boolean,
    onClick: () -> Unit,
) {
    val activeBg = if (isDesktopMode) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val activeTint = if (isDesktopMode) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag("desktop_mode_toggle_button"),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(activeBg)
                .then(
                    if (isOverridden) {
                        Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(9.dp),
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isDesktopMode) Icons.Rounded.DesktopWindows else Icons.Rounded.Smartphone,
                contentDescription = stringResource(
                    if (isDesktopMode) R.string.nav_desktop_on_cd else R.string.nav_desktop_off_cd
                ),
                tint = activeTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SiteModeStatusPill(
    isDesktopMode: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isDesktopMode) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isDesktopMode) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("site_mode_status_pill"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isDesktopMode) "DESKTOP" else "MOBILE",
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
        )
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
        modifier = Modifier.testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
                }
            ) {
                icon()
            }
        }
    }
}

@Composable
private fun BookmarkStarButton(
    isBookmarked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
        isBookmarked -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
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
            modifier = Modifier.size(21.dp),
        )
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
            modifier = Modifier.testTag("browser_overflow_menu"),
        ) {
            content()
        }
    }
}
