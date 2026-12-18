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
        val storage = app.storage
        val title = when (type) {
            "open" -> if (storage.notifyOpens) getString(R.string.notification_open, recipient) else return
            "click" -> if (storage.notifyClicks) getString(R.string.notification_click, recipient) else return
            else -> return
        }
        val accountId = data["accountId"].orEmpty()
        val headerMessageId = data["messageId"].orEmpty()
        val account = storage.accounts.firstOrNull { it.accountId == accountId }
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
            this, (accountId + headerMessageId).hashCode(),
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_ACCOUNT_ID, accountId)
                .putExtra(MainActivity.EXTRA_MESSAGE_ID, headerMessageId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, MailspringApp.TRACKING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.ifEmpty { null })
            .setSubText(account?.emailAddress)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setWhen((data["timestamp"]?.toLongOrNull() ?: (System.currentTimeMillis() / 1000)) * 1000)
            .setShowWhen(true)
            .build()
        NotificationManagerCompat.from(this).notify((headerMessageId + type + count).hashCode(), notification)
    }
}
