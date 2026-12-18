import 'dart:convert';
import 'dart:io';

import 'tracking.dart';

class HttpStatusException implements Exception {
  HttpStatusException(this.status, this.body);

  final int status;
  final String body;

  @override
  String toString() => 'HTTP $status: ${body.length > 300 ? body.substring(0, 300) : body}';
}

class HttpResult {
  HttpResult(this.status, this.body);

  final int status;
  final String body;
}

abstract final class Http {
  static Future<HttpResult> request(
    String url, {
    String method = 'GET',
    Map<String, String> headers = const {},
    String? body,
    String contentType = 'application/json',
  }) async {
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 20)
      ..idleTimeout = const Duration(seconds: 5);
    try {
      final request = await client.openUrl(method, Uri.parse(url));
      request.followRedirects = false;
      headers.forEach(request.headers.set);
      if (body != null) {
        request.headers.set(HttpHeaders.contentTypeHeader, contentType);
        request.add(utf8.encode(body));
      }
      final response = await request.close().timeout(const Duration(seconds: 60));
      final text = await response.transform(utf8.decoder).join().timeout(const Duration(seconds: 60));
      if (response.statusCode >= 400) throw HttpStatusException(response.statusCode, text);
      return HttpResult(response.statusCode, text);
    } finally {
      client.close();
    }
  }

  static String form(Map<String, String> values) => values.entries
      .map((e) => '${Tracking.encodeURIComponent(e.key)}=${Tracking.encodeURIComponent(e.value)}')
      .join('&');
}
