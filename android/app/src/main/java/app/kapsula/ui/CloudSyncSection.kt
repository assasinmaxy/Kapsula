package app.kapsula.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.CloudAccountInfo
import app.kapsula.data.repo.CloudBillingPeriod
import app.kapsula.data.repo.CloudErrorCode
import app.kapsula.data.repo.CloudPlanPricing
import app.kapsula.data.repo.CloudPlansResponse
import app.kapsula.data.repo.CloudSyncException
import app.kapsula.data.repo.SyncStatus
import app.kapsula.data.repo.VaultRepository
import app.kapsula.data.repo.formatRubPeriodPrice
import app.kapsula.security.SecureSession
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val CLOUD_CONSENT_CHECKBOX_TAG = "cloud_consent_checkbox"
internal const val CLOUD_PRIVACY_POLICY_LINK_TAG = "cloud_privacy_policy_link"
internal const val CLOUD_TERMS_LINK_TAG = "cloud_terms_link"
internal const val CLOUD_DELETE_ACCOUNT_BUTTON_TAG = "cloud_delete_account_button"
internal const val CLOUD_PLAN_CARD_TAG = "cloud_plan_card"
internal const val CLOUD_PLAN_PERIOD_MONTH_TAG = "cloud_plan_period_month"
internal const val CLOUD_PLAN_PERIOD_YEAR_TAG = "cloud_plan_period_year"
internal const val CLOUD_PLAN_OPTION_BASIC_TAG = "cloud_plan_option_basic"
internal const val CLOUD_PLAN_OPTION_PRO_TAG = "cloud_plan_option_pro"
internal const val CLOUD_PLAN_SUBSCRIBE_BUTTON_TAG = "cloud_plan_subscribe_button"

private enum class CloudAuthStep {
    SIGN_IN,
    REGISTER,
    VERIFY_CODE,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudSyncPanel(
    crypto: CryptoManager,
    repo: VaultRepository,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onStatusMessage: (String?) -> Unit,
    embedded: Boolean = false,
    connectionStatus: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isSignedIn by remember { mutableStateOf(crypto.cloudDeviceToken.isNotBlank()) }
    var accountInfo by remember { mutableStateOf<CloudAccountInfo?>(null) }
    var plansResponse by remember { mutableStateOf<CloudPlansResponse?>(null) }
    var billingDisabled by remember { mutableStateOf(false) }
    var billingLoading by remember { mutableStateOf(false) }
    var billingError by remember { mutableStateOf<String?>(null) }
    var pendingPaymentReturn by remember { mutableStateOf(false) }
    var lastSyncAt by remember { mutableStateOf(crypto.cloudLastSyncAt) }
    val syncStatus by repo.cloudSyncStatus.collectAsState()
    val unsyncedCount by repo.observeUnsyncedCount().collectAsState(initial = 0)
    var authStep by remember { mutableStateOf(CloudAuthStep.SIGN_IN) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var email by remember { mutableStateOf(crypto.cloudEmail) }
    var password by remember { mutableStateOf("") }
    var repeatPassword by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var consentAccepted by remember { mutableStateOf(false) }

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) {
            lastSyncAt = crypto.cloudLastSyncAt
            // Account refresh runs on Dispatchers.IO inside the repository, so it
            // never blocks composition. Plans are fetched lazily only after the
            // account request succeeds (pricing is only needed for the signed-in
            // plan card); failures to load plans are non-fatal and keep the
            // purchase controls hidden until pricing is available.
            repo.cloudGetAccount()
                .onSuccess { info ->
                    accountInfo = info
                    lastSyncAt = crypto.cloudLastSyncAt
                    repo.cloudGetPlans()
                        .onSuccess { plans ->
                            plansResponse = plans
                        }
                        .onFailure { err ->
                            if ((err as? CloudSyncException)?.code == CloudErrorCode.BILLING_DISABLED) {
                                billingDisabled = true
                            }
                        }
                }
                .onFailure { err ->
                    onStatusMessage(repo.formatCloudError(err))
                }
        } else {
            accountInfo = null
            plansResponse = null
            billingDisabled = false
            billingError = null
            pendingPaymentReturn = false
            lastSyncAt = crypto.cloudLastSyncAt
        }
    }

