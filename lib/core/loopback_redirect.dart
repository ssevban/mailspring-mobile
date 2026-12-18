import 'dart:async';
import 'dart:convert';
import 'dart:io';

class RedirectResult {
  RedirectResult(this.code, this.state, this.error);

  final String? code;
  final String? state;
  final String? error;
}

/// Receives Google's redirect to http://127.0.0.1:12141 the way the desktop's local server
/// does, so the same installed-app OAuth client works on the phone.
class LoopbackRedirect {
  LoopbackRedirect._(this._server);

  final HttpServer _server;

  static Future<LoopbackRedirect> bind(int port) async =>
      LoopbackRedirect._(await HttpServer.bind(InternetAddress.loopbackIPv4, port));

  /// Completes with the redirect's parameters, or null after [timeout] or [close].
  Future<RedirectResult?> waitForRedirect({required Duration timeout, required String page}) async {
    final result = Completer<RedirectResult?>();
    final subscription = _server.listen((request) {
      final params = request.uri.queryParameters;
      request.response
        ..statusCode = 200
        ..headers.contentType = ContentType.html
        ..add(utf8.encode(page));
      unawaited(request.response.close());
      // Browsers also ask for /favicon.ico; only the redirect carries code or error.
      if ((params.containsKey('code') || params.containsKey('error')) && !result.isCompleted) {
        result.complete(RedirectResult(params['code'], params['state'], params['error']));
      }
    }, onDone: () {
      if (!result.isCompleted) result.complete(null);
    });
    try {
      return await result.future.timeout(timeout, onTimeout: () => null);
    } finally {
      await subscription.cancel();
    }
  }

  Future<void> close() => _server.close(force: true);
}
