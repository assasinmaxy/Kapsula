package app.kapsula.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.AppPreferences
import app.kapsula.data.ServerUrlPolicy
import app.kapsula.data.repo.VaultRepository
import app.kapsula.security.SecureSession
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.Base64

const val KAPSULA_GITHUB_URL = "https://github.com/assasinmaxy/Kapsula"
const val KAPSULA_RELEASES_URL = "https://github.com/assasinmaxy/Kapsula/releases"
const val KAPSULA_SERVER_GITHUB_URL = "https://github.com/assasinmaxy/Kapsula-server"
const val KAPSULA_PRIVACY_POLICY_URL = "https://kapsula-notes.ru/privacy"
const val KAPSULA_TERMS_URL = "https://kapsula-notes.ru/terms"
const val KAPSULA_LEGAL_VERSION = "2026-12-28"

internal const val BIOMETRY_ONLY_SWITCH_TAG = "biometry_only_switch"
internal const val BACKUPS_PREVIEW_CHECKBOX_SWITCH_TAG = "backups_preview_checkbox_switch"
internal const val BACKUPS_LIMIT_CARD_TAG = "backups_limit_card"
internal const val BACKUPS_CHECKLIST_CARD_TAG = "backups_checklist_card"
internal const val SYNC_NOW_BUTTON_TAG = "sync_now_button"
internal const val SYNC_STATUS_BANNER_TAG = "sync_status_banner"
internal const val SERVER_HOST_FIELD_TAG = "server_host_field"
internal const val SERVER_PORT_FIELD_TAG = "server_port_field"
internal const val SERVER_TOKEN_FIELD_TAG = "server_token_field"
internal const val GENERATE_SERVER_TOKEN_BUTTON_TAG = "generate_server_token_button"
internal const val COPY_SERVER_TOKEN_BUTTON_TAG = "copy_server_token_button"
internal const val SERVER_SETUP_GUIDE_HEADER_TAG = "server_setup_guide_header"
internal const val SERVER_TECH_SPOILER_HEADER_TAG = "server_tech_spoiler_header"
internal const val SERVER_TECH_SPOILER_CONTENT_TAG = "server_tech_spoiler_content"
internal const val CLOUD_TECH_SPOILER_HEADER_TAG = "cloud_tech_spoiler_header"
internal const val CLOUD_TECH_SPOILER_CONTENT_TAG = "cloud_tech_spoiler_content"
internal const val SYNC_SELF_TOGGLE_TAG = "sync_self_toggle"
internal const val SYNC_CLOUD_TOGGLE_TAG = "sync_cloud_toggle"
internal const val SYNC_CLOUD_ROW_TAG = "sync_cloud_row"
internal const val SYNC_SELF_ROW_TAG = "sync_self_row"

@Composable
internal fun SyncSourceToggle(
    title: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    KapsulaCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}

@Composable
private fun SyncSourceNavigationRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    rowTestTag: String,
    toggleTestTag: String,
    onClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    KapsulaCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTestTag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(toggleTestTag)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
internal const val SERVER_SETUP_GUIDE_CONTENT_TAG = "server_setup_guide_content"
internal const val DECRYPT_GUIDE_HEADER_TAG = "decrypt_guide_header"
internal const val DECRYPT_GUIDE_CONTENT_TAG = "decrypt_guide_content"
internal const val DECRYPT_COMMAND_BOX_TAG = "decrypt_command_box"
internal const val DECRYPT_COMMAND_TEXT_TAG = "decrypt_command_text"
internal const val COPY_DECRYPT_COMMAND_BUTTON_TAG = "copy_decrypt_command_button"

internal object SecuritySettingsTestTags {
    const val CHANGE_PIN_CURRENT_FIELD = "change_pin_current_field"
    const val CHANGE_PIN_NEW_FIELD = "change_pin_new_field"
    const val CHANGE_PIN_REPEAT_FIELD = "change_pin_repeat_field"
    const val CHANGE_PIN_LENGTH_WARNING = "change_pin_length_warning"
    const val CHANGE_PIN_BUTTON = "change_pin_button"
    const val CHANGE_PIN_ERROR = "change_pin_error"
    const val CHANGE_PIN_SUCCESS = "change_pin_success"
}

internal enum class ChangePinValidation {
    VALID,
    LOCKED_OUT,
    CURRENT_REQUIRED,
    NEW_REQUIRED,
    NEW_TOO_SHORT,
    MISMATCH
}

internal fun validateChangePinInput(
    currentPin: String,
    newPin: String,
    repeatPin: String,
    lockoutRemainingSeconds: Long = 0L
): ChangePinValidation = when {
    lockoutRemainingSeconds > 0L -> ChangePinValidation.LOCKED_OUT
    currentPin.isBlank() -> ChangePinValidation.CURRENT_REQUIRED
    newPin.isBlank() -> ChangePinValidation.NEW_REQUIRED
    newPin.length < 4 -> ChangePinValidation.NEW_TOO_SHORT
    newPin != repeatPin -> ChangePinValidation.MISMATCH
    else -> ChangePinValidation.VALID
}

internal fun generateSecureServerToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

enum class SettingsSection {
    SYNC,
    SYNC_CLOUD,
    SYNC_SELF_HOSTED,
    SECURITY,
    KEYS_AND_ACCESS,
    BACKUPS,
    APPEARANCE
}

