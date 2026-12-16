package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    crypto: CryptoManager,
    repo: VaultRepository,
    importExport: ImportExportManager,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var syncEnabled by remember { mutableStateOf(crypto.syncEnabled) }
    var serverUrl by remember { mutableStateOf(crypto.serverUrl) }
    var biometricEnabled by remember { mutableStateOf(crypto.biometricEnabled) }
    var backupLimit by remember { mutableStateOf(crypto.backupLimit.toString()) }
    var hasVaultPassword by remember { mutableStateOf(crypto.hasVaultPassword()) }
    var passwordVersion by remember { mutableIntStateOf(0) }
    var newVaultPassword by remember { mutableStateOf("") }
    var repeatVaultPassword by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var showExportedKey by remember { mutableStateOf(false) }
    var displayedKey by remember { mutableStateOf("") }
    var connectionStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingKeyFileContent by remember { mutableStateOf<String?>(null) }
    var pendingDbBytes by remember { mutableStateOf<ByteArray?>(null) }

    SecureScreenEffect(enabled = showExportedKey)

    LaunchedEffect(showExportedKey, hasVaultPassword, passwordVersion) {
        if (showExportedKey) {
            displayedKey = withContext(Dispatchers.Default) {
                val pass = crypto.getVaultPassword()
                if (!pass.isNullOrEmpty()) {
                    crypto.exportPasswordProtectedKey(pass) ?: ""
                } else {
                    crypto.exportMasterKey() ?: ""
                }
            }
        } else {
            displayedKey = ""
        }
    }

    BackHandler { onBack() }

    fun saveKeyFallback(content: String, fileName: String) {
        scope.launch {
            SafeFileSaver.saveToDownloadsFallback(context, fileName, "text/plain", content.toByteArray(Charsets.UTF_8))
                .onSuccess { path ->
                    Toast.makeText(context, context.getString(R.string.key_saved_fallback, path), Toast.LENGTH_LONG).show()
                }
                .onFailure { err ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.key_save_failed, err.message ?: "unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    fun saveDbFallback(bytes: ByteArray, fileName: String) {
        scope.launch {
            SafeFileSaver.saveToDownloadsFallback(context, fileName, "application/octet-stream", bytes)
                .onSuccess { path ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.encrypted_db_saved_fallback, path),
                        Toast.LENGTH_LONG
                    ).show()
                }
                .onFailure { err ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.error_prefix, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    val saveKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = pendingKeyFileContent ?: withContext(Dispatchers.Default) {
                crypto.buildKeyBackupFileContent(crypto.getVaultPassword())
            }
            if (content == null) {
                Toast.makeText(context, context.getString(R.string.key_save_failed, "empty key"), Toast.LENGTH_LONG).show()
                return@launch
            }
            val fileName = if (crypto.hasVaultPassword()) "kapsula-key.enc.txt" else "kapsula-key.txt"
            SafeFileSaver.writeBytesToUri(context, uri, content.toByteArray(Charsets.UTF_8))
                .onSuccess {
                    Toast.makeText(context, context.getString(R.string.key_saved_to_file), Toast.LENGTH_SHORT).show()
                }
                .onFailure {
                    saveKeyFallback(content, fileName)
                }
        }
    }

    val saveEncryptedDbLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingDbBytes
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            SafeFileSaver.writeBytesToUri(context, uri, bytes)
                .onSuccess {
                    pendingDbBytes = null
                    Toast.makeText(context, context.getString(R.string.encrypted_db_saved), Toast.LENGTH_LONG).show()
                }
                .onFailure {
                    pendingDbBytes = null
                    saveDbFallback(bytes, "kapsula-vault.enc")
                }
        }
    }

    val launchEncryptedDbImport = rememberEncryptedDbImporter(
        repo = repo,
        onStatusMessage = { connectionStatus = it },
        onBusyChange = { busy = it }
    )

    val exportAllLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.sync_section_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sync_section_desc), style = MaterialTheme.typography.bodySmall)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.auto_sync))
                Switch(
                    checked = syncEnabled,
                    onCheckedChange = { syncEnabled = it }
                )
            }

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text(stringResource(R.string.server_url_label)) },
                placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            connectionStatus = context.getString(R.string.testing_connection)
                            repo.testConnection(serverUrl)
                                .onSuccess { connectionStatus = it }
                                .onFailure {
                                    connectionStatus = context.getString(R.string.error_prefix, it.message ?: "")
                                }
                        }
                    }
                ) {
                    Text(stringResource(R.string.test_connection))
                }
                Button(
                    enabled = !busy,
                    onClick = {
                        crypto.syncEnabled = syncEnabled
                        crypto.serverUrl = serverUrl
                        if (syncEnabled && serverUrl.isNotBlank()) {
                            SyncWorker.schedulePeriodic(context)
                            repo.scheduleSync()
                        }
                        Toast.makeText(
                            context,
                            context.getString(R.string.server_settings_saved),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
                OutlinedButton(
                    enabled = !busy && serverUrl.isNotBlank(),
                    onClick = {
                        busy = true
                        crypto.syncEnabled = true
                        syncEnabled = true
                        crypto.serverUrl = serverUrl
                        scope.launch {
                            repo.syncNow()
                                .onSuccess {
                                    connectionStatus = context.getString(R.string.sync_completed)
                                }
                                .onFailure {
                                    connectionStatus = context.getString(R.string.error_prefix, it.message ?: "")
                                }
                            busy = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.sync_now_button))
                }
            }
            if (connectionStatus != null) {
                Text(connectionStatus!!, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedButton(
                enabled = !busy && serverUrl.isNotBlank(),
                onClick = {
                    busy = true
                    connectionStatus = context.getString(R.string.downloading_db)
                    scope.launch {
                        repo.downloadEncryptedDbFromServer(serverUrl)
                            .onSuccess { bytes ->
                                pendingDbBytes = bytes
                                connectionStatus = null
                                runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                                    .onFailure {
                                        pendingDbBytes = null
                                        saveDbFallback(bytes, "kapsula-vault.enc")
                                    }
                            }
                            .onFailure { err ->
                                connectionStatus = context.getString(R.string.error_prefix, err.message ?: "")
                            }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.download_encrypted_db_server))
            }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    connectionStatus = context.getString(R.string.exporting_db)
                    scope.launch {
                        runCatching { repo.buildOpenSslEncryptedSnapshot() }
                            .onSuccess { bytes ->
                                pendingDbBytes = bytes
                                connectionStatus = null
                                runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                                    .onFailure {
                                        pendingDbBytes = null
                                        saveDbFallback(bytes, "kapsula-vault.enc")
                                    }
                            }
                            .onFailure { err ->
                                connectionStatus = context.getString(R.string.error_prefix, err.message ?: "")
                            }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.export_encrypted_db_local))
            }

            OutlinedButton(
                enabled = !busy,
                onClick = launchEncryptedDbImport,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.import_encrypted_db_local))
            }

            Text(
                stringResource(R.string.openssl_decrypt_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()
            Text(stringResource(R.string.vault_password_section), style = MaterialTheme.typography.titleMedium)
            Text(
                if (hasVaultPassword) stringResource(R.string.vault_password_status_set)
                else stringResource(R.string.vault_password_status_unset),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = newVaultPassword,
                onValueChange = { newVaultPassword = it; passwordError = null },
                label = { Text(stringResource(R.string.new_vault_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = repeatVaultPassword,
                onValueChange = { repeatVaultPassword = it; passwordError = null },
                label = { Text(stringResource(R.string.repeat_new_vault_password_label)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (passwordError != null) {
                Text(passwordError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val trimmed = newVaultPassword.trim()
                    when {
                        !crypto.isValidVaultPassword(trimmed) -> {
                            passwordError = context.getString(R.string.vault_password_too_short)
                        }
                        newVaultPassword != repeatVaultPassword -> {
                            passwordError = context.getString(R.string.vault_password_mismatch)
                        }
                        else -> {
                            crypto.setVaultPassword(trimmed)
                            crypto.snapshotNeedsUpload = true
                            hasVaultPassword = crypto.hasVaultPassword()
                            passwordVersion += 1
                            newVaultPassword = ""
                            repeatVaultPassword = ""
                            passwordError = null
                            repo.scheduleSync()
                            Toast.makeText(
                                context,
                                context.getString(R.string.vault_password_saved),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.save_vault_password))
            }

            HorizontalDivider()
            Text(stringResource(R.string.security_backups_section), style = MaterialTheme.typography.titleMedium)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.fingerprint_unlock_setting))
                Switch(
                    checked = biometricEnabled,
                    onCheckedChange = {
                        biometricEnabled = it
                        crypto.biometricEnabled = it
                    }
                )
            }

            OutlinedTextField(
                value = backupLimit,
                onValueChange = { value ->
                    backupLimit = value.filter { it.isDigit() }
                    backupLimit.toIntOrNull()?.let { crypto.backupLimit = it }
                },
                label = { Text(stringResource(R.string.backup_limit_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()
            Text(stringResource(R.string.encryption_key_section), style = MaterialTheme.typography.titleMedium)
            Text(
                if (hasVaultPassword) stringResource(R.string.key_protected_badge)
                else stringResource(R.string.key_plain_badge),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = { showExportedKey = !showExportedKey },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (showExportedKey) stringResource(R.string.hide_key)
                    else stringResource(R.string.show_key)
                )
            }

            if (showExportedKey) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        displayedKey,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val pass = crypto.getVaultPassword()
                        val content = withContext(Dispatchers.Default) {
                            crypto.buildKeyBackupFileContent(pass, displayedKey.ifEmpty { null })
                        }
                        busy = false
                        if (content == null) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.key_save_failed, "empty key"),
                                Toast.LENGTH_LONG
                            ).show()
                            return@launch
                        }
                        pendingKeyFileContent = content
                        val fileName = if (!pass.isNullOrEmpty()) "kapsula-key.enc.txt" else "kapsula-key.txt"
                        runCatching { saveKeyLauncher.launch(fileName) }
                            .onFailure { saveKeyFallback(content, fileName) }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.export_key_to_file))
            }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val emailBody = withContext(Dispatchers.Default) {
                            crypto.buildKeyBackupEmailBody(
                                context,
                                crypto.getVaultPassword(),
                                displayedKey.ifEmpty { null }
                            )
                        }
                        busy = false
                        if (emailBody == null) return@launch
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.key_backup_email_subject))
                            putExtra(Intent.EXTRA_TEXT, emailBody)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.email_client_not_found),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.send_key_email))
            }

            HorizontalDivider()
            Text(stringResource(R.string.export_all_section), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = {
                    runCatching { exportAllLauncher.launch(null) }
                        .onFailure {
                            Toast.makeText(
                                context,
                                context.getString(R.string.error_prefix, it.message ?: ""),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.export_all_notes))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
