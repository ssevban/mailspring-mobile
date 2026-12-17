package com.ssevban.mailspringmobile

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.ssevban.mailspringmobile.core.MailspringApi

class MailspringApp : Application() {
    lateinit var storage: AppStorage
        private set

    val serverUrl: String get() = BuildConfig.MAILSPRING_SERVER_URL.trimEnd('/')

    /** Push works only in builds made with a google-services.json. */
    val pushAvailable: Boolean get() = BuildConfig.PUSH_CONFIGURED && FirebaseApp.getApps(this).isNotEmpty()

    override fun onCreate() {
        super.onCreate()
        storage = AppStorage(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(TRACKING_CHANNEL, getString(R.string.channel_tracking), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    fun api(): MailspringApi = MailspringApi(serverUrl, storage.apiToken)

    /** Fetches the FCM token and registers it with the server; call off the main thread. */
    fun registerPush() {
        if (!pushAvailable || storage.apiToken == null) return
        val token = com.google.android.gms.tasks.Tasks.await(FirebaseMessaging.getInstance().token)
        api().registerPushDevice(token)
        storage.pushToken = token
    }

    companion object {
        const val TRACKING_CHANNEL = "tracking"
    }
}
