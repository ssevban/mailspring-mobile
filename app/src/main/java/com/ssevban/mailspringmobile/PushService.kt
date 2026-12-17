package com.ssevban.mailspringmobile

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Receives the server's data-only open/click messages (see push.js in Mailspring-API). */
class PushService : FirebaseMessagingService() {
    private val app get() = application as MailspringApp

    override fun onNewToken(token: String) {
        if (app.storage.apiToken == null) return
        try {
            app.api().registerPushDevice(token)
            app.storage.pushToken = token
        } catch (e: Exception) {
            // Registered again on the next app start.
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = data["type"] ?: return
        val recipient = data["recipient"].orEmpty().ifEmpty { getString(R.string.someone) }
        val count = data["count"]?.toIntOrNull() ?: 1
        val title = when (type) {
            "open" -> getString(R.string.notification_open, recipient)
            "click" -> getString(R.string.notification_click, recipient)
            else -> return
        }
        val text = buildString {
            if (type == "click") append(data["url"].orEmpty())
            if (count > 1) {
                if (isNotEmpty()) append(" · ")
                append(resources.getQuantityString(R.plurals.times, count, count))
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, MailspringApp.TRACKING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.ifEmpty { null })
            .setAutoCancel(true)
            .setContentIntent(open)
            .setWhen((data["timestamp"]?.toLongOrNull() ?: (System.currentTimeMillis() / 1000)) * 1000)
            .setShowWhen(true)
            .build()
        NotificationManagerCompat.from(this).notify((data["messageId"] + type + count).hashCode(), notification)
    }
}
