package com.example.ui.bookmarks.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.core.url.UrlResolver
import com.example.data.db.BookmarkEntity
import com.example.data.db.BookmarkFolderEntity

data class BookmarkEditorRequest(
    val existing: BookmarkEntity? = null,
    val initialTitle: String = "",
    val initialUrl: String = "",
    val initialFolderId: Long? = null,
    val initialPinned: Boolean = false,
    val capturedFavicon: ByteArray? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkEditorSheet(
    request: BookmarkEditorRequest,
    folders: List<BookmarkFolderEntity>,
    errorMessage: String? = null,
    onSave: (title: String, url: String, folderId: Long?, isPinned: Boolean) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = request.existing != null

    var title by remember(request) {
        mutableStateOf(request.existing?.title ?: request.initialTitle)
    }
    var url by remember(request) {
        mutableStateOf(request.existing?.url ?: request.initialUrl)
    }
    var selectedFolderId by remember(request) {
        mutableStateOf(request.existing?.folderId ?: request.initialFolderId)
    }
    var isPinned by remember(request) {
        mutableStateOf(request.existing?.isPinned ?: request.initialPinned)
    }
    var folderMenuExpanded by remember { mutableStateOf(false) }
    var localUrlError by remember { mutableStateOf<String?>(null) }

    val selectedFolderName = remember(selectedFolderId, folders) {
        folders.find { it.id == selectedFolderId }?.name
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("bookmark_editor_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FaviconBadge(
                    faviconBytes = request.existing?.favicon ?: request.capturedFavicon,
                    title = title,
                    url = url,
                    size = 40.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        if (isEditing) R.string.bookmark_sheet_edit_title
                        else R.string.bookmark_sheet_add_title
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.bookmark_field_name)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bookmark_name_input"),
            )

            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    localUrlError = null
                },
                label = { Text(stringResource(R.string.bookmark_field_url)) },
                singleLine = true,
                isError = localUrlError != null || errorMessage != null,
                supportingText = (localUrlError ?: errorMessage)?.let { msg ->
                    { Text(msg) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bookmark_url_input"),
            )

            // Folder dropdown selector
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { folderMenuExpanded = true }
                        .testTag("bookmark_folder_selector"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.bookmark_field_folder),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = selectedFolderName
                                    ?: stringResource(R.string.bookmarks_root_folder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                DropdownMenu(
                    expanded = folderMenuExpanded,
                    onDismissRequest = { folderMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmarks_root_folder)) },
                        onClick = {
                            selectedFolderId = null
                            folderMenuExpanded = false
                        },
                    )
                    for (folder in folders) {
                        DropdownMenuItem(
                            text = { Text(folder.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                selectedFolderId = folder.id
                                folderMenuExpanded = false
                            },
                        )
                    }
                }
            }

            // Pin to Start Page switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { isPinned = !isPinned }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = null,
                    tint = if (isPinned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.bookmark_pin_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = isPinned,
                    onCheckedChange = { isPinned = it },
                    modifier = Modifier.testTag("bookmark_pin_switch"),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isEditing && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(request.existing.id) },
                        modifier = Modifier.testTag("bookmark_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.bookmark_delete))
                    }
                }
                Button(
                    onClick = {
                        val normalized = UrlResolver.normalizeBookmarkUrl(url)
                        val host = UrlResolver.extractHost(normalized)
                        if (normalized.isBlank() || host.isNullOrBlank()) {
                            localUrlError = "Enter a valid website address"
                        } else {
                            onSave(title, normalized, selectedFolderId, isPinned)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bookmark_save_button"),
                ) {
                    Text(stringResource(R.string.bookmark_save))
                }
            }
        }
    }
}
