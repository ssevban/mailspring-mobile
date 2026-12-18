import 'dart:convert';

import 'json.dart';

const openTrackingPlugin = 'open-tracking';
const linkTrackingPlugin = 'link-tracking';

/// The URLs and metadata the desktop's open-tracking and link-tracking composer extensions
/// produce, so the server and every desktop treat a message sent from the phone the same way.
abstract final class Tracking {
  /// encodeOpenTrackingToken() in open-tracking-composer-extension.ts: base64url of the JSON.
  static String openToken(String headerMessageId, String accountId, String? recipient) {
    final params = <String, Object?>{'messageId': headerMessageId, 'accountId': accountId};
    if (recipient != null) params['recipient'] = recipient;
    return base64Url.encode(utf8.encode(jsonStringify(params))).replaceAll('=', '');
  }

  /// The extension's markup: no size attributes or class names, which pixel blockers key on.
  static String pixelHtml(String serverUrl, String headerMessageId, String accountId, String? recipient) =>
      '<img alt="" src="$serverUrl/o/${openToken(headerMessageId, accountId, recipient)}.png">';

  /// The redirect link without the recipient, as stored in the metadata's `redirect_url`.
  static String linkRedirectUrl(String serverUrl, String headerMessageId, int index, String url) =>
      '$serverUrl/link/$headerMessageId/$index?redirect=${encodeURIComponent(url)}';

  static String linkHref(String serverUrl, String headerMessageId, int index, String url, String? recipient) {
    final base = linkRedirectUrl(serverUrl, headerMessageId, index, url);
    if (recipient == null) return base;
    return '$base&recipient=${encodeURIComponent(base64.encode(utf8.encode(recipient)))}';
  }

  static Map<String, Object?> openMetadata(String headerMessageId) => {
        'open_count': 0,
        'open_data': <Object?>[],
        'uid': headerMessageId,
      };

  static Map<String, Object?> linkMetadata(String serverUrl, String headerMessageId, List<String> urls) => {
        'uid': headerMessageId,
        'links': [
          for (final (index, url) in urls.indexed)
            {
              'url': url,
              'click_count': 0,
              'click_data': <Object?>[],
              'redirect_url': linkRedirectUrl(serverUrl, headerMessageId, index, url),
            },
        ],
      };

  /// JavaScript's encodeURIComponent: everything but A-Z a-z 0-9 - _ . ! ~ * ' ( ) is escaped.
  static String encodeURIComponent(String value) {
    final out = StringBuffer();
    for (final byte in utf8.encode(value)) {
      final unreserved = (byte >= 0x41 && byte <= 0x5A) ||
          (byte >= 0x61 && byte <= 0x7A) ||
          (byte >= 0x30 && byte <= 0x39) ||
          "-_.!~*'()".codeUnits.contains(byte);
      if (unreserved) {
        out.writeCharCode(byte);
      } else {
        out.write('%${byte.toRadixString(16).toUpperCase().padLeft(2, '0')}');
      }
    }
    return out.toString();
  }
}
