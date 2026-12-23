package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.auth.GoogleSignInOutcome
import com.example.auth.classifyAuthThrowable
import com.example.auth.classifyCredentialCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSignInDiagnosticsTest {

    @Test
    fun genuineUserCancellationReturnsCancelled() {
        val result = classifyCredentialCancellation("activity is cancelled by the user.")
        assertEquals(GoogleSignInOutcome.Cancelled("USER_CANCELLED"), result)
    }

    @Test
    fun developerConsoleShaErrorReturnedAsConfigMismatchInsteadOfSilentCancel() {
        val result = classifyCredentialCancellation("[28444] Developer console is not set up correctly.")
        assertTrue(result is GoogleSignInOutcome.Error)
        assertEquals("CONFIG_MISMATCH", (result as GoogleSignInOutcome.Error).diagnosticCode)
    }

    @Test
    fun reauthFailureReturnedAsActionableError() {
        val result = classifyCredentialCancellation("[16] Account reauth failed.")
        assertTrue(result is GoogleSignInOutcome.Error)
        assertEquals("REAUTH_OR_CALLER_ERROR", (result as GoogleSignInOutcome.Error).diagnosticCode)
    }

    @Test
    fun networkFailureInsideCancellationIsSurfaced() {
        val result = classifyCredentialCancellation("Network unreachable while contacting Play Services")
        assertTrue(result is GoogleSignInOutcome.Error)
        assertEquals("NETWORK_ERROR", (result as GoogleSignInOutcome.Error).diagnosticCode)
    }

    @Test
    fun credentialExceptionsMapToDistinctActionableCodes() {
        assertEquals(
            "NO_CREDENTIAL",
            (classifyAuthThrowable(NoCredentialException("none")) as GoogleSignInOutcome.Error).diagnosticCode
        )
        assertEquals(
            "UNSUPPORTED",
            (classifyAuthThrowable(GetCredentialUnsupportedException("no")) as GoogleSignInOutcome.Error).diagnosticCode
        )
        assertEquals(
            "PROVIDER_UNAVAILABLE",
            (classifyAuthThrowable(GetCredentialProviderConfigurationException("missing")) as GoogleSignInOutcome.Error).diagnosticCode
        )
        assertEquals(
            "INTERRUPTED",
            (classifyAuthThrowable(GetCredentialInterruptedException("interrupted")) as GoogleSignInOutcome.Error).diagnosticCode
        )
        assertEquals(
            "CONFIG_MISMATCH",
            (classifyAuthThrowable(GetCredentialCancellationException("OAuth client id mismatch")) as GoogleSignInOutcome.Error).diagnosticCode
        )
    }
}
