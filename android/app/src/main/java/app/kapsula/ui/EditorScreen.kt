package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.kapsula.data.repo.BackupItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    repo: VaultRepository,
    importExport: ImportExportManager,
    noteId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var note by remember { mutableStateOf<NoteItem?>(null) }
    var title by remember { mutableStateOf("") }
    var bodyField by remember { mutableStateOf(TextFieldValue("")) }
    var isPreview by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showProperties by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupItem>>(emptyList()) }
    var selectedBackup by remember { mutableStateOf<BackupItem?>(null) }
    var snapshotTaken by remember { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        val loaded = repo.getNote(noteId)
        note = loaded
        if (loaded != null) {
            title = loaded.title
            bodyField = TextFieldValue(loaded.content)
        }
    }

    // Автосохранение с дебаунсом и созданием скрытого бэкапа перед первым изменением
    LaunchedEffect(title, bodyField.text) {
        val loaded = note ?: return@LaunchedEffect
        if (title == loaded.title && bodyField.text == loaded.content) return@LaunchedEffect
        if (!snapshotTaken) {
            repo.createBackupSnapshotIfNeeded(noteId)
            snapshotTaken = true
        }
        delay(600)
        repo.updateNote(noteId, title, bodyField.text)?.let { note = it }
    }

    fun saveAndExit() {
        scope.launch {
            val loaded = note
            if (loaded != null && (title != loaded.title || bodyField.text != loaded.content)) {
                if (!snapshotTaken) {
                    repo.createBackupSnapshotIfNeeded(noteId)
                    snapshotTaken = true
                }
                repo.updateNote(noteId, title, bodyField.text)
            }
            onBack()
        }
    }

    BackHandler { saveAndExit() }

    val exportNoteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val current = note
        if (uri != null && current != null) {
            scope.launch {
                importExport.exportNoteToUri(
                    current.copy(title = title, content = bodyField.text),
                    uri
                ).onSuccess {
                    Toast.makeText(context, "Заметка экспортирована", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Ошибка экспорта: ${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isPreview) "Просмотр" else "Редактор") },
                navigationIcon = {
                    IconButton(onClick = { saveAndExit() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { isPreview = !isPreview }) {
                        Icon(
                            if (isPreview) Icons.Default.Edit else Icons.Default.Visibility,
                            contentDescription = "Переключить режим"
                        )
                    }
                    IconButton(onClick = {
                        scope.launch {
                            backups = repo.getBackups(noteId)
                            showProperties = true
                        }
                    }) {
                        Icon(Icons.Default.History, contentDescription = "Свойства и бэкапы")
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Меню")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Вставить таблицу") },
                            onClick = {
                                showMenu = false
                                val tpl = "\n| Колонка 1 | Колонка 2 |\n| --- | --- |\n| Значение 1 | Значение 2 |\n"
                                val newText = bodyField.text + tpl
                                bodyField = TextFieldValue(newText, TextRange(newText.length))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Экспорт заметки (.md)") },
                            onClick = {
                                showMenu = false
                                val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
                                exportNoteLauncher.launch("$safe.md")
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (isPreview) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    NotePreviewRenderer(bodyField.text) { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = bodyField,
                    onValueChange = { next ->
                        bodyField = MarkdownFormatter.applyAutoFormatting(bodyField, next)
                    },
                    label = { Text("Текст заметки (* / - / 1. / - [ ] / таблицы |...|)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }

    if (showProperties) {
        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        val currentNote = note
        AlertDialog(
            onDismissRequest = { showProperties = false },
            title = { Text("Свойства файла и бэкапы") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentNote != null) {
                        Text("Создана: ${fmt.format(Date(currentNote.createdAt))}", style = MaterialTheme.typography.bodySmall)
                        Text("Изменена: ${fmt.format(Date(currentNote.updatedAt))}", style = MaterialTheme.typography.bodySmall)
                        Text("Версия: ${currentNote.version}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("История резервных копий (${backups.size}):", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    if (backups.isEmpty()) {
                        Text("Бэкапов пока нет (создаются автоматически перед редактированием).", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(modifier = Modifier.height(200.dp)) {
                            items(backups, key = { it.id }) { b ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { selectedBackup = b }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(fmt.format(Date(b.createdAt)), fontWeight = FontWeight.Medium)
                                        Text(
                                            b.content.lineSequence().firstOrNull { it.isNotBlank() } ?: "(пусто)",
                                            maxLines = 1,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProperties = false }) { Text("Закрыть") }
            }
        )
    }

    selectedBackup?.let { backup ->
        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { selectedBackup = null },
            title = { Text("Бэкап от ${fmt.format(Date(backup.createdAt))}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(backup.title, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(backup.content)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    selectedBackup = null
                    showProperties = false
                    scope.launch {
                        repo.restoreBackup(noteId, backup.id)?.let { restored ->
                            note = restored
                            title = restored.title
                            bodyField = TextFieldValue(restored.content)
                            Toast.makeText(context, "Бэкап применён", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("Применить") }
            },
            dismissButton = {
                TextButton(onClick = { selectedBackup = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun NotePreviewRenderer(text: String, onLinkClick: (String) -> Unit) {
    val lines = text.lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Блок кода ```
        if (trimmed.startsWith("```")) {
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = codeLines.joinToString("\n"),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            continue
        }

        // Markdown-таблица
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().startsWith("|")) {
            val tableLines = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                val raw = lines[i].trim().trim('|')
                val cells = raw.split("|").map { it.trim() }
                val isSeparator = cells.all { it.matches(Regex("^:?-{2,}:?$")) }
                if (!isSeparator) {
                    tableLines.add(cells)
                }
                i++
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .border(1.dp, Color.Gray)
            ) {
                tableLines.forEachIndexed { rowIdx, row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { cell ->
                            Text(
                                text = cell,
                                fontWeight = if (rowIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(6.dp)
                            )
                        }
                    }
                    if (rowIdx < tableLines.lastIndex) HorizontalDivider()
                }
            }
            continue
        }

        // Заголовки
        val (displayLine, textStyle, weight) = when {
            trimmed.startsWith("### ") -> Triple(trimmed.removePrefix("### "), MaterialTheme.typography.titleMedium, FontWeight.SemiBold)
            trimmed.startsWith("## ") -> Triple(trimmed.removePrefix("## "), MaterialTheme.typography.titleLarge, FontWeight.Bold)
            trimmed.startsWith("# ") -> Triple(trimmed.removePrefix("# "), MaterialTheme.typography.headlineSmall, FontWeight.Bold)
            trimmed.startsWith("> ") -> Triple("│ " + trimmed.removePrefix("> "), MaterialTheme.typography.bodyLarge, FontWeight.Normal)
            else -> Triple(line, MaterialTheme.typography.bodyLarge, FontWeight.Normal)
        }

        val annotated = buildInlineFormattedString(displayLine, onLinkClick)
        Text(
            text = annotated,
            style = textStyle.copy(
                color = if (trimmed.startsWith("> ")) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                fontWeight = weight,
                fontStyle = if (trimmed.startsWith("> ")) FontStyle.Italic else FontStyle.Normal
            )
        )
        Spacer(Modifier.height(4.dp))
        i++
    }
}

private fun buildInlineFormattedString(line: String, onLinkClick: (String) -> Unit) = buildAnnotatedString {
    val tokenRegex = Regex(
        "(\\[[^\\]]+\\]\\(https?://[^)\\s]+\\))|" +
            "(https?://[^\\s)]+)|" +
            "(\\*\\*[^*]+\\*\\*)|" +
            "(~~[^~]+~~)|" +
            "(`[^`]+`)|" +
            "(\\*[^*\\n]+\\*)"
    )
    var idx = 0
    for (m in tokenRegex.findAll(line)) {
        if (m.range.first > idx) {
            append(line.substring(idx, m.range.first))
        }
        val token = m.value
        when {
            token.startsWith("[") -> {
                val md = Regex("^\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)$").find(token)
                if (md != null) {
                    val label = md.groupValues[1]
                    val url = md.groupValues[2]
                    val link = LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = Color(0xFF1565C0), textDecoration = TextDecoration.Underline)
                        ),
                        linkInteractionListener = { onLinkClick(url) }
                    )
                    withLink(link) { append(label) }
                } else {
                    append(token)
                }
            }
            token.startsWith("http://") || token.startsWith("https://") -> {
                val link = LinkAnnotation.Url(
                    url = token,
                    styles = TextLinkStyles(
                        style = SpanStyle(color = Color(0xFF1565C0), textDecoration = TextDecoration.Underline)
                    ),
                    linkInteractionListener = { onLinkClick(token) }
                )
                withLink(link) { append(token) }
            }
            token.startsWith("**") && token.endsWith("**") -> {
                val start = length
                append(token.substring(2, token.length - 2))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                val start = length
                append(token.substring(2, token.length - 2))
                addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
            }
            token.startsWith("`") && token.endsWith("`") -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x22888888)), start, length)
            }
            token.startsWith("*") && token.endsWith("*") -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            }
            else -> append(token)
        }
        idx = m.range.last + 1
    }
    if (idx < line.length) {
        append(line.substring(idx))
    }
}
