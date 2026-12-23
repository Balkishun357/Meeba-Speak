package com.example.messaging

import com.example.R
import com.example.data.AndroidSafetyNotificationDispatcher
import com.example.data.MeebaRepository
import com.example.data.SafetyEventKind
import com.example.data.SafetySeverity
import com.example.data.SafetySourceType
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Privacy-first FCM service bound strictly to the authenticated guardian account.
 *
 * Security guarantees:
 * - Never persists a token when signed out.
 * - Never logs raw FCM tokens or remote message payloads.
 * - Always renders a generic local safeguarding alert and ignores arbitrary remote body text
 *   so sensitive child content can never surface on a lock screen.
 */
class MeebaMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val user = Firebase.auth.currentUser ?: return
        if (token.isBlank()) return
        serviceScope.launch {
            try {
                val databaseId = getString(R.string.firestore_database_id)
                val repo = MeebaRepository(FirebaseFirestore.getInstance(databaseId))
                repo.upsertNotificationToken(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext(component = "MeebaMessagingService", operation = "upsertNotificationToken"),
                    logAsWarningOnly = true
                )
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        // Only act on metadata-only safeguarding messages while signed in as the guardian.
        if (Firebase.auth.currentUser == null) return
        val data = message.data
        val eventKind = SafetyEventKind.fromRaw(data["eventKind"])
        if (eventKind != SafetyEventKind.SAFEGUARDING_ESCALATION) return
        val severity = SafetySeverity.fromRaw(data["severity"])
        val sourceType = SafetySourceType.fromRaw(data["sourceType"])

        serviceScope.launch {
            AndroidSafetyNotificationDispatcher(applicationContext).notifyParent(
                eventKind = eventKind,
                severity = severity,
                sourceType = sourceType
            )
        }
    }
}
