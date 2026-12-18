import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'message_body.dart';

class Attachment {
  Attachment(this.fileName, this.mimeType, this.bytes);

  final String fileName;
  final String mimeType;
  final Uint8List bytes;
}

class OutgoingMessage {
  OutgoingMessage({
    required this.fromName,
    required this.fromEmail,
    required this.to,
    this.cc = const [],
    this.bcc = const [],
    required this.subject,
    required this.body,
    this.attachments = const [],
    this.trackOpens = true,
    this.trackLinks = true,
  });

  final String fromName;
  final String fromEmail;
  final List<String> to;
  final List<String> cc;
  final List<String> bcc;
  final String subject;
  final MessageBody body;
  final List<Attachment> attachments;
  final bool trackOpens;
  final bool trackLinks;

  /// Every envelope recipient once, in the order the desktop's participants() lists them.
  List<String> get recipients {
    final seen = <String>{};
    return [for (final r in [...to, ...cc, ...bcc]) if (seen.add(r.toLowerCase())) r];
  }

  /// Like the desktop, either tracking option on means per-recipient bodies (multisend).
  bool get isTracked => trackOpens || trackLinks;
}

/// Writes the MIME text itself: enough_mail's MessageBuilder splits RFC 2047 encoded words
/// in the middle of a word and of a base64 quantum and writes raw UTF-8 file names, and the
/// desktop's sync engine has to decode the subject exactly as typed for the ids to match.
abstract final class MimeFactory {
  /// One copy of the message: the headers are identical for every copy (the sync engine's
  /// message id is derived from them), only [html] differs. Bcc goes only into the Sent copy
  /// ([withBcc]); copies submitted over SMTP leave it out, as mailcore and JavaMail do.
  static String build(
    OutgoingMessage message, {
    required String headerMessageId,
    required int unixDate,
    required String html,
    required bool withBcc,
  }) {
    final out = StringBuffer();
    void header(String name, String value) => out.write('$name: $value\r\n');
    header('From', mailbox(message.fromName, message.fromEmail));
    if (message.to.isNotEmpty) header('To', message.to.join(', '));
    if (message.cc.isNotEmpty) header('Cc', message.cc.join(', '));
    if (withBcc && message.bcc.isNotEmpty) header('Bcc', message.bcc.join(', '));
    header('Subject', encodeHeaderText(message.subject, 'Subject: '.length));
    header('Date', formatDate(unixDate));
    header('Message-ID', '<$headerMessageId>');
    header('MIME-Version', '1.0');

    final alternative = _boundary();
    final alternativePart = StringBuffer()
      ..write('Content-Type: multipart/alternative; boundary="$alternative"\r\n\r\n')
      ..write('--$alternative\r\n')
      ..write(_textPart('text/plain', message.body.plainText))
      ..write('--$alternative\r\n')
      ..write(_textPart('text/html', html))
      ..write('--$alternative--\r\n');

    if (message.attachments.isEmpty) {
      out.write(alternativePart);
      return out.toString();
    }
    final mixed = _boundary();
    out
      ..write('Content-Type: multipart/mixed; boundary="$mixed"\r\n\r\n')
      ..write('--$mixed\r\n')
      ..write(alternativePart);
    for (final attachment in message.attachments) {
      // RFC 2047 encoded, which Gmail and the desktop decode; raw UTF-8 is not allowed here.
      final name = encodeHeaderText(attachment.fileName, 0, quoted: true);
      out
        ..write('--$mixed\r\n')
        ..write('Content-Type: ${attachment.mimeType}; name=$name\r\n')
        ..write('Content-Transfer-Encoding: base64\r\n')
        ..write('Content-Disposition: attachment; filename=$name\r\n\r\n')
        ..write(_base64Lines(attachment.bytes));
    }
    out.write('--$mixed--\r\n');
    return out.toString();
  }

  static String _textPart(String type, String text) =>
      'Content-Type: $type; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n${_base64Lines(utf8.encode(text))}';

  static String _base64Lines(List<int> bytes) {
    final encoded = base64.encode(bytes);
    final out = StringBuffer();
    for (var i = 0; i < encoded.length; i += 76) {
      out.write('${encoded.substring(i, i + 76 > encoded.length ? encoded.length : i + 76)}\r\n');
    }
    return out.toString();
  }

  static final _random = Random.secure();

  static String _boundary() =>
      '----=_Part_${List.generate(24, (_) => _random.nextInt(36).toRadixString(36)).join()}';

  /// `Name <address>`, the name quoted or RFC 2047 encoded as needed; the bare address when
  /// there is no name.
  static String mailbox(String name, String address) {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return address;
    if (_isPrintableAscii(trimmed)) {
      return '"${trimmed.replaceAll('\\', '\\\\').replaceAll('"', '\\"')}" <$address>';
    }
    return '${encodeHeaderText(trimmed, 'From: '.length)} <$address>';
  }

  /// [text] as is when it is printable ASCII, otherwise as RFC 2047 "B" encoded words of at
  /// most 75 characters, split between characters and folded onto continuation lines.
  /// [quoted] wraps the result in double quotes for use as a parameter value.
  static String encodeHeaderText(String text, int firstLineUsed, {bool quoted = false}) {
    if (_isPrintableAscii(text)) {
      return quoted ? '"${text.replaceAll('\\', '\\\\').replaceAll('"', '\\"')}"' : text;
    }
    const prefix = '=?UTF-8?B?';
    const suffix = '?=';
    // 75 characters per encoded word: 12 for the delimiters leaves 63, i.e. 45 bytes.
    const maxBytes = 45;
    final words = <String>[];
    var chunk = <int>[];
    for (final rune in text.runes) {
      final bytes = utf8.encode(String.fromCharCode(rune));
      if (chunk.length + bytes.length > maxBytes) {
        words.add('$prefix${base64.encode(chunk)}$suffix');
        chunk = [];
      }
      chunk.addAll(bytes);
    }
    if (chunk.isNotEmpty) words.add('$prefix${base64.encode(chunk)}$suffix');
    final joined = words.join('\r\n ');
    return quoted ? '"$joined"' : joined;
  }

  static bool _isPrintableAscii(String text) => text.codeUnits.every((c) => c >= 0x20 && c < 0x7f);

  static const _days = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
  static const _months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  /// RFC 5322 date in UTC, e.g. `Wed, 23 Dec 2026 04:28:43 +0000`.
  static String formatDate(int unixSeconds) {
    final d = DateTime.fromMillisecondsSinceEpoch(unixSeconds * 1000, isUtc: true);
    String two(int v) => v.toString().padLeft(2, '0');
    return '${_days[d.weekday - 1]}, ${d.day} ${_months[d.month - 1]} ${d.year} '
        '${two(d.hour)}:${two(d.minute)}:${two(d.second)} +0000';
  }
}
