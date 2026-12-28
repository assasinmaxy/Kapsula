package app.kapsula.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.ServerUrlPolicy
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    crypto: CryptoManager,
    repo: VaultRepository,
    importExport: ImportExportManager,
    onBack: () -> Unit,
    biometricHardwareAvailable: Boolean? = null,
    onRequestBiometricConfirmation: ((onSuccess: () -> Unit) -> Unit)? = null,
    openAboutOnStart: Boolean = false
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var section by remember { mutableStateOf<SettingsSection?>(null) }
    var keysAndAccessReturnSection by remember { mutableStateOf<SettingsSection?>(null) }
    var keysAndAccessFocusTarget by remember { mutableStateOf<KeysAccessFocusTarget?>(null) }
    var showAbout by remember { mutableStateOf(openAboutOnStart) }

    var selfHostedSyncEnabled by remember { mutableStateOf(crypto.selfHostedSyncEnabled) }
    var cloudSyncEnabled by remember { mutableStateOf(crypto.cloudSyncEnabled) }
    var syncEnabled by remember { mutableStateOf(crypto.syncEnabled) }
    val initialServerAddress = remember { ServerUrlPolicy.parseSelfHostedServerUrl(crypto.serverUrl) }
    var serverHost by remember { mutableStateOf(initialServerAddress.host) }
    var serverPort by remember { mutableStateOf(initialServerAddress.port) }
    var serverToken by remember { mutableStateOf(crypto.serverToken) }
    var biometricEnabled by remember { mutableStateOf(crypto.biometricEnabled) }
    var biometryOnly by remember { mutableStateOf(crypto.biometryOnly) }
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
                crypto.getStableExportedKey() ?: ""
            }
        } else {
            displayedKey = ""
        }
    }

    val navigateBack: () -> Unit = {
        when {
            showAbout -> {
                if (openAboutOnStart) {
                    onBack()
                } else {
                    showAbout = false
                }
            }
            section == SettingsSection.KEYS_AND_ACCESS -> {
                section = keysAndAccessReturnSection ?: SettingsSection.SECURITY
                keysAndAccessReturnSection = null
                keysAndAccessFocusTarget = null
            }
            section == SettingsSection.SYNC_CLOUD || section == SettingsSection.SYNC_SELF_HOSTED -> {
                connectionStatus = null
                section = SettingsSection.SYNC
            }
            section != null -> {
                showExportedKey = false
                section = null
            }
            else -> onBack()
        }
    }

    BackHandler(onBack = navigateBack)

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

    val topBarTitle = when {
        showAbout -> stringResource(R.string.settings_about)
        section == null -> stringResource(R.string.settings)
        section == SettingsSection.SYNC -> stringResource(R.string.settings_section_sync)
        section == SettingsSection.SYNC_CLOUD -> stringResource(R.string.sync_toggle_cloud)
        section == SettingsSection.SYNC_SELF_HOSTED -> stringResource(R.string.sync_toggle_self)
        section == SettingsSection.SECURITY -> stringResource(R.string.settings_section_security)
        section == SettingsSection.KEYS_AND_ACCESS -> stringResource(R.string.keys_access_title)
        section == SettingsSection.BACKUPS -> stringResource(R.string.settings_section_backups)
        section == SettingsSection.APPEARANCE -> stringResource(R.string.settings_section_appearance)
        else -> stringResource(R.string.settings)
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
                        topBarTitle,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                showAbout -> AboutSettingsSection()
                section == null -> SettingsMenu(
                    onSelectSection = { section = it }
                )
                section == SettingsSection.SYNC -> SyncSettingsSection(
                    crypto = crypto,
                    repo = repo,
                    scope = scope,
                    selfHostedSyncEnabled = selfHostedSyncEnabled,
                    onSelfHostedSyncEnabledChange = { selfHostedSyncEnabled = it },
                    cloudSyncEnabled = cloudSyncEnabled,
                    onCloudSyncEnabledChange = { cloudSyncEnabled = it },
                    syncEnabled = syncEnabled,
                    onSyncEnabledChange = { syncEnabled = it },
                    serverHost = serverHost,
                    onServerHostChange = { serverHost = it },
                    serverPort = serverPort,
                    onServerPortChange = { serverPort = it },
                    serverToken = serverToken,
                    onServerTokenChange = { serverToken = it },
                    connectionStatus = connectionStatus,
                    onConnectionStatusChange = { connectionStatus = it },
                    busy = busy,
                    onBusyChange = { busy = it },
                    onLaunchSaveEncryptedDb = { bytes ->
                        pendingDbBytes = bytes
                        SecureSession.beginHandoff()
                        runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                            .onFailure {
                                SecureSession.endHandoff()
                                pendingDbBytes = null
                                saveDbFallback(bytes, "kapsula-vault.enc")
                            }
                    },
                    onLaunchImportEncryptedDb = { launchEncryptedDbImport() },
                    onOpenCloudSettings = {
                        connectionStatus = null
                        section = SettingsSection.SYNC_CLOUD
                    },
                    onOpenSelfHostedSettings = {
                        connectionStatus = null
                        section = SettingsSection.SYNC_SELF_HOSTED
                    }
                )
                section == SettingsSection.SYNC_CLOUD -> CloudSyncSettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    cloudSyncEnabled = cloudSyncEnabled,
                    onCloudSyncEnabledChange = { cloudSyncEnabled = it },
                    connectionStatus = connectionStatus,
                    onConnectionStatusChange = { connectionStatus = it },
                    busy = busy,
                    onBusyChange = { busy = it },
                    onOpenKeysAndAccess = {
                        keysAndAccessReturnSection = SettingsSection.SYNC_CLOUD
                        keysAndAccessFocusTarget = KeysAccessFocusTarget.CLOUD
                        section = SettingsSection.KEYS_AND_ACCESS
                    }
                )
                section == SettingsSection.SYNC_SELF_HOSTED -> SelfHostedSyncSettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    scope = scope,
                    selfHostedSyncEnabled = selfHostedSyncEnabled,
                    onSelfHostedSyncEnabledChange = { selfHostedSyncEnabled = it },
                    syncEnabled = syncEnabled,
                    onSyncEnabledChange = { syncEnabled = it },
                    serverHost = serverHost,
                    onServerHostChange = { serverHost = it },
                    serverPort = serverPort,
                    onServerPortChange = { serverPort = it },
                    serverToken = serverToken,
                    onServerTokenChange = { serverToken = it },
                    connectionStatus = connectionStatus,
                    onConnectionStatusChange = { connectionStatus = it },
                    busy = busy,
                    onBusyChange = { busy = it },
                    onLaunchSaveEncryptedDb = { bytes ->
                        pendingDbBytes = bytes
                        SecureSession.beginHandoff()
                        runCatching { saveEncryptedDbLauncher.launch("kapsula-vault.enc") }
                            .onFailure {
                                SecureSession.endHandoff()
                                pendingDbBytes = null
                                saveDbFallback(bytes, "kapsula-vault.enc")
                            }
                    },
                    onOpenKeysAndAccess = {
                        keysAndAccessReturnSection = SettingsSection.SYNC_SELF_HOSTED
                        keysAndAccessFocusTarget = KeysAccessFocusTarget.SERVER
                        section = SettingsSection.KEYS_AND_ACCESS
                    }
                )
                section == SettingsSection.SECURITY -> SecuritySettingsSection(
                    crypto = crypto,
                    repo = repo,
                    scope = scope,
                    busy = busy,
                    onBusyChange = { busy = it },
                    hasVaultPassword = hasVaultPassword,
                    newVaultPassword = newVaultPassword,
                    onNewVaultPasswordChange = { newVaultPassword = it },
                    repeatVaultPassword = repeatVaultPassword,
                    onRepeatVaultPasswordChange = { repeatVaultPassword = it },
                    passwordError = passwordError,
                    onPasswordErrorChange = { passwordError = it },
                    onVaultPasswordSaved = {
                        hasVaultPassword = crypto.hasVaultPassword()
                        passwordVersion += 1
                        newVaultPassword = ""
                        repeatVaultPassword = ""
                        passwordError = null
                    },
                    biometricEnabled = biometricEnabled,
                    onBiometricEnabledChange = { enabled ->
                        biometricEnabled = enabled
                        if (!enabled && biometryOnly) {
                            biometryOnly = false
                            crypto.biometryOnly = false
                        }
                    },
                    biometryOnly = biometryOnly,
                    onBiometryOnlyChange = { enabled ->
                        biometryOnly = enabled
                        if (enabled && !biometricEnabled) {
                            biometricEnabled = true
                            crypto.biometricEnabled = true
                        }
                    },
                    biometricHardwareAvailable = biometricHardwareAvailable,
                    onRequestBiometricConfirmation = onRequestBiometricConfirmation,
                    showExportedKey = showExportedKey,
                    onToggleShowExportedKey = { showExportedKey = !showExportedKey },
                    displayedKey = displayedKey,
                    onLaunchSaveKey = { content, fileName ->
                        pendingKeyFileContent = content
                        SecureSession.beginHandoff()
                        runCatching { saveKeyLauncher.launch(fileName) }
                            .onFailure {
                                SecureSession.endHandoff()
                                saveKeyFallback(content, fileName)
                            }
                    },
                    onOpenKeysAndAccess = {
                        keysAndAccessReturnSection = SettingsSection.SECURITY
                        keysAndAccessFocusTarget = null
                        section = SettingsSection.KEYS_AND_ACCESS
                    }
                )
                section == SettingsSection.KEYS_AND_ACCESS -> KeysAndAccessSection(
                    focusTarget = keysAndAccessFocusTarget
                )
                section == SettingsSection.BACKUPS -> BackupsSettingsSection(
                    crypto = crypto,
                    backupLimit = backupLimit,
                    onBackupLimitChange = { backupLimit = it }
                )
                section == SettingsSection.APPEARANCE -> AppearanceSettingsSection(
                    onLanguageChange = {
                        runCatching {
                            (context as? android.app.Activity)?.recreate()
                        }
                    }
                )
            }
        }
    }
}
