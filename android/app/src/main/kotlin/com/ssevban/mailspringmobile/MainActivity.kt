package com.ssevban.mailspringmobile

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "mailspring_mobile/platform").setMethodCallHandler { call, result ->
            when (call.method) {
                // .env values compiled in by android/app/build.gradle.kts.
                "config" -> result.success(
                    mapOf(
                        "serverUrl" to BuildConfig.MAILSPRING_SERVER_URL,
                        "gmailClientId" to BuildConfig.GMAIL_CLIENT_ID,
                        "gmailClientSecret" to BuildConfig.GMAIL_CLIENT_SECRET,
                        "pushConfigured" to BuildConfig.PUSH_CONFIGURED,
                    ),
                )
                // dart:io ignores the device's proxy setting; Android exposes it as these properties.
                "proxy" -> result.success(
                    System.getProperty("https.proxyHost")?.let { host -> "$host:${System.getProperty("https.proxyPort") ?: "443"}" },
                )
                else -> result.notImplemented()
            }
        }
    }
}
