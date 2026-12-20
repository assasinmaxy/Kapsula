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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.TemplatePlaceholders
import app.kapsula.data.repo.TemplateItem

@Composable
fun TemplatePickerDialog(
    templates: List<TemplateItem>,
    onDismiss: () -> Unit,
    onSelectTemplate: (TemplateItem) -> Unit,
    onDeleteTemplate: (TemplateItem) -> Unit
) {
    var filterQuery by remember { mutableStateOf("") }
    val filtered = remember(templates, filterQuery) {
        TemplatePlaceholders.filterTemplates(templates, filterQuery)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.templates_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (templates.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = KapsulaDimens.space3),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Text(
                            text = stringResource(R.string.templates_empty_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(KapsulaDimens.space1))
                        Text(
                            text = stringResource(R.string.templates_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text(stringResource(R.string.template_search_placeholder)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    if (filtered.isEmpty()) {
                        Text(
                            text = stringResource(R.string.template_no_matches),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = KapsulaDimens.space3)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(filtered, key = { it.id }) { template ->
                                val subtitle = remember(template.titlePattern, template.content) {
                                    template.titlePattern.takeIf { it.isNotBlank() }
                                        ?: template.content.lineSequence()
                                            .map { stripInlineMarkers(it) }
                                            .firstOrNull { it.isNotBlank() }
                                            .orEmpty()
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectTemplate(template) }
                                        .padding(vertical = KapsulaDimens.space2, horizontal = KapsulaDimens.space1),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(KapsulaDimens.space2))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = template.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (subtitle.isNotEmpty()) {
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteTemplate(template) }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.delete_template),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun CreateFromTemplateDialog(
    template: TemplateItem,
    onDismiss: () -> Unit,
    onConfirm: (title: String) -> Unit
) {
    var noteTitle by remember(template.id) {
        mutableStateOf(TemplatePlaceholders.resolveDefaultTitle(template.name, template.titlePattern))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(template.id) {
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_note_from_template_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = noteTitle,
                    onValueChange = { noteTitle = it },
                    label = { Text(stringResource(R.string.note_title_label)) },
                    singleLine = true,
                    keyboardOptions = NoteTitleDefaults.TitleKeyboardOptions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                Spacer(Modifier.height(KapsulaDimens.space1))
                Text(
                    text = stringResource(R.string.template_placeholders_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(noteTitle) }) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun SaveAsTemplateDialog(
    initialName: String,
    initialTitlePattern: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, titlePattern: String) -> Unit
) {
    var templateName by remember(initialName) { mutableStateOf(initialName) }
    var titlePattern by remember(initialTitlePattern) { mutableStateOf(initialTitlePattern) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_as_template)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = templateName,
                    onValueChange = { templateName = it },
                    label = { Text(stringResource(R.string.template_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedTextField(
                    value = titlePattern,
                    onValueChange = { titlePattern = it },
                    label = { Text(stringResource(R.string.template_title_pattern_label)) },
                    singleLine = true,
                    keyboardOptions = NoteTitleDefaults.TitleKeyboardOptions,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(KapsulaDimens.space1))
                Text(
                    text = stringResource(R.string.template_placeholders_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = templateName.trim().isNotEmpty(),
                onClick = { onConfirm(templateName.trim(), titlePattern.trim()) }
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
