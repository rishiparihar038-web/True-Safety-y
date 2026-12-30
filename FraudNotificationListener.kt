package com.truesafety.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

class FraudNotificationListener : NotificationListenerService() {

    private val watchedPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.samsung.android.messaging"
    )

    private val scamPatterns = listOf(
        Regex("(?i)(digital\\s*arrest|cbi\\s*officer|cyber\\s*police|customs\\s*parcel|money\\s*laundering|narcotics)"),
        Regex("(?i)(anydesk|teamviewer|rustdesk|quicksupport|screen\\s*share)"),
        Regex("(?i)(kyc\\s*(update|expired|pending)|account\\s*(blocked|suspended)|pan\\s*update)"),
        Regex("(?i)(\\.apk\\b|download\\s*apk|install\\s*app|electricity\\s*bill\\s*disconnect)"),
        Regex("(?i)(bit\\.ly/|tinyurl\\.com/|cutt\\.ly/|t\\.co/|rb\\.gy/)")
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg !in watchedPackages) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val combined = "$title $text $bigText".trim()
        if (combined.length < 8) return

        val hits = scamPatterns.count { it.containsMatchIn(combined) }
        if (hits > 0) {
            showFraudAlert(
                sender = title.ifBlank { "Suspicious Message" },
                snippet = text.ifBlank { bigText }.take(120),
                score = (hits * 35).coerceAtMost(95)
            )
        }
    }

    private fun showFraudAlert(sender: String, snippet: String, score: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Scam & Fraud Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Warns about suspicious WhatsApp/SMS KYC, APK, and digital arrest messages."
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            2001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("True Safety Alert ($score/100): $sender")
            .setContentText("Possible scam detected: $snippet")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Possible scam message detected:\n\"$snippet\"\nDo NOT share OTP, install APK, or share screen."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        nm.notify((System.currentTimeMillis() and 0xFFFF).toInt(), alert)
    }

    companion object {
        private const val ALERT_CHANNEL_ID = "true_safety_scam_alerts"
    }
}
