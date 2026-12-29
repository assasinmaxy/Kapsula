package app.kapsula.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.export.SafeFileSaver
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val BIOMETRIC_AUTO_PROMPT_DELAY_MS = 200L
internal const val BIOMETRIC_WINDOW_FOCUS_TIMEOUT_MS = 1_500L
internal const val PIN_VERIFY_DELAY_MS = 1_000L
internal const val ONBOARDING_PIN_LENGTH_WARNING_TAG = "onboarding_pin_length_warning"

internal fun shouldShowShortPinWarning(pin: String): Boolean = pin.length in 4..5

@Composable
internal fun PinLengthWarningText(modifier: Modifier = Modifier) {
    val warningColor = if (LocalKapsulaDarkTheme.current) {
        Color(0xFFE0B46A)
    } else {
        Color(0xFF8A5A00)
    }
    Text(
        text = stringResource(R.string.pin_short_warning),
        color = warningColor,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.fillMaxWidth()
    )
}

internal enum class PinInputValidation {
    VALID,
    EMPTY_OR_BLANK,
    LOCKED_OUT
}

internal fun validatePinInput(
    pin: String,
    lockoutRemainingSeconds: Long = 0L
): PinInputValidation = when {
    pin.isBlank() -> PinInputValidation.EMPTY_OR_BLANK
    lockoutRemainingSeconds > 0L -> PinInputValidation.LOCKED_OUT
    else -> PinInputValidation.VALID
}

internal fun canAutoLaunchBiometric(
    biometricEnabled: Boolean,
    autoAttempted: Boolean,
    lifecycleState: Lifecycle.State,
    isPromptActive: Boolean,
    hasWindowFocus: Boolean = true,
    focusWaitTimedOut: Boolean = false
): Boolean =
    biometricEnabled &&
        !autoAttempted &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !isPromptActive &&
        (hasWindowFocus || focusWaitTimedOut)

internal enum class LockScreenUnlockMode {
    PIN_AND_OPTIONAL_BIOMETRIC,
    BIOMETRY_ONLY,
    BIOMETRY_ONLY_TEMP_UNAVAILABLE,
    BIOMETRY_ONLY_PIN_FALLBACK
}

internal fun resolveLockScreenUnlockMode(
    biometryOnly: Boolean,
    biometricStatus: BiometricStatus
): LockScreenUnlockMode = when {
    !biometryOnly -> LockScreenUnlockMode.PIN_AND_OPTIONAL_BIOMETRIC
    biometricStatus == BiometricStatus.AVAILABLE -> LockScreenUnlockMode.BIOMETRY_ONLY
    biometricStatus == BiometricStatus.TEMPORARILY_UNAVAILABLE -> LockScreenUnlockMode.BIOMETRY_ONLY_TEMP_UNAVAILABLE
    else -> LockScreenUnlockMode.BIOMETRY_ONLY_PIN_FALLBACK
}

internal fun shouldShowBiometryOnlyOnboarding(
    isInitialized: Boolean,
    alreadyAsked: Boolean,
    biometricStatus: BiometricStatus
): Boolean = isInitialized && !alreadyAsked && biometricStatus == BiometricStatus.AVAILABLE

@Composable
internal fun BiometryOnlyOnboardingDialog(
    onEnable: () -> Unit,
    onKeepPin: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onKeepPin,
        title = {
            Text(
                text = stringResource(R.string.biometry_only_onboarding_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.biometry_only_onboarding_message),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = onEnable) {
                Text(stringResource(R.string.biometry_only_onboarding_enable))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepPin) {
                Text(stringResource(R.string.biometry_only_onboarding_keep_pin))
            }
        }
    )
}

