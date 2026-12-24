package com.example.ui.bookmarks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.url.UrlResolver
import com.example.data.bookmarks.SaveBookmarkResult
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderEntity
import com.example.ui.bookmarks.components.BookmarkEditorRequest
import com.example.ui.bookmarks.components.BookmarkEditorSheet
import com.example.ui.bookmarks.components.FaviconBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    viewModel: BookmarksViewModel,
    onOpenBookmark: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var editingRequest by remember { mutableStateOf<BookmarkEditorRequest?>(null) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<BookmarkFolderEntity?>(null) }
    var deletingFolder by remember { mutableStateOf<BookmarkFolderEntity?>(null) }
    var movingBookmark by remember { mutableStateOf<BookmarkEntity?>(null) }

    // Local reorder mirror so drag-and-drop stays silky-smooth before persisting on drop
    var localBookmarks by remember { mutableStateOf(state.visibleBookmarks) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeightPx = with(LocalDensity.current) { 74.dp.toPx() }

    LaunchedEffect(state.visibleBookmarks, draggingIndex) {
        if (draggingIndex == -1) {
            localBookmarks = state.visibleBookmarks
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    BackHandler {
        if (!viewModel.navigateUpFolder()) {
            onBack()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("bookmarks_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            )
        },
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (!viewModel.navigateUpFolder()) onBack()
                            },
                            modifier = Modifier.testTag("bookmarks_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                            )
                        }
                    },
                    title = {
                        val activeFolderName = state.breadcrumb.lastOrNull()?.name
                        Text(
                            text = activeFolderName ?: stringResource(R.string.bookmarks_title),
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                editorError = null
                                editingRequest = BookmarkEditorRequest(
                                    initialFolderId = state.activeFolderId,
                                    initialPinned = state.selectedTab == BookmarkFilterTab.PINNED,
                                )
                            },
                            modifier = Modifier.testTag("bookmarks_add_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.bookmarks_add_cd),
                            )
                        }
                        IconButton(
                            onClick = { showCreateFolderDialog = true },
                            modifier = Modifier.testTag("bookmarks_new_folder_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = stringResource(R.string.bookmarks_new_folder),
                            )
                        }
                    },
                )

                // Search bar
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.bookmarks_search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.omnibox_clear_cd),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp)
                        .testTag("bookmarks_search_input"),
                )

                // All / Pinned / Breadcrumb strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = state.selectedTab == BookmarkFilterTab.ALL && state.searchQuery.isBlank(),
                        onClick = { viewModel.selectAllTab() },
                        label = {
                            Text("${stringResource(R.string.bookmarks_tab_all)} (${state.totalBookmarkCount})")
                        },
                        modifier = Modifier.testTag("bookmarks_filter_all"),
                    )
                    FilterChip(
                        selected = state.selectedTab == BookmarkFilterTab.PINNED && state.searchQuery.isBlank(),
                        onClick = { viewModel.selectPinnedTab() },
                        label = {
                            Text("${stringResource(R.string.bookmarks_tab_pinned)} (${state.pinnedBookmarkCount})")
                        },
                        modifier = Modifier.testTag("bookmarks_filter_pinned"),
                    )
                    for (crumb in state.breadcrumb) {
                        FilterChip(
                            selected = crumb.id == state.activeFolderId,
                            onClick = { viewModel.openFolder(crumb.id) },
                            label = { Text(crumb.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { innerPadding ->
        val showEmpty = state.visibleSubfolders.isEmpty() && localBookmarks.isEmpty()

        if (showEmpty) {
            BookmarksEmptyState(
                state = state,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 36.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    count = state.visibleSubfolders.size,
                    key = { index -> "folder_${state.visibleSubfolders[index].id}" },
                ) { index ->
                    val folder = state.visibleSubfolders[index]
                    FolderRow(
                        folder = folder,
                        count = state.folderCounts[folder.id] ?: 0,
                        onOpen = { viewModel.openFolder(folder.id) },
                        onRename = { renamingFolder = folder },
                        onDelete = { deletingFolder = folder },
                    )
                }

                itemsIndexed(
                    items = localBookmarks,
                    key = { _, item -> "bm_${item.id}" },
                ) { index, bookmark ->
                    val isDragging = index == draggingIndex
                    val elevation by animateDpAsState(
                        targetValue = if (isDragging) 8.dp else 0.dp,
                        label = "drag_elevation",
                    )

                    BookmarkRow(
                        bookmark = bookmark,
                        canDrag = state.canReorder,
                        isDragging = isDragging,
                        modifier = Modifier
                            .zIndex(if (isDragging) 2f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                shadowElevation = elevation.toPx()
                            },
                        onClick = { onOpenBookmark(bookmark.url) },
                        onTogglePin = { viewModel.togglePinned(bookmark) },
                        onEdit = {
                            editorError = null
                            editingRequest = BookmarkEditorRequest(existing = bookmark)
                        },
                        onMove = { movingBookmark = bookmark },
                        onDelete = { viewModel.deleteBookmark(bookmark.id) },
                        dragHandleModifier = Modifier.pointerInput(state.canReorder, bookmark.id) {
                            if (!state.canReorder) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    val startIdx = localBookmarks.indexOfFirst { it.id == bookmark.id }
                                    if (startIdx != -1) {
                                        draggingIndex = startIdx
                                        dragOffsetY = 0f
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    if (draggingIndex == -1) return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val deltaIndex = (dragOffsetY / itemHeightPx).toInt()
                                    if (deltaIndex != 0) {
                                        val from = draggingIndex
                                        val to = (from + deltaIndex).coerceIn(0, localBookmarks.lastIndex)
                                        if (from != to) {
                                            val mutable = localBookmarks.toMutableList()
                                            val moved = mutable.removeAt(from)
                                            mutable.add(to, moved)
                                            localBookmarks = mutable
                                            draggingIndex = to
                                            dragOffsetY -= (to - from) * itemHeightPx
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (draggingIndex != -1) {
                                        viewModel.persistBookmarkOrder(localBookmarks.map { it.id })
                                    }
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                },
                                onDragCancel = {
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                    localBookmarks = state.visibleBookmarks
                                },
                            )
                        },
                    )
                }
            }
        }
    }

    editingRequest?.let { req ->
        val existing = req.existing
        BookmarkEditorSheet(
            request = req,
            folders = state.allFolders,
            errorMessage = editorError,
            onSave = { title, url, folderId, isPinned ->
                if (existing != null) {
                    viewModel.updateBookmark(existing, title, url, folderId, isPinned) { res ->
                        when (res) {
                            is SaveBookmarkResult.Updated -> {
                                editingRequest = null
                                editorError = null
                            }
                            is SaveBookmarkResult.DuplicateExists -> {
                                editorError = "Another bookmark already uses this URL"
                            }
                            is SaveBookmarkResult.InvalidUrl -> {
                                editorError = res.message
                            }
                            is SaveBookmarkResult.Saved -> {
                                editingRequest = null
                            }
                        }
                    }
                } else {
                    viewModel.saveNewBookmark(title, url, folderId, isPinned) { res ->
                        when (res) {
                            is SaveBookmarkResult.Saved, is SaveBookmarkResult.Updated -> {
                                editingRequest = null
                                editorError = null
                            }
                            is SaveBookmarkResult.DuplicateExists -> {
                                editorError = "A bookmark already exists for this URL"
                            }
                            is SaveBookmarkResult.InvalidUrl -> {
                                editorError = res.message
                            }
                        }
                    }
                }
            },
            onDelete = if (existing != null) {
                { id ->
                    viewModel.deleteBookmark(id)
                    editingRequest = null
                }
            } else {
                null
            },
            onDismiss = {
                editingRequest = null
                editorError = null
            },
        )
    }

    if (showCreateFolderDialog) {
        FolderNameDialog(
            title = stringResource(R.string.folder_dialog_create_title),
            initialName = "",
            onConfirm = { name ->
                viewModel.createFolder(name, state.activeFolderId)
                showCreateFolderDialog = false
            },
            onDismiss = { showCreateFolderDialog = false },
        )
    }

    renamingFolder?.let { folder ->
        FolderNameDialog(
            title = stringResource(R.string.folder_dialog_rename_title),
            initialName = folder.name,
            onConfirm = { name ->
                viewModel.renameFolder(folder.id, name)
                renamingFolder = null
            },
            onDismiss = { renamingFolder = null },
        )
    }

    deletingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.folder_delete_title)) },
            text = { Text(stringResource(R.string.folder_delete_body)) },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) {
                    Text(stringResource(R.string.clear_dialog_cancel))
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    onClick = {
                        viewModel.deleteFolder(folder.id)
                        deletingFolder = null
                    },
                ) {
                    Text(stringResource(R.string.bookmark_delete))
                }
            },
        )
    }

    movingBookmark?.let { bookmark ->
        ModalBottomSheet(onDismissRequest = { movingBookmark = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = stringResource(R.string.folder_move_sheet_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                MoveFolderOption(
                    name = stringResource(R.string.bookmarks_root_folder),
                    selected = bookmark.folderId == null,
                    onClick = {
                        viewModel.moveBookmark(bookmark.id, null)
                        movingBookmark = null
                    },
                )
                for (folder in state.allFolders) {
                    MoveFolderOption(
                        name = folder.name,
                        selected = bookmark.folderId == folder.id,
                        onClick = {
                            viewModel.moveBookmark(bookmark.id, folder.id)
                            movingBookmark = null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: BookmarkFolderEntity,
    count: Int,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("folder_row_${folder.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (count == 1) "1 bookmark" else "$count bookmarks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.nav_menu_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_action_rename)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_action_delete)) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarkRow(
    bookmark: BookmarkEntity,
    canDrag: Boolean,
    isDragging: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    dragHandleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isDragging) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (isDragging) {
            androidx.compose.foundation.BorderStroke(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("bookmark_row_${bookmark.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canDrag) {
                Box(
                    modifier = dragHandleModifier
                        .size(width = 28.dp, height = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.bookmarks_drag_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            FaviconBadge(
                faviconBytes = bookmark.favicon,
                title = bookmark.title,
                url = bookmark.url,
                size = 36.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = UrlResolver.formatDisplayHost(bookmark.url).ifBlank { bookmark.url },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.testTag("bookmark_pin_btn_${bookmark.id}"),
            ) {
                Icon(
                    imageVector = if (bookmark.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = stringResource(
                        if (bookmark.isPinned) R.string.bookmark_action_unpin
                        else R.string.bookmark_action_pin
                    ),
                    tint = if (bookmark.isPinned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.nav_menu_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_action_edit)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_action_move)) },
                        leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onMove()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (bookmark.isPinned) R.string.bookmark_action_unpin
                                    else R.string.bookmark_action_pin
                                )
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_action_delete)) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarksEmptyState(
    state: BookmarksUiState,
    modifier: Modifier = Modifier,
) {
    val (titleRes, bodyRes) = when {
        state.searchQuery.isNotBlank() ->
            R.string.bookmarks_empty_search_title to R.string.bookmarks_empty_search_body
        state.selectedTab == BookmarkFilterTab.PINNED ->
            R.string.bookmarks_empty_pinned_title to R.string.bookmarks_empty_pinned_body
        state.selectedTab == BookmarkFilterTab.FOLDER ->
            R.string.bookmarks_empty_title to R.string.bookmarks_empty_folder_body
        else ->
            R.string.bookmarks_empty_title to R.string.bookmarks_empty_body
    }

    Box(modifier = modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.folder_dialog_name_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folder_name_input"),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name) },
                modifier = Modifier.testTag("folder_save_button"),
            ) {
                Text(stringResource(R.string.bookmark_save))
            }
        },
    )
}

@Composable
private fun MoveFolderOption(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