@Composable
internal fun SettingsMenu(
    onSelectSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        KapsulaCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                SettingsRow(
                    icon = Icons.Default.Sync,
                    title = stringResource(R.string.settings_section_sync),
                    description = stringResource(R.string.settings_section_sync_desc),
                    onClick = { onSelectSection(SettingsSection.SYNC) },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.Default.Lock,
                    title = stringResource(R.string.settings_section_security),
                    description = stringResource(R.string.settings_section_security_desc),
                    onClick = { onSelectSection(SettingsSection.SECURITY) },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.Default.Save,
                    title = stringResource(R.string.settings_section_backups),
                    description = stringResource(R.string.settings_section_backups_desc),
                    onClick = { onSelectSection(SettingsSection.BACKUPS) },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_section_appearance),
                    description = stringResource(R.string.settings_section_appearance_desc),
                    onClick = { onSelectSection(SettingsSection.APPEARANCE) },
                    trailing = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun SyncSettingsSection(
    crypto: CryptoManager,
    repo: VaultRepository,
    scope: CoroutineScope,
    selfHostedSyncEnabled: Boolean,
    onSelfHostedSyncEnabledChange: (Boolean) -> Unit,
    cloudSyncEnabled: Boolean,
    onCloudSyncEnabledChange: (Boolean) -> Unit,
    syncEnabled: Boolean,
    onSyncEnabledChange: (Boolean) -> Unit,
    serverHost: String,
    onServerHostChange: (String) -> Unit,
    serverPort: String,
    onServerPortChange: (String) -> Unit,
    serverToken: String,
    onServerTokenChange: (String) -> Unit,
    connectionStatus: String?,
    onConnectionStatusChange: (String?) -> Unit,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onLaunchSaveEncryptedDb: (ByteArray) -> Unit,
    onLaunchImportEncryptedDb: () -> Unit,
    modifier: Modifier = Modifier,
    isIgnoringBatteryOptimizationsOverride: Boolean? = null,
    onOpenBatteryOptimizationSettings: (() -> Unit)? = null,
    onOpenCloudSettings: (() -> Unit)? = null,
    onOpenSelfHostedSettings: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val syncStatus by repo.syncStatus.collectAsState()
    val unsyncedCount by repo.observeUnsyncedCount().collectAsState(initial = 0)
    var ignoringBatteryOpt by remember(context, isIgnoringBatteryOptimizationsOverride) {
        mutableStateOf(isIgnoringBatteryOptimizationsOverride ?: isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context, isIgnoringBatteryOptimizationsOverride) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && isIgnoringBatteryOptimizationsOverride == null) {
                ignoringBatteryOpt = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val cloudSubtitle = if (cloudSyncEnabled) {
        crypto.cloudEmail.takeIf { it.isNotBlank() }
    } else {
        stringResource(R.string.sync_mode_off)
    }
    val resolvedServerUrl = ServerUrlPolicy.buildSelfHostedServerUrl(serverHost, serverPort)
    val selfHostedSubtitle = if (selfHostedSyncEnabled) {
        resolvedServerUrl.takeIf { it.isNotBlank() }
    } else {
        stringResource(R.string.sync_mode_off)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        SettingsSectionBlock(stringResource(R.string.sync_section_title)) {
            OutlinedButton(
                enabled = !busy && crypto.isSyncConfigured(),
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = KapsulaDimens.touchTarget)
                    .testTag(SYNC_NOW_BUTTON_TAG),
                onClick = {
                    onBusyChange(true)
                    onConnectionStatusChange(null)
                    scope.launch {
                        repo.syncNow()
                            .onSuccess {
                                onConnectionStatusChange(context.getString(R.string.sync_completed))
                            }
                            .onFailure {
                                onConnectionStatusChange(context.getString(R.string.error_prefix, it.message ?: ""))
                            }
                        onBusyChange(false)
                    }
                }
            ) {
                ButtonLabel(stringResource(R.string.sync_now_button))
            }
            if (connectionStatus != null) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                StatusBanner(
                    text = connectionStatus,
                    modifier = Modifier.testTag(SYNC_STATUS_BANNER_TAG)
                )
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            SyncStatusSummary(
                syncStatus = syncStatus,
                unsyncedCount = unsyncedCount,
                modifier = Modifier.padding(horizontal = KapsulaDimens.space1)
            )
            Spacer(Modifier.height(KapsulaDimens.space2))
            Text(
                stringResource(R.string.sync_section_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = KapsulaDimens.space1, vertical = KapsulaDimens.space1)
            )
            SyncSourceNavigationRow(
                title = stringResource(R.string.sync_toggle_cloud),
                subtitle = cloudSubtitle,
                checked = cloudSyncEnabled,
                rowTestTag = SYNC_CLOUD_ROW_TAG,
                toggleTestTag = SYNC_CLOUD_TOGGLE_TAG,
                onClick = { onOpenCloudSettings?.invoke() },
                onCheckedChange = { enabled ->
                    crypto.cloudSyncEnabled = enabled
                    onCloudSyncEnabledChange(enabled)
                    if (!enabled) {
                        repo.clearCloudSyncStatus()
                    }
                    onConnectionStatusChange(null)
                    if (crypto.isSyncConfigured()) {
                        SyncWorker.schedulePeriodic(context)
                        repo.scheduleSync()
                    }
                }
            )
            Spacer(Modifier.height(KapsulaDimens.space2))
            SyncSourceNavigationRow(
                title = stringResource(R.string.sync_toggle_self),
                subtitle = selfHostedSubtitle,
                checked = selfHostedSyncEnabled,
                rowTestTag = SYNC_SELF_ROW_TAG,
                toggleTestTag = SYNC_SELF_TOGGLE_TAG,
                onClick = { onOpenSelfHostedSettings?.invoke() },
                onCheckedChange = { enabled ->
                    crypto.selfHostedSyncEnabled = enabled
                    onSelfHostedSyncEnabledChange(enabled)
                    if (!enabled) {
                        repo.clearSelfHostedSyncStatus()
                    }
                    onConnectionStatusChange(null)
                    if (crypto.isSyncConfigured()) {
                        SyncWorker.schedulePeriodic(context)
                        repo.scheduleSync()
                    }
                }
            )
            if (crypto.isSyncConfigured() && !ignoringBatteryOpt) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                BatteryOptimizationCard(
                    onOpenSettings = {
                        onOpenBatteryOptimizationSettings?.invoke() ?: openBatteryOptimizationSettings(context)
                    }
                )
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                onClick = {
                    onBusyChange(true)
                    onConnectionStatusChange(context.getString(R.string.exporting_db))
                    scope.launch {
                        runCatching { repo.buildOpenSslEncryptedSnapshot() }
                            .onSuccess { bytes ->
                                onConnectionStatusChange(null)
                                onLaunchSaveEncryptedDb(bytes)
                            }
                            .onFailure { err ->
                                onConnectionStatusChange(context.getString(R.string.error_prefix, err.message ?: ""))
                            }
                        onBusyChange(false)
                    }
                }
            ) {
                ButtonLabel(stringResource(R.string.export_encrypted_db_local))
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                onClick = {
                    SecureSession.beginHandoff()
                    onLaunchImportEncryptedDb()
                }
            ) {
                ButtonLabel(stringResource(R.string.import_encrypted_db_local))
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            DecryptWithoutAppNote()
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun CloudSyncSettingsScreen(
    crypto: CryptoManager,
    repo: VaultRepository,
    cloudSyncEnabled: Boolean,
    onCloudSyncEnabledChange: (Boolean) -> Unit,
    connectionStatus: String?,
    onConnectionStatusChange: (String?) -> Unit,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onOpenKeysAndAccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        SyncSourceToggle(
            title = stringResource(R.string.sync_toggle_cloud),
            checked = cloudSyncEnabled,
            testTag = SYNC_CLOUD_TOGGLE_TAG,
            onCheckedChange = { enabled ->
                crypto.cloudSyncEnabled = enabled
                onCloudSyncEnabledChange(enabled)
                if (!enabled) {
                    repo.clearCloudSyncStatus()
                }
                onConnectionStatusChange(null)
                if (crypto.isSyncConfigured()) {
                    SyncWorker.schedulePeriodic(context)
                    repo.scheduleSync()
                }
            }
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        KeysAccessHintRow(
            text = stringResource(R.string.keys_access_cloud_hint),
            testTag = KeysAndAccessTestTags.CLOUD_HINT_LINK,
            onClick = onOpenKeysAndAccess
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        val isCloudSignedIn = crypto.cloudDeviceToken.isNotBlank()
        CloudSyncPanel(
            crypto = crypto,
            repo = repo,
            busy = busy,
            onBusyChange = onBusyChange,
            onStatusMessage = onConnectionStatusChange,
            embedded = false,
            connectionStatus = if (isCloudSignedIn) connectionStatus else null
        )
        if (!isCloudSignedIn && connectionStatus != null) {
            Spacer(Modifier.height(KapsulaDimens.space2))
            StatusBanner(
                text = connectionStatus,
                modifier = Modifier.testTag(SYNC_STATUS_BANNER_TAG)
            )
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun SelfHostedSyncSettingsScreen(
    crypto: CryptoManager,
    repo: VaultRepository,
    scope: CoroutineScope,
    selfHostedSyncEnabled: Boolean,
    onSelfHostedSyncEnabledChange: (Boolean) -> Unit,
    syncEnabled: Boolean,
    onSyncEnabledChange: (Boolean) -> Unit,
    serverHost: String,
    onServerHostChange: (String) -> Unit,
    serverPort: String,
    onServerPortChange: (String) -> Unit,
    serverToken: String,
    onServerTokenChange: (String) -> Unit,
    connectionStatus: String?,
    onConnectionStatusChange: (String?) -> Unit,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onLaunchSaveEncryptedDb: (ByteArray) -> Unit,
    onOpenKeysAndAccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val syncStatus by repo.selfHostedSyncStatus.collectAsState()
    val unsyncedCount by repo.observeUnsyncedCount().collectAsState(initial = 0)
    val resolvedServerUrl = ServerUrlPolicy.buildSelfHostedServerUrl(serverHost, serverPort)
    val portValid = ServerUrlPolicy.isValidSelfHostedPort(serverPort)
    fun resolveAndNormalizeServerUrl(): String? {
        if (!ServerUrlPolicy.isValidSelfHostedPort(serverPort)) {
            onConnectionStatusChange(
                context.getString(
                    R.string.error_prefix,
                    context.getString(R.string.err_invalid_server_port)
                )
            )
            return null
        }
        val built = ServerUrlPolicy.buildSelfHostedServerUrl(serverHost, serverPort)
        if (built.isEmpty()) {
            onConnectionStatusChange(
                context.getString(
                    R.string.error_prefix,
                    context.getString(R.string.err_enter_server_url)
                )
            )
            return null
        }
        val normalizedFields = ServerUrlPolicy.parseSelfHostedServerUrl(built)
        if (normalizedFields.host != serverHost) {
            onServerHostChange(normalizedFields.host)
        }
        if (normalizedFields.port != serverPort) {
            onServerPortChange(normalizedFields.port)
        }
        return built
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        SyncSourceToggle(
            title = stringResource(R.string.sync_toggle_self),
            checked = selfHostedSyncEnabled,
            testTag = SYNC_SELF_TOGGLE_TAG,
            onCheckedChange = { enabled ->
                crypto.selfHostedSyncEnabled = enabled
                onSelfHostedSyncEnabledChange(enabled)
                if (!enabled) {
                    repo.clearSelfHostedSyncStatus()
                }
                onConnectionStatusChange(null)
                if (crypto.isSyncConfigured()) {
                    SyncWorker.schedulePeriodic(context)
                    repo.scheduleSync()
                }
            }
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        KeysAccessHintRow(
            text = stringResource(R.string.keys_access_server_hint),
            testTag = KeysAndAccessTestTags.SERVER_HINT_LINK,
            onClick = onOpenKeysAndAccess
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        OutlinedButton(
            enabled = !busy && resolvedServerUrl.isNotBlank(),
            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
            contentPadding = KapsulaButtonContentPadding,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KapsulaDimens.touchTarget)
                .testTag(SYNC_NOW_BUTTON_TAG),
            onClick = {
                val builtUrl = resolveAndNormalizeServerUrl() ?: return@OutlinedButton
                val policyError = repo.serverUrlPolicyError(builtUrl)
                if (policyError != null) {
                    onConnectionStatusChange(context.getString(R.string.error_prefix, policyError))
                    return@OutlinedButton
                }
                onBusyChange(true)
                crypto.selfHostedSyncEnabled = true
                onSelfHostedSyncEnabledChange(true)
                crypto.syncEnabled = true
                onSyncEnabledChange(true)
                crypto.serverUrl = builtUrl
                crypto.serverToken = serverToken
                scope.launch {
                    repo.syncSelfHostedNow()
                        .onSuccess {
                            onConnectionStatusChange(context.getString(R.string.sync_completed))
                        }
                        .onFailure {
                            onConnectionStatusChange(context.getString(R.string.error_prefix, it.message ?: ""))
                        }
                    onBusyChange(false)
                }
            }
        ) {
            ButtonLabel(stringResource(R.string.sync_now_button))
        }
        if (connectionStatus != null) {
            Spacer(Modifier.height(KapsulaDimens.space2))
            StatusBanner(
                text = connectionStatus,
                modifier = Modifier.testTag(SYNC_STATUS_BANNER_TAG)
            )
        }
        Spacer(Modifier.height(KapsulaDimens.space2))
        SyncStatusSummary(
            syncStatus = syncStatus,
            unsyncedCount = unsyncedCount,
            modifier = Modifier.padding(horizontal = KapsulaDimens.space1)
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        KapsulaCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(KapsulaDimens.space3)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    OutlinedTextField(
                        value = serverHost,
                        onValueChange = onServerHostChange,
                        label = { Text(stringResource(R.string.server_host_label)) },
                        placeholder = { Text(stringResource(R.string.server_host_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(SERVER_HOST_FIELD_TAG)
                    )
                    OutlinedTextField(
                        value = serverPort,
                        onValueChange = { value ->
                            onServerPortChange(value.filter { it.isDigit() }.take(5))
                        },
                        label = { Text(stringResource(R.string.server_port_label)) },
                        placeholder = { Text(ServerUrlPolicy.DEFAULT_SELF_HOSTED_PORT.toString()) },
                        isError = !portValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier
                            .width(108.dp)
                            .testTag(SERVER_PORT_FIELD_TAG)
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedTextField(
                    value = serverToken,
                    onValueChange = onServerTokenChange,
                    label = { Text(stringResource(R.string.server_token_label)) },
                    placeholder = { Text(stringResource(R.string.server_token_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier.fillMaxWidth().testTag(SERVER_TOKEN_FIELD_TAG)
                )
                Spacer(Modifier.height(KapsulaDimens.space1))
                val compactButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val sideBySideTokens = maxWidth >= 290.dp && fontScale <= 1.1f
                    val generateBtn: @Composable (Modifier) -> Unit = { btnMod ->
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = if (sideBySideTokens) compactButtonPadding else KapsulaButtonContentPadding,
                            modifier = btnMod
                                .heightIn(min = KapsulaDimens.touchTarget)
                                .testTag(GENERATE_SERVER_TOKEN_BUTTON_TAG),
                            onClick = { onServerTokenChange(generateSecureServerToken()) }
                        ) {
                            ButtonLabel(stringResource(R.string.server_token_generate))
                        }
                    }
                    val copyBtn: @Composable (Modifier) -> Unit = { btnMod ->
                        OutlinedButton(
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = if (sideBySideTokens) compactButtonPadding else KapsulaButtonContentPadding,
                            modifier = btnMod
                                .heightIn(min = KapsulaDimens.touchTarget)
                                .testTag(COPY_SERVER_TOKEN_BUTTON_TAG),
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(sensitiveClipData("Kapsula server token", serverToken))
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.server_token_copied),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            ButtonLabel(stringResource(R.string.server_token_copy))
                        }
                    }
                    if (sideBySideTokens) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            generateBtn(Modifier.weight(1f))
                            if (serverToken.isNotEmpty()) {
                                copyBtn(Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            generateBtn(Modifier.fillMaxWidth())
                            if (serverToken.isNotEmpty()) {
                                copyBtn(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val sideBySideActions = maxWidth >= 270.dp && fontScale <= 1.2f
                    val testBtn: @Composable (Modifier) -> Unit = { btnMod ->
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = if (sideBySideActions) compactButtonPadding else KapsulaButtonContentPadding,
                            modifier = btnMod.heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                val builtUrl = resolveAndNormalizeServerUrl() ?: return@OutlinedButton
                                scope.launch {
                                    onConnectionStatusChange(context.getString(R.string.testing_connection))
                                    repo.testConnection(builtUrl, serverToken)
                                        .onSuccess { onConnectionStatusChange(it) }
                                        .onFailure {
                                            onConnectionStatusChange(context.getString(R.string.error_prefix, it.message ?: ""))
                                        }
                                }
                            }
                        ) {
                            ButtonLabel(stringResource(R.string.test_connection))
                        }
                    }
                    val saveBtn: @Composable (Modifier) -> Unit = { btnMod ->
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = if (sideBySideActions) compactButtonPadding else KapsulaButtonContentPadding,
                            modifier = btnMod.heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                val builtUrl = resolveAndNormalizeServerUrl() ?: return@Button
                                val policyError = repo.serverUrlPolicyError(builtUrl)
                                if (policyError != null) {
                                    onConnectionStatusChange(context.getString(R.string.error_prefix, policyError))
                                    return@Button
                                }
                                crypto.selfHostedSyncEnabled = true
                                onSelfHostedSyncEnabledChange(true)
                                crypto.syncEnabled = true
                                onSyncEnabledChange(true)
                                crypto.serverUrl = builtUrl
                                crypto.serverToken = serverToken
                                if (crypto.isSelfHostedSyncConfigured()) {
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
                            ButtonLabel(stringResource(R.string.save))
                        }
                    }
                    if (sideBySideActions) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            testBtn(Modifier.weight(1f))
                            saveBtn(Modifier.weight(1f))
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            testBtn(Modifier.fillMaxWidth())
                            saveBtn(Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                CollapsibleNote(
                    title = stringResource(R.string.sync_technical_server_title),
                    headerTestTag = SERVER_TECH_SPOILER_HEADER_TAG,
                    contentTestTag = SERVER_TECH_SPOILER_CONTENT_TAG
                ) {
                    Text(
                        text = stringResource(R.string.server_https_hint, ServerUrlPolicy.DEFAULT_SELF_HOSTED_PORT),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        enabled = !busy && resolvedServerUrl.isNotBlank(),
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            val builtUrl = resolveAndNormalizeServerUrl() ?: return@OutlinedButton
                            onBusyChange(true)
                            onConnectionStatusChange(context.getString(R.string.downloading_db))
                            scope.launch {
                                repo.downloadEncryptedDbFromServer(builtUrl, serverToken)
                                    .onSuccess { bytes ->
                                        onConnectionStatusChange(null)
                                        onLaunchSaveEncryptedDb(bytes)
                                    }
                                    .onFailure { err ->
                                        onConnectionStatusChange(context.getString(R.string.error_prefix, err.message ?: ""))
                                    }
                                onBusyChange(false)
                            }
                        }
                    ) {
                        ButtonLabel(stringResource(R.string.download_encrypted_db_server))
                    }
                    SelfHostedSetupGuideCard()
                }
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun KeysAccessHintRow(
    text: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    KapsulaCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KapsulaDimens.touchTarget)
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SecuritySettingsSection(
    crypto: CryptoManager,
    repo: VaultRepository,
    scope: CoroutineScope,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    hasVaultPassword: Boolean,
    newVaultPassword: String,
    onNewVaultPasswordChange: (String) -> Unit,
    repeatVaultPassword: String,
    onRepeatVaultPasswordChange: (String) -> Unit,
    passwordError: String?,
    onPasswordErrorChange: (String?) -> Unit,
    onVaultPasswordSaved: () -> Unit,
    biometricEnabled: Boolean,
    onBiometricEnabledChange: (Boolean) -> Unit,
    biometryOnly: Boolean = false,
    onBiometryOnlyChange: (Boolean) -> Unit = {},
    biometricHardwareAvailable: Boolean? = null,
    onRequestBiometricConfirmation: ((onSuccess: () -> Unit) -> Unit)? = null,
    showExportedKey: Boolean,
    onToggleShowExportedKey: () -> Unit,
    displayedKey: String,
    onLaunchSaveKey: (content: String, fileName: String) -> Unit,
    onOpenKeysAndAccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))

        KapsulaCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(KeysAndAccessTestTags.SECURITY_ENTRY)
        ) {
            SettingsRow(
                icon = Icons.Default.Key,
                title = stringResource(R.string.keys_access_title),
                description = stringResource(R.string.keys_access_menu_desc),
                onClick = onOpenKeysAndAccess,
                trailing = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }

        SettingsSectionBlock(stringResource(R.string.vault_password_section)) {
            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                    Text(
                        if (hasVaultPassword) stringResource(R.string.vault_password_status_set)
                        else stringResource(R.string.vault_password_status_unset),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    val vaultPasswordsMismatch = isPasswordMismatch(newVaultPassword, repeatVaultPassword)
                    PasswordTextField(
                        value = newVaultPassword,
                        onValueChange = { onNewVaultPasswordChange(it); onPasswordErrorChange(null) },
                        label = { Text(stringResource(R.string.new_vault_password_label)) },
                        isMismatch = vaultPasswordsMismatch,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    PasswordTextField(
                        value = repeatVaultPassword,
                        onValueChange = { onRepeatVaultPasswordChange(it); onPasswordErrorChange(null) },
                        label = { Text(stringResource(R.string.repeat_new_vault_password_label)) },
                        isMismatch = vaultPasswordsMismatch,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (passwordError != null) {
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Text(
                            passwordError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            val trimmed = newVaultPassword.trim()
                            when {
                                !crypto.isValidVaultPassword(trimmed) -> {
                                    onPasswordErrorChange(context.getString(R.string.vault_password_too_short))
                                }
                                newVaultPassword != repeatVaultPassword -> {
                                    onPasswordErrorChange(context.getString(R.string.vault_password_mismatch))
                                }
                                else -> {
                                    crypto.setVaultPassword(trimmed)
                                    crypto.snapshotNeedsUpload = true
                                    onVaultPasswordSaved()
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
                        ButtonLabel(stringResource(R.string.save_vault_password))
                    }
                }
            }
        }

        SettingsSectionBlock(stringResource(R.string.change_pin_title)) {
            var currentPin by remember { mutableStateOf("") }
            var newPin by remember { mutableStateOf("") }
            var repeatPin by remember { mutableStateOf("") }
            var changePinError by remember { mutableStateOf<String?>(null) }
            var changePinSuccess by remember { mutableStateOf(false) }

            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                    Text(
                        stringResource(R.string.change_pin_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    val changePinsMismatch = isPasswordMismatch(newPin, repeatPin)
                    PasswordTextField(
                        value = currentPin,
                        onValueChange = {
                            if (it.length <= 12) currentPin = it
                            changePinError = null
                            changePinSuccess = false
                        },
                        label = { Text(stringResource(R.string.change_pin_current_label)) },
                        keyboardType = KeyboardType.NumberPassword,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(SecuritySettingsTestTags.CHANGE_PIN_CURRENT_FIELD)
                    )
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    PasswordTextField(
                        value = newPin,
                        onValueChange = {
                            if (it.length <= 12) newPin = it
                            changePinError = null
                            changePinSuccess = false
                        },
                        label = { Text(stringResource(R.string.change_pin_new_label)) },
                        keyboardType = KeyboardType.NumberPassword,
                        isMismatch = changePinsMismatch,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
                    )
                    if (shouldShowShortPinWarning(newPin)) {
                        Spacer(Modifier.height(KapsulaDimens.space1))
                        PinLengthWarningText(
                            modifier = Modifier.testTag(SecuritySettingsTestTags.CHANGE_PIN_LENGTH_WARNING)
                        )
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    PasswordTextField(
                        value = repeatPin,
                        onValueChange = {
                            if (it.length <= 12) repeatPin = it
                            changePinError = null
                            changePinSuccess = false
                        },
                        label = { Text(stringResource(R.string.change_pin_repeat_label)) },
                        keyboardType = KeyboardType.NumberPassword,
                        isMismatch = changePinsMismatch,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(SecuritySettingsTestTags.CHANGE_PIN_REPEAT_FIELD)
                    )
                    if (changePinError != null) {
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Text(
                            changePinError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag(SecuritySettingsTestTags.CHANGE_PIN_ERROR)
                        )
                    }
                    if (changePinSuccess) {
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Text(
                            stringResource(R.string.change_pin_success),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag(SecuritySettingsTestTags.CHANGE_PIN_SUCCESS)
                        )
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = KapsulaDimens.touchTarget)
                            .testTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON),
                        onClick = {
                            changePinSuccess = false
                            val lockout = crypto.getPinLockoutRemainingSeconds()
                            when (validateChangePinInput(currentPin, newPin, repeatPin, lockout)) {
                                ChangePinValidation.LOCKED_OUT -> {
                                    changePinError = context.getString(R.string.pin_lockout, lockout)
                                }
                                ChangePinValidation.CURRENT_REQUIRED -> {
                                    changePinError = context.getString(R.string.pin_required)
                                }
                                ChangePinValidation.NEW_REQUIRED -> {
                                    changePinError = context.getString(R.string.change_pin_new_required)
                                }
                                ChangePinValidation.NEW_TOO_SHORT -> {
                                    changePinError = context.getString(R.string.change_pin_too_short)
                                }
                                ChangePinValidation.MISMATCH -> {
                                    changePinError = context.getString(R.string.change_pin_mismatch)
                                }
                                ChangePinValidation.VALID -> {
                                    val submittedCurrent = currentPin
                                    val submittedNew = newPin
                                    onBusyChange(true)
                                    scope.launch {
                                        val ok = withContext(Dispatchers.Default) {
                                            crypto.verifyPin(submittedCurrent)
                                        }
                                        if (!ok) {
                                            val remaining = crypto.getPinLockoutRemainingSeconds()
                                            changePinError = if (remaining > 0L) {
                                                context.getString(R.string.pin_lockout, remaining)
                                            } else {
                                                context.getString(R.string.change_pin_wrong_current)
                                            }
                                            changePinSuccess = false
                                        } else {
                                            withContext(Dispatchers.Default) {
                                                crypto.setPin(submittedNew)
                                            }
                                            withContext(Dispatchers.Main) {
                                                currentPin = ""
                                                newPin = ""
                                                repeatPin = ""
                                                changePinError = null
                                                changePinSuccess = true
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.change_pin_success),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                        onBusyChange(false)
                                    }
                                }
                            }
                        }
                    ) {
                        ButtonLabel(stringResource(R.string.change_pin_button))
                    }
                }
            }
        }

        SettingsSectionBlock(stringResource(R.string.settings_section_security)) {
            val hardwareAvailable = biometricHardwareAvailable ?: remember(context) { hasBiometricHardware(context) }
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
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(KapsulaDimens.space2))
                        Switch(
                            checked = biometricEnabled,
                            onCheckedChange = {
                                onBiometricEnabledChange(it)
                                crypto.biometricEnabled = it
                            }
                        )
                    }
                    if (hardwareAvailable) {
                        HairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(vertical = KapsulaDimens.space1),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.biometry_only_setting),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    stringResource(R.string.biometry_only_setting_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(KapsulaDimens.space2))
                            Switch(
                                checked = biometryOnly,
                                modifier = Modifier.testTag(BIOMETRY_ONLY_SWITCH_TAG),
                                onCheckedChange = { enable ->
                                    if (!enable) {
                                        crypto.biometryOnly = false
                                        onBiometryOnlyChange(false)
                                    } else {
                                        val onConfirmed = {
                                            crypto.biometricEnabled = true
                                            crypto.biometryOnly = true
                                            onBiometryOnlyChange(true)
                                        }
                                        if (onRequestBiometricConfirmation != null) {
                                            onRequestBiometricConfirmation(onConfirmed)
                                        } else {
                                            val activity = context.findFragmentActivity()
                                            if (activity == null || getBiometricStatus(context) != BiometricStatus.AVAILABLE) {
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.biometric_unavailable),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                launchBiometricPrompt(
                                                    activity = activity,
                                                    title = context.getString(R.string.biometry_only_confirm_title),
                                                    subtitle = context.getString(R.string.biometry_only_confirm_subtitle),
                                                    negativeButtonText = context.getString(R.string.cancel),
                                                    onSuccess = onConfirmed
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        SettingsSectionBlock(stringResource(R.string.encryption_key_section)) {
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
                        onClick = onToggleShowExportedKey,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget)
                    ) {
                        ButtonLabel(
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
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = displayedKey.isNotEmpty(),
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(sensitiveClipData("Kapsula key", displayedKey))
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.key_copied),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            ButtonLabel(stringResource(R.string.copy_key))
                        }
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            onBusyChange(true)
                            scope.launch {
                                val pass = crypto.getVaultPassword()
                                val content = withContext(Dispatchers.Default) {
                                    crypto.buildKeyBackupFileContent(pass, displayedKey.ifEmpty { null })
                                }
                                onBusyChange(false)
                                if (content == null) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.key_save_failed, "empty key"),
                                        Toast.LENGTH_LONG
                                    ).show()
                                    return@launch
                                }
                                val fileName = if (!pass.isNullOrEmpty()) "kapsula-key.enc.txt" else "kapsula-key.txt"
                                onLaunchSaveKey(content, fileName)
                            }
                        }
                    ) {
                        ButtonLabel(stringResource(R.string.export_key_to_file))
                    }
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            onBusyChange(true)
                            scope.launch {
                                val emailBody = withContext(Dispatchers.Default) {
                                    crypto.buildKeyBackupEmailBody(
                                        context,
                                        crypto.getVaultPassword(),
                                        displayedKey.ifEmpty { null }
                                    )
                                }
                                onBusyChange(false)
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
                        ButtonLabel(stringResource(R.string.send_key_email))
                    }
                }
            }
        }

        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun BackupsSettingsSection(
    crypto: CryptoManager,
    backupLimit: String,
    onBackupLimitChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var allowChecklistToggleInPreview by remember {
        mutableStateOf(AppPreferences.getAllowChecklistToggleInPreview(context))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))

        SettingsSectionBlock(stringResource(R.string.security_backups_section)) {
            KapsulaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(BACKUPS_LIMIT_CARD_TAG)
            ) {
                Column(modifier = Modifier.padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)) {
                    Spacer(Modifier.height(KapsulaDimens.space1))
                    OutlinedTextField(
                        value = backupLimit,
                        onValueChange = { value ->
                            val filtered = value.filter { it.isDigit() }
                            onBackupLimitChange(filtered)
                            filtered.toIntOrNull()?.let { crypto.backupLimit = it }
                        },
                        label = { Text(stringResource(R.string.backup_limit_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space1))
                }
            }
            Spacer(Modifier.height(KapsulaDimens.space3))
            KapsulaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(BACKUPS_CHECKLIST_CARD_TAG)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.allow_checklist_toggle_in_preview_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.allow_checklist_toggle_in_preview_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(KapsulaDimens.space2))
                    Switch(
                        checked = allowChecklistToggleInPreview,
                        modifier = Modifier.testTag(BACKUPS_PREVIEW_CHECKBOX_SWITCH_TAG),
                        onCheckedChange = { allowed ->
                            allowChecklistToggleInPreview = allowed
                            AppPreferences.setAllowChecklistToggleInPreview(context, allowed)
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun AppearanceSettingsSection(
    modifier: Modifier = Modifier,
    onLanguageChange: (String) -> Unit = {},
    onThemeChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(app.kapsula.data.AppPreferences.getLanguage(context)) }
    var themeMode by remember { mutableStateOf(app.kapsula.data.AppPreferences.getThemeMode(context)) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        SettingsSectionBlock(stringResource(R.string.appearance_language_title)) {
            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                val options = buildList {
                    add(app.kapsula.data.AppPreferences.LANGUAGE_SYSTEM to stringResource(R.string.appearance_language_system))
                    addAll(app.kapsula.data.AppPreferences.languageLabels)
                }
                Column {
                    options.forEachIndexed { index, (code, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    language = code
                                    app.kapsula.data.AppPreferences.setLanguage(context, code)
                                    onLanguageChange(code)
                                }
                                .padding(horizontal = KapsulaDimens.space2)
                                .testTag("appearance_language_$code"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = language == code,
                                onClick = {
                                    language = code
                                    app.kapsula.data.AppPreferences.setLanguage(context, code)
                                    onLanguageChange(code)
                                }
                            )
                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (index < options.lastIndex) {
                            HairlineDivider()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space3))
        SettingsSectionBlock(stringResource(R.string.appearance_theme_title)) {
            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(
                    app.kapsula.data.AppPreferences.THEME_SYSTEM to stringResource(R.string.appearance_theme_system),
                    app.kapsula.data.AppPreferences.THEME_DARK to stringResource(R.string.appearance_theme_dark),
                    app.kapsula.data.AppPreferences.THEME_LIGHT to stringResource(R.string.appearance_theme_light)
                )
                Column {
                    options.forEachIndexed { index, (mode, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    themeMode = mode
                                    app.kapsula.data.AppPreferences.setThemeMode(context, mode)
                                    onThemeChange(mode)
                                }
                                .padding(horizontal = KapsulaDimens.space2)
                                .testTag("appearance_theme_$mode"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = themeMode == mode,
                                onClick = {
                                    themeMode = mode
                                    app.kapsula.data.AppPreferences.setThemeMode(context, mode)
                                    onThemeChange(mode)
                                }
                            )
                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (index < options.lastIndex) {
                            HairlineDivider()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun AboutSettingsSection(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
    }

    fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { context.startActivity(intent) }
            .onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.about_open_link_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))

        KapsulaCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                Text(
                    text = stringResource(R.string.about_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!versionName.isNullOrBlank()) {
                    Spacer(Modifier.height(KapsulaDimens.space1))
                    Text(
                        text = stringResource(R.string.about_version, versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                Text(
                    text = stringResource(R.string.about_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(KapsulaDimens.space3))

        KapsulaCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = stringResource(R.string.about_github_project),
                    description = KAPSULA_GITHUB_URL,
                    onClick = { openUrl(KAPSULA_GITHUB_URL) }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = stringResource(R.string.about_github_releases),
                    description = KAPSULA_RELEASES_URL,
                    onClick = { openUrl(KAPSULA_RELEASES_URL) }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = stringResource(R.string.about_github_server),
                    description = KAPSULA_SERVER_GITHUB_URL,
                    onClick = { openUrl(KAPSULA_SERVER_GITHUB_URL) }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = stringResource(R.string.about_privacy_policy),
                    description = KAPSULA_PRIVACY_POLICY_URL,
                    onClick = { openUrl(KAPSULA_PRIVACY_POLICY_URL) }
                )
                HairlineDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = stringResource(R.string.about_terms_of_use),
                    description = KAPSULA_TERMS_URL,
                    onClick = { openUrl(KAPSULA_TERMS_URL) }
                )
            }
        }

        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}

@Composable
internal fun CollapsibleNote(
    title: String,
    headerTestTag: String,
    contentTestTag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = KapsulaDimens.space1, vertical = 8.dp)
                .testTag(headerTestTag),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = mutedColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor
            )
        }
        AnimatedVisibility(visible = expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(start = 10.dp, end = KapsulaDimens.space1, top = 2.dp, bottom = 8.dp)
                    .testTag(contentTestTag)
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun SelfHostedSetupGuideCard(
    modifier: Modifier = Modifier
) {
    CollapsibleNote(
        title = stringResource(R.string.server_setup_guide_title),
        headerTestTag = SERVER_SETUP_GUIDE_HEADER_TAG,
        contentTestTag = SERVER_SETUP_GUIDE_CONTENT_TAG,
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.server_setup_guide_steps),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.server_setup_guide_allowlist_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.server_setup_guide_allowlist_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun DecryptWithoutAppNote(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val command = stringResource(R.string.openssl_decrypt_command)

    CollapsibleNote(
        title = stringResource(R.string.openssl_decrypt_title),
        headerTestTag = DECRYPT_GUIDE_HEADER_TAG,
        contentTestTag = DECRYPT_GUIDE_CONTENT_TAG,
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.openssl_decrypt_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(DECRYPT_COMMAND_BOX_TAG)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(KapsulaDimens.space2)
            ) {
                SelectionContainer {
                    Text(
                        text = command,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(DECRYPT_COMMAND_TEXT_TAG)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        modifier = Modifier.testTag(COPY_DECRYPT_COMMAND_BUTTON_TAG),
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Kapsula decrypt command", command))
                            Toast.makeText(
                                context,
                                context.getString(R.string.decrypt_command_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.decrypt_command_copy),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionBlock(
    title: String,
    content: @Composable () -> Unit
) {
    Spacer(Modifier.height(KapsulaDimens.space3))
    SectionLabel(title)
    content()
    Spacer(Modifier.height(KapsulaDimens.space1))
}

internal fun sensitiveClipData(label: CharSequence, text: CharSequence): ClipData {
    val clip = ClipData.newPlainText(label, text)
    val sensitiveKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ClipDescription.EXTRA_IS_SENSITIVE
    } else {
        "android.content.extra.IS_SENSITIVE"
    }
    clip.description.extras = PersistableBundle().apply {
        putBoolean(sensitiveKey, true)
    }
    return clip
}
