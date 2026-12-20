import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'models.dart';

/// Settings in SharedPreferences, secrets (API session, Gmail refresh tokens and app
/// passwords) in flutter_secure_storage, which encrypts them with an Android Keystore key.
/// SharedPreferencesAsync has no cache, so the push handler's isolate reads what the UI wrote.
class AppStorage {
  final _prefs = SharedPreferencesAsync();
  final _secure = const FlutterSecureStorage();

  static const _maxSentRecords = 500;

  Future<String?> apiToken() => _secure.read(key: 'apiToken');
  Future<void> setApiToken(String? value) => value == null ? _secure.delete(key: 'apiToken') : _secure.write(key: 'apiToken', value: value);

  Future<String?> apiEmail() => _prefs.getString('apiEmail');
  Future<void> setApiEmail(String value) => _prefs.setString('apiEmail', value);

  Future<List<GmailAccount>> accounts() async {
    final raw = await _prefs.getString('accounts');
    if (raw == null) return [];
    return [for (final a in jsonDecode(raw) as List) GmailAccount.fromJson(a as Map<String, dynamic>)];
  }

  Future<void> setAccounts(List<GmailAccount> value) => _prefs.setString('accounts', jsonEncode([for (final a in value) a.toJson()]));

  /// Refresh token for OAuth accounts, app password otherwise.
  Future<String?> gmailSecret(String email) => _secure.read(key: 'gmail:$email');
  Future<void> setGmailSecret(String email, String? value) =>
      value == null ? _secure.delete(key: 'gmail:$email') : _secure.write(key: 'gmail:$email', value: value);

  Future<bool> _flag(String key, bool fallback) async => await _prefs.getBool(key) ?? fallback;

  Future<bool> gmailStepDone() => _flag('gmailStepDone', false);
  Future<void> setGmailStepDone() => _prefs.setBool('gmailStepDone', true);

  Future<bool> notificationStepDone() => _flag('notificationStepDone', false);
  Future<void> setNotificationStepDone() => _prefs.setBool('notificationStepDone', true);

  Future<String?> lastSender() => _prefs.getString('lastSender');
  Future<void> setLastSender(String? value) => value == null ? _prefs.remove('lastSender') : _prefs.setString('lastSender', value);

  Future<bool> trackOpens() => _flag('trackOpens', true);
  Future<bool> trackLinks() => _flag('trackLinks', true);
  Future<void> setTracking(bool opens, bool links) async {
    await _prefs.setBool('trackOpens', opens);
    await _prefs.setBool('trackLinks', links);
  }

  Future<bool> notifyOpens() => _flag('notifyOpens', true);
  Future<void> setNotifyOpens(bool value) => _prefs.setBool('notifyOpens', value);

  Future<bool> notifyClicks() => _flag('notifyClicks', true);
  Future<void> setNotifyClicks(bool value) => _prefs.setBool('notifyClicks', value);

  Future<ThemePreference> themePreference() async {
    final name = await _prefs.getString('theme');
    return ThemePreference.values.where((t) => t.name == name).firstOrNull ?? ThemePreference.system;
  }

  Future<void> setThemePreference(ThemePreference value) => _prefs.setString('theme', value.name);

  Future<String?> pushToken() => _prefs.getString('pushToken');
  Future<void> setPushToken(String? value) => value == null ? _prefs.remove('pushToken') : _prefs.setString('pushToken', value);

  Future<List<SentRecord>> sentRecords() async {
    final raw = await _prefs.getString('sent');
    if (raw == null) return [];
    return [for (final r in jsonDecode(raw) as List) SentRecord.fromJson(r as Map<String, dynamic>)];
  }

  Future<void> addSentRecord(SentRecord record) async {
    final records = [...await sentRecords(), record];
    final kept = records.length > _maxSentRecords ? records.sublist(records.length - _maxSentRecords) : records;
    await _prefs.setString('sent', SentRecord.encodeList(kept));
  }
}
