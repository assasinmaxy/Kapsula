package app.kapsula.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.FolderItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal object FolderPickerTestTags {
    const val DIALOG = "folder_picker_dialog"
    const val SEARCH_INPUT = "folder_picker_search_input"
    const val SEARCH_TOGGLE = "folder_picker_search_toggle"
    const val FOLDER_LIST = "folder_picker_list"
    const val ROOT_ITEM = "folder_picker_root_item"
    const val NEW_FOLDER_BUTTON = "folder_picker_new_folder_button"
    const val NEW_FOLDER_INPUT = "folder_picker_new_folder_input"
    const val NEW_FOLDER_CONFIRM = "folder_picker_new_folder_confirm"
    const val NEW_FOLDER_CANCEL = "folder_picker_new_folder_cancel"

    fun folderItem(id: String): String = "folder_picker_item_$id"
}

internal data class FolderPickerEntry(
    val folder: FolderItem,
    val depth: Int,
    val disabled: Boolean
)

internal fun isRootFolderDisabled(
    currentCommonFolderId: String?,
    hasCurrentCommonFolder: Boolean
): Boolean = hasCurrentCommonFolder && currentCommonFolderId == null

internal fun buildFolderPickerEntries(
    folders: List<FolderItem>,
    movingFolderIds: Set<String>,
    currentCommonFolderId: String?,
    hasCurrentCommonFolder: Boolean,
    query: String
): List<FolderPickerEntry> {
    if (folders.isEmpty()) return emptyList()

    val byId = folders.associateBy { it.id }
    val childrenByParent = folders.groupBy { folder ->
        val parentId = folder.parentId
        if (parentId != null && parentId in byId) parentId else null
    }
    val nameComparator = compareBy<FolderItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        .thenBy { it.id }

    val ordered = ArrayList<FolderPickerEntry>(folders.size)
    val visited = HashSet<String>(folders.size)

    fun visit(parentId: String?, depth: Int, ancestorMoving: Boolean) {
        val children = childrenByParent[parentId].orEmpty().sortedWith(nameComparator)
        for (folder in children) {
            if (!visited.add(folder.id)) continue
            val selfOrAncestorMoving = ancestorMoving || folder.id in movingFolderIds
            val isCurrentCommon = hasCurrentCommonFolder && folder.id == currentCommonFolderId
            ordered.add(
                FolderPickerEntry(
                    folder = folder,
                    depth = depth,
                    disabled = selfOrAncestorMoving || isCurrentCommon
                )
            )
            visit(folder.id, depth + 1, selfOrAncestorMoving)
        }
    }

    visit(parentId = null, depth = 0, ancestorMoving = false)

    if (visited.size < folders.size) {
        val remaining = folders.filter { it.id !in visited }.sortedWith(nameComparator)
        for (folder in remaining) {
            if (!visited.add(folder.id)) continue
            val selfOrAncestorMoving = folder.id in movingFolderIds ||
                hasMovingAncestor(folder, byId, movingFolderIds)
            val isCurrentCommon = hasCurrentCommonFolder && folder.id == currentCommonFolderId
            ordered.add(
                FolderPickerEntry(
                    folder = folder,
                    depth = 0,
                    disabled = selfOrAncestorMoving || isCurrentCommon
                )
            )
            visit(folder.id, depth = 1, ancestorMoving = selfOrAncestorMoving)
        }
    }

    val trimmedQuery = query.trim()
    return if (trimmedQuery.isEmpty()) {
        ordered
    } else {
        ordered.filter { it.folder.name.contains(trimmedQuery, ignoreCase = true) }
    }
}

private fun hasMovingAncestor(
    folder: FolderItem,
    byId: Map<String, FolderItem>,
    movingFolderIds: Set<String>
): Boolean {
    val seen = HashSet<String>()
    var parentId = folder.parentId
    while (parentId != null && seen.add(parentId)) {
        if (parentId in movingFolderIds) return true
        parentId = byId[parentId]?.parentId
    }
    return false
}

