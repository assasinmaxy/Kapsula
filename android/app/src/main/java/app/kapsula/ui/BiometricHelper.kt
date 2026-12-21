package app.kapsula.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricStatus {
    AVAILABLE,
    NO_HARDWARE,
    NONE_ENROLLED,
    TEMPORARILY_UNAVAILABLE
}

internal const val BIOMETRIC_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

internal fun mapBiometricManagerCode(code: Int): BiometricStatus = when (code) {
    BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.AVAILABLE
    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NONE_ENROLLED
    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
    BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricStatus.NO_HARDWARE
    else -> BiometricStatus.TEMPORARILY_UNAVAILABLE
}

fun getBiometricStatus(context: Context): BiometricStatus {
    val manager = BiometricManager.from(context)
    return mapBiometricManagerCode(manager.canAuthenticate(BIOMETRIC_AUTHENTICATORS))
}

fun hasBiometricHardware(context: Context): Boolean =
    getBiometricStatus(context) != BiometricStatus.NO_HARDWARE

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

fun launchBiometricPrompt(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    negativeButtonText: String,
    onSuccess: () -> Unit,
    onError: (errorCode: Int, errString: CharSequence) -> Unit = { _, _ -> },
    onFailed: () -> Unit = {}
): Boolean {
    if (activity.isFinishing || activity.isDestroyed) return false
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errorCode, errString)
            }

            override fun onAuthenticationFailed() {
                onFailed()
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButtonText(negativeButtonText)
        .build()
    return runCatching {
        prompt.authenticate(info)
        true
    }.getOrElse {
        onError(-1, it.message ?: "")
        false
    }
}