    DisposableEffect(lifecycleOwner, isSignedIn) {
        val observer = LifecycleEventObserver { _, event ->
            // Refresh the account when the user returns to the app (e.g. after
            // paying in the browser). Only refresh once an account was already
            // loaded so the initial resume does not duplicate the LaunchedEffect
            // request and signed-out screens never touch the network.
            if (event == Lifecycle.Event.ON_RESUME && isSignedIn && accountInfo != null) {
                val returnedFromCheckout = pendingPaymentReturn
                if (returnedFromCheckout) {
                    pendingPaymentReturn = false
                    SecureSession.endHandoff()
                }
                scope.launch {
                    repo.cloudGetAccount()
                        .onSuccess { refreshed ->
                            accountInfo = refreshed
                            lastSyncAt = crypto.cloudLastSyncAt
                            if (returnedFromCheckout) {
                                onStatusMessage(null)
                            }
                        }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (isSignedIn) {
        CloudAccountCard(
            account = accountInfo,
            plans = plansResponse,
            emailFallback = crypto.cloudEmail,
            lastSyncAt = lastSyncAt,
            syncStatus = syncStatus,
            unsyncedCount = unsyncedCount,
            connectionStatus = connectionStatus,
            busy = busy,
            billingDisabled = billingDisabled,
            billingLoading = billingLoading,
            billingError = billingError,
            onPurchasePlan = { planId, period ->
                billingLoading = true
                billingError = null
                onStatusMessage(null)
                scope.launch {
                    repo.cloudCreatePayment(planId, period)
                        .onSuccess { payment ->
                            val opened = runCatching {
                                SecureSession.beginHandoff()
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(payment.confirmationUrl))
                                )
                            }.isSuccess
                            if (opened) {
                                pendingPaymentReturn = true
                                onStatusMessage(context.getString(R.string.cloud_plan_payment_opening))
                            } else {
                                SecureSession.endHandoff()
                                billingError = context.getString(R.string.cloud_plan_payment_error)
                            }
                        }
                        .onFailure { err ->
                            if ((err as? CloudSyncException)?.code == CloudErrorCode.BILLING_DISABLED) {
                                billingDisabled = true
                                billingError = null
                            } else {
                                billingError = repo.formatCloudError(err)
                            }
                        }
                    billingLoading = false
                }
            },
            onSyncNow = {
                onBusyChange(true)
                scope.launch {
                    repo.syncCloudNow()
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
                consentAccepted = false
                authStep = CloudAuthStep.SIGN_IN
                onStatusMessage(null)
            },
            onDeleteAccount = {
                onBusyChange(true)
                onStatusMessage(null)
                scope.launch {
                    repo.cloudDeleteAccount()
                        .onSuccess {
                            isSignedIn = false
                            accountInfo = null
                            lastSyncAt = crypto.cloudLastSyncAt
                            password = ""
                            repeatPassword = ""
                            code = ""
                            consentAccepted = false
                            authStep = CloudAuthStep.SIGN_IN
                            onStatusMessage(context.getString(R.string.cloud_account_deleted))
                        }
                        .onFailure { err ->
                            onStatusMessage(repo.formatCloudError(err))
                        }
                    onBusyChange(false)
                }
            },
            embedded = embedded
        )
    } else {
        val authContainer: @Composable (@Composable () -> Unit) -> Unit = { inner ->
            if (embedded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    inner()
                }
            } else {
                KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                        inner()
                    }
                }
            }
        }
        authContainer {
            when (authStep) {
                    CloudAuthStep.SIGN_IN -> {
                        Text(
                            stringResource(R.string.cloud_sign_in),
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
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                if (email.isBlank()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    return@Button
                                }
                                if (password.isEmpty()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    return@Button
                                }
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
                            ButtonLabel(stringResource(R.string.cloud_sign_in))
                        }
                        Spacer(Modifier.height(KapsulaDimens.space1))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)
                        ) {
                            TextButton(onClick = {
                                onStatusMessage(null)
                                authStep = CloudAuthStep.REGISTER
                            }) {
                                Text(
                                    text = stringResource(R.string.cloud_register),
                                    softWrap = true
                                )
                            }
                            TextButton(onClick = {
                                onStatusMessage(null)
                                authStep = CloudAuthStep.FORGOT_PASSWORD
                            }) {
                                Text(
                                    text = stringResource(R.string.cloud_forgot_password),
                                    softWrap = true
                                )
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { consentAccepted = !consentAccepted }
                                .testTag(CLOUD_CONSENT_CHECKBOX_TAG)
                        ) {
                            Checkbox(
                                checked = consentAccepted,
                                onCheckedChange = { consentAccepted = it }
                            )
                            Text(
                                text = stringResource(R.string.cloud_consent_checkbox),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        // Stack legal links vertically with full width so long localized
                        // titles never wrap mid-word by 1-2 letters on narrow screens.
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TextButton(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(CLOUD_PRIVACY_POLICY_LINK_TAG),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KAPSULA_PRIVACY_POLICY_URL)))
                                    }
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.about_privacy_policy),
                                    softWrap = true,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            TextButton(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(CLOUD_TERMS_LINK_TAG),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KAPSULA_TERMS_URL)))
                                    }
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.about_terms_of_use),
                                    softWrap = true,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Spacer(Modifier.height(KapsulaDimens.space2))
                        Button(
                            enabled = !busy,
                            shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                when {
                                    email.isBlank() -> onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    password.isEmpty() -> onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    password != repeatPassword -> onStatusMessage(context.getString(R.string.cloud_password_mismatch))
                                    !consentAccepted -> onStatusMessage(context.getString(R.string.cloud_err_consent_required))
                                    else -> {
                                        onBusyChange(true)
                                        onStatusMessage(null)
                                        scope.launch {
                                            repo.cloudRegister(
                                                email = email,
                                                password = password,
                                                consentAccepted = consentAccepted,
                                                consentVersion = KAPSULA_LEGAL_VERSION
                                            )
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
                            ButtonLabel(stringResource(R.string.cloud_register))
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
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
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
                            ButtonLabel(stringResource(R.string.cloud_verify_code))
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
                            ButtonLabel(stringResource(R.string.cloud_resend_code))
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
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                if (email.isBlank()) {
                                    onStatusMessage(context.getString(R.string.cloud_enter_email))
                                    return@Button
                                }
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
                            ButtonLabel(stringResource(R.string.cloud_send_code))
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
                            contentPadding = KapsulaButtonContentPadding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                            onClick = {
                                when {
                                    code.length < 6 -> onStatusMessage(context.getString(R.string.cloud_enter_code))
                                    password.isEmpty() -> onStatusMessage(context.getString(R.string.cloud_enter_password))
                                    else -> {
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
                            ButtonLabel(stringResource(R.string.cloud_reset_password))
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
    onLogout: () -> Unit,
    onDeleteAccount: (() -> Unit)? = null,
    embedded: Boolean = false,
    connectionStatus: String? = null,
    plans: CloudPlansResponse? = null,
    billingDisabled: Boolean = false,
    billingLoading: Boolean = false,
    billingError: String? = null,
    onPurchasePlan: ((plan: String, period: CloudBillingPeriod) -> Unit)? = null
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val displayEmail = account?.email?.ifBlank { emailFallback } ?: emailFallback
    val expiresAt = account?.subscriptionExpiresAt
    val isActive = account?.subscriptionActive ?: (expiresAt == null || expiresAt > System.currentTimeMillis())
    val isExpired = expiresAt != null && !isActive
    val subscriptionText = when {
        expiresAt == null -> stringResource(R.string.cloud_subscription_never)
        isActive -> {
            val dateStr = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(expiresAt))
            stringResource(R.string.cloud_subscription_active, dateStr)
        }
        else -> stringResource(R.string.cloud_plan_expired)
    }
    val usedMb = formatBytesToMb(account?.storageUsedBytes ?: 0L)
    val limitMb = formatBytesToMb(account?.storageLimitBytes ?: app.kapsula.data.repo.DEFAULT_FREE_STORAGE_LIMIT_BYTES)
    val trafficUsedMb = formatBytesToMb(account?.trafficUsedBytes ?: 0L)
    val trafficLimitMb = formatBytesToMb(account?.trafficLimitBytes ?: app.kapsula.data.repo.DEFAULT_FREE_TRAFFIC_LIMIT_BYTES)
    val trafficWindowDays = account?.trafficWindowDays ?: app.kapsula.data.repo.DEFAULT_TRAFFIC_WINDOW_DAYS
    val lastSyncText = if (lastSyncAt > 0L) {
        val formatted = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastSyncAt))
        stringResource(R.string.cloud_last_sync, formatted)
    } else {
        stringResource(R.string.cloud_never_synced)
    }

    val cardContainer: @Composable (@Composable () -> Unit) -> Unit = { inner ->
        if (embedded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                inner()
            }
        } else {
            KapsulaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
                    inner()
                }
            }
        }
    }
    cardContainer {
        Text(
            text = displayEmail,
            style = MaterialTheme.typography.titleMedium
        )
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = subscriptionText,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    isExpired -> MaterialTheme.colorScheme.error
                    isActive -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            if (account != null) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                CloudPlanCard(
                    account = account,
                    plans = plans,
                    usedMb = usedMb,
                    limitMb = limitMb,
                    trafficUsedMb = trafficUsedMb,
                    trafficLimitMb = trafficLimitMb,
                    trafficWindowDays = trafficWindowDays,
                    busy = busy,
                    billingDisabled = billingDisabled,
                    billingLoading = billingLoading,
                    billingError = billingError,
                    onPurchasePlan = onPurchasePlan
                )
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            Button(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = KapsulaDimens.touchTarget)
                    .testTag(SYNC_NOW_BUTTON_TAG),
                onClick = onSyncNow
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
                unsyncedCount = unsyncedCount
            )
            Spacer(Modifier.height(KapsulaDimens.space2))
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget),
                onClick = onLogout
            ) {
                ButtonLabel(stringResource(R.string.cloud_logout))
            }
            if (onDeleteAccount != null) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    contentPadding = KapsulaButtonContentPadding,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KapsulaDimens.touchTarget)
                        .testTag(CLOUD_DELETE_ACCOUNT_BUTTON_TAG),
                    onClick = { showDeleteConfirm = true }
                ) {
                    ButtonLabel(stringResource(R.string.cloud_delete_account))
                }
            }
            if (showDeleteConfirm && onDeleteAccount != null) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirm = false },
                    title = { Text(stringResource(R.string.cloud_delete_account_title)) },
                    text = { Text(stringResource(R.string.cloud_delete_account_message)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showDeleteConfirm = false
                                onDeleteAccount()
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(R.string.cloud_delete_account_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteConfirm = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                )
            }
            Spacer(Modifier.height(KapsulaDimens.space2))
            CollapsibleNote(
                title = stringResource(R.string.sync_technical_cloud_title),
                headerTestTag = CLOUD_TECH_SPOILER_HEADER_TAG,
                contentTestTag = CLOUD_TECH_SPOILER_CONTENT_TAG
            ) {
                Text(
                    text = stringResource(R.string.cloud_storage_usage, usedMb, limitMb),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.cloud_traffic_usage, trafficWindowDays, trafficUsedMb, trafficLimitMb),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = lastSyncText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val devices = account?.devices.orEmpty()
                if (devices.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.cloud_devices_title),
                        style = MaterialTheme.typography.labelLarge
                    )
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
                                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                                    contentPadding = KapsulaButtonContentPadding
                                ) {
                                    ButtonLabel(stringResource(R.string.cloud_revoke_device))
                                }
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun localizedPlanName(planId: String): String = when (planId.lowercase()) {
    "basic" -> stringResource(R.string.cloud_plan_basic)
    "pro" -> stringResource(R.string.cloud_plan_pro)
    "free" -> stringResource(R.string.cloud_plan_free)
    else -> planId.replaceFirstChar { it.uppercase() }
}