@Composable
fun LockScreen(
    activity: FragmentActivity,
    crypto: CryptoManager,
    onUnlocked: () -> Unit,
    biometricStatusOverride: BiometricStatus? = null,
    pinVerifyDelayMs: Long = PIN_VERIFY_DELAY_MS
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val isInitialized = remember { mutableStateOf(crypto.isInitialized()) }

    if (!isInitialized.value) {
        OnboardingFlow(
            crypto = crypto,
            onComplete = onUnlocked
        )
        return
    }

    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var biometricPromptActive by remember { mutableStateOf(false) }
    var autoBiometricAttempted by rememberSaveable { mutableStateOf(false) }

    val biometricStatus = remember(biometricStatusOverride) {
        biometricStatusOverride ?: getBiometricStatus(context)
    }
    val biometricAvailable = biometricStatus == BiometricStatus.AVAILABLE
    val unlockMode = resolveLockScreenUnlockMode(
        biometryOnly = crypto.biometryOnly,
        biometricStatus = biometricStatus
    )
    val effectiveBiometricEnabled = crypto.biometricEnabled || crypto.biometryOnly

    fun launchBiometric(showUnavailableToast: Boolean = false) {
        if (biometricPromptActive) return
        if (activity.isFinishing || activity.isDestroyed) return
        if (!biometricAvailable) {
            if (showUnavailableToast) {
                val messageRes = if (crypto.biometryOnly &&
                    biometricStatus == BiometricStatus.TEMPORARILY_UNAVAILABLE
                ) {
                    R.string.biometry_only_temp_unavailable
                } else {
                    R.string.biometric_unavailable
                }
                Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_SHORT).show()
            }
            return
        }

        biometricPromptActive = true
        val launched = launchBiometricPrompt(
            activity = activity,
            title = context.getString(R.string.biometric_title),
            subtitle = context.getString(R.string.biometric_subtitle),
            negativeButtonText = if (crypto.biometryOnly) {
                context.getString(R.string.cancel)
            } else {
                context.getString(R.string.biometric_negative)
            },
            onSuccess = {
                biometricPromptActive = false
                SecureSession.reset()
                onUnlocked()
            },
            onError = { errorCode, errString ->
                biometricPromptActive = false
                if (crypto.biometryOnly &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_CANCELED &&
                    errString.isNotBlank()
                ) {
                    error = errString.toString()
                }
            }
        )
        if (!launched) {
            biometricPromptActive = false
        }
    }

    LaunchedEffect(effectiveBiometricEnabled, biometricAvailable, activity, windowInfo) {
        if (!effectiveBiometricEnabled || !biometricAvailable || autoBiometricAttempted) return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (autoBiometricAttempted) return@repeatOnLifecycle
            val focused = withTimeoutOrNull(BIOMETRIC_WINDOW_FOCUS_TIMEOUT_MS) {
                snapshotFlow { windowInfo.isWindowFocused || activity.hasWindowFocus() }
                    .first { it }
            } == true
            val focusWaitTimedOut = !focused
            if (focusWaitTimedOut) {
                delay(BIOMETRIC_AUTO_PROMPT_DELAY_MS)
            }
            if (
                canAutoLaunchBiometric(
                    biometricEnabled = effectiveBiometricEnabled,
                    autoAttempted = autoBiometricAttempted,
                    lifecycleState = activity.lifecycle.currentState,
                    isPromptActive = biometricPromptActive,
                    hasWindowFocus = focused || activity.hasWindowFocus(),
                    focusWaitTimedOut = focusWaitTimedOut
                )
            ) {
                autoBiometricAttempted = true
                launchBiometric()
            }
        }
    }

    fun submitPin() {
        if (verifying) return
        val lockout = crypto.getPinLockoutRemainingSeconds()
        when (validatePinInput(pin, lockout)) {
            PinInputValidation.EMPTY_OR_BLANK -> {
                error = context.getString(R.string.pin_required)
                return
            }
            PinInputValidation.LOCKED_OUT -> {
                error = context.getString(R.string.pin_lockout, lockout)
                return
            }
            PinInputValidation.VALID -> Unit
        }
        val submittedPin = pin
        verifying = true
        scope.launch {
            val delayMs = pinVerifyDelayMs.coerceAtLeast(0L)
            if (delayMs > 0L) {
                delay(delayMs)
            }
            val ok = withContext(Dispatchers.Default) { crypto.verifyPin(submittedPin) }
            verifying = false
            if (ok) {
                SecureSession.reset()
                onUnlocked()
            } else {
                val remaining = crypto.getPinLockoutRemainingSeconds()
                error = if (remaining > 0L) {
                    context.getString(R.string.pin_lockout, remaining)
                } else {
                    context.getString(R.string.wrong_pin)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space4, vertical = KapsulaDimens.space4),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(KapsulaDimens.cornerLarge)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        Text(
            if (unlockMode == LockScreenUnlockMode.BIOMETRY_ONLY ||
                unlockMode == LockScreenUnlockMode.BIOMETRY_ONLY_TEMP_UNAVAILABLE
            ) {
                stringResource(R.string.unlock_biometry_only_subtitle)
            } else {
                stringResource(R.string.unlock_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(KapsulaDimens.space4))

        when (unlockMode) {
            LockScreenUnlockMode.BIOMETRY_ONLY,
            LockScreenUnlockMode.BIOMETRY_ONLY_TEMP_UNAVAILABLE -> {
                if (unlockMode == LockScreenUnlockMode.BIOMETRY_ONLY_TEMP_UNAVAILABLE) {
                    StatusBanner(text = stringResource(R.string.biometry_only_temp_unavailable))
                    Spacer(Modifier.height(KapsulaDimens.space3))
                }
                error?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(KapsulaDimens.space3))
                }
                Button(
                    onClick = {
                        error = null
                        launchBiometric(showUnavailableToast = true)
                    },
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(KapsulaDimens.space2))
                    ButtonLabel(stringResource(R.string.unlock_biometrics))
                }
            }
            LockScreenUnlockMode.PIN_AND_OPTIONAL_BIOMETRIC,
            LockScreenUnlockMode.BIOMETRY_ONLY_PIN_FALLBACK -> {
                if (unlockMode == LockScreenUnlockMode.BIOMETRY_ONLY_PIN_FALLBACK) {
                    val fallbackMsg = if (biometricStatus == BiometricStatus.NONE_ENROLLED) {
                        stringResource(R.string.biometry_only_none_enrolled_fallback)
                    } else {
                        stringResource(R.string.biometry_only_no_hardware_fallback)
                    }
                    StatusBanner(text = fallbackMsg)
                    Spacer(Modifier.height(KapsulaDimens.space3))
                }
                PasswordTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12) pin = it; error = null },
                    label = { Text(stringResource(R.string.pin_field_label)) },
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                    keyboardActions = KeyboardActions(onDone = { submitPin() }),
                    enabled = !verifying,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { message ->
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                Button(
                    onClick = { submitPin() },
                    enabled = !verifying,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(stringResource(R.string.unlock_button))
                }
                if (unlockMode == LockScreenUnlockMode.PIN_AND_OPTIONAL_BIOMETRIC &&
                    crypto.biometricEnabled &&
                    biometricAvailable
                ) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    OutlinedButton(
                        onClick = { launchBiometric(showUnavailableToast = true) },
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = KapsulaDimens.touchTarget)
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(KapsulaDimens.space2))
                        ButtonLabel(stringResource(R.string.unlock_fingerprint))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingFlow(
    crypto: CryptoManager,
    onComplete: () -> Unit
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 0 = choose create/restore, 1 = mandatory vault password, 2 = save encrypted key, 3 = set PIN
    var step by rememberSaveable { mutableIntStateOf(0) }
    var protectedKeyDisplay by rememberSaveable { mutableStateOf("") }
    var vaultPassword1 by rememberSaveable { mutableStateOf("") }
    var vaultPassword2 by rememberSaveable { mutableStateOf("") }
    var isLegacyKeyRestore by rememberSaveable { mutableStateOf(false) }
    var cameFromEncryptedRestore by rememberSaveable { mutableStateOf(false) }
    var importKeyText by rememberSaveable { mutableStateOf("") }
    var importPassword by rememberSaveable { mutableStateOf("") }
    var pin1 by rememberSaveable { mutableStateOf("") }
    var pin2 by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingKeyFileContent by remember { mutableStateOf<String?>(null) }

    SecureScreenEffect(enabled = step == 1 || step == 2)

    fun saveKeyWithFallback(content: String, fileName: String) {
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

    val saveKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        SecureSession.endHandoff()
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val pass = crypto.getVaultPassword() ?: vaultPassword1.trim().ifEmpty { null }
            val content = pendingKeyFileContent ?: withContext(Dispatchers.Default) {
                crypto.buildKeyBackupFileContent(pass)
            }
            if (content == null) {
                Toast.makeText(context, context.getString(R.string.key_save_failed, "empty key"), Toast.LENGTH_LONG).show()
                return@launch
            }
            val bytes = content.toByteArray(Charsets.UTF_8)
            StreamingSafWriter.writeBytes(context, uri, bytes)
                .onSuccess {
                    Toast.makeText(context, context.getString(R.string.key_saved_to_file), Toast.LENGTH_SHORT).show()
                }
                .onFailure {
                    saveKeyWithFallback(content, "kapsula-key.enc.txt")
                }
        }
    }

    val loadKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        SecureSession.endHandoff()
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error(context.getString(R.string.err_read_file))
                }
            }
            result.onSuccess { text ->
                importKeyText = OpenSslCrypto.extractKeyLine(text)
                error = null
                Toast.makeText(context, context.getString(R.string.key_loaded_from_file), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                error = context.getString(R.string.error_prefix, err.message ?: "")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space4, vertical = KapsulaDimens.space4),
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(Modifier.height(KapsulaDimens.space3))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        Text(
            stringResource(R.string.welcome_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(KapsulaDimens.space3))
        if (step == 0) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.onboarding_roles_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(KapsulaDimens.space3)
                )
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space4))

        when (step) {
            0 -> {
                Button(
                    onClick = {
                        isLegacyKeyRestore = false
                        cameFromEncryptedRestore = false
                        vaultPassword1 = ""
                        vaultPassword2 = ""
                        error = null
                        step = 1
                    },
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(stringResource(R.string.create_new_vault))
                }
                Spacer(Modifier.height(KapsulaDimens.space4))
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                        Text(
                            stringResource(R.string.existing_key_prompt),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedTextField(
                            value = importKeyText,
                            onValueChange = { importKeyText = it; error = null },
                            label = { Text(stringResource(R.string.paste_key_label)) },
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            modifier = Modifier.fillMaxWidth()
                        )
                        val needsPassword = OpenSslCrypto.isEncryptedKeyFormat(importKeyText)
                        if (needsPassword) {
                            Spacer(Modifier.height(KapsulaDimens.space2))
                            PasswordTextField(
                                value = importPassword,
                                onValueChange = { importPassword = it; error = null },
                                label = { Text(stringResource(R.string.key_password_unlock_label)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (error != null) {
                            Spacer(Modifier.height(KapsulaDimens.space2))
                            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            onClick = {
                                SecureSession.beginHandoff()
                                runCatching { loadKeyLauncher.launch(arrayOf("text/*", "*/*")) }
                                    .onFailure { err ->
                                        SecureSession.endHandoff()
                                        error = context.getString(R.string.error_prefix, err.message ?: "")
                                    }
                            },
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = KapsulaDimens.touchTarget)
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(KapsulaDimens.space2))
                            ButtonLabel(stringResource(R.string.load_key_from_file))
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                if (needsPassword && importPassword.isEmpty()) {
                                    error = context.getString(R.string.password_required_for_encrypted_key)
                                    return@OutlinedButton
                                }
                                busy = true
                                scope.launch {
                                    val ok = withContext(Dispatchers.Default) {
                                        crypto.importMasterKey(importKeyText, importPassword.ifEmpty { null })
                                    }
                                    busy = false
                                    if (ok) {
                                        error = null
                                        if (crypto.hasVaultPassword()) {
                                            cameFromEncryptedRestore = true
                                            step = 3
                                        } else {
                                            isLegacyKeyRestore = true
                                            cameFromEncryptedRestore = false
                                            vaultPassword1 = ""
                                            vaultPassword2 = ""
                                            step = 1
                                        }
                                    } else {
                                        error = context.getString(R.string.invalid_key_or_password)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = KapsulaDimens.touchTarget)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(KapsulaDimens.space2))
                            ButtonLabel(stringResource(R.string.restore_by_key))
                        }
                    }
                }
            }
            1 -> {
                Text(
                    stringResource(R.string.create_vault_password_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(KapsulaDimens.space2))
                Text(
                    if (isLegacyKeyRestore) {
                        stringResource(R.string.legacy_key_set_password_hint)
                    } else {
                        stringResource(R.string.create_vault_password_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(KapsulaDimens.space3))
                val onboardingPasswordsMismatch = isPasswordMismatch(vaultPassword1, vaultPassword2)
                PasswordTextField(
                    value = vaultPassword1,
                    onValueChange = { vaultPassword1 = it; error = null },
                    label = { Text(stringResource(R.string.vault_password_required_label)) },
                    isMismatch = onboardingPasswordsMismatch,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(KapsulaDimens.space2))
                PasswordTextField(
                    value = vaultPassword2,
                    onValueChange = { vaultPassword2 = it; error = null },
                    label = { Text(stringResource(R.string.vault_password_repeat_label)) },
                    isMismatch = onboardingPasswordsMismatch,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    TextButton(
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.CenterVertically),
                        onClick = {
                            isLegacyKeyRestore = false
                            error = null
                            step = 0
                        }
                    ) {
                        Text(stringResource(R.string.back))
                    }
                    Button(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            val trimmed = vaultPassword1.trim()
                            when {
                                !crypto.isValidVaultPassword(trimmed) -> {
                                    error = context.getString(R.string.vault_password_too_short)
                                }
                                vaultPassword1 != vaultPassword2 -> {
                                    error = context.getString(R.string.vault_password_mismatch)
                                }
                                else -> {
                                    busy = true
                                    error = null
                                    scope.launch {
                                        val protectedKey = withContext(Dispatchers.Default) {
                                            if (!isLegacyKeyRestore) {
                                                crypto.generateAndSaveNewMasterKey()
                                            }
                                            crypto.setVaultPassword(trimmed)
                                            crypto.exportPasswordProtectedKey(trimmed) ?: ""
                                        }
                                        protectedKeyDisplay = protectedKey
                                        busy = false
                                        step = 2
                                    }
                                }
                            }
                        }
                    ) {
                        ButtonLabel(stringResource(R.string.create_key_continue))
                    }
                }
            }
            2 -> {
                Text(
                    stringResource(R.string.save_key_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(KapsulaDimens.space3))
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        protectedKeyDisplay,
                        modifier = Modifier.padding(KapsulaDimens.space3),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    onClick = {
                        busy = true
                        scope.launch {
                            val pass = crypto.getVaultPassword() ?: vaultPassword1.trim()
                            val emailBody = withContext(Dispatchers.Default) {
                                crypto.buildKeyBackupEmailBody(context, pass, protectedKeyDisplay)
                                    ?: context.getString(R.string.key_backup_email_body, protectedKeyDisplay)
                            }
                            busy = false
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
                    },
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(stringResource(R.string.send_key_email))
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    onClick = {
                        busy = true
                        scope.launch {
                            val pass = crypto.getVaultPassword() ?: vaultPassword1.trim()
                            val content = withContext(Dispatchers.Default) {
                                crypto.buildKeyBackupFileContent(pass, protectedKeyDisplay)
                                    ?: "$protectedKeyDisplay\n"
                            }
                            pendingKeyFileContent = content
                            busy = false
                            val fileName = "kapsula-key.enc.txt"
                            SecureSession.beginHandoff()
                            runCatching { saveKeyLauncher.launch(fileName) }
                                .onFailure {
                                    SecureSession.endHandoff()
                                    saveKeyWithFallback(content, fileName)
                                }
                        }
                    },
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(stringResource(R.string.save_key_to_file))
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                Button(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    onClick = {
                        error = null
                        step = 3
                    },
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(stringResource(R.string.key_saved_continue))
                }
            }
            3 -> {
                Text(
                    stringResource(R.string.set_pin_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(KapsulaDimens.space3))
                val pinsMismatch = isPasswordMismatch(pin1, pin2)
                PasswordTextField(
                    value = pin1,
                    onValueChange = { if (it.length <= 12) pin1 = it; error = null },
                    label = { Text(stringResource(R.string.pin_label)) },
                    keyboardType = KeyboardType.NumberPassword,
                    isMismatch = pinsMismatch,
                    modifier = Modifier.fillMaxWidth()
                )
                if (shouldShowShortPinWarning(pin1)) {
                    Spacer(Modifier.height(KapsulaDimens.space1))
                    PinLengthWarningText(
                        modifier = Modifier.testTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                PasswordTextField(
                    value = pin2,
                    onValueChange = { if (it.length <= 12) pin2 = it; error = null },
                    label = { Text(stringResource(R.string.pin_repeat_label)) },
                    keyboardType = KeyboardType.NumberPassword,
                    isMismatch = pinsMismatch,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    TextButton(
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.CenterVertically),
                        onClick = {
                            error = null
                            step = if (cameFromEncryptedRestore) 0 else 2
                        }
                    ) {
                        Text(stringResource(R.string.back))
                    }
                    Button(
                        enabled = !busy,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .heightIn(min = KapsulaDimens.touchTarget),
                        onClick = {
                            when {
                                pin1.length < 4 -> error = context.getString(R.string.pin_too_short)
                                pin1 != pin2 -> error = context.getString(R.string.pin_mismatch)
                                else -> {
                                    busy = true
                                    scope.launch {
                                        withContext(Dispatchers.Default) {
                                            crypto.setPin(pin1)
                                        }
                                        busy = false
                                        onComplete()
                                    }
                                }
                            }
                        }
                    ) {
                        ButtonLabel(stringResource(R.string.finish))
                    }
                }
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space4))
    }
}
