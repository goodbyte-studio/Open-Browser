package com.example.ui.browser

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.model.SiteMode
import com.example.engine.webview.AndroidWebViewEngine
import com.example.ui.bookmarks.BookmarksScreen
import com.example.ui.bookmarks.BookmarksViewModel
import com.example.ui.bookmarks.components.BookmarkEditorSheet
import com.example.ui.browser.components.BrowserOverflowMenuItems
import com.example.ui.browser.components.BrowserTopToolbar
import com.example.ui.browser.components.ClearBrowsingDataDialog
import com.example.ui.browser.components.EngineInfoBottomSheet
import com.example.ui.browser.components.ErrorPage
import com.example.ui.browser.components.FindInPageBar
import com.example.ui.browser.components.JsDialogOverlay
import com.example.ui.browser.components.StartPage
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    savedInstanceState: Bundle? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDarkTheme = isSystemInDarkTheme()
    val snackbarHostState = remember { SnackbarHostState() }

    val bookmarksViewModel: BookmarksViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()

    val webEngine = remember(context) {
        AndroidWebViewEngine(
            context = context,
            callbacks = viewModel.engineCallbacks,
            initialSiteMode = SiteMode.DESKTOP,
        )
    }

    DisposableEffect(webEngine, viewModel) {
        viewModel.attachEngine(webEngine)
        if (savedInstanceState != null) {
            viewModel.restoreEngineState(savedInstanceState)
        }
        onDispose {
            viewModel.detachEngine()
            webEngine.destroy()
        }
    }

    DisposableEffect(lifecycleOwner, webEngine, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onHostPause()
                Lifecycle.Event.ON_STOP -> viewModel.onHostStop(
                    isFinishing = activity?.isFinishing == true
                )
                Lifecycle.Event.ON_RESUME -> viewModel.onHostResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isDarkTheme) {
        viewModel.syncWebViewDarkTheme(isDarkTheme)
    }

    // Control system bars for immersive full-screen browsing
    LaunchedEffect(
        state.isFullScreen,
        state.customFullscreenView,
        state.isBookmarksScreenVisible,
        state.isSettingsScreenVisible,
        isDarkTheme,
    ) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, localView)
        controller.isAppearanceLightStatusBars = !isDarkTheme
        controller.isAppearanceLightNavigationBars = !isDarkTheme
        val shouldHideBars = (state.isFullScreen || state.customFullscreenView != null) &&
            !state.isBookmarksScreenVisible &&
            !state.isSettingsScreenVisible
        if (shouldHideBars) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbarMessage()
    }

    val shouldInterceptBack = !state.isBookmarksScreenVisible &&
        !state.isSettingsScreenVisible &&
        (state.customFullscreenView != null ||
            state.isEngineInfoSheetVisible ||
            state.isClearDataDialogVisible ||
            state.bookmarkEditorRequest != null ||
            state.isMenuExpanded ||
            state.findInPage.isActive ||
            state.isEditingOmnibox ||
            state.isFullScreen ||
            !state.isHomeVisible)

    BackHandler(enabled = shouldInterceptBack) {
        viewModel.handleBackPressed()
    }

    val shareCurrentUrl = {
        if (state.isShareAvailable) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, state.pageTitle)
                putExtra(Intent.EXTRA_TEXT, state.currentUrl)
            }
            val chooser = Intent.createChooser(
                sendIntent,
                context.getString(R.string.share_chooser_title),
            )
            context.startActivity(chooser)
        }
        viewModel.dismissOverflowMenu()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !state.isFullScreen && state.customFullscreenView == null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    BrowserTopToolbar(
                        state = state,
                        onBack = { viewModel.handleBackPressed() },
                        onForward = { viewModel.goForward() },
                        onReloadOrStop = { viewModel.reloadOrStop() },
                        onHome = { viewModel.goHome() },
                        onOmniboxFocus = { viewModel.startEditingOmnibox() },
                        onOmniboxTextChange = { viewModel.onOmniboxTextChanged(it) },
                        onOmniboxSubmit = { viewModel.navigateTo(it) },
                        onOmniboxCancel = { viewModel.cancelEditingOmnibox() },
                        onToggleDesktopMode = { viewModel.toggleCurrentSiteMode() },
                        onBookmarkClick = { viewModel.openBookmarkEditorForCurrentPage() },
                        onEnterFullScreen = { viewModel.toggleFullScreen() },
                        onOpenMenu = { viewModel.openOverflowMenu() },
                        onDismissMenu = { viewModel.dismissOverflowMenu() },
                        overflowMenuContent = {
                            BrowserOverflowMenuItems(
                                state = state,
                                onOpenBookmarks = { viewModel.openBookmarksScreen() },
                                onOpenSettings = { viewModel.openSettingsScreen() },
                                onToggleDesktopSite = {
                                    viewModel.dismissOverflowMenu()
                                    viewModel.toggleCurrentSiteMode()
                                },
                                onToggleGlobalDesktopDefault = {
                                    viewModel.dismissOverflowMenu()
                                    viewModel.toggleDefaultSiteMode()
                                },
                                onOpenFindInPage = { viewModel.openFindInPage() },
                                onSharePage = shareCurrentUrl,
                                onOpenClearData = { viewModel.showClearDataDialog() },
                                onOpenEngineInfo = { viewModel.showEngineInfoSheet() },
                            )
                        },
                    )

                    AnimatedVisibility(
                        visible = state.findInPage.isActive && !state.isHomeVisible,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        FindInPageBar(
                            state = state.findInPage,
                            onQueryChange = { viewModel.updateFindQuery(it) },
                            onNext = { viewModel.findNext() },
                            onPrevious = { viewModel.findPrevious() },
                            onClose = { viewModel.closeFindInPage() },
                        )
                    }
                }
            }

            // Persistent WebView content viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .imePadding()
                    .then(
                        if (!state.isFullScreen) {
                            Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        } else {
                            Modifier
                        }
                    ),
            ) {
                AndroidView(
                    factory = {
                        webEngine.webView.apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("browser_webview"),
                )

                if (state.isHomeVisible) {
                    StartPage(
                        isDesktopMode = state.isDesktopModeActive,
                        startPageBookmarks = state.startPageBookmarks,
                        onSearchTap = { viewModel.startEditingOmnibox() },
                        onQuickLinkClick = { viewModel.navigateTo(it) },
                        onOpenBookmarks = { viewModel.openBookmarksScreen() },
                        onToggleDesktopMode = { viewModel.toggleCurrentSiteMode() },
                        onOpenEngineInfo = { viewModel.showEngineInfoSheet() },
                    )
                }

                val activeError = state.activeError
                if (activeError != null && !state.isHomeVisible) {
                    ErrorPage(
                        error = activeError,
                        onRetry = { viewModel.retryCurrentPage() },
                        onGoHome = { viewModel.goHome() },
                    )
                }
            }
        }

        // Floating pill to exit full-screen browsing
        AnimatedVisibility(
            visible = state.isFullScreen &&
                state.customFullscreenView == null &&
                !state.isBookmarksScreenVisible &&
                !state.isSettingsScreenVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 18.dp),
        ) {
            Surface(
                onClick = { viewModel.exitFullScreen() },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.testTag("exit_fullscreen_pill"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FullscreenExit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.nav_fullscreen_exit),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        // HTML5 fullscreen video container
        val customView = state.customFullscreenView
        if (customView != null) {
            AndroidView(
                factory = { customView },
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )
        }

        // Dedicated Bookmark Manager overlay (keeps WebView mounted & logged in underneath)
        if (state.isBookmarksScreenVisible) {
            BookmarksScreen(
                viewModel = bookmarksViewModel,
                onOpenBookmark = { url -> viewModel.navigateTo(url) },
                onBack = { viewModel.closeBookmarksScreen() },
            )
        }

        // Dedicated Session & Privacy Settings overlay
        if (state.isSettingsScreenVisible) {
            SettingsScreen(
                viewModel = settingsViewModel,
                onClearAllEngineData = { viewModel.clearAllBrowsingDataInternal() },
                onOpenEngineInfo = { viewModel.showEngineInfoSheet() },
                onBack = { viewModel.closeSettingsScreen() },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = if (state.isFullScreen) 72.dp else 12.dp),
        )

        state.bookmarkEditorRequest?.let { req ->
            BookmarkEditorSheet(
                request = req,
                folders = state.bookmarkFolders,
                errorMessage = state.bookmarkEditorError,
                onSave = { title, url, folderId, isPinned ->
                    viewModel.saveBookmarkFromEditor(title, url, folderId, isPinned)
                },
                onDelete = req.existing?.let {
                    { id -> viewModel.deleteBookmarkFromEditor(id) }
                },
                onDismiss = { viewModel.dismissBookmarkEditor() },
            )
        }

        if (state.isClearDataDialogVisible) {
            ClearBrowsingDataDialog(
                onConfirm = { resetOverrides ->
                    viewModel.confirmClearBrowsingData(resetOverrides)
                },
                onDismiss = { viewModel.dismissClearDataDialog() },
            )
        }

        if (state.isEngineInfoSheetVisible) {
            EngineInfoBottomSheet(
                engineInfo = state.engineInfo,
                onDismiss = { viewModel.dismissEngineInfoSheet() },
            )
        }

        val jsDialog = state.jsDialog
        if (jsDialog != null) {
            JsDialogOverlay(
                dialog = jsDialog,
                onDismiss = { viewModel.dismissJsDialog() },
            )
        }
    }
}
