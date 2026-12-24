package com.example.ui.browser

import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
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
import com.example.core.model.DocumentViewerRequest
import com.example.engine.documents.DocumentUriHelper
import com.example.ui.bookmarks.BookmarksScreen
import com.example.ui.bookmarks.BookmarksViewModel
import com.example.ui.bookmarks.components.BookmarkEditorSheet
import com.example.ui.browser.components.BrowserIdentitySheet
import com.example.ui.browser.components.BrowserOverflowMenuItems
import com.example.ui.browser.components.BrowserTopToolbar
import com.example.ui.browser.components.ClearBrowsingDataDialog
import com.example.ui.browser.components.DetectionLogSheet
import com.example.ui.browser.components.EngineInfoBottomSheet
import com.example.ui.browser.components.ErrorPage
import com.example.ui.browser.components.FindInPageBar
import com.example.ui.browser.components.IncognitoStartPage
import com.example.ui.browser.components.JsDialogOverlay
import com.example.ui.browser.components.OmniboxSuggestionsOverlay
import com.example.ui.browser.components.PopupBrowserWindowOverlay
import com.example.ui.browser.components.SiteShieldBottomSheet
import com.example.ui.browser.components.StartPage
import com.example.ui.desktop.DesktopStartLauncher
import com.example.ui.desktop.DesktopTaskbar
import com.example.ui.desktop.DesktopWallpaperCanvas
import com.example.ui.desktop.DesktopWindowHeader
import com.example.ui.desktop.DesktopWindowResizeGrip
import com.example.ui.desktop.VirtualCursorOverlay
import com.example.ui.desktop.VirtualTrackpadPanel
import com.example.ui.documents.DocumentViewerScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.downloads.DownloadsViewModel
import com.example.ui.extensions.ExtensionsScreen
import com.example.ui.extensions.ExtensionsViewModel
import com.example.ui.history.HistoryScreen
import com.example.ui.history.HistoryViewModel
import com.example.ui.location.MockLocationScreen
import com.example.ui.proxy.ProxyVpnScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.example.ui.tabs.TabSwitcherScreen
import com.example.ui.theme.OpenBrowserMotion
import com.example.ui.theme.OpenBrowserTheme
import com.example.ui.theme.resolveDarkTheme

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    savedInstanceState: Bundle? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val extensionCompat by viewModel.extensionCompat.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val resolvedDarkTheme = resolveDarkTheme(state.appThemeMode)
    val effectiveDarkTheme = resolvedDarkTheme || state.isIncognitoActive
    val snackbarHostState = remember { SnackbarHostState() }
    var pullProgress by remember { mutableFloatStateOf(0f) }
    var isPullDragging by remember { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val bookmarksViewModel: BookmarksViewModel = viewModel()
    val historyViewModel: HistoryViewModel = viewModel()
    val downloadsViewModel: DownloadsViewModel = viewModel()
    val extensionsViewModel: ExtensionsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val request = DocumentUriHelper.buildRequest(context, uri)
            viewModel.openDocumentViewer(request)
        }
    }

    LaunchedEffect(extensionCompat) {
        extensionCompat?.let { extensionsViewModel.updateCompatibilityProfile(it) }
    }

    val webContainer = remember(context) { FrameLayout(context) }
    val pullRefreshContainer = remember(context, webContainer) {
        WebViewPullToRefreshLayout(context).apply {
            addView(
                webContainer,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }
    val tabPool = remember(context, webContainer) {
        TabEnginePool(
            context = context,
            container = webContainer,
            callbacksFactory = { tabId -> viewModel.createCallbacksForTab(tabId) },
            defaultModeProvider = { viewModel.getDefaultSiteMode() },
            defaultIdentityProvider = { viewModel.getDefaultIdentity() },
        )
    }

    LaunchedEffect(
        pullRefreshContainer,
        tabPool,
        state.pullToRefreshEnabled,
        state.isHomeVisible,
        state.isEditingOmnibox,
        state.findInPage.isActive,
        state.isLoading,
    ) {
        pullRefreshContainer.isPullEnabled = state.pullToRefreshEnabled
        pullRefreshContainer.canRefreshNow = {
            state.pullToRefreshEnabled &&
                !state.isHomeVisible &&
                !state.isEditingOmnibox &&
                !state.findInPage.isActive &&
                !state.isLoading &&
                !tabPool.canActiveTabScrollUp()
        }
        pullRefreshContainer.onPullProgressChanged = { progress, dragging ->
            pullProgress = progress
            isPullDragging = dragging
        }
        pullRefreshContainer.onRefreshTriggered = {
            viewModel.reloadOrStop()
        }
    }

    DisposableEffect(tabPool, viewModel) {
        viewModel.attachTabPool(tabPool)
        if (savedInstanceState != null) {
            viewModel.restoreEngineState(savedInstanceState)
        }
        val trimCallback = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                viewModel.onTrimMemory()
            }
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                ) {
                    viewModel.onTrimMemory()
                }
            }
        }
        context.applicationContext.registerComponentCallbacks(trimCallback)
        onDispose {
            context.applicationContext.unregisterComponentCallbacks(trimCallback)
            viewModel.detachTabPool()
            tabPool.destroyAll()
        }
    }

    DisposableEffect(lifecycleOwner, activity) {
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

    LaunchedEffect(effectiveDarkTheme) {
        viewModel.syncWebViewDarkTheme(effectiveDarkTheme)
    }

    LaunchedEffect(
        state.isFullScreen,
        state.customFullscreenView,
        state.hasAnyOverlayVisible,
        effectiveDarkTheme,
        resolvedDarkTheme,
        state.tabSwitcherShowsIncognito,
    ) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, localView)
        val useDarkBars = when {
            state.isTabSwitcherVisible -> state.tabSwitcherShowsIncognito || resolvedDarkTheme
            state.hasAnyOverlayVisible -> resolvedDarkTheme
            else -> effectiveDarkTheme
        }
        controller.isAppearanceLightStatusBars = !useDarkBars
        controller.isAppearanceLightNavigationBars = !useDarkBars
        val shouldHideBars = (state.isFullScreen || state.customFullscreenView != null) &&
            !state.hasAnyOverlayVisible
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

    val shouldInterceptBack = !state.hasAnyOverlayVisible &&
        (state.customFullscreenView != null ||
            state.activePopupView != null ||
            state.isDetectionLogSheetVisible ||
            state.isIdentitySheetVisible ||
            state.isShieldSheetVisible ||
            state.isEngineInfoSheetVisible ||
            state.isClearDataDialogVisible ||
            state.bookmarkEditorRequest != null ||
            state.isStartLauncherOpen ||
            state.isVirtualTrackpadVisible ||
            state.isMenuExpanded ||
            state.findInPage.isActive ||
            state.isEditingOmnibox ||
            state.isFullScreen ||
            (!state.isHomeVisible && !state.isDesktopWindowMinimized) ||
            (state.isDesktopShellEnabled && state.isDesktopWindowMinimized))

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

    val copyCurrentUrl = {
        if (state.isShareAvailable) {
            @Suppress("DEPRECATION")
            clipboard.setText(AnnotatedString(state.currentUrl))
            viewModel.showSnackbar(context.getString(R.string.url_copied_message))
        }
    }

    val copyDetectionReport = {
        val report = viewModel.buildRedactedDetectionReport()
        @Suppress("DEPRECATION")
        clipboard.setText(AnnotatedString(report))
        viewModel.showSnackbar(context.getString(R.string.detection_log_copied_msg))
    }

    val exportDetectionReport = {
        val report = viewModel.buildRedactedDetectionReport()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.detection_log_title))
            putExtra(Intent.EXTRA_TEXT, report)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            context.getString(R.string.detection_log_export_title),
        )
        context.startActivity(chooser)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Scope Incognito dark charcoal-slate theme strictly to active browsing chrome & start page
        OpenBrowserTheme(
            darkTheme = resolvedDarkTheme,
            isIncognito = state.isIncognitoActive,
        ) {
            val isShellActive = state.isDesktopShellEnabled
            val isFullscreenNow = state.isFullScreen || state.customFullscreenView != null
            val isFloatingWindow = isShellActive && !state.isDesktopWindowMaximized && !isFullscreenNow
            val density = LocalDensity.current

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                if (isShellActive && !isFullscreenNow) {
                    DesktopWallpaperCanvas(
                        shortcuts = state.startPageShortcuts,
                        isWindowMinimized = state.isDesktopWindowMinimized,
                        onShortcutClick = { url -> viewModel.navigateTo(url) },
                        onResumeBrowser = { viewModel.setDesktopWindowMinimized(false) },
                    )
                }

                // Single persistent browser window host (preserves WebView across shell/phone toggles)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isShellActive && !isFullscreenNow) {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(bottom = 58.dp)
                            } else {
                                Modifier
                            }
                        ),
                ) {
                    val containerWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
                    val containerHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
                    val targetWidth = if (isFloatingWindow) maxWidth * state.desktopWindowWidthFraction else maxWidth
                    val targetHeight = if (isFloatingWindow) maxHeight * state.desktopWindowHeightFraction else maxHeight
                    val offsetXPx = if (isFloatingWindow) state.desktopWindowOffsetXFraction * containerWidthPx else 0f
                    val offsetYPx = if (isFloatingWindow) state.desktopWindowOffsetYFraction * containerHeightPx else 0f
                    val minimizedAlpha by animateFloatAsState(
                        targetValue = if (isShellActive && state.isDesktopWindowMinimized && !isFullscreenNow) 0f else 1f,
                        animationSpec = tween(OpenBrowserMotion.QuickDurationMs),
                        label = "desktop_window_alpha",
                    )
                    val minimizedScale by animateFloatAsState(
                        targetValue = if (isShellActive && state.isDesktopWindowMinimized && !isFullscreenNow) 0.88f else 1f,
                        animationSpec = OpenBrowserMotion.standardSpring(),
                        label = "desktop_window_scale",
                    )
                    val windowShape = if (isFloatingWindow) RoundedCornerShape(16.dp) else RoundedCornerShape(0.dp)

                    Surface(
                        shape = windowShape,
                        color = MaterialTheme.colorScheme.background,
                        tonalElevation = if (isFloatingWindow) 4.dp else 0.dp,
                        shadowElevation = if (isFloatingWindow) 14.dp else 0.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(targetWidth)
                            .height(targetHeight)
                            .offset { IntOffset(offsetXPx.roundToInt(), offsetYPx.roundToInt()) }
                            .graphicsLayer {
                                alpha = minimizedAlpha
                                scaleX = minimizedScale
                                scaleY = minimizedScale
                                translationY = if (isShellActive && state.isDesktopWindowMinimized && !isFullscreenNow) {
                                    containerHeightPx * 1.25f
                                } else {
                                    0f
                                }
                            }
                            .then(
                                if (isFloatingWindow) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        shape = windowShape,
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("desktop_browser_window"),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background),
                            ) {
                                AnimatedVisibility(
                                    visible = !isFullscreenNow,
                                    enter = OpenBrowserMotion.barEnter,
                                    exit = OpenBrowserMotion.barExit,
                                ) {
                                    Column {
                                        if (isShellActive) {
                                            DesktopWindowHeader(
                                                state = state,
                                                onSelectTab = { viewModel.switchToTab(it) },
                                                onNewTab = {
                                                    if (state.isIncognitoActive) {
                                                        viewModel.createNewIncognitoTab()
                                                    } else {
                                                        viewModel.createNewTab()
                                                    }
                                                },
                                                onCloseTab = { viewModel.closeTab(it) },
                                                onMinimize = { viewModel.toggleDesktopWindowMinimized() },
                                                onToggleMaximize = { viewModel.toggleDesktopWindowMaximized() },
                                                onDragBy = { dxPx, dyPx ->
                                                    viewModel.updateDesktopWindowBounds(
                                                        offsetX = state.desktopWindowOffsetXFraction + (dxPx / containerWidthPx),
                                                        offsetY = state.desktopWindowOffsetYFraction + (dyPx / containerHeightPx),
                                                        widthFrac = state.desktopWindowWidthFraction,
                                                        heightFrac = state.desktopWindowHeightFraction,
                                                    )
                                                },
                                            )
                                        }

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
                                            onCopyUrl = copyCurrentUrl,
                                            onShareUrl = shareCurrentUrl,
                                            onOpenIdentitySheet = { viewModel.openIdentitySheet() },
                                            onBookmarkClick = { viewModel.openBookmarkEditorForCurrentPage() },
                                            onOpenTabs = { viewModel.openTabSwitcher() },
                                            onOpenMenu = { viewModel.openOverflowMenu() },
                                            onDismissMenu = { viewModel.dismissOverflowMenu() },
                                            onOpenProxy = { viewModel.openProxyScreen() },
                                            onOpenMockLocation = { viewModel.openMockLocationScreen() },
                                            onOpenShield = { viewModel.showShieldSheet() },
                                            onToggleWorkspaceShell = {
                                                viewModel.setDesktopShellEnabled(!state.isDesktopShellEnabled)
                                            },
                                            applyTopInsets = !isShellActive,
                                            overflowMenuContent = {
                                                BrowserOverflowMenuItems(
                                                    state = state,
                                                    onBack = {
                                                        viewModel.dismissOverflowMenu()
                                                        viewModel.handleBackPressed()
                                                    },
                                                    onForward = {
                                                        viewModel.dismissOverflowMenu()
                                                        viewModel.goForward()
                                                    },
                                                    onBookmarkClick = {
                                                        viewModel.dismissOverflowMenu()
                                                        viewModel.openBookmarkEditorForCurrentPage()
                                                    },
                                                    onSharePage = shareCurrentUrl,
                                                    onOpenAbout = { viewModel.showEngineInfoSheet() },
                                                    onNewTab = { viewModel.createNewTab() },
                                                    onNewIncognitoTab = { viewModel.createNewIncognitoTab() },
                                                    onOpenBookmarks = { viewModel.openBookmarksScreen() },
                                                    onOpenHistory = { viewModel.openHistoryScreen() },
                                                    onOpenDownloads = { viewModel.openDownloadsScreen() },
                                                    onOpenDocument = {
                                                        viewModel.dismissOverflowMenu()
                                                        openDocumentLauncher.launch(DocumentViewerRequest.PICKER_MIME_TYPES)
                                                    },
                                                    onOpenProxy = { viewModel.openProxyScreen() },
                                                    onOpenMockLocation = { viewModel.openMockLocationScreen() },
                                                    onOpenShield = { viewModel.showShieldSheet() },
                                                    onOpenIdentitySheet = { viewModel.openIdentitySheet() },
                                                    onToggleWorkspaceShell = {
                                                        viewModel.dismissOverflowMenu()
                                                        viewModel.setDesktopShellEnabled(!state.isDesktopShellEnabled)
                                                    },
                                                    onOpenFindInPage = { viewModel.openFindInPage() },
                                                    onOpenSettings = { viewModel.openSettingsScreen() },
                                                    onOpenClearData = { viewModel.showClearDataDialog() },
                                                )
                                            },
                                        )

                                        AnimatedVisibility(
                                            visible = state.findInPage.isActive && !state.isHomeVisible,
                                            enter = OpenBrowserMotion.barEnter,
                                            exit = OpenBrowserMotion.barExit,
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

                                // Persistent multi-tab WebView viewport with pull-to-refresh detector
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .imePadding()
                                        .then(
                                            if (!isShellActive && !state.isFullScreen) {
                                                Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                            } else {
                                                Modifier
                                            }
                                        ),
                                ) {
                                    AndroidView(
                                        factory = { pullRefreshContainer },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("browser_webview"),
                                    )

                                    if (state.isHomeVisible) {
                                        if (state.isIncognitoActive) {
                                            IncognitoStartPage(
                                                searchEngine = state.searchEngine,
                                                isMultiProfileSupported = state.isMultiProfileSupported,
                                                onSearchTap = { viewModel.startEditingOmnibox() },
                                            )
                                        } else {
                                            StartPage(
                                                activeIdentity = state.activeIdentity,
                                                isDesktopShellEnabled = state.isDesktopShellEnabled,
                                                searchEngine = state.searchEngine,
                                                shortcuts = state.startPageShortcuts,
                                                onSearchTap = { viewModel.startEditingOmnibox() },
                                                onQuickLinkClick = { viewModel.navigateTo(it) },
                                                onOpenBookmarks = { viewModel.openBookmarksScreen() },
                                                onOpenHistory = { viewModel.openHistoryScreen() },
                                                onOpenDownloads = { viewModel.openDownloadsScreen() },
                                                onOpenIdentitySheet = { viewModel.openIdentitySheet() },
                                                onToggleWorkspaceShell = {
                                                    viewModel.setDesktopShellEnabled(!state.isDesktopShellEnabled)
                                                },
                                                onOpenEngineInfo = { viewModel.showEngineInfoSheet() },
                                                onOpenShield = { viewModel.showShieldSheet() },
                                            )
                                        }
                                    }

                                    val activeError = state.activeError
                                    if (activeError != null && !state.isHomeVisible) {
                                        ErrorPage(
                                            error = activeError,
                                            onRetry = { viewModel.retryCurrentPage() },
                                            onGoHome = { viewModel.goHome() },
                                            isProxyActive = state.isProxyActive,
                                            onDisconnectProxyAndRetry = {
                                                viewModel.disconnectProxy { viewModel.retryCurrentPage() }
                                            },
                                        )
                                    }

                                    // Pull-to-refresh circular Material 3 indicator with spring scale
                                    val indicatorScale by animateFloatAsState(
                                        targetValue = if (isPullDragging && pullProgress > 0.05f) {
                                            (0.82f + (pullProgress.coerceIn(0f, 1f) * 0.22f))
                                        } else {
                                            0.65f
                                        },
                                        animationSpec = OpenBrowserMotion.snappySpring(),
                                        label = "ptr_indicator_scale",
                                    )
                                    if (isPullDragging && pullProgress > 0.05f) {
                                        val indicatorOffsetY = ((pullProgress.coerceAtMost(1.25f) * 76f) - 24f).roundToInt()
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            tonalElevation = 4.dp,
                                            shadowElevation = 6.dp,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .offset { IntOffset(0, indicatorOffsetY) }
                                                .graphicsLayer {
                                                    scaleX = indicatorScale
                                                    scaleY = indicatorScale
                                                }
                                                .alpha(pullProgress.coerceIn(0.25f, 1f))
                                                .size(42.dp)
                                                .testTag("pull_to_refresh_indicator"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(
                                                    progress = { pullProgress.coerceIn(0f, 1f) },
                                                    strokeWidth = 2.6.dp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                    }

                                    // Live omnibox suggestions dropdown panel with smooth reveal
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = state.isEditingOmnibox,
                                        enter = fadeIn(tween(150)) + expandVertically(
                                            expandFrom = Alignment.Top,
                                            animationSpec = OpenBrowserMotion.standardSpring(),
                                        ),
                                        exit = fadeOut(tween(120)),
                                    ) {
                                        OmniboxSuggestionsOverlay(
                                            suggestions = state.omniboxSuggestions,
                                            onSelectSuggestion = { suggestion ->
                                                viewModel.navigateTo(suggestion.targetUrl)
                                            },
                                            onFillQuery = { fillText ->
                                                viewModel.onOmniboxTextChanged(fillText)
                                            },
                                            onDismiss = { viewModel.cancelEditingOmnibox() },
                                        )
                                    }

                                    // Non-blocking floating mouse cursor (drawn over viewport when Trackpad is active)
                                    if (isShellActive && state.isVirtualTrackpadVisible && !isFullscreenNow) {
                                        VirtualCursorOverlay(
                                            xFraction = state.virtualCursorX,
                                            yFraction = state.virtualCursorY,
                                            clickPulse = state.virtualCursorClickPulse,
                                        )
                                    }
                                }
                            }

                            // Corner resize handle when floating
                            if (isFloatingWindow) {
                                DesktopWindowResizeGrip(
                                    onResizeBy = { dxPx, dyPx ->
                                        viewModel.updateDesktopWindowBounds(
                                            offsetX = state.desktopWindowOffsetXFraction,
                                            offsetY = state.desktopWindowOffsetYFraction,
                                            widthFrac = state.desktopWindowWidthFraction + (dxPx / containerWidthPx),
                                            heightFrac = state.desktopWindowHeightFraction + (dyPx / containerHeightPx),
                                        )
                                    },
                                    modifier = Modifier.align(Alignment.BottomEnd),
                                )
                            }
                        }
                    }
                }

                // Translucent virtual mouse trackpad docked cleanly above the taskbar
                AnimatedVisibility(
                    visible = isShellActive &&
                        state.isVirtualTrackpadVisible &&
                        !state.isDesktopWindowMinimized &&
                        !isFullscreenNow,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(140)),
                    modifier = Modifier
                        .align(if (state.desktopTrackpadOnLeft) Alignment.BottomStart else Alignment.BottomEnd)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 68.dp),
                ) {
                    VirtualTrackpadPanel(
                        dockOnLeft = state.desktopTrackpadOnLeft,
                        onMoveCursor = { dx, dy -> viewModel.moveVirtualCursor(dx, dy) },
                        onLeftClick = { viewModel.triggerVirtualLeftClick() },
                        onRightClick = { viewModel.triggerVirtualRightClick() },
                        onScroll = { deltaY -> viewModel.scrollVirtualTrackpad(deltaY) },
                        onSwapSide = { viewModel.swapTrackpadDockSide() },
                        onClose = { viewModel.dismissVirtualTrackpad() },
                    )
                }

                // Start Launcher popover
                AnimatedVisibility(
                    visible = isShellActive && state.isStartLauncherOpen && !isFullscreenNow,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(120)),
                ) {
                    DesktopStartLauncher(
                        onDismiss = { viewModel.dismissStartLauncher() },
                        onSearchTap = {
                            viewModel.setDesktopWindowMinimized(false)
                            viewModel.startEditingOmnibox()
                        },
                        onNewTab = { viewModel.createNewTab() },
                        onNewIncognitoTab = { viewModel.createNewIncognitoTab() },
                        onOpenBookmarks = { viewModel.openBookmarksScreen() },
                        onOpenHistory = { viewModel.openHistoryScreen() },
                        onOpenDownloads = { viewModel.openDownloadsScreen() },
                        onOpenExtensions = { viewModel.openExtensionsScreen() },
                        onOpenProxy = { viewModel.openProxyScreen() },
                        onOpenMockLocation = { viewModel.openMockLocationScreen() },
                        onOpenShield = { viewModel.showShieldSheet() },
                        onOpenSettings = { viewModel.openSettingsScreen() },
                        onResetWindow = { viewModel.resetDesktopWindowLayout() },
                        onSwitchToPhone = { viewModel.setDesktopShellEnabled(false) },
                    )
                }

                // Pinned bottom Desktop taskbar
                if (isShellActive && !isFullscreenNow) {
                    DesktopTaskbar(
                        state = state,
                        onToggleStart = { viewModel.toggleStartLauncher() },
                        onToggleWindowMinimized = { viewModel.toggleDesktopWindowMinimized() },
                        onToggleTrackpad = { viewModel.toggleVirtualTrackpad() },
                        onOpenShield = { viewModel.showShieldSheet() },
                        onOpenProxy = { viewModel.openProxyScreen() },
                        onOpenMockLocation = { viewModel.openMockLocationScreen() },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        // Floating pill to exit full-screen browsing
        AnimatedVisibility(
            visible = state.isFullScreen &&
                state.customFullscreenView == null &&
                !state.hasAnyOverlayVisible,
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

        AnimatedVisibility(
            visible = state.isTabSwitcherVisible,
            enter = OpenBrowserMotion.tabSwitcherEnter,
            exit = OpenBrowserMotion.tabSwitcherExit,
        ) {
            TabSwitcherScreen(
                regularTabs = state.regularTabs,
                incognitoTabs = state.incognitoTabs,
                showIncognito = state.tabSwitcherShowsIncognito,
                baseDarkTheme = resolvedDarkTheme,
                activeTabId = state.activeTabId,
                thumbnailVersion = state.thumbnailVersion,
                thumbnailProvider = { tabId -> viewModel.getTabThumbnail(tabId) },
                canReopenClosedTab = state.canReopenClosedTab,
                onSwitchMode = { showIncog -> viewModel.setTabSwitcherShowsIncognito(showIncog) },
                onSelectTab = { viewModel.switchToTab(it) },
                onNewTab = { viewModel.createNewTab() },
                onNewIncognitoTab = { viewModel.createNewIncognitoTab() },
                onCloseTab = { viewModel.closeTab(it) },
                onDuplicateTab = { viewModel.duplicateTab(it) },
                onReloadTab = { viewModel.reloadTab(it) },
                onReopenClosedTab = { viewModel.reopenClosedTab() },
                onCloseAllTabs = { viewModel.closeAllTabs() },
                onCloseAllIncognitoTabs = { viewModel.closeAllIncognitoTabs() },
                onBack = { viewModel.closeTabSwitcher() },
            )
        }

        AnimatedVisibility(
            visible = state.isBookmarksScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            BookmarksScreen(
                viewModel = bookmarksViewModel,
                onOpenBookmark = { url -> viewModel.navigateTo(url) },
                onBack = { viewModel.closeBookmarksScreen() },
            )
        }

        AnimatedVisibility(
            visible = state.isHistoryScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            HistoryScreen(
                viewModel = historyViewModel,
                onOpenUrl = { url -> viewModel.navigateTo(url) },
                onClearAllEngineHistory = { viewModel.clearHistoryAndCacheOnly() },
                onBack = { viewModel.closeHistoryScreen() },
            )
        }

        AnimatedVisibility(
            visible = state.isDownloadsScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            DownloadsScreen(
                viewModel = downloadsViewModel,
                onOpenDocument = { req -> viewModel.openDocumentViewer(req) },
                onBack = { viewModel.closeDownloadsScreen() },
            )
        }

        AnimatedVisibility(
            visible = state.isExtensionsScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            ExtensionsScreen(
                viewModel = extensionsViewModel,
                onBack = { viewModel.closeExtensionsScreen() },
            )
        }

        AnimatedVisibility(
            visible = state.isSettingsScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            val proxySummary = when {
                state.isProxyActive && state.activeProxyNode != null -> {
                    val node = state.activeProxyNode!!
                    val ping = node.latencyMs
                    if (ping != null) {
                        stringResource(R.string.settings_proxy_connected_ping_summary, node.countryName, ping)
                    } else {
                        stringResource(R.string.settings_proxy_connected_summary, node.countryName)
                    }
                }
                else -> stringResource(R.string.settings_proxy_direct_summary)
            }
            val mockLocationSummary = if (state.isMockLocationBadgeVisible && state.activeLocationPreset != null) {
                stringResource(R.string.settings_location_active_summary, state.activeLocationPreset!!.name)
            } else {
                stringResource(R.string.settings_location_off_summary)
            }
            SettingsScreen(
                viewModel = settingsViewModel,
                onClearCookiesAndWebsiteData = { onComplete ->
                    viewModel.clearCookiesAndWebsiteDataOnly(onComplete)
                },
                onClearAllEngineData = { resetOverrides, onComplete ->
                    viewModel.confirmClearBrowsingData(
                        resetSiteOverrides = resetOverrides,
                        showSnackbar = false,
                        onComplete = onComplete,
                    )
                },
                onOpenProxy = { viewModel.openProxyScreen() },
                onOpenMockLocation = { viewModel.openMockLocationScreen() },
                onOpenAbout = { viewModel.showEngineInfoSheet() },
                onBack = { viewModel.closeSettingsScreen() },
                proxySummary = proxySummary,
                mockLocationSummary = mockLocationSummary,
            )
        }

        AnimatedVisibility(
            visible = state.isProxyScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            ProxyVpnScreen(
                connectionStatus = state.proxyConnectionStatus,
                isProxySupported = state.isProxySupported,
                activeNode = state.activeProxyNode,
                locations = state.filteredProxyLocations,
                customNodes = state.customProxyNodes,
                latencyFilter = state.proxyLatencyFilter,
                retestingNodeId = state.retestingProxyNodeId,
                isRefreshing = state.isRefreshingProxies,
                fetchError = state.proxyFetchError,
                onRefreshLocations = { viewModel.refreshProxyLocations() },
                onSelectLocation = { node -> viewModel.connectProxyNode(node) },
                onDisconnect = { viewModel.disconnectProxy() },
                onSelectLatencyFilter = { filter -> viewModel.setProxyLatencyFilter(filter) },
                onSaveCustomNode = { node -> viewModel.saveCustomProxyNode(node) },
                onDeleteCustomNode = { node -> viewModel.deleteCustomProxyNode(node) },
                onRetestNode = { node -> viewModel.retestProxyNode(node) },
                onBack = { viewModel.closeProxyScreen() },
                failoverHint = state.proxyFailoverHint,
                onCheckMyIp = {
                    viewModel.closeProxyScreen()
                    viewModel.navigateTo("https://ipinfo.io/json")
                },
            )
        }

        AnimatedVisibility(
            visible = state.isMockLocationScreenVisible,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            MockLocationScreen(
                isEnabled = state.mockLocationEnabled,
                activePresetId = state.activeLocationPresetId,
                presets = state.locationPresets,
                onToggleEnabled = { enabled -> viewModel.setMockLocationEnabled(enabled) },
                onSelectPreset = { preset -> viewModel.selectLocationPreset(preset) },
                onSavePreset = { preset, makeActive -> viewModel.saveLocationPreset(preset, makeActive) },
                onDeletePreset = { preset -> viewModel.deleteLocationPreset(preset) },
                onBack = { viewModel.closeMockLocationScreen() },
                onOpenProxyScreen = { viewModel.openProxyScreen() },
                isMatchingCountryProxy = state.isMatchingCountryProxy,
                onMatchCountryProxy = { iso -> viewModel.connectCountryProxyForLocation(iso) },
            )
        }

        val activeDoc = state.activeDocumentRequest
        AnimatedVisibility(
            visible = activeDoc != null,
            enter = OpenBrowserMotion.subScreenEnter,
            exit = OpenBrowserMotion.subScreenExit,
        ) {
            if (activeDoc != null) {
                DocumentViewerScreen(
                    request = activeDoc,
                    onBack = { viewModel.closeDocumentViewer() },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    bottom = when {
                        state.isFullScreen -> 72.dp
                        state.isDesktopShellEnabled -> 68.dp
                        else -> 12.dp
                    }
                ),
        )

        state.bookmarkEditorRequest?.let { req ->
            BookmarkEditorSheet(
                request = req,
                folders = state.bookmarkFolders,
                errorMessage = state.bookmarkEditorError,
                onSave = { title, url, folderId, isPinned ->
                    viewModel.saveBookmarkFromEditor(title, url, folderId, isPinned)
                },
                onDelete = req.existing?.let { { id -> viewModel.deleteBookmarkFromEditor(id) } },
                onDismiss = { viewModel.dismissBookmarkEditor() },
            )
        }

        if (state.isClearDataDialogVisible) {
            ClearBrowsingDataDialog(
                onConfirm = { resetOverrides -> viewModel.confirmClearBrowsingData(resetOverrides) },
                onDismiss = { viewModel.dismissClearDataDialog() },
            )
        }

        if (state.isEngineInfoSheetVisible) {
            EngineInfoBottomSheet(
                engineInfo = state.engineInfo,
                onDismiss = { viewModel.dismissEngineInfoSheet() },
            )
        }

        state.activePopupView?.let { popup ->
            PopupBrowserWindowOverlay(
                popupView = popup,
                url = state.activePopupUrl,
                onOpenInTab = { viewModel.openPopupInNewTab() },
                onClose = { viewModel.dismissPopupWindow() },
            )
        }

        if (state.isIdentitySheetVisible) {
            BrowserIdentitySheet(
                state = state,
                onSelectIdentity = { selection -> viewModel.selectIdentityForCurrentSite(selection) },
                onResetHostToDefault = { viewModel.clearCurrentHostIdentityOverride() },
                onDismiss = { viewModel.dismissIdentitySheet() },
            )
        }

        if (state.isShieldSheetVisible) {
            SiteShieldBottomSheet(
                state = state,
                onToggleTrackerBlocking = { enabled ->
                    viewModel.setTrackerBlockingForCurrentSite(enabled)
                },
                onOpenIdentitySheet = {
                    viewModel.dismissShieldSheet()
                    viewModel.openIdentitySheet()
                },
                onRefreshDiagnostics = { viewModel.runLivePageDiagnostics() },
                onClearSiteDataAndReload = { viewModel.clearSiteDataAndHardReload() },
                onOpenDetectionLog = { viewModel.openDetectionLogSheet() },
                onCopyDetectionReport = copyDetectionReport,
                onDismiss = { viewModel.dismissShieldSheet() },
            )
        }

        if (state.isDetectionLogSheetVisible) {
            DetectionLogSheet(
                state = state,
                onSelectFilter = { filter -> viewModel.setDetectionLogFilter(filter) },
                onRefreshDiagnostics = { viewModel.runLivePageDiagnostics() },
                onClearLogs = { viewModel.clearCurrentDetectionLogs() },
                onCopyReport = copyDetectionReport,
                onExportReport = exportDetectionReport,
                onDismiss = { viewModel.dismissDetectionLogSheet() },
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
