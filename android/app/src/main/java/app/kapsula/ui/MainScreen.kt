package app.kapsula.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.FolderItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.TagInfo
import app.kapsula.data.repo.TemplateItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.security.SecureSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object MainScreenTestTags {
    const val FOLDER_TITLE_TEXT = "folder_title_text"
    const val FOLDER_TITLE_INPUT = "folder_title_input"
    const val SELECTION_TOP_BAR = "selection_top_bar"
    const val SELECTION_CANCEL_BUTTON = "selection_cancel_button"
    const val SELECTION_COUNT_TEXT = "selection_count_text"
    const val SELECTION_SELECT_ALL_BUTTON = "selection_select_all_button"
    const val SELECTION_MOVE_BUTTON = "selection_move_button"
    const val SELECTION_DELETE_BUTTON = "selection_delete_button"
    fun noteRow(id: String) = "main_note_row_$id"
    fun folderRow(id: String) = "main_folder_row_$id"
    fun noteCheckbox(id: String) = "main_note_checkbox_$id"
    fun folderCheckbox(id: String) = "main_folder_checkbox_$id"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    repo: VaultRepository,
    importExport: ImportExportManager,
    currentFolderId: String?,
    activeTagFilter: String? = null,
    onTagFilterChange: (String?) -> Unit = {},
    onOpenFolder: (String?) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenNewNote: (String) -> Unit = onOpenNote,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenTrash: () -> Unit = {}
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        repo.requestSyncThrottled()
    }

    var currentFolder by remember(currentFolderId) { mutableStateOf<FolderItem?>(null) }
    LaunchedEffect(currentFolderId) {
        currentFolder = if (currentFolderId != null) repo.getFolder(currentFolderId) else null
    }

    val folders by repo.observeFolders(currentFolderId).collectAsState(initial = emptyList())
    val notes by repo.observeNotes(currentFolderId).collectAsState(initial = emptyList())
    val allActiveFolders by repo.observeAllFolders().collectAsState(initial = emptyList())

    var selectedNoteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFolderIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showMovePicker by remember { mutableStateOf(false) }
    val selectionMode = selectedNoteIds.isNotEmpty() || selectedFolderIds.isNotEmpty()
    val selectedCount = selectedNoteIds.size + selectedFolderIds.size

    fun clearSelection() {
        selectedNoteIds = emptySet()
        selectedFolderIds = emptySet()
        showMovePicker = false
    }

    fun toggleNoteSelection(id: String) {
        selectedNoteIds = if (id in selectedNoteIds) selectedNoteIds - id else selectedNoteIds + id
    }

    fun toggleFolderSelection(id: String) {
        selectedFolderIds = if (id in selectedFolderIds) selectedFolderIds - id else selectedFolderIds + id
    }

    var showCreateFolder by remember { mutableStateOf(false) }
    var showCreateNote by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var templates by remember { mutableStateOf<List<TemplateItem>>(emptyList()) }
    var selectedTemplateForCreate by remember { mutableStateOf<TemplateItem?>(null) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showImportExportSubmenu by remember { mutableStateOf(false) }
    var showExportNotePicker by remember { mutableStateOf(false) }
    var exportPickerNotes by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var pendingExportNote by remember { mutableStateOf<NoteItem?>(null) }
    var showFavoritesOnly by remember { mutableStateOf(false) }
    var showTagsView by remember { mutableStateOf(false) }
    val favoriteNotes by repo.observeFavorites().collectAsState(initial = emptyList())
    var allTags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }

    // Per-source sync indicators for the "Kapsula" title letters.
    val syncStatusForIndicator by repo.syncStatus.collectAsState()
    val lastSyncForIndicator by repo.lastSyncAt.collectAsState()
    val syncIndicatorStates by produceState(
        initialValue = SyncIndicatorState.DEFAULT to SyncIndicatorState.DEFAULT,
        syncStatusForIndicator,
        lastSyncForIndicator,
        folders,
        notes
    ) {
        value = repo.syncIndicatorStates()
    }
    var tagFilteredNotes by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }
    val newNoteFocusRequester = remember { FocusRequester() }
    val folderNameFocusRequester = remember { FocusRequester() }
    var editingFolderName by remember(currentFolderId) { mutableStateOf(false) }
    var editingFolderDraft by remember(currentFolderId) { mutableStateOf("") }
    var folderEditorHadFocus by remember(currentFolderId) { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newNoteTitle by remember { mutableStateOf("") }

    LaunchedEffect(editingFolderName) {
        if (editingFolderName) {
            folderEditorHadFocus = false
            runCatching { folderNameFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(currentFolderId, searchActive, showTagsView, activeTagFilter, showFavoritesOnly) {
        if (searchActive || showTagsView || !activeTagFilter.isNullOrBlank() || showFavoritesOnly) {
            editingFolderName = false
            folderEditorHadFocus = false
        }
        clearSelection()
    }

    LaunchedEffect(searchActive) {
        if (searchActive) searchFocusRequester.requestFocus()
    }

    LaunchedEffect(showCreateNote) {
        if (showCreateNote) {
            runCatching { newNoteFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(searchActive, searchQuery) {
        searchResults = if (searchActive && searchQuery.isNotBlank()) {
            repo.searchNotes(searchQuery)
        } else {
            emptyList()
        }
        Unit
    }

    LaunchedEffect(folders, notes, activeTagFilter, showTagsView) {
        allTags = repo.getAllTags()
    }

    LaunchedEffect(activeTagFilter) {
        tagFilteredNotes = if (!activeTagFilter.isNullOrBlank()) {
            repo.findNotesByTag(activeTagFilter)
        } else {
            emptyList()
        }
    }

    var folderToDelete by remember { mutableStateOf<FolderItem?>(null) }
    var noteToDelete by remember { mutableStateOf<NoteItem?>(null) }

    val launchEncryptedDbImport = rememberEncryptedDbImporter(repo = repo)

    val exportFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importExport.exportFolderToTree(currentFolderId, uri)
                    .onSuccess { count ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.exported_notes_count, count),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_prefix, it.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importExport.importFileToFolder(uri, currentFolderId)
                    .onSuccess { note ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.imported_note, note.title),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_prefix, it.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importExport.importTreeToFolder(uri, currentFolderId)
                    .onSuccess { count ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.imported_files_count, count),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_prefix, it.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    val exportAllLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        SecureSession.endHandoff()
        if (uri != null) {
            scope.launch {
                importExport.exportFolderToTree(null, uri)
                    .onSuccess { count ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.exported_notes_count, count),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_prefix, it.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    val exportNoteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        SecureSession.endHandoff()
        val pending = pendingExportNote
        pendingExportNote = null
        if (uri == null) {
            pending?.let { performFallbackNoteExport(context, it) }
            return@rememberLauncherForActivityResult
        }
        if (pending != null) {
            scope.launch {
                importExport.exportNoteToUri(pending, uri)
                    .onSuccess {
                        withContext(Dispatchers.Main.immediate) {
                            Toast.makeText(context, context.getString(R.string.note_exported), Toast.LENGTH_SHORT).show()
                        }
                    }
                    .onFailure {
                        performFallbackNoteExport(context, pending)
                    }
            }
        }
    }

    fun exportSelectedNote(note: NoteItem) {
        val currentTitle = note.title.ifBlank { context.getString(R.string.untitled) }
        val normalized = note.copy(title = currentTitle)
        val safe = currentTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
        pendingExportNote = normalized
        SecureSession.beginHandoff()
        runCatching { exportNoteLauncher.launch("$safe.md") }
            .onFailure {
                SecureSession.endHandoff()
                performFallbackNoteExport(context, normalized)
            }
    }

    fun startFolderRename() {
        val folder = currentFolder ?: return
        editingFolderDraft = folder.name
        folderEditorHadFocus = false
        editingFolderName = true
    }

    fun cancelFolderRename() {
        editingFolderName = false
        folderEditorHadFocus = false
        editingFolderDraft = currentFolder?.name.orEmpty()
    }

    fun commitFolderRename() {
        val folder = currentFolder ?: run {
            editingFolderName = false
            folderEditorHadFocus = false
            return
        }
        val trimmed = editingFolderDraft.trim()
        editingFolderName = false
        folderEditorHadFocus = false
        if (trimmed.isNotEmpty() && trimmed != folder.name) {
            currentFolder = folder.copy(name = trimmed)
            scope.launch {
                repo.renameFolder(folder.id, trimmed)
                currentFolder = repo.getFolder(folder.id)
            }
        }
    }

    BackHandler(enabled = selectionMode || editingFolderName || searchActive || showTagsView || !activeTagFilter.isNullOrBlank() || showFavoritesOnly || currentFolderId != null) {
        when {
            selectionMode -> clearSelection()
            editingFolderName -> cancelFolderRename()
            searchActive -> {
                searchActive = false
                searchQuery = ""
            }
            showTagsView -> showTagsView = false
            !activeTagFilter.isNullOrBlank() -> onTagFilterChange(null)
            showFavoritesOnly -> showFavoritesOnly = false
            else -> onOpenFolder(currentFolder?.parentId)
        }
    }

    val visibleFolders = if (!activeTagFilter.isNullOrBlank() || showFavoritesOnly || searchActive || showTagsView) {
        emptyList()
    } else {
        folders
    }
    val visibleNotes = when {
        searchActive || showTagsView -> emptyList()
        !activeTagFilter.isNullOrBlank() -> tagFilteredNotes
        showFavoritesOnly -> favoriteNotes
        else -> notes
    }
    val allVisibleSelected = (visibleFolders.isNotEmpty() || visibleNotes.isNotEmpty()) &&
        visibleFolders.all { it.id in selectedFolderIds } &&
        visibleNotes.all { it.id in selectedNoteIds }

    val selectedCommonParentInfo: Pair<Boolean, String?> = remember(
        selectedNoteIds,
        selectedFolderIds,
        notes,
        favoriteNotes,
        tagFilteredNotes,
        folders,
        allActiveFolders
    ) {
        val notesById = buildMap<String, NoteItem> {
            notes.forEach { put(it.id, it) }
            favoriteNotes.forEach { put(it.id, it) }
            tagFilteredNotes.forEach { put(it.id, it) }
        }
        val foldersById = buildMap<String, FolderItem> {
            allActiveFolders.forEach { put(it.id, it) }
            folders.forEach { put(it.id, it) }
        }
        val parents = mutableSetOf<String?>()
        var allResolved = true
        for (nid in selectedNoteIds) {
            val n = notesById[nid]
            if (n != null) parents.add(n.folderId) else allResolved = false
        }
        for (fid in selectedFolderIds) {
            val f = foldersById[fid]
            if (f != null) parents.add(f.parentId) else allResolved = false
        }
        if (allResolved && parents.size == 1) {
            true to parents.first()
        } else {
            false to null
        }
    }

    fun performBulkDelete() {
        val noteIdsToDelete = selectedNoteIds.toList()
        val folderIdsToDelete = selectedFolderIds.toList()
        scope.launch {
            var deleted = 0
            for (folderId in folderIdsToDelete) {
                repo.deleteFolderRecursive(folderId)
                deleted += 1
            }
            for (noteId in noteIdsToDelete) {
                repo.deleteNote(noteId)
                deleted += 1
            }
            clearSelection()
            snackbarHostState.showSnackbar(
                message = context.getString(R.string.deleted_items_count, deleted),
                duration = SnackbarDuration.Short
            )
        }
    }

    fun requestDeleteNote(note: NoteItem) {
        scope.launch {
            val favoritesRemoved = repo.deleteNote(note.id)
            noteToDelete = null
            val message = buildString {
                append(context.getString(R.string.trash_moved_to_trash, note.title))
                if (favoritesRemoved > 0) {
                    append(" ")
                    append(context.getString(R.string.trash_favorite_removed))
                }
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = context.getString(R.string.undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                repo.restoreNote(note.id)
            }
        }
    }

    fun requestDeleteFolder(folder: FolderItem) {
        scope.launch {
            repo.deleteFolderRecursive(folder.id)
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.trash_moved_to_trash, folder.name),
                actionLabel = context.getString(R.string.undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                repo.restoreDeletedFolder(folder.id)
            }
        }
    }

    fun toggleFavorite(note: NoteItem) {
        scope.launch {
            repo.setFavorite(note.id, !note.favorite)
            val message = if (note.favorite) {
                context.getString(R.string.removed_from_favorites, note.title)
            } else {
                context.getString(R.string.added_to_favorites, note.title)
            }
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    modifier = Modifier.testTag(MainScreenTestTags.SELECTION_TOP_BAR),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Text(
                            text = selectedCount.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag(MainScreenTestTags.SELECTION_COUNT_TEXT)
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { clearSelection() },
                            modifier = Modifier.testTag(MainScreenTestTags.SELECTION_CANCEL_BUTTON)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.selection_cancel_cd)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (allVisibleSelected) {
                                    clearSelection()
                                } else {
                                    selectedFolderIds = visibleFolders.map { it.id }.toSet()
                                    selectedNoteIds = visibleNotes.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag(MainScreenTestTags.SELECTION_SELECT_ALL_BUTTON)
                        ) {
                            Icon(
                                Icons.Default.SelectAll,
                                contentDescription = stringResource(
                                    if (allVisibleSelected) R.string.deselect_all_cd else R.string.select_all_cd
                                )
                            )
                        }
                        IconButton(
                            onClick = { showMovePicker = true },
                            modifier = Modifier.testTag(MainScreenTestTags.SELECTION_MOVE_BUTTON)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.DriveFileMove,
                                contentDescription = stringResource(R.string.move_selected_cd)
                            )
                        }
                        IconButton(
                            onClick = { performBulkDelete() },
                            modifier = Modifier.testTag(MainScreenTestTags.SELECTION_DELETE_BUTTON)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.delete_selected_cd)
                            )
                        }
                    }
                )
            } else {
                TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    val canRenameCurrentFolder = currentFolderId != null &&
                        currentFolder != null &&
                        !showTagsView &&
                        activeTagFilter.isNullOrBlank() &&
                        !showFavoritesOnly
                    if (searchActive) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.search_placeholder)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                        )
                    } else if (editingFolderName && canRenameCurrentFolder) {
                        val colors = MaterialTheme.colorScheme
                        BasicTextField(
                            value = editingFolderDraft,
                            onValueChange = { editingFolderDraft = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { commitFolderRename() }
                            ),
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                color = colors.onBackground
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(folderNameFocusRequester)
                                .onFocusChanged { state ->
                                    if (state.isFocused) {
                                        folderEditorHadFocus = true
                                    } else if (folderEditorHadFocus && editingFolderName) {
                                        commitFolderRename()
                                    }
                                }
                                .testTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
                                .semantics {
                                    contentDescription = context.getString(R.string.rename_folder_cd)
                                },
                            decorationBox = { inner ->
                                Box {
                                    if (editingFolderDraft.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.folder_name_label),
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    } else {
                        val titleText = when {
                            showTagsView -> stringResource(R.string.tags_title)
                            !activeTagFilter.isNullOrBlank() -> stringResource(R.string.tag_filter_title, activeTagFilter)
                            showFavoritesOnly -> stringResource(R.string.favorites_title)
                            currentFolderId != null -> currentFolder?.name ?: stringResource(R.string.app_name)
                            else -> stringResource(R.string.app_name)
                        }
                        val showsAppName = !showTagsView && activeTagFilter.isNullOrBlank() &&
                            !showFavoritesOnly && currentFolderId == null
                        val isDarkTheme = isSystemInDarkTheme()
                        val defaultTitleColor = MaterialTheme.colorScheme.onBackground
                        val (cloudIndicator, selfHostedIndicator) = if (showsAppName) {
                            syncIndicatorStates
                        } else {
                            SyncIndicatorState.DEFAULT to SyncIndicatorState.DEFAULT
                        }
                        Text(
                            text = if (showsAppName) {
                                buildKapsulaTitle(
                                    title = titleText,
                                    cloudState = cloudIndicator,
                                    selfHostedState = selfHostedIndicator,
                                    darkTheme = isDarkTheme,
                                    defaultColor = defaultTitleColor
                                )
                            } else {
                                AnnotatedString(titleText)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = if (canRenameCurrentFolder) {
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                                    .clickable { startFolderRename() }
                                    .padding(vertical = 4.dp)
                                    .testTag(MainScreenTestTags.FOLDER_TITLE_TEXT)
                            } else {
                                Modifier
                            }
                        )
                    }
                },
                navigationIcon = {
                    if (editingFolderName) {
                        IconButton(onClick = { cancelFolderRename() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cancel)
                            )
                        }
                    } else if (searchActive) {
                        IconButton(onClick = {
                            searchActive = false
                            searchQuery = ""
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.close_search)
                            )
                        }
                    } else if (showTagsView) {
                        IconButton(onClick = { showTagsView = false }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    } else if (!activeTagFilter.isNullOrBlank()) {
                        IconButton(onClick = { onTagFilterChange(null) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.clear_tag_filter)
                            )
                        }
                    } else if (showFavoritesOnly || currentFolderId != null) {
                        IconButton(onClick = {
                            if (showFavoritesOnly) showFavoritesOnly = false else onOpenFolder(currentFolder?.parentId)
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                actions = {
                    if (editingFolderName) {
                        IconButton(onClick = { commitFolderRename() }) {
                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.save))
                        }
                    } else if (searchActive) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear))
                            }
                        }
                    } else {
                        IconButton(onClick = {
                            showTagsView = !showTagsView
                            if (showTagsView) showFavoritesOnly = false
                        }) {
                            Icon(
                                Icons.Default.Tag,
                                contentDescription = stringResource(R.string.tags_title),
                                tint = if (showTagsView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = {
                            showFavoritesOnly = !showFavoritesOnly
                            if (showFavoritesOnly) showTagsView = false
                        }) {
                            Icon(
                                if (showFavoritesOnly) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(R.string.favorites_title)
                            )
                        }
                        IconButton(onClick = { searchActive = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search))
                        }
                        IconButton(onClick = {
                            showImportExportSubmenu = false
                            showMenu = true
                        }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.menu))
                        }
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = {
                            showMenu = false
                            showImportExportSubmenu = false
                        }
                    ) {
                        if (!showImportExportSubmenu) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trash_title)) },
                                onClick = {
                                    showMenu = false
                                    onOpenTrash()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_export_menu)) },
                                trailingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showImportExportSubmenu = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings)) },
                                onClick = {
                                    showMenu = false
                                    onOpenSettings()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_about)) },
                                onClick = {
                                    showMenu = false
                                    onOpenAbout()
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_export_menu)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showImportExportSubmenu = false
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_current_folder)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    runCatching { exportFolderLauncher.launch(null) }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_prefix, it.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_all_notes)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    SecureSession.beginHandoff()
                                    runCatching { exportAllLauncher.launch(null) }
                                        .onFailure {
                                            SecureSession.endHandoff()
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_prefix, it.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_note_md)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    scope.launch {
                                        exportPickerNotes = repo.getAllNotesDecrypted()
                                            .sortedByDescending { it.updatedAt }
                                        showExportNotePicker = true
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_file_menu)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    runCatching { importFileLauncher.launch(arrayOf("text/*")) }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_prefix, it.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_folder_menu)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    runCatching { importFolderLauncher.launch(null) }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_prefix, it.message ?: ""),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_encrypted_db_menu)) },
                                onClick = {
                                    showMenu = false
                                    showImportExportSubmenu = false
                                    launchEncryptedDbImport()
                                }
                            )
                        }
                    }
                }
            )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
            Box {
                FloatingActionButton(
                    onClick = { showFabMenu = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(KapsulaDimens.cornerMedium)
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_item))
                }
                DropdownMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_note)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null) },
                        onClick = {
                            showFabMenu = false
                            showCreateNote = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_from_template)) },
                        leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                        onClick = {
                            showFabMenu = false
                            scope.launch {
                                templates = runCatching { repo.getAllTemplates() }.getOrDefault(emptyList())
                                showTemplatePicker = true
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_folder)) },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        onClick = {
                            showFabMenu = false
                            showCreateFolder = true
                        }
                    )
                }
            }
            }
        }
    ) { padding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(padding)

        if (searchActive) {
            SearchResultsContent(
                query = searchQuery,
                results = searchResults,
                modifier = contentModifier,
                onOpenNote = onOpenNote
            )
        } else if (showTagsView) {
            TagsListContent(
                tags = allTags,
                modifier = contentModifier,
                onSelectTag = { tag ->
                    onTagFilterChange(tag)
                    showTagsView = false
                }
            )
        } else {
            Column(modifier = contentModifier) {
                val bodyModifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                if (!activeTagFilter.isNullOrBlank()) {
                    if (tagFilteredNotes.isEmpty()) {
                        Box(bodyModifier, contentAlignment = Alignment.Center) {
                            EmptyState(
                                icon = Icons.Default.Tag,
                                title = stringResource(R.string.tag_filter_empty_title, activeTagFilter),
                                subtitle = stringResource(R.string.tag_filter_empty_subtitle, activeTagFilter),
                                action = {
                                    OutlinedButton(onClick = { onTagFilterChange(null) }) {
                                        Text(stringResource(R.string.clear_tag_filter))
                                    }
                                }
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = bodyModifier,
                            contentPadding = PaddingValues(
                                start = KapsulaDimens.space3,
                                end = KapsulaDimens.space3,
                                top = KapsulaDimens.space2,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            items(tagFilteredNotes, key = { "tag_${it.id}" }) { note ->
                                val isSelected = note.id in selectedNoteIds
                                SwipeRevealRow(
                                    allowFavorite = true,
                                    isFavorite = note.favorite,
                                    resetKey = note.id,
                                    cardTag = SwipeRevealTestTags.noteCard(note.id),
                                    enabled = !selectionMode,
                                    onAction = { action ->
                                        when (action) {
                                            SwipeAction.FAVORITE -> toggleFavorite(note)
                                            SwipeAction.DELETE -> requestDeleteNote(note)
                                            SwipeAction.NONE -> Unit
                                        }
                                    }
                                ) {
                                    NoteCard(
                                        note = note,
                                        selectionMode = selectionMode,
                                        selected = isSelected,
                                        onToggleSelection = { toggleNoteSelection(note.id) },
                                        onClick = {
                                            if (selectionMode) toggleNoteSelection(note.id) else onOpenNote(note.id)
                                        },
                                        onLongClick = { toggleNoteSelection(note.id) }
                                    )
                                }
                            }
                        }
                    }
                } else if (showFavoritesOnly) {
                    val favorites = favoriteNotes
                    if (favorites.isEmpty()) {
                        Box(bodyModifier, contentAlignment = Alignment.Center) {
                            EmptyState(
                                icon = Icons.Default.StarBorder,
                                title = stringResource(R.string.favorites_empty_title),
                                subtitle = stringResource(R.string.favorites_empty_subtitle)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = bodyModifier,
                            contentPadding = PaddingValues(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            items(favorites, key = { "fav_${it.id}" }) { note ->
                                val isSelected = note.id in selectedNoteIds
                                SwipeRevealRow(
                                    allowFavorite = true,
                                    isFavorite = note.favorite,
                                    resetKey = note.id,
                                    cardTag = SwipeRevealTestTags.favoriteCard(note.id),
                                    enabled = !selectionMode,
                                    onAction = { action ->
                                        when (action) {
                                            SwipeAction.FAVORITE -> toggleFavorite(note)
                                            SwipeAction.DELETE -> requestDeleteNote(note)
                                            SwipeAction.NONE -> Unit
                                        }
                                    }
                                ) {
                                    NoteCard(
                                        note = note,
                                        selectionMode = selectionMode,
                                        selected = isSelected,
                                        onToggleSelection = { toggleNoteSelection(note.id) },
                                        onClick = {
                                            if (selectionMode) toggleNoteSelection(note.id) else onOpenNote(note.id)
                                        },
                                        onLongClick = { toggleNoteSelection(note.id) }
                                    )
                                }
                            }
                        }
                    }
                } else if (folders.isEmpty() && notes.isEmpty()) {
                    Box(bodyModifier, contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Default.FolderOpen,
                            title = stringResource(R.string.empty_folder_title),
                            subtitle = stringResource(R.string.empty_folder_subtitle),
                            action = if (currentFolderId == null) {
                                {
                                    OutlinedButton(onClick = launchEncryptedDbImport) {
                                        Text(stringResource(R.string.import_encrypted_db_local))
                                    }
                                }
                            } else null
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = bodyModifier,
                        contentPadding = PaddingValues(
                            start = KapsulaDimens.space3,
                            end = KapsulaDimens.space3,
                            top = KapsulaDimens.space2,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                    ) {
                        if (folders.isNotEmpty()) {
                            item(key = "folders_label") {
                                Text(
                                    text = stringResource(R.string.folders_label, folders.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = KapsulaDimens.space1, top = KapsulaDimens.space1)
                                )
                            }
                            items(folders, key = { "f_${it.id}" }) { folder ->
                                val isSelected = folder.id in selectedFolderIds
                                SwipeRevealRow(
                                    allowFavorite = false,
                                    isFavorite = false,
                                    resetKey = folder.id,
                                    cardTag = SwipeRevealTestTags.folderCard(folder.id),
                                    enabled = !selectionMode,
                                    onAction = { action ->
                                        if (action == SwipeAction.DELETE) requestDeleteFolder(folder)
                                    }
                                ) {
                                    FolderCard(
                                        folder = folder,
                                        selectionMode = selectionMode,
                                        selected = isSelected,
                                        onToggleSelection = { toggleFolderSelection(folder.id) },
                                        onClick = {
                                            if (selectionMode) toggleFolderSelection(folder.id) else onOpenFolder(folder.id)
                                        },
                                        onLongClick = { toggleFolderSelection(folder.id) }
                                    )
                                }
                            }
                        }
                        if (notes.isNotEmpty()) {
                            item(key = "notes_label") {
                                Text(
                                    text = stringResource(R.string.notes_label, notes.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = KapsulaDimens.space1, top = KapsulaDimens.space3)
                                )
                            }
                            items(notes, key = { "n_${it.id}" }) { note ->
                                val isSelected = note.id in selectedNoteIds
                                SwipeRevealRow(
                                    allowFavorite = true,
                                    isFavorite = note.favorite,
                                    resetKey = note.id,
                                    cardTag = SwipeRevealTestTags.noteCard(note.id),
                                    enabled = !selectionMode,
                                    onAction = { action ->
                                        when (action) {
                                            SwipeAction.FAVORITE -> toggleFavorite(note)
                                            SwipeAction.DELETE -> requestDeleteNote(note)
                                            SwipeAction.NONE -> Unit
                                        }
                                    }
                                ) {
                                    NoteCard(
                                        note = note,
                                        selectionMode = selectionMode,
                                        selected = isSelected,
                                        onToggleSelection = { toggleNoteSelection(note.id) },
                                        onClick = {
                                            if (selectionMode) toggleNoteSelection(note.id) else onOpenNote(note.id)
                                        },
                                        onLongClick = { toggleNoteSelection(note.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMovePicker) {
        FolderPickerDialog(
            folders = allActiveFolders,
            movingFolderIds = selectedFolderIds,
            currentCommonFolderId = selectedCommonParentInfo.second,
            hasCurrentCommonFolder = selectedCommonParentInfo.first,
            onSelectFolder = { targetFolderId ->
                val noteIdsToMove = selectedNoteIds.toList()
                val folderIdsToMove = selectedFolderIds.toList()
                showMovePicker = false
                scope.launch {
                    var moved = 0
                    if (noteIdsToMove.isNotEmpty()) {
                        moved += repo.moveNotes(noteIdsToMove, targetFolderId)
                    }
                    if (folderIdsToMove.isNotEmpty()) {
                        moved += repo.moveFolders(folderIdsToMove, targetFolderId)
                    }
                    clearSelection()
                    snackbarHostState.showSnackbar(
                        message = context.getString(R.string.moved_items_count, moved),
                        duration = SnackbarDuration.Short
                    )
                }
            },
            onCreateFolder = { parentId, name ->
                repo.createFolder(parentId, name)
            },
            onDismiss = { showMovePicker = false }
        )
    }

    if (showCreateFolder) {
        AlertDialog(
            onDismissRequest = { showCreateFolder = false },
            title = { Text(stringResource(R.string.new_folder)) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text(stringResource(R.string.folder_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newFolderName
                    newFolderName = ""
                    showCreateFolder = false
                    scope.launch {
                        runCatching { repo.createFolder(currentFolderId, name) }
                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                    }
                }) { Text(stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolder = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showCreateNote) {
        AlertDialog(
            onDismissRequest = { showCreateNote = false },
            title = { Text(stringResource(R.string.new_note)) },
            text = {
                OutlinedTextField(
                    value = newNoteTitle,
                    onValueChange = { newNoteTitle = it },
                    label = { Text(stringResource(R.string.note_title_label)) },
                    singleLine = true,
                    keyboardOptions = NoteTitleDefaults.TitleKeyboardOptions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(newNoteFocusRequester)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = newNoteTitle
                    newNoteTitle = ""
                    showCreateNote = false
                    scope.launch {
                        runCatching { repo.createNote(currentFolderId, title, "") }
                            .onSuccess { created -> onOpenNewNote(created.id) }
                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                    }
                }) { Text(stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateNote = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showTemplatePicker) {
        TemplatePickerDialog(
            templates = templates,
            onDismiss = { showTemplatePicker = false },
            onSelectTemplate = { template ->
                showTemplatePicker = false
                selectedTemplateForCreate = template
            },
            onDeleteTemplate = { template ->
                scope.launch {
                    repo.deleteTemplate(template.id)
                    templates = runCatching { repo.getAllTemplates() }.getOrDefault(emptyList())
                    Toast.makeText(
                        context,
                        context.getString(R.string.template_deleted, template.name),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    selectedTemplateForCreate?.let { template ->
        CreateFromTemplateDialog(
            template = template,
            onDismiss = { selectedTemplateForCreate = null },
            onConfirm = { chosenTitle ->
                selectedTemplateForCreate = null
                scope.launch {
                    runCatching {
                        repo.createNoteFromTemplate(
                            folderId = currentFolderId,
                            templateId = template.id,
                            title = chosenTitle
                        )
                    }
                        .onSuccess { created -> onOpenNewNote(created.id) }
                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                }
            }
        )
    }

    folderToDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text(stringResource(R.string.delete_folder_title)) },
            text = { Text(stringResource(R.string.delete_folder_message, folder.name)) },
            confirmButton = {
                TextButton(onClick = {
                    folderToDelete = null
                    scope.launch { repo.deleteFolderRecursive(folder.id) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showExportNotePicker) {
        AlertDialog(
            onDismissRequest = { showExportNotePicker = false },
            title = { Text(stringResource(R.string.export_note_picker_title)) },
            text = {
                if (exportPickerNotes.isEmpty()) {
                    Text(stringResource(R.string.export_note_picker_empty))
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)
                    ) {
                        items(exportPickerNotes, key = { "export_pick_${it.id}" }) { note ->
                            val displayTitle = note.title.ifBlank { stringResource(R.string.untitled) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                                    .clickable {
                                        showExportNotePicker = false
                                        exportSelectedNote(note)
                                    }
                                    .padding(horizontal = KapsulaDimens.space2, vertical = KapsulaDimens.space2),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(KapsulaDimens.space2))
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportNotePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    noteToDelete?.let { note ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text(stringResource(R.string.delete_note_title)) },
            text = { Text(stringResource(R.string.delete_note_message, note.title)) },
            confirmButton = {
                TextButton(onClick = { requestDeleteNote(note) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

private fun performFallbackNoteExport(context: Context, note: NoteItem) {
    val safe = note.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
    val markdown = "# ${note.title}\n\n${note.content}\n"
    GlobalScope.launch(Dispatchers.IO) {
        SafeFileSaver.saveToDownloadsFallback(
            context,
            "$safe.md",
            "text/markdown",
            markdown.toByteArray(Charsets.UTF_8)
        )
    }
}

@Composable
private fun FolderCard(
    folder: FolderItem,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    KapsulaCard(
        onClick = onClick,
        onLongClick = onLongClick,
        selected = selected,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MainScreenTestTags.folderRow(folder.id))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.testTag(MainScreenTestTags.folderCheckbox(folder.id))
                )
                Spacer(Modifier.width(KapsulaDimens.space1))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(KapsulaDimens.space3))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun NoteCard(
    note: NoteItem,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val emptyNoteText = stringResource(R.string.empty_note)
    val preview = remember(note.content) {
        note.content.lineSequence().map { stripInlineMarkers(it) }.firstOrNull { it.isNotBlank() } ?: ""
    }
    KapsulaCard(
        onClick = onClick,
        onLongClick = onLongClick,
        selected = selected,
        modifier = modifier
            .fillMaxWidth()
            .testTag(MainScreenTestTags.noteRow(note.id))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.testTag(MainScreenTestTags.noteCheckbox(note.id))
                )
                Spacer(Modifier.width(KapsulaDimens.space1))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(KapsulaDimens.space3))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (note.pinned) {
                        Spacer(Modifier.width(KapsulaDimens.space1))
                        MetaPill(text = stringResource(R.string.pinned_label), icon = Icons.Default.PushPin)
                    }
                    if (note.readOnly) {
                        Spacer(Modifier.width(KapsulaDimens.space1))
                        MetaPill(text = stringResource(R.string.read_only_label), icon = Icons.Default.Lock)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = preview.ifEmpty { emptyNoteText },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = fmt.format(Date(note.updatedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (note.favorite) {
                Spacer(Modifier.width(KapsulaDimens.space2))
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = stringResource(R.string.favorite_label),
                    tint = FavoriteStarColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchResultsContent(
    query: String,
    results: List<NoteItem>,
    modifier: Modifier,
    onOpenNote: (String) -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val emptyNoteText = stringResource(R.string.empty_note)
    when {
        query.isBlank() -> Box(modifier, contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Default.Search,
                title = stringResource(R.string.search),
                subtitle = stringResource(R.string.search_hint)
            )
        }
        results.isEmpty() -> Box(modifier, contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Default.Search,
                title = stringResource(R.string.search_no_results_title),
                subtitle = stringResource(R.string.search_no_results, query)
            )
        }
        else -> LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            items(results, key = { "sr_${it.id}" }) { note ->
                val preview = remember(note.content) {
                    note.content.lineSequence().map { stripInlineMarkers(it) }.firstOrNull { it.isNotBlank() } ?: emptyNoteText
                }
                KapsulaCard(onClick = { onOpenNote(note.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = fmt.format(Date(note.updatedAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagsListContent(
    tags: List<TagInfo>,
    modifier: Modifier,
    onSelectTag: (String) -> Unit
) {
    if (tags.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Default.Tag,
                title = stringResource(R.string.tags_empty_title),
                subtitle = stringResource(R.string.tags_empty_subtitle)
            )
        }
    } else {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(
                start = KapsulaDimens.space3,
                end = KapsulaDimens.space3,
                top = KapsulaDimens.space2,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            items(tags, key = { "tag_row_${it.tag}" }) { info ->
                KapsulaCard(
                    onClick = { onSelectTag(info.tag) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Tag,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(KapsulaDimens.space3))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#${info.tag}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.tag_note_count, info.count),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Strips inline Markdown markers for a clean single-line list preview. */
internal fun stripInlineMarkers(line: String): String {
    var s = line.trim()
    if (s.startsWith("|")) return ""
    if (s.startsWith("```")) return ""
    s = s.removePrefix("> ").removePrefix("- ").removePrefix("* ").removePrefix("+ ")
    s = Regex("^\\d+\\.\\s+").replace(s, "")
    s = s.replace(Regex("^[-*]\\s+\\[[ xX]]\\s+"), "")
    s = s.removePrefix("# ").removePrefix("## ").removePrefix("### ")
    s = s.replace("**", "").replace("~~", "").replace("<u>", "").replace("</u>", "")
    s = s.replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)")) { it.groupValues[1] }
    s = s.replace("`", "").replace("*", "")
    return s.trim()
}
