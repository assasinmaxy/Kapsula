package app.kapsula.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.CloudAccountInfo
import app.kapsula.data.repo.SyncStatus
import app.kapsula.data.repo.VaultRepository
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CloudAuthStep {
    SIGN_IN,
    REGISTER,
    VERIFY_CODE,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

@Composable
fun SyncModeSelector(
    selectedMode: String,
    onModeSelected: (String) -> Unit
) {
    val options = listOf(
        CryptoManager.SYNC_MODE_OFF to stringResource(R.string.sync_mode_off),
        CryptoManager.SYNC_MODE_SELF to stringResource(R.string.sync_mode_self),
        CryptoManager.SYNC_MODE_CLOUD to stringResource(R.string.sync_mode_cloud)
    )
    KapsulaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = KapsulaDimens.space2, vertical = KapsulaDimens.space1)) {
            options.forEachIndexed { index, (mode, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onModeSelected(mode) }
                        .padding(horizontal = KapsulaDimens.space1),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedMode == mode,
                        onClick = { onModeSelected(mode) }
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (index < options.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
fun CloudSyncPanel(
    crypto: CryptoManager,
    repo: VaultRepository,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onStatusMessage: (String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isSignedIn by remember { mutableStateOf(crypto.cloudDeviceToken.isNotBlank()) }
    var accountInfo by remember { mutableStateOf<CloudAccountInfo?>(null) }
    var lastSyncAt by remember { mutableStateOf(crypto.cloudLastSyncAt) }
    val syncStatus by repo.syncStatus.collectAsState()
    val unsyncedCount by repo.observeUnsyncedCount().collectAsState(initial = 0)
    var authStep by remember { mutableStateOf(CloudAuthStep.SIGN_IN) }

    var cloudUrl by remember { mutableStateOf(crypto.cloudServerUrl) }
    var email by remember { mutableStateOf(crypto.cloudEmail) }
    var password by remember { mutableStateOf("") }
    var repeatPassword by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    fun applyCloudServerUrl(): Boolean {
        val policyError = repo.cloudServerUrlPolicyError(cloudUrl)
        if (policyError != null) {
            onStatusMessage(context.getString(R.string.error_prefix, policyError))
            return false
        }
        crypto.cloudServerUrl = cloudUrl.trim()
        return true
    }

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) {
            lastSyncAt = crypto.cloudLastSyncAt
            repo.cloudGetAccount()
                .onSuccess {
                    accountInfo = it
                    lastSyncAt = crypto.cloudLastSyncAt
                }
                .onFailure { err ->
                    onStatusMessage(repo.formatCloudError(err))
                }
        } else {
            accountInfo = null
            lastSyncAt = crypto.cloudLastSyncAt
        }
    }

    if (isSignedIn) {
        CloudAccountCard(
            account = accountInfo,
            emailFallback = crypto.cloudEmail,
            lastSyncAt = lastSyncAt,
            syncStatus = syncStatus,
            unsyncedCount = unsyncedCount,
            busy = busy,
            onSyncNow = {
                onBusyChange(true)
                scope.launch {
                    repo.syncNow()
                        .onSuccess {
                            lastSyncAt = crypto.cloudLastSyncAt
                            onStatusMessage(context.getString(R.string.sync_completed))
                            repo.cloudGetAccount().onSuccess { accountInfo = it }
                        }
                        .onFailure { err ->
                            onStatusMessage(repo.formatCloudError(err))
                        }
                    onBusyChange(false)
                }
            },
            onRevokeDevice = { deviceId ->
                onBusyChange(true)
                scope.launch {
                    repo.cloudRevokeDevice(deviceId)
                        .onSuccess {
                            onStatusMessage(context.getString(R.string.cloud_device_revoked))
                            repo.cloudGetAccount().onSuccess { accountInfo = it }
                        }
                        .onFailure { err ->
                            onStatusMessage(repo.formatCloudError(err))
                        }
                    onBusyChange(false)
                }
            },
            onLogout = {
                repo.cloudLogout()
                isSignedIn = false
                accountInfo = null
                lastSyncAt = crypto.cloudLastSyncAt
                password = ""
                repeatPassword = ""
                code = ""
                authStep = CloudAuthStep.SIGN_IN
                onStatusMessage(null)
            }
        )
    } else {
        KapsulaCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                when (authStep) {
                    CloudAuthStep.SIGN_IN -> {
                        Text(
                            stringResource(R.string.cloud_sign_in),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = cloudUrl,
                            onValueChange = { cloudUrl = it },
                            label = { Text(stringResource(R.string.cloud_server_url_label)) },
                            placeholder = { Text(stringResource(R.string.cloud_server_url_placeholder)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(stringResource(R.string.cloud_email_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        PasswordTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.cloud_password_label)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                if (email.isBlank()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    return@Button
                                }
                                if (password.isEmpty()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    return@Button
                                }
                                if (!applyCloudServerUrl()) return@Button
                                onBusyChange(true)
                                onStatusMessage(null)
                                scope.launch {
                                    repo.cloudLogin(email, password)
                                        .onSuccess { info ->
                                            accountInfo = info
                                            isSignedIn = true
                                            SyncWorker.schedulePeriodic(context)
                                            onStatusMessage(null)
                                        }
                                        .onFailure { err ->
                                            onStatusMessage(repo.formatCloudError(err))
                                        }
                                    onBusyChange(false)
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_sign_in))
                        }
                        Spacer(Modifier.height(KapsulaDimens.space1))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = {
                                onStatusMessage(null)
                                authStep = CloudAuthStep.REGISTER
                            }) {
                                Text(stringResource(R.string.cloud_register))
                            }
                            TextButton(onClick = {
                                onStatusMessage(null)
                                authStep = CloudAuthStep.FORGOT_PASSWORD
                            }) {
                                Text(stringResource(R.string.cloud_forgot_password))
                            }
                        }
                    }

                    CloudAuthStep.REGISTER -> {
                        Text(
                            stringResource(R.string.cloud_register),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = cloudUrl,
                            onValueChange = { cloudUrl = it },
                            label = { Text(stringResource(R.string.cloud_server_url_label)) },
                            placeholder = { Text(stringResource(R.string.cloud_server_url_placeholder)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(stringResource(R.string.cloud_email_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        val registerPasswordsMismatch = isPasswordMismatch(password, repeatPassword)
                        PasswordTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.cloud_password_label)) },
                            isMismatch = registerPasswordsMismatch,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        PasswordTextField(
                            value = repeatPassword,
                            onValueChange = { repeatPassword = it },
                            label = { Text(stringResource(R.string.cloud_repeat_password_label)) },
                            isMismatch = registerPasswordsMismatch,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                when {
                                    email.isBlank() -> onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    password.isEmpty() -> onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    password != repeatPassword -> onStatusMessage(context.getString(R.string.cloud_password_mismatch))
                                    else -> {
                                        if (!applyCloudServerUrl()) return@Button
                                        onBusyChange(true)
                                        onStatusMessage(null)
                                        scope.launch {
                                            repo.cloudRegister(email, password)
                                                .onSuccess {
                                                    authStep = CloudAuthStep.VERIFY_CODE
                                                    onStatusMessage(context.getString(R.string.cloud_verification_sent, email.trim()))
                                                }
                                                .onFailure { err ->
                                                    onStatusMessage(repo.formatCloudError(err))
                                                }
                                            onBusyChange(false)
                                        }
                                    }
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_register))
                        }
                        TextButton(onClick = {
                            onStatusMessage(null)
                            authStep = CloudAuthStep.SIGN_IN
                        }) {
                            Text(stringResource(R.string.cloud_back_to_sign_in))
                        }
                    }

                    CloudAuthStep.VERIFY_CODE -> {
                        Text(
                            stringResource(R.string.cloud_verify_code),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = code,
                            onValueChange = { value -> code = value.filter { it.isDigit() }.take(6) },
                            label = { Text(stringResource(R.string.cloud_code_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                if (code.length < 6) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_code))
                                    return@Button
                                }
                                if (password.isEmpty()) {
                                    authStep = CloudAuthStep.SIGN_IN
                                    onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    return@Button
                                }
                                onBusyChange(true)
                                scope.launch {
                                    repo.cloudVerify(email, code, password)
                                        .onSuccess { info ->
                                            accountInfo = info
                                            isSignedIn = true
                                            SyncWorker.schedulePeriodic(context)
                                            onStatusMessage(null)
                                        }
                                        .onFailure { err ->
                                            onStatusMessage(repo.formatCloudError(err))
                                        }
                                    onBusyChange(false)
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_verify_code))
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                onBusyChange(true)
                                scope.launch {
                                    repo.cloudResendCode(email)
                                        .onSuccess {
                                            onStatusMessage(context.getString(R.string.cloud_verification_sent, email.trim()))
                                        }
                                        .onFailure { err ->
                                            onStatusMessage(repo.formatCloudError(err))
                                        }
                                    onBusyChange(false)
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_resend_code))
                        }
                        TextButton(onClick = {
                            onStatusMessage(null)
                            authStep = CloudAuthStep.SIGN_IN
                        }) {
                            Text(stringResource(R.string.cloud_back_to_sign_in))
                        }
                    }

                    CloudAuthStep.FORGOT_PASSWORD -> {
                        Text(
                            stringResource(R.string.cloud_forgot_password),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(stringResource(R.string.cloud_email_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                if (email.isBlank()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    return@Button
                                }
                                if (!applyCloudServerUrl()) return@Button
                                onBusyChange(true)
                                scope.launch {
                                    repo.cloudResetRequest(email)
                                        .onSuccess {
                                            code = ""
                                            password = ""
                                            authStep = CloudAuthStep.RESET_PASSWORD
                                            onStatusMessage(context.getString(R.string.cloud_reset_code_sent, email.trim()))
                                        }
                                        .onFailure { err ->
                                            onStatusMessage(repo.formatCloudError(err))
                                        }
                                    onBusyChange(false)
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_send_code))
                        }
                        TextButton(onClick = {
                            onStatusMessage(null)
                            authStep = CloudAuthStep.SIGN_IN
                        }) {
                            Text(stringResource(R.string.cloud_back_to_sign_in))
                        }
                    }

                    CloudAuthStep.RESET_PASSWORD -> {
                        Text(
                            stringResource(R.string.cloud_reset_password),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = code,
                            onValueChange = { value -> code = value.filter { it.isDigit() }.take(6) },
                            label = { Text(stringResource(R.string.cloud_code_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        PasswordTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.cloud_new_password_label)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                            onClick = {
                                when {
                                    code.length < 6 -> onStatusMessage(context.getString(R.string.cloud_enter_code))
                                    password.isEmpty() -> onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    else -> {
                                        if (!applyCloudServerUrl()) return@Button
                                        onBusyChange(true)
                                        scope.launch {
                                            repo.cloudResetPassword(email, code, password)
                                                .onSuccess {
                                                    authStep = CloudAuthStep.SIGN_IN
                                                    onStatusMessage(context.getString(R.string.cloud_password_reset_done))
                                                }
                                                .onFailure { err ->
                                                    onStatusMessage(repo.formatCloudError(err))
                                                }
                                            onBusyChange(false)
                                        }
                                    }
                                }
                            }
                        ) {
                            Text(stringResource(R.string.cloud_reset_password))
                        }
                        TextButton(onClick = {
                            onStatusMessage(null)
                            authStep = CloudAuthStep.SIGN_IN
                        }) {
                            Text(stringResource(R.string.cloud_back_to_sign_in))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloudAccountCard(
    account: CloudAccountInfo?,
    emailFallback: String,
    lastSyncAt: Long = 0L,
    syncStatus: SyncStatus = SyncStatus.Idle,
    unsyncedCount: Int = 0,
    busy: Boolean,
    onSyncNow: () -> Unit,
    onRevokeDevice: (String) -> Unit,
    onLogout: () -> Unit
) {
    val displayEmail = account?.email?.ifBlank { emailFallback } ?: emailFallback
    val expiresAt = account?.subscriptionExpiresAt
    val isActive = expiresAt == null || expiresAt > System.currentTimeMillis()
    val subscriptionText = when {
        expiresAt == null -> stringResource(R.string.cloud_subscription_never)
        isActive -> {
            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(expiresAt))
            stringResource(R.string.cloud_subscription_active, dateStr)
        }
        else -> stringResource(R.string.cloud_subscription_inactive)
    }
    val usedMb = formatBytesToMb(account?.storageUsedBytes ?: 0L)
    val limitMb = formatBytesToMb(account?.storageLimitBytes ?: (250L * 1024L * 1024L))
    val lastSyncText = if (lastSyncAt > 0L) {
        val formatted = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastSyncAt))
        stringResource(R.string.cloud_last_sync, formatted)
    } else {
        stringResource(R.string.cloud_never_synced)
    }

    KapsulaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
            Text(
                text = displayEmail,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = subscriptionText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = stringResource(R.string.cloud_storage_usage, usedMb, limitMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = lastSyncText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SyncStatusSummary(
                syncStatus = syncStatus,
                unsyncedCount = unsyncedCount
            )

            val devices = account?.devices.orEmpty()
            if (devices.isNotEmpty()) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(KapsulaDimens.space2))
                Text(
                    text = stringResource(R.string.cloud_devices_title),
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(Modifier.height(KapsulaDimens.space1))
                devices.forEach { device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.name.ifBlank { device.id },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (device.current) {
                                Text(
                                    text = stringResource(R.string.cloud_this_device),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (!device.current) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { onRevokeDevice(device.id) },
                                shape = RoundedCornerShape(KapsulaDimens.cornerSmall)
                            ) {
                                Text(stringResource(R.string.cloud_revoke_device))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(KapsulaDimens.space2))
            Button(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                onClick = onSyncNow
            ) {
                Text(stringResource(R.string.sync_now_button))
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget),
                onClick = onLogout
            ) {
                Text(stringResource(R.string.cloud_logout))
            }
        }
    }
}

@Composable
fun SyncStatusSummary(
    syncStatus: SyncStatus,
    unsyncedCount: Int,
    modifier: Modifier = Modifier
) {
    val showStatus = syncStatus is SyncStatus.Syncing || syncStatus is SyncStatus.Error
    val showUnsynced = unsyncedCount > 0
    if (!showStatus && !showUnsynced) return
    Column(modifier = modifier) {
        when (syncStatus) {
            is SyncStatus.Syncing -> {
                Spacer(Modifier.height(KapsulaDimens.space1))
                Text(
                    text = stringResource(R.string.sync_status_syncing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            is SyncStatus.Error -> {
                Spacer(Modifier.height(KapsulaDimens.space1))
                Text(
                    text = stringResource(R.string.sync_status_error_retry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            is SyncStatus.Idle -> Unit
        }
        if (showUnsynced) {
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = stringResource(R.string.sync_unsynced_count, unsyncedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

fun openBatteryOptimizationSettings(context: Context) {
    val directIntent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(directIntent) }
        .onFailure { runCatching { context.startActivity(fallbackIntent) } }
}

@Composable
fun BatteryOptimizationCard(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    KapsulaCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
            Text(
                text = stringResource(R.string.battery_opt_title),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = stringResource(R.string.battery_opt_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(KapsulaDimens.space2))
            OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                modifier = Modifier.fillMaxWidth().height(KapsulaDimens.touchTarget)
            ) {
                Text(stringResource(R.string.battery_opt_action))
            }
        }
    }
}

internal fun formatBytesToMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return if (mb >= 10.0 || mb == 0.0) {
        String.format(Locale.US, "%.0f", mb)
    } else {
        String.format(Locale.US, "%.1f", mb)
    }
}
