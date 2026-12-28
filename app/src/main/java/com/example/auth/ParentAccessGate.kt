package com.example.auth

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.example.R
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

private const val TAG = "MeebaParentGate"

/**
 * Real guardian access-control helper for Parent Hub entry and sensitive operations.
 *
 * Security model:
 * - Never relies on a hardcoded PIN, bypassable math puzzle, OR shared device PIN.
 * - A child who knows the family phone/tablet PIN MUST NOT be able to impersonate a guardian.
 * - Real Firebase + Google Account authentication establishes guardian identity once per sign-in
 *   session (persisted strictly for the signed-in UID until sign-out or account data reset),
 *   and re-verification is requested before signing out.
 */
object ParentAccessGate {

    const val UNLOCK_TTL_MS = 5 * 60 * 1000L // kept for pure TTL helper callers/tests
    const val REQUIRES_GUARDIAN_GOOGLE_REAUTH = true
    private const val PREFS_NAME = "meeba_guardian_session"
    private const val KEY_VERIFIED_UID = "verified_guardian_uid"
    private const val KEY_VERIFIED_AT_MS = "verified_guardian_at_ms"

    fun isGuardianVerifiedForUid(context: Context, uid: String?): Boolean {
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedUid = prefs.getString(KEY_VERIFIED_UID, null)
        return storedUid == cleanUid
    }

    fun markGuardianVerifiedForUid(
        context: Context,
        uid: String?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VERIFIED_UID, cleanUid)
            .putLong(KEY_VERIFIED_AT_MS, nowMs)
            .apply()
    }

    fun clearGuardianVerification(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_VERIFIED_UID)
            .remove(KEY_VERIFIED_AT_MS)
            .apply()
    }

    fun isSessionUnlocked(
        unlockedUntilMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = unlockedUntilMs > nowMs

    /**
     * Device lock credentials (PIN/Pattern/Password) may be shared with children on family devices
     * and therefore MUST NOT be treated as establishing parental identity.
     */
    fun canDevicePinEstablishGuardianIdentity(): Boolean = false

    /** Single policy gate checked before rendering Parent Hub, Parent Tools, or Safety Guard. */
    fun canAccessParentRoute(
        unlockedUntilMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = isSessionUnlocked(unlockedUntilMs, nowMs)

    fun hasDeviceCredential(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isDeviceSecure
    }

    @Deprecated(
        message = "Device PIN knowledge by a child cannot establish parental identity. Use reauthenticateGuardianWithGoogle() instead.",
        level = DeprecationLevel.WARNING
    )
    @Suppress("DEPRECATION")
    fun createDeviceCredentialIntent(
        context: Context,
        title: String,
        description: String
    ): Intent? {
        // Explicitly disabled for guardian identity verification.
        return null
    }

    /**
     * Real Firebase + Google Credential Manager re-authentication.
     * Verifies the authenticated user matches the currently signed-in guardian UID.
     */
    suspend fun reauthenticateGuardianWithGoogle(
        activity: Activity,
        credentialManager: CredentialManager
    ): Result<Unit> {
        val currentUser = Firebase.auth.currentUser
            ?: return Result.failure(IllegalStateException("No authenticated parent session found."))
        val expectedUid = currentUser.uid
        val webClientId = activity.getString(R.string.default_web_client_id).trim()
        if (webClientId.isBlank() || !webClientId.endsWith(".apps.googleusercontent.com")) {
            return Result.failure(IllegalStateException("Google authentication configuration is missing."))
        }

        return try {
            val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()

            val response = credentialManager.getCredential(
                request = request,
                context = activity
            )
            val credential = response.credential
            if (credential !is CustomCredential || credential.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Result.failure(IllegalStateException("Unexpected sign-in credential type."))
            }

            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val authCred = GoogleAuthProvider.getCredential(idToken, null)
            currentUser.reauthenticate(authCred).await()

            if (Firebase.auth.currentUser?.uid != expectedUid) {
                return Result.failure(IllegalStateException("Account mismatch. Please sign in with the parent account."))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val outcome = classifyAuthThrowable(e)
            if (outcome is GoogleSignInOutcome.Error) {
                MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext(
                        component = "ParentAccessGate",
                        operation = "reauthenticateGuardianWithGoogle",
                        sessionPhase = outcome.diagnosticCode
                    )
                )
            }
            val msg = when (outcome) {
                is GoogleSignInOutcome.Cancelled -> "Parent verification cancelled."
                is GoogleSignInOutcome.Error -> if (outcome.diagnosticCode == "ERROR_USER_MISMATCH") {
                    val hint = maskEmailForHint(currentUser.email)
                    if (hint != null) {
                        "Different Google account selected. Please choose the signed-in parent account ($hint) to unlock Parent Hub, or sign out first to switch accounts."
                    } else {
                        outcome.userMessage
                    }
                } else {
                    outcome.userMessage
                }
            }
            Log.w(TAG, "Guardian re-auth failed (${outcome::class.java.simpleName}, code=${(outcome as? GoogleSignInOutcome.Error)?.diagnosticCode ?: "CANCELLED"})")
            Result.failure(IllegalStateException(msg))
        }
    }

    internal fun maskEmailForHint(email: String?): String? {
        val clean = email?.trim().orEmpty()
        val at = clean.indexOf('@')
        if (at <= 0 || at == clean.lastIndex) return null
        val local = clean.substring(0, at)
        val domain = clean.substring(at + 1)
        val maskedLocal = if (local.length <= 2) "${local.first()}*" else "${local.take(2)}***${local.last()}"
        return "$maskedLocal@$domain"
    }
}
