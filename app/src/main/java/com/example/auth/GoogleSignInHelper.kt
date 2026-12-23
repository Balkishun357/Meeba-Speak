package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.diagnostics.DiagnosticSanitizer
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val AUTH_LOG_TAG = "MeebaAuth"
private const val AUTO_SIGN_IN_TIMEOUT_MS = 4_000L
private const val WEB_CLIENT_ID_SUFFIX = ".apps.googleusercontent.com"

sealed interface GoogleSignInOutcome {
    data class Cancelled(val diagnosticCode: String) : GoogleSignInOutcome
    data class Error(val userMessage: String, val diagnosticCode: String) : GoogleSignInOutcome
}

internal tailrec fun Context?.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

internal fun classifyCredentialCancellation(rawErrorMessage: CharSequence?): GoogleSignInOutcome {
    val msg = rawErrorMessage?.toString().orEmpty().trim()
    val lower = msg.lowercase()
    return when {
        lower.contains("28444") ||
            lower.contains("developer console") ||
            lower.contains("sha") ||
            lower.contains("not registered") ||
            lower.contains("misconfigur") ||
            lower.contains("oauth") ||
            lower.contains("client id") ->
            GoogleSignInOutcome.Error(
                userMessage = "Google Sign-In configuration mismatch (OAuth/SHA-1). Please verify Firebase Auth setup for this build.",
                diagnosticCode = "CONFIG_MISMATCH"
            )

        lower.contains("reauth") ||
            lower.contains("caller is not allowed") ||
            lower.contains("not allowed") ||
            lower.contains("[16]") ||
            lower == "16" ->
            GoogleSignInOutcome.Error(
                userMessage = "Google Play Services could not verify this app or account (reauth/configuration error). Please check Play Services and Firebase SHA-1 settings.",
                diagnosticCode = "REAUTH_OR_CALLER_ERROR"
            )

        lower.contains("network") ||
            lower.contains("timeout") ||
            lower.contains("unreachable") ||
            lower.contains("offline") ->
            GoogleSignInOutcome.Error(
                userMessage = "Network error while opening Google Sign-In. Please check your internet connection and try again.",
                diagnosticCode = "NETWORK_ERROR"
            )

        lower.contains("rate") ||
            lower.contains("too many") ||
            lower.contains("quota") ||
            lower.contains("blocked") ->
            GoogleSignInOutcome.Error(
                userMessage = "Google Sign-In is temporarily paused due to repeated requests. Please wait a moment and try again.",
                diagnosticCode = "RATE_LIMITED"
            )

        else -> GoogleSignInOutcome.Cancelled("USER_CANCELLED")
    }
}

internal fun classifyAuthThrowable(error: Throwable): GoogleSignInOutcome = when (error) {
    is GetCredentialCancellationException ->
        classifyCredentialCancellation(error.errorMessage ?: error.message)

    is NoCredentialException ->
        GoogleSignInOutcome.Error(
            userMessage = "No Google account is available for sign-in on this device. Add a Google account in Settings and try again.",
            diagnosticCode = "NO_CREDENTIAL"
        )

    is GetCredentialUnsupportedException ->
        GoogleSignInOutcome.Error(
            userMessage = "Google Sign-In via Credential Manager is not supported on this device.",
            diagnosticCode = "UNSUPPORTED"
        )

    is GetCredentialProviderConfigurationException ->
        GoogleSignInOutcome.Error(
            userMessage = "Google Play Services Credential Manager is unavailable. Please update Google Play Services.",
            diagnosticCode = "PROVIDER_UNAVAILABLE"
        )

    is GetCredentialInterruptedException ->
        GoogleSignInOutcome.Error(
            userMessage = "Google Sign-In was interrupted. Please tap Sign in with Google again.",
            diagnosticCode = "INTERRUPTED"
        )

    is GetCredentialException -> {
        val detail = error.errorMessage?.toString()?.trim()?.take(120).orEmpty()
        val suffix = if (detail.isNotEmpty()) " $detail" else ""
        GoogleSignInOutcome.Error(
            userMessage = "Unable to open Google Sign-In (${error.type}).$suffix",
            diagnosticCode = error.type
        )
    }

    is GoogleIdTokenParsingException ->
        GoogleSignInOutcome.Error(
            userMessage = "Received an invalid Google Sign-In response. Please try again.",
            diagnosticCode = "ID_TOKEN_PARSE_ERROR"
        )

    is FirebaseAuthException ->
        if (error.errorCode == "ERROR_USER_MISMATCH") {
            GoogleSignInOutcome.Error(
                userMessage = "That Google account does not match the currently signed-in parent account. Please select the same account to continue, or sign out first to switch accounts.",
                diagnosticCode = "ERROR_USER_MISMATCH"
            )
        } else {
            GoogleSignInOutcome.Error(
                userMessage = "Firebase sign-in failed (${error.errorCode}). Please try again.",
                diagnosticCode = error.errorCode
            )
        }

    else ->
        GoogleSignInOutcome.Error(
            userMessage = error.localizedMessage?.take(140) ?: "Sign-in failed. Please try again.",
            diagnosticCode = error::class.java.simpleName
        )
}

