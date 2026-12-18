import 'dart:ui';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';

import '../l10n/app_localizations.dart';
import 'storage.dart';

const _channelId = 'tracking';

final _notifications = FlutterLocalNotificationsPlugin();

/// What a tapped notification points at: the message's account and Message-ID.
typedef NotificationTarget = ({String accountId, String headerMessageId});

NotificationTarget? _targetOf(String? payload) {
  if (payload == null) return null;
  final split = payload.indexOf('|');
  if (split < 0) return null;
  return (accountId: payload.substring(0, split), headerMessageId: payload.substring(split + 1));
}

Future<void> _initNotifications({void Function(NotificationTarget target)? onTap}) async {
  await _notifications.initialize(
    settings: const InitializationSettings(android: AndroidInitializationSettings('ic_notification')),
    onDidReceiveNotificationResponse: (response) {
      final target = _targetOf(response.payload);
      if (target != null) onTap?.call(target);
    },
  );
  final l10n = lookupAppLocalizations(_locale());
  await _notifications
      .resolvePlatformSpecificImplementation<AndroidFlutterLocalNotificationsPlugin>()
      ?.createNotificationChannel(AndroidNotificationChannel(_channelId, l10n.channelTracking, importance: Importance.high));
}

Locale _locale() {
  final locale = PlatformDispatcher.instance.locale;
  return AppLocalizations.supportedLocales.any((l) => l.languageCode == locale.languageCode) ? Locale(locale.languageCode) : const Locale('en');
}

/// Shows the server's data-only open/click message (see push.js in Mailspring-API). Runs in
/// the app or, when it is in the background, in a separate isolate started by FCM.
Future<void> showTrackingNotification(RemoteMessage message) async {
  final data = message.data;
  final type = data['type'];
  final storage = AppStorage();
  final l10n = lookupAppLocalizations(_locale());
  final recipient = (data['recipient'] as String?)?.isNotEmpty == true ? data['recipient'] as String : l10n.someone;
  final String title;
  if (type == 'open' && await storage.notifyOpens()) {
    title = l10n.notificationOpen(recipient);
  } else if (type == 'click' && await storage.notifyClicks()) {
    title = l10n.notificationClick(recipient);
  } else {
    return;
  }
  final count = int.tryParse(data['count'] ?? '') ?? 1;
  final text = [
    if (type == 'click' && (data['url'] ?? '').isNotEmpty) data['url'],
    if (count > 1) l10n.times(count),
  ].join(' · ');
  final accountId = data['accountId'] ?? '';
  final headerMessageId = data['messageId'] ?? '';
  final account = (await storage.accounts()).where((a) => a.accountId == accountId).firstOrNull;
  final timestamp = int.tryParse(data['timestamp'] ?? '');
  await _notifications.show(
    id: '$headerMessageId$type$count'.hashCode,
    title: title,
    body: text.isEmpty ? null : text,
    notificationDetails: NotificationDetails(
      android: AndroidNotificationDetails(
        _channelId,
        l10n.channelTracking,
        importance: Importance.high,
        priority: Priority.high,
        subText: account?.emailAddress,
        when: timestamp == null ? null : timestamp * 1000,
        showWhen: true,
        autoCancel: true,
      ),
    ),
    payload: '$accountId|$headerMessageId',
  );
}

@pragma('vm:entry-point')
Future<void> _onBackgroundMessage(RemoteMessage message) async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp();
  await _initNotifications();
  await showTrackingNotification(message);
}

class Push {
  /// Sets up FCM (only in builds with a google-services.json) and local notifications.
  /// Returns the notification that launched the app, if any.
  static Future<NotificationTarget?> init({required bool pushConfigured, required void Function(NotificationTarget target) onTap}) async {
    await _initNotifications(onTap: onTap);
    if (pushConfigured) {
      await Firebase.initializeApp();
      FirebaseMessaging.onBackgroundMessage(_onBackgroundMessage);
      FirebaseMessaging.onMessage.listen(showTrackingNotification);
    }
    final launch = await _notifications.getNotificationAppLaunchDetails();
    return launch?.didNotificationLaunchApp == true ? _targetOf(launch!.notificationResponse?.payload) : null;
  }

  static Future<bool> requestPermission() async =>
      await _notifications
          .resolvePlatformSpecificImplementation<AndroidFlutterLocalNotificationsPlugin>()
          ?.requestNotificationsPermission() ??
      true;

  // Mailspring-API's push.js sends to FCM registration tokens; registration by installation
  // id (register/onRegistered) would need a server change.
  // ignore: deprecated_member_use
  static Future<String?> token() => FirebaseMessaging.instance.getToken();

  // ignore: deprecated_member_use
  static Stream<String> get tokenRefresh => FirebaseMessaging.instance.onTokenRefresh;
}
