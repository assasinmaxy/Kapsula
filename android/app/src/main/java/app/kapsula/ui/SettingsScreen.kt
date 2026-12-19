package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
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
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var syncMode by remember { mutableStateOf(crypto.syncMode) }
    var syncEnabled by remember { mutableStateOf(crypto.syncEnabled) }
    var serverUrl by remember { mutableStateOf(crypto.serverUrl) }
    var serverToken by remember { mutableStateOf(crypto.serverToken) }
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
        SecureSession.endHandoff()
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
            StreamingSafWriter.writeBytes(context, uri, content.toByteArray(Charsets.UTF_8))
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
        SecureSession.endHandoff()
        val bytes = pendingDbBytes
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            StreamingSafWriter.writeBytes(context, uri, bytes)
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Text(
                        stringResource(R.string.settings),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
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
                .padding(horizontal = KapsulaDimens.space3)
        ) {
            Spacer(Modifier.height(KapsulaDimens.space2))

            SettingsSection(stringResource(R.string.sync_section_title)) {
                Text(
                    stringResource(R.string.sync_section_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = KapsulaDimens.space1, vertical = KapsulaDimens.space1)
                )
                SyncModeSelector(
                    selectedMode = syncMode,
                    onModeSelected = { newMode ->
                        syncMode = newMode
                        crypto.syncMode = newMode
                        connectionStatus = null
                        if (crypto.isSyncConfigured()) {
                            SyncWorker.schedulePeriodic(context)
                            repo.scheduleSync()
                        }
                    }
                )
                Spacer(Modifier.height(KapsulaDimens.space2))

                if (syncMode == CryptoManager.SYNC_MODE_SELF) {
                    KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    stringResource(R.string.auto_sync),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Switch(
                                    checked = syncEnabled,
                                    onCheckedChange = { syncEnabled = it }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text(stringResource(R.string.server_url_label)) },
                        placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedTextField(
                        value = serverToken,
                        onValueChange = { serverToken = it },
                        label = { Text(stringResource(R.string.server_token_label)) },
                        placeholder = { Text(stringResource(R.string.server_token_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                    ) {
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.weight(1f).height(KapsulaDimens.touchTarget),
                            onClick = {
                                scope.launch {
                                    connectionStatus = context.getString(R.string.testing_connection)
                                    repo.testConnection(serverUrl, serverToken)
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
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.weight(1f).height(KapsulaDimens.touchTarget),
                            onClick = {
                                val policyError = repo.serverUrlPolicyError(serverUrl)
                                if (policyError != null) {
                                    connectionStatus = context.getString(R.string.error_prefix, policyError)
                                    return@Button
                                }
                                crypto.syncMode = CryptoManager.SYNC_MODE_SELF
                                crypto.syncEnabled = syncEnabled
                                crypto.serverUrl = serverUrl
                                crypto.serverToken = serverToken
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
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy && serverUrl.isNotBlank(),
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                        onClick = {
                            val policyError = repo.serverUrlPolicyError(serverUrl)
                            if (policyError != null) {
                                connectionStatus = context.getString(R.string.error_prefix, policyError)
                                return@OutlinedButton
                            }
                            busy = true
                            crypto.syncMode = CryptoManager.SYNC_MODE_SELF
                            crypto.syncEnabled = true
                            syncEnabled = true
                            crypto.serverUrl = serverUrl
                            crypto.serverToken = serverToken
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
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy && serverUrl.isNotBlank(),
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                        onClick = {
                            busy = true
                            connectionStatus = context.getString(R.string.downloading_db)
                            scope.launch {
                                repo.downloadEncryptedDbFromServer(serverUrl, serverToken)
                                    .onSuccess { bytes ->
                                        pendingDbBytes = bytes
                                        connectionStatus = null
                                        SecureSession.beginHandoff()
                                        runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                                            .onFailure {
                                                SecureSession.endHandoff()
                                                pendingDbBytes = null
                                                saveDbFallback(bytes, "kapsula-vault.enc")
                                            }
                                    }
                                    .onFailure { err ->
                                        connectionStatus = context.getString(R.string.error_prefix, err.message ?: "")
                                    }
                                busy = false
                            }
                        }
                    ) {
                        Text(stringResource(R.string.download_encrypted_db_server))
                    }
                } else if (syncMode == CryptoManager.SYNC_MODE_CLOUD) {
                    CloudSyncPanel(
                        crypto = crypto,
                        repo = repo,
                        busy = busy,
                        onBusyChange = { busy = it },
                        onStatusMessage = { connectionStatus = it }
                    )
                }

                if (connectionStatus != null) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    StatusBanner(text = connectionStatus!!)
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                    onClick = {
                        busy = true
                        connectionStatus = context.getString(R.string.exporting_db)
                        scope.launch {
                            runCatching { repo.buildOpenSslEncryptedSnapshot() }
                                .onSuccess { bytes ->
                                    pendingDbBytes = bytes
                                    connectionStatus = null
                                    SecureSession.beginHandoff()
                                    runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                                        .onFailure {
                                            SecureSession.endHandoff()
                                            pendingDbBytes = null
                                            saveDbFallback(bytes, "kapsula-vault.enc")
                                        }
                                }
                                .onFailure { err ->
                                    connectionStatus = context.getString(R.string.error_prefix, err.message ?: "")
                                }
                            busy = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.export_encrypted_db_local))
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                    onClick = {
                        SecureSession.beginHandoff()
                        launchEncryptedDbImport()
                    }
                ) {
                    Text(stringResource(R.string.import_encrypted_db_local))
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                Text(
                    stringResource(R.string.openssl_decrypt_hint),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = KapsulaDimens.space1)
                )
            }

            SettingsSection(stringResource(R.string.vault_password_section)) {
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                        Text(
                            if (hasVaultPassword) stringResource(R.string.vault_password_status_set)
                            else stringResource(R.string.vault_password_status_unset),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = newVaultPassword,
                            onValueChange = { newVaultPassword = it; passwordError = null },
                            label = { Text(stringResource(R.string.new_vault_password_label)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = repeatVaultPassword,
                            onValueChange = { repeatVaultPassword = it; passwordError = null },
                            label = { Text(stringResource(R.string.repeat_new_vault_password_label)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (passwordError != null) {
                            Spacer(Modifier.height(KapsulaDimens.space2))
                            Text(
                                passwordError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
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
                            }
                        ) {
                            Text(stringResource(R.string.save_vault_password))
                        }
                    }
                }
            }

            SettingsSection(stringResource(R.string.security_backups_section)) {
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                stringResource(R.string.fingerprint_unlock_setting),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Switch(
                                checked = biometricEnabled,
                                onCheckedChange = {
                                    biometricEnabled = it
                                    crypto.biometricEnabled = it
                                }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = backupLimit,
                            onValueChange = { value ->
                                backupLimit = value.filter { it.isDigit() }
                                backupLimit.toIntOrNull()?.let { crypto.backupLimit = it }
                            },
                            label = { Text(stringResource(R.string.backup_limit_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                    }
                }
            }

            SettingsSection(stringResource(R.string.encryption_key_section)) {
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                        Text(
                            if (hasVaultPassword) stringResource(R.string.key_protected_badge)
                            else stringResource(R.string.key_plain_badge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            onClick = { showExportedKey = !showExportedKey },
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget)
                        ) {
                            Text(
                                if (showExportedKey) stringResource(R.string.hide_key)
                                else stringResource(R.string.show_key)
                            )
                        }
                        if (showExportedKey) {
                            Spacer(Modifier.height(KapsulaDimens.space2))
                            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    displayedKey,
                                    modifier = Modifier.padding(KapsulaDimens.space3),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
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
                                    SecureSession.beginHandoff()
                                    runCatching { saveKeyLauncher.launch(fileName) }
                                        .onFailure {
                                            SecureSession.endHandoff()
                                            saveKeyFallback(content, fileName)
                                        }
                                }
                            }
                        ) {
                            Text(stringResource(R.string.export_key_to_file))
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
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
                                    SecureSession.beginHandoff()
                                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:")
                                        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.key_backup_email_subject))
                                        putExtra(Intent.EXTRA_TEXT, emailBody)
                                    }
                                    runCatching { context.startActivity(intent) }
                                        .onFailure {
                                            SecureSession.endHandoff()
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.email_client_not_found),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                }
                            }
                        ) {
                            Text(stringResource(R.string.send_key_email))
                        }
                    }
                }
            }

            SettingsSection(stringResource(R.string.export_all_section)) {
                OutlinedButton(
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                    onClick = {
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
                ) {
                    Text(stringResource(R.string.export_all_notes))
                }
            }

            Spacer(Modifier.height(KapsulaDimens.space4))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Spacer(Modifier.height(KapsulaDimens.space3))
    SectionLabel(title)
    content()
    Spacer(Modifier.height(KapsulaDimens.space1))
}