private fun checkPlayServicesBlockingError(activity: Activity): String? {
    val availability = GoogleApiAvailability.getInstance()
    val status = availability.isGooglePlayServicesAvailable(activity)
    val statusName = availability.getErrorString(status)
    Log.d(AUTH_LOG_TAG, "stage=play_services_check statusCode=$status statusName=$statusName")
    return when (status) {
        ConnectionResult.SUCCESS -> null
        ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED,
        ConnectionResult.SERVICE_UPDATING -> {
            Log.w(AUTH_LOG_TAG, "stage=play_services_update_warning statusCode=$status")
            null
        }
        ConnectionResult.SERVICE_MISSING ->
            "Google Play Services is missing on this device. Install or enable it to sign in with Google."
        ConnectionResult.SERVICE_DISABLED ->
            "Google Play Services is disabled. Enable it in Settings to sign in with Google."
        ConnectionResult.SERVICE_INVALID ->
            "Google Play Services on this device appears invalid or outdated. Update it to sign in with Google."
        else -> null
    }
}

private fun resolveWebClientId(context: Context): String? {
    return try {
        val clientId = context.getString(R.string.default_web_client_id).trim()
        val looksValid = clientId.isNotEmpty() && clientId.endsWith(WEB_CLIENT_ID_SUFFIX)
        Log.d(
            AUTH_LOG_TAG,
            "stage=client_id_resolved present=${clientId.isNotEmpty()} length=${clientId.length} webSuffixValid=$looksValid"
        )
        clientId.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        Log.e(AUTH_LOG_TAG, "stage=client_id_missing exception=${e::class.java.simpleName}")
        null
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
): Job? {
    Log.d(AUTH_LOG_TAG, "stage=auto_check_start")
    if (Firebase.auth.currentUser != null) {
        Log.d(AUTH_LOG_TAG, "stage=auto_check_existing_session hasUser=true")
        onAuthSuccess()
        return null
    }
    val activity = context.findHostActivity() ?: run {
        Log.w(AUTH_LOG_TAG, "stage=auto_check_activity_missing")
        onUnauthenticated()
        return null
    }
    val clientId = resolveWebClientId(context) ?: run {
        onUnauthenticated()
        return null
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    // Exactly one option per GetCredentialRequest for API 36 responsiveness.
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return scope.launch {
        try {
            val credential = withTimeout(AUTO_SIGN_IN_TIMEOUT_MS) {
                credentialManager.getCredential(activity, request).credential
            }
            Log.d(AUTH_LOG_TAG, "stage=auto_check_credential_received type=${credential.type}")
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Log.d(AUTH_LOG_TAG, "stage=auto_check_id_token_parsed present=${idToken.isNotBlank()}")
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                Log.d(AUTH_LOG_TAG, "stage=auto_check_firebase_success hasUser=${Firebase.auth.currentUser != null}")
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: TimeoutCancellationException) {
            // Prevents silent auto sign-in from leaving the Sign-In button stuck disabled.
            Log.w(AUTH_LOG_TAG, "stage=auto_check_timeout timeoutMs=$AUTO_SIGN_IN_TIMEOUT_MS")
            onUnauthenticated()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val detail = (e as? GetCredentialException)?.type ?: e::class.java.simpleName
            Log.d(AUTH_LOG_TAG, "stage=auto_check_unauthenticated reason=$detail")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit = {}
): Job? {
    Log.d(AUTH_LOG_TAG, "stage=button_clicked")
    val activity = context.findHostActivity() ?: run {
        Log.e(AUTH_LOG_TAG, "stage=activity_missing")
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return null
    }
    Log.d(AUTH_LOG_TAG, "stage=activity_resolved activity=${activity::class.java.simpleName}")

    checkPlayServicesBlockingError(activity)?.let { blockingError ->
        Log.e(AUTH_LOG_TAG, "stage=play_services_blocked")
        MeebaErrorReporter.report(
            IllegalStateException(blockingError),
            ErrorOriginContext(component = "GoogleSignIn", operation = "playServicesCheck")
        )
        onAuthError(blockingError)
        return null
    }

    val clientId = resolveWebClientId(context) ?: run {
        val msg = "Google Sign-In configuration is missing (default_web_client_id). Please verify Firebase setup."
        MeebaErrorReporter.report(
            IllegalStateException(msg),
            ErrorOriginContext(component = "GoogleSignIn", operation = "resolveWebClientId")
        )
        onAuthError(msg)
        return null
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    // Exactly one option per GetCredentialRequest for API 36+ responsiveness.
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    Log.d(AUTH_LOG_TAG, "stage=credential_request_created option=GetSignInWithGoogleOption")

    return scope.launch {
        try {
            Log.d(AUTH_LOG_TAG, "stage=credential_picker_launched")
            val credential = credentialManager.getCredential(activity, request).credential
            Log.d(AUTH_LOG_TAG, "stage=credential_received type=${credential.type}")

            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Log.d(AUTH_LOG_TAG, "stage=id_token_parsed present=${idToken.isNotBlank()}")
                if (idToken.isBlank()) {
                    Log.e(AUTH_LOG_TAG, "stage=id_token_blank")
                    onAuthError("Google Sign-In returned an empty ID token. Please try again.")
                    return@launch
                }
                Log.d(AUTH_LOG_TAG, "stage=firebase_sign_in_started")
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                Log.d(AUTH_LOG_TAG, "stage=firebase_sign_in_succeeded hasUser=${Firebase.auth.currentUser != null}")
                onAuthSuccess()
            } else {
                Log.e(AUTH_LOG_TAG, "stage=unexpected_credential_type type=${credential.type}")
                onAuthError("Unexpected credential type received (${credential.type}).")
            }
        } catch (e: GetCredentialCancellationException) {
            val outcome = classifyCredentialCancellation(e.errorMessage ?: e.message)
            when (outcome) {
                is GoogleSignInOutcome.Cancelled -> {
                    Log.w(
                        AUTH_LOG_TAG,
                        "stage=picker_cancelled code=${outcome.diagnosticCode} detail=${DiagnosticSanitizer.sanitize((e.errorMessage ?: e.message)?.toString(), 120)}"
                    )
                    onAuthCancelled()
                }
                is GoogleSignInOutcome.Error -> {
                    Log.e(
                        AUTH_LOG_TAG,
                        "stage=picker_failed_as_cancellation code=${outcome.diagnosticCode} detail=${DiagnosticSanitizer.sanitize((e.errorMessage ?: e.message)?.toString(), 120)}"
                    )
                    MeebaErrorReporter.report(
                        e,
                        ErrorOriginContext(component = "GoogleSignIn", operation = "credentialPicker", sessionPhase = outcome.diagnosticCode)
                    )
                    onAuthError(outcome.userMessage)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val outcome = classifyAuthThrowable(e)
            val code = (outcome as? GoogleSignInOutcome.Error)?.diagnosticCode ?: e::class.java.simpleName
            val userMsg = (outcome as? GoogleSignInOutcome.Error)?.userMessage
                ?: "Sign-in failed. Please try again."
            val extra = when (e) {
                is FirebaseAuthException -> "authCode=${e.errorCode}"
                is GetCredentialException -> "credType=${e.type}"
                else -> "class=${e::class.java.simpleName}"
            }
            Log.e(
                AUTH_LOG_TAG,
                "stage=sign_in_failed code=$code $extra message=${DiagnosticSanitizer.sanitize(e.message, 160)}"
            )
            MeebaErrorReporter.report(
                e,
                ErrorOriginContext(component = "GoogleSignIn", operation = "firebaseSignIn", sessionPhase = code)
            )
            onAuthError(userMsg)
        }
    }
}

fun signOutFromGoogle(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onComplete: () -> Unit = {}
) {
    Log.d(AUTH_LOG_TAG, "stage=sign_out_started")
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
                Log.d(AUTH_LOG_TAG, "stage=credential_state_cleared")
            } catch (e: Exception) {
                Log.w(AUTH_LOG_TAG, "stage=credential_state_clear_failed class=${e::class.java.simpleName} message=${e.message?.take(120).orEmpty()}")
            } finally {
                Firebase.auth.signOut()
                Log.d(AUTH_LOG_TAG, "stage=firebase_signed_out")
                onComplete()
            }
        }
    }
}
