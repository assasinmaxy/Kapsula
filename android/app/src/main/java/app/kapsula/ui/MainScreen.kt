package app.kapsula.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.FolderItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    repo: VaultRepository,
    importExport: ImportExportManager,
    currentFolderId: String?,
    onOpenFolder: (String?) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentFolder by remember(currentFolderId) { mutableStateOf<FolderItem?>(null) }
    LaunchedEffect(currentFolderId) {
        currentFolder = if (currentFolderId != null) repo.getFolder(currentFolderId) else null
    }

    val folders by repo.observeFolders(currentFolderId).collectAsState(initial = emptyList())
    val notes by repo.observeNotes(currentFolderId).collectAsState(initial = emptyList())

    var showCreateFolder by remember { mutableStateOf(false) }
    var showCreateNote by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }
    var newFolderName by remember { mutableStateOf("") }
    var newNoteTitle by remember { mutableStateOf("") }

    LaunchedEffect(searchActive) {
        if (searchActive) {
            searchFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(searchActive, searchQuery) {
        searchResults = if (searchActive && searchQuery.isNotBlank()) {
            repo.searchNotes(searchQuery)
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

    BackHandler(enabled = searchActive || currentFolderId != null) {
        if (searchActive) {
            searchActive = false
            searchQuery = ""
        } else {
            onOpenFolder(currentFolder?.parentId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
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
                    } else {
                        Text(
                            currentFolder?.name ?: stringResource(R.string.app_name),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    if (searchActive) {
                        IconButton(onClick = {
                            searchActive = false
                            searchQuery = ""
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.close_search)
                            )
                        }
                    } else if (currentFolderId != null) {
                        IconButton(onClick = { onOpenFolder(currentFolder?.parentId) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                actions = {
                    if (searchActive) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear))
                            }
                        }
                    } else {
                        IconButton(onClick = { searchActive = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search))
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                        }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.menu))
                        }
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_current_folder)) },
                            onClick = {
                                showMenu = false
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
                            text = { Text(stringResource(R.string.import_file_menu)) },
                            onClick = {
                                showMenu = false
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
                                launchEncryptedDbImport()
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showFabMenu = true }) {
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
    ) { padding ->
        if (searchActive) {
            val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
            val emptyNoteText = stringResource(R.string.empty_note)
            if (searchQuery.isBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(stringResource(R.string.search_hint))
                }
            } else if (searchResults.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(stringResource(R.string.search_no_results, searchQuery))
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    items(searchResults, key = { "sr_${it.id}" }) { note ->
                        val preview = note.content.lineSequence().firstOrNull { it.isNotBlank() } ?: emptyNoteText
                        ListItem(
                            headlineContent = { Text(note.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Column {
                                    Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fmt.format(Date(note.updatedAt)), style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            leadingContent = { Icon(Icons.Default.Description, contentDescription = null) },
                            modifier = Modifier.clickable { onOpenNote(note.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        } else if (folders.isEmpty() && notes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(R.string.empty_folder_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.empty_folder_subtitle),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (currentFolderId == null) {
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = launchEncryptedDbImport) {
                        Text(stringResource(R.string.import_encrypted_db_local))
                    }
                }
            }
        } else {
            val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
            val emptyNoteText = stringResource(R.string.empty_note)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                items(folders, key = { "f_${it.id}" }) { folder ->
                    ListItem(
                        headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                        trailingContent = {
                            IconButton(onClick = { folderToDelete = folder }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete_folder_cd)
                                )
                            }
                        },
                        modifier = Modifier.clickable { onOpenFolder(folder.id) }
                    )
                    HorizontalDivider()
                }
                items(notes, key = { "n_${it.id}" }) { note ->
                    val preview = note.content.lineSequence().firstOrNull { it.isNotBlank() } ?: emptyNoteText
                    ListItem(
                        headlineContent = { Text(note.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Column {
                                Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(fmt.format(Date(note.updatedAt)), style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        leadingContent = { Icon(Icons.Default.Description, contentDescription = null) },
                        trailingContent = {
                            IconButton(onClick = { noteToDelete = note }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete_note_cd)
                                )
                            }
                        },
                        modifier = Modifier.clickable { onOpenNote(note.id) }
                    )
                    HorizontalDivider()
                }
            }
        }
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
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = newNoteTitle
                    newNoteTitle = ""
                    showCreateNote = false
                    scope.launch {
                        runCatching { repo.createNote(currentFolderId, title, "") }
                            .onSuccess { created -> onOpenNote(created.id) }
                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                    }
                }) { Text(stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateNote = false }) { Text(stringResource(R.string.cancel)) }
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

    noteToDelete?.let { note ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text(stringResource(R.string.delete_note_title)) },
            text = { Text(stringResource(R.string.delete_note_message, note.title)) },
            confirmButton = {
                TextButton(onClick = {
                    noteToDelete = null
                    scope.launch { repo.deleteNote(note.id) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
