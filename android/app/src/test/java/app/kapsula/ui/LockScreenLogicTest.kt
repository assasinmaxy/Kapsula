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
    fun biometricAutoLaunchWaitsForResumedAndPreventsDuplicates() {
        assertEquals(200L, BIOMETRIC_AUTO_PROMPT_DELAY_MS)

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
}
