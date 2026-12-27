package app.kapsula.ui

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenLogicTest {

    @Test
    fun validatePinInputRejectsEmptyAndWhitespaceBeforeLockoutOrCrypto() {
        assertEquals(PinInputValidation.EMPTY_OR_BLANK, validatePinInput(""))
        assertEquals(PinInputValidation.EMPTY_OR_BLANK, validatePinInput("   "))
        assertEquals(PinInputValidation.EMPTY_OR_BLANK, validatePinInput("\t\n"))
        assertEquals(
            PinInputValidation.EMPTY_OR_BLANK,
            validatePinInput("", lockoutRemainingSeconds = 25L)
        )
    }

    @Test
    fun validatePinInputChecksLockoutAndAcceptsNonBlankPin() {
        assertEquals(
            PinInputValidation.LOCKED_OUT,
            validatePinInput("1234", lockoutRemainingSeconds = 12L)
        )
        assertEquals(
            PinInputValidation.VALID,
            validatePinInput("1234", lockoutRemainingSeconds = 0L)
        )
    }

    @Test
    fun biometryOffKeepsPinAndOptionalBiometricForEveryStatus() {
        BiometricStatus.entries.forEach { status ->
            assertEquals(
                LockScreenUnlockMode.PIN_AND_OPTIONAL_BIOMETRIC,
                resolveLockScreenUnlockMode(biometryOnly = false, biometricStatus = status)
            )
        }
    }

    @Test
    fun biometryOnRequiresBiometricWhenAvailableAndFallsBackToPinOnlyWhenBiometryIsMissing() {
        assertEquals(
            LockScreenUnlockMode.BIOMETRY_ONLY,
            resolveLockScreenUnlockMode(
                biometryOnly = true,
                biometricStatus = BiometricStatus.AVAILABLE
            )
        )
        assertEquals(
            LockScreenUnlockMode.BIOMETRY_ONLY_TEMP_UNAVAILABLE,
            resolveLockScreenUnlockMode(
                biometryOnly = true,
                biometricStatus = BiometricStatus.TEMPORARILY_UNAVAILABLE
            )
        )
        assertEquals(
            LockScreenUnlockMode.BIOMETRY_ONLY_PIN_FALLBACK,
            resolveLockScreenUnlockMode(
                biometryOnly = true,
                biometricStatus = BiometricStatus.NONE_ENROLLED
            )
        )
        assertEquals(
            LockScreenUnlockMode.BIOMETRY_ONLY_PIN_FALLBACK,
            resolveLockScreenUnlockMode(
                biometryOnly = true,
                biometricStatus = BiometricStatus.NO_HARDWARE
            )
        )
    }

    @Test
    fun biometryOnlyOnboardingRequiresInitializedVaultUnaskedFlagAndAvailableBiometrics() {
        assertTrue(
            shouldShowBiometryOnlyOnboarding(
                isInitialized = true,
                alreadyAsked = false,
                biometricStatus = BiometricStatus.AVAILABLE
            )
        )
        assertFalse(
            shouldShowBiometryOnlyOnboarding(
                isInitialized = false,
                alreadyAsked = false,
                biometricStatus = BiometricStatus.AVAILABLE
            )
        )
        assertFalse(
            shouldShowBiometryOnlyOnboarding(
                isInitialized = true,
                alreadyAsked = true,
                biometricStatus = BiometricStatus.AVAILABLE
            )
        )
        BiometricStatus.entries
            .filter { it != BiometricStatus.AVAILABLE }
            .forEach { status ->
                assertFalse(
                    shouldShowBiometryOnlyOnboarding(
                        isInitialized = true,
                        alreadyAsked = false,
                        biometricStatus = status
                    )
                )
            }
    }

    @Test
    fun biometricAutoLaunchWaitsForResumedAndPreventsDuplicates() {
        assertEquals(200L, BIOMETRIC_AUTO_PROMPT_DELAY_MS)
        assertEquals(1_500L, BIOMETRIC_WINDOW_FOCUS_TIMEOUT_MS)

        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.INITIALIZED,
                isPromptActive = false
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.CREATED,
                isPromptActive = false
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.STARTED,
                isPromptActive = false
            )
        )

        assertTrue(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false
            )
        )

        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = false,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = true,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = true
            )
        )
    }

    @Test
    fun biometricAutoLaunchWaitsForWindowFocusWithTimeoutFallback() {
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false,
                hasWindowFocus = false,
                focusWaitTimedOut = false
            )
        )
        assertTrue(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false,
                hasWindowFocus = true,
                focusWaitTimedOut = false
            )
        )
        assertTrue(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false,
                hasWindowFocus = false,
                focusWaitTimedOut = true
            )
        )

        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = true,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false,
                hasWindowFocus = false,
                focusWaitTimedOut = true
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = true,
                hasWindowFocus = false,
                focusWaitTimedOut = true
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = false,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.RESUMED,
                isPromptActive = false,
                hasWindowFocus = false,
                focusWaitTimedOut = true
            )
        )
        assertFalse(
            canAutoLaunchBiometric(
                biometricEnabled = true,
                autoAttempted = false,
                lifecycleState = Lifecycle.State.STARTED,
                isPromptActive = false,
                hasWindowFocus = false,
                focusWaitTimedOut = true
            )
        )
    }

    @Test
    fun shouldShowShortPinWarningWarnsOnlyForLengthsFourAndFive() {
        assertFalse(shouldShowShortPinWarning(""))
        assertFalse(shouldShowShortPinWarning("1"))
        assertFalse(shouldShowShortPinWarning("12"))
        assertFalse(shouldShowShortPinWarning("123"))
        assertTrue(shouldShowShortPinWarning("1234"))
        assertTrue(shouldShowShortPinWarning("12345"))
        assertFalse(shouldShowShortPinWarning("123456"))
        assertFalse(shouldShowShortPinWarning("12345678"))
    }

    @Test
    fun pinVerifyDelayIsAtLeast1000Ms() {
        assertTrue(PIN_VERIFY_DELAY_MS >= 1_000L)
    }
}
