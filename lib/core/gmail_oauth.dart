import 'dart:convert';

import 'http.dart';

class OAuthTokens {
  OAuthTokens(this.accessToken, this.refreshToken, this.expiresInSeconds);

  final String accessToken;
  final String? refreshToken;
  final int expiresInSeconds;
}

/// Google sign-in for Gmail, the same installed-app flow the desktop uses
/// (onboarding-helpers.ts): authorization code to a loopback redirect, exchanged with the
/// client id and secret for a refresh token.
class GmailOAuth {
  GmailOAuth(this.clientId, this.clientSecret);

  final String clientId;
  final String clientSecret;

  /// LOCAL_SERVER_PORT in the desktop's onboarding-constants.ts.
  static const loopbackPort = 12141;
  static const tokenUrl = 'https://www.googleapis.com/oauth2/v4/token';

  /// Only mail and the address; the desktop also asks for contacts and calendar.
  static const scopes = ['https://mail.google.com/', 'https://www.googleapis.com/auth/userinfo.email'];

  String get redirectUri => 'http://127.0.0.1:$loopbackPort';

  String authorizationUrl(String state) => 'https://accounts.google.com/o/oauth2/auth?${Http.form({
        'client_id': clientId,
        'redirect_uri': redirectUri,
        'response_type': 'code',
        'scope': scopes.join(' '),
        'access_type': 'offline',
        'prompt': 'select_account consent',
        'state': state,
      })}';

  Future<OAuthTokens> exchangeCode(String code) => _token({
        'code': code,
        'client_id': clientId,
        'client_secret': clientSecret,
        'redirect_uri': redirectUri,
        'grant_type': 'authorization_code',
      });

  Future<OAuthTokens> refresh(String refreshToken) => _token({
        'refresh_token': refreshToken,
        'client_id': clientId,
        'client_secret': clientSecret,
        'grant_type': 'refresh_token',
      });

  Future<String> emailAddress(String accessToken) async {
    final response = await Http.request(
      'https://www.googleapis.com/oauth2/v1/userinfo?alt=json',
      headers: {'Authorization': 'Bearer $accessToken'},
    );
    return (jsonDecode(response.body) as Map<String, dynamic>)['email'] as String;
  }

  Future<OAuthTokens> _token(Map<String, String> form) async {
    final response = await Http.request(
      tokenUrl,
      method: 'POST',
      body: Http.form(form),
      contentType: 'application/x-www-form-urlencoded;charset=UTF-8',
    );
    final json = jsonDecode(response.body) as Map<String, dynamic>;
    final refresh = json['refresh_token'] as String?;
    return OAuthTokens(
      json['access_token'] as String,
      refresh == null || refresh.isEmpty ? null : refresh,
      (json['expires_in'] as num?)?.toInt() ?? 3600,
    );
  }
}
