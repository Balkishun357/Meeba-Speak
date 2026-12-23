package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

/**
 * Privacy-safe local Android notification dispatcher for parent/guardian safeguarding alerts.
 * STRICT PRIVACY: Notification payloads contain ONLY generic alert text — NEVER raw child
 * messages, transcripts, names, or personal details.
 */
class AndroidSafetyNotificationDispatcher(
    private val context: Context
) : SafetyNotificationDispatcher {

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Child Safety Review Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Privacy-safe alerts when Meeba Speak pauses content for trusted adult review."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    override suspend fun notifyParent(
        eventKind: SafetyEventKind,
        severity: SafetySeverity,
        sourceType: SafetySourceType
    ): Result<Boolean> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    return Result.success(false)
                }
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                return Result.success(false)
            }
            ensureChannel()
            val title = if (eventKind == SafetyEventKind.SAFEGUARDING_ESCALATION) {
                "Meeba Speak: Safety Review Needed"
            } else {
                "Meeba Speak: Content Paused"
            }
            // Strictly generic body — zero raw child content or PII.
            val body = "Open Guide > Child Safety Guard to review a paused ${sourceType.label.lowercase()} event."
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BASE + eventKind.ordinal, notification)
            Result.success(true)
        } catch (e: SecurityException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val CHANNEL_ID = "meeba_child_safety_alerts"
        private const val NOTIFICATION_ID_BASE = 4100
    }
}
