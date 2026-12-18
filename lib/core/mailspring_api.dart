import 'dart:convert';

import 'http.dart';
import 'json.dart';

/// The self-hosted Mailspring-API, called with the same requests the desktop makes.
class MailspringApi {
  MailspringApi(String serverUrl, [this.sessionToken]) : _base = serverUrl.replaceFirst(RegExp(r'/+$'), '');

  final String _base;
  final String? sessionToken;

  Map<String, String> _authHeaders() {
    final token = sessionToken;
    if (token == null) throw StateError('Not signed in to Mailspring-API');
    // mailspring-api-request.ts: Basic auth with the session token as user and no password.
    return {'Authorization': 'Basic ${base64.encode(utf8.encode('$token:'))}', 'Accept': 'application/json'};
  }

  /// POST /login. Returns the session token; each login is a separate session.
  Future<String> login(String emailAddress, String password) async {
    final response = await Http.request(
      '$_base/login',
      method: 'POST',
      body: jsonStringify({'emailAddress': emailAddress, 'password': password}),
    );
    return (jsonDecode(response.body) as Map<String, dynamic>)['token'] as String;
  }

  /// GET /api/me also extends the session, which otherwise expires a month after login.
  Future<Map<String, dynamic>> me() async =>
      jsonDecode((await Http.request('$_base/api/me', headers: _authHeaders())).body) as Map<String, dynamic>;

  /// Same payload as the sync engine's SyncbackMetadataTask.
  Future<void> postMetadata(
    String accountId,
    String objectId,
    String pluginId,
    String headerMessageId,
    Map<String, Object?> value,
  ) async {
    await Http.request(
      '$_base/metadata/$accountId/$objectId/$pluginId',
      method: 'POST',
      headers: _authHeaders(),
      body: jsonStringify({
        'objectType': 'message',
        'version': 1,
        'value': value,
        'headerMessageId': headerMessageId,
      }),
    );
  }

  Future<List<Map<String, dynamic>>> listMetadata(String accountId) async {
    const pageSize = 500;
    final result = <Map<String, dynamic>>[];
    for (var offset = 0;; offset += pageSize) {
      final page = jsonDecode(
        (await Http.request('$_base/metadata/$accountId?limit=$pageSize&offset=$offset', headers: _authHeaders())).body,
      ) as List<dynamic>;
      result.addAll(page.cast<Map<String, dynamic>>());
      if (page.length < pageSize) return result;
    }
  }

  Future<void> registerPushDevice(String fcmToken) => Http.request(
        '$_base/api/push/devices',
        method: 'POST',
        headers: _authHeaders(),
        body: jsonStringify({'token': fcmToken}),
      );

  Future<void> unregisterPushDevice(String fcmToken) => Http.request(
        '$_base/api/push/devices',
        method: 'DELETE',
        headers: _authHeaders(),
        body: jsonStringify({'token': fcmToken}),
      );
}