@Composable
fun FolderPickerDialog(
    folders: List<FolderItem>,
    movingFolderIds: Set<String> = emptySet(),
    currentCommonFolderId: String? = null,
    hasCurrentCommonFolder: Boolean = false,
    onSelectFolder: (targetFolderId: String?) -> Unit,
    onCreateFolder: suspend (parentId: String?, name: String) -> FolderItem?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var showSearchInput by remember { mutableStateOf(false) }
    var showNewFolderInput by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var isCreating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    val entries = remember(folders, movingFolderIds, currentCommonFolderId, hasCurrentCommonFolder, query) {
        buildFolderPickerEntries(
            folders = folders,
            movingFolderIds = movingFolderIds,
            currentCommonFolderId = currentCommonFolderId,
            hasCurrentCommonFolder = hasCurrentCommonFolder,
            query = query
        )
    }

    val rootLabel = stringResource(R.string.folder_picker_root)
    val trimmedQuery = query.trim()
    val showRoot = trimmedQuery.isEmpty() || rootLabel.contains(trimmedQuery, ignoreCase = true)
    val rootDisabled = isRootFolderDisabled(currentCommonFolderId, hasCurrentCommonFolder)

    // Use a computed fixed height instead of heightIn(max = ...) to avoid
    // AlertDialog + LazyColumn intrinsic/subcompose measure loops
    // (Material3/Robolectric AppNotIdleException).
    val itemCount = entries.size + if (showRoot) 1 else 0
    val listHeight = (itemCount * 52).dp.coerceAtMost(320.dp)

    fun submitNewFolder() {
        val trimmed = newFolderName.trim()
        if (trimmed.isEmpty() || isCreating) return
        isCreating = true
        createError = null
        scope.launch {
            try {
                val created = onCreateFolder(null, trimmed)
                isCreating = false
                if (created != null) {
                    onSelectFolder(created.id)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                isCreating = false
                createError = t.message
            }
        }
    }

    AlertDialog(
        modifier = Modifier.testTag(FolderPickerTestTags.DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_folder_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (showSearchInput) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_folders_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.clear)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FolderPickerTestTags.SEARCH_INPUT)
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = { showSearchInput = true },
                            modifier = Modifier.testTag(FolderPickerTestTags.SEARCH_TOGGLE)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.search_folders_hint)
                            )
                        }
                    }
                }

                if (showNewFolderInput) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = {
                            newFolderName = it
                            createError = null
                        },
                        label = { Text(stringResource(R.string.folder_name_label)) },
                        singleLine = true,
                        enabled = !isCreating,
                        isError = createError != null,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitNewFolder() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FolderPickerTestTags.NEW_FOLDER_INPUT)
                    )
                    if (!createError.isNullOrBlank()) {
                        Spacer(Modifier.height(KapsulaDimens.space1))
                        Text(
                            text = createError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            enabled = !isCreating,
                            onClick = {
                                showNewFolderInput = false
                                newFolderName = ""
                                createError = null
                            },
                            modifier = Modifier.testTag(FolderPickerTestTags.NEW_FOLDER_CANCEL)
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                        TextButton(
                            enabled = newFolderName.trim().isNotEmpty() && !isCreating,
                            onClick = { submitNewFolder() },
                            modifier = Modifier.testTag(FolderPickerTestTags.NEW_FOLDER_CONFIRM)
                        ) {
                            Text(stringResource(R.string.create))
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { showNewFolderInput = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(FolderPickerTestTags.NEW_FOLDER_BUTTON)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(KapsulaDimens.space2))
                        Text(stringResource(R.string.new_folder))
                    }
                }

                Spacer(Modifier.height(KapsulaDimens.space2))

                if (!showRoot && entries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.folder_picker_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = KapsulaDimens.space3)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(listHeight)
                            .verticalScroll(rememberScrollState())
                            .testTag(FolderPickerTestTags.FOLDER_LIST)
                    ) {
                        if (showRoot) {
                            FolderPickerRow(
                                name = rootLabel,
                                depth = 0,
                                disabled = rootDisabled,
                                isRoot = true,
                                testTag = FolderPickerTestTags.ROOT_ITEM,
                                onClick = { onSelectFolder(null) }
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }

                        entries.forEach { entry ->
                            FolderPickerRow(
                                name = entry.folder.name,
                                depth = entry.depth,
                                disabled = entry.disabled,
                                isRoot = false,
                                testTag = FolderPickerTestTags.folderItem(entry.folder.id),
                                onClick = { onSelectFolder(entry.folder.id) }
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun FolderPickerRow(
    name: String,
    depth: Int,
    disabled: Boolean,
    isRoot: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val cappedDepth = depth.coerceIn(0, 6)
    val startPadding = KapsulaDimens.space2 + (16.dp * cappedDepth)
    val contentColor = if (disabled) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconTint = if (disabled) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    } else if (isRoot) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KapsulaDimens.touchTarget)
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .testTag(testTag)
            .clickable(
                enabled = !disabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(
                start = startPadding,
                end = KapsulaDimens.space2,
                top = KapsulaDimens.space2,
                bottom = KapsulaDimens.space2
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isRoot) Icons.Default.FolderOpen else Icons.Default.Folder,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(KapsulaDimens.space2))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
