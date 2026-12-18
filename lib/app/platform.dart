import 'dart:io';

import 'package:flutter/services.dart';

/// Build-time settings from .env, compiled into the APK by android/app/build.gradle.kts.
class AppConfig {
  AppConfig({required this.serverUrl, required this.gmailClientId, required this.gmailClientSecret, required this.pushConfigured});

  final String serverUrl;
  final String gmailClientId;
  final String gmailClientSecret;

  /// Whether the build had a google-services.json.
  final bool pushConfigured;

  bool get googleSignInAvailable => gmailClientId.isNotEmpty && gmailClientSecret.isNotEmpty;
}

const _channel = MethodChannel('mailspring_mobile/platform');

Future<AppConfig> loadConfig() async {
  final map = (await _channel.invokeMapMethod<String, Object?>('config'))!;
  return AppConfig(
    serverUrl: (map['serverUrl'] as String).replaceFirst(RegExp(r'/+$'), ''),
    gmailClientId: map['gmailClientId'] as String,
    gmailClientSecret: map['gmailClientSecret'] as String,
    pushConfigured: map['pushConfigured'] as bool,
  );
}

/// dart:io ignores the device's proxy setting (Wi-Fi proxy, or `settings global http_proxy`
/// on an emulator); route HTTP through it like the platform's own clients do.
Future<void> useDeviceProxy() async {
  final proxy = await _channel.invokeMethod<String>('proxy');
  if (proxy != null) HttpOverrides.global = _ProxyOverrides(proxy);
}

class _ProxyOverrides extends HttpOverrides {
  _ProxyOverrides(this.proxy);

  final String proxy;

  @override
  HttpClient createHttpClient(SecurityContext? context) =>
      super.createHttpClient(context)..findProxy = (uri) => uri.host == '127.0.0.1' ? 'DIRECT' : 'PROXY $proxy';
}