@Composable
fun CloudPlanCard(
    account: CloudAccountInfo,
    plans: CloudPlansResponse?,
    usedMb: String,
    limitMb: String,
    trafficUsedMb: String,
    trafficLimitMb: String,
    trafficWindowDays: Int,
    busy: Boolean,
    billingDisabled: Boolean,
    billingLoading: Boolean,
    billingError: String?,
    onPurchasePlan: ((plan: String, period: CloudBillingPeriod) -> Unit)?
) {
    var selectedPlan by remember(account.plan) {
        mutableStateOf(if (account.plan.lowercase() == "pro") "pro" else "basic")
    }
    var selectedPeriod by remember { mutableStateOf(CloudBillingPeriod.MONTH) }
    val resolvedPricingByPlan: Map<String, CloudPlanPricing> = remember(plans, account.pricing) {
        buildMap {
            putAll(account.pricing)
            plans?.plans?.forEach { (id, info) ->
                if (info.pricing != null) put(id.lowercase(), info.pricing)
            }
        }
    }
    val expiresAt = account.subscriptionExpiresAt
    val isActive = account.subscriptionActive
    val isExpired = expiresAt != null && !isActive
    val periodSuffix = when (selectedPeriod) {
        CloudBillingPeriod.MONTH -> stringResource(R.string.cloud_plan_per_month_suffix)
        CloudBillingPeriod.YEAR -> stringResource(R.string.cloud_plan_per_year_suffix)
    }

    KapsulaCard(modifier = Modifier.fillMaxWidth().testTag(CLOUD_PLAN_CARD_TAG)) {
        Column(modifier = Modifier.padding(KapsulaDimens.space3)) {
            Text(
                text = stringResource(R.string.cloud_plan_current, localizedPlanName(account.plan)),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (expiresAt != null) {
                Spacer(Modifier.height(KapsulaDimens.space1))
                if (isExpired) {
                    Text(
                        text = stringResource(R.string.cloud_plan_expired),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    val dateStr = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
                        .format(Date(expiresAt))
                    Text(
                        text = stringResource(R.string.cloud_plan_expires, dateStr),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(KapsulaDimens.space1))
            Text(
                text = stringResource(R.string.cloud_plan_storage, usedMb, limitMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.cloud_plan_traffic, trafficWindowDays, trafficUsedMb, trafficLimitMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!billingDisabled && onPurchasePlan != null && resolvedPricingByPlan.isNotEmpty()) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                HorizontalDivider()
                Spacer(Modifier.height(KapsulaDimens.space2))
                Text(
                    text = stringResource(R.string.cloud_plan_choose_period),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(enabled = !busy && !billingLoading) {
                                selectedPeriod = CloudBillingPeriod.MONTH
                            }
                            .testTag(CLOUD_PLAN_PERIOD_MONTH_TAG)
                    ) {
                        RadioButton(
                            selected = selectedPeriod == CloudBillingPeriod.MONTH,
                            onClick = { selectedPeriod = CloudBillingPeriod.MONTH },
                            enabled = !busy && !billingLoading
                        )
                        Text(
                            text = stringResource(R.string.cloud_plan_month),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.width(KapsulaDimens.space2))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(enabled = !busy && !billingLoading) {
                                selectedPeriod = CloudBillingPeriod.YEAR
                            }
                            .testTag(CLOUD_PLAN_PERIOD_YEAR_TAG)
                    ) {
                        RadioButton(
                            selected = selectedPeriod == CloudBillingPeriod.YEAR,
                            onClick = { selectedPeriod = CloudBillingPeriod.YEAR },
                            enabled = !busy && !billingLoading
                        )
                        Text(
                            text = stringResource(R.string.cloud_plan_year),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Spacer(Modifier.height(KapsulaDimens.space2))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    listOf("basic", "pro").forEach { planId ->
                        val planPricing = resolvedPricingByPlan[planId]
                        val optionTag = if (planId == "basic") CLOUD_PLAN_OPTION_BASIC_TAG else CLOUD_PLAN_OPTION_PRO_TAG
                        val priceLabel = planPricing?.let { p ->
                            val kop = if (selectedPeriod == CloudBillingPeriod.MONTH) p.monthKop else p.yearKop
                            formatRubPeriodPrice(kop, periodSuffix)
                        }
                        KapsulaCard(
                            selected = selectedPlan == planId,
                            onClick = { if (!busy && !billingLoading) selectedPlan = planId },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(optionTag)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(KapsulaDimens.space2),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = localizedPlanName(planId),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                val planLimits = plans?.plans?.get(planId)
                                if (planLimits != null) {
                                    Text(
                                        text = stringResource(
                                            R.string.cloud_plan_option_storage,
                                            formatBytesToMb(planLimits.storageLimitBytes)
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.cloud_plan_option_traffic,
                                            formatBytesToMb(planLimits.trafficLimitBytes)
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                if (priceLabel != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = priceLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
                val selectedPricing = resolvedPricingByPlan[selectedPlan]
                if (selectedPricing != null) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    val actionRes = if (account.plan.lowercase() == "free" || isExpired) {
                        R.string.cloud_plan_subscribe
                    } else {
                        R.string.cloud_plan_renew
                    }
                    Button(
                        onClick = { onPurchasePlan(selectedPlan, selectedPeriod) },
                        enabled = !busy && !billingLoading,
                        contentPadding = KapsulaButtonContentPadding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = KapsulaDimens.touchTarget)
                            .testTag(CLOUD_PLAN_SUBSCRIBE_BUTTON_TAG),
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall)
                    ) {
                        if (billingLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            ButtonLabel(stringResource(actionRes))
                        }
                    }
                }
                if (billingError != null) {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    StatusBanner(text = billingError, isError = true)
                }
            } else if (billingDisabled) {
                Spacer(Modifier.height(KapsulaDimens.space2))
                StatusBanner(text = stringResource(R.string.cloud_plan_billing_unavailable))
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
                contentPadding = KapsulaButtonContentPadding,
                modifier = Modifier.fillMaxWidth().heightIn(min = KapsulaDimens.touchTarget)
            ) {
                ButtonLabel(stringResource(R.string.battery_opt_action))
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
