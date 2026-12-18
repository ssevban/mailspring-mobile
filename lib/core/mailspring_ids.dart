import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'package:crypto/crypto.dart';

import 'json.dart';

/// The ids the Mailspring desktop app and its sync engine derive from a message and an
/// account. Open/link metadata is stored on the server under these ids, so a message sent
/// from the phone shows its opens and clicks on every desktop only if they match exactly.
abstract final class MailspringIds {
  static const _base58 = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
  static final _random = Random.secure();

  /// Same format as the desktop's DraftFactory: `<UUID uppercased>@getmailspring.com`.
  static String newHeaderMessageId() {
    final bytes = List<int>.generate(16, (_) => _random.nextInt(256));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    final hex = bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join().toUpperCase();
    final uuid = '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-'
        '${hex.substring(16, 20)}-${hex.substring(20)}';
    return '$uuid@getmailspring.com';
  }

  /// Port of MailUtils::idForMessage in Mailspring-Sync (ID scheme 1, used for every
  /// message dated after 2018-02-15):
  /// `base58(sha256(accountId-<unix date><subject>-<sorted to+cc+bcc mailboxes>-<Message-ID>)[0..30])`.
  ///
  /// [unixDate] is the Date header in seconds, [subject] the decoded subject (null when the
  /// header is absent), [headerMessageId] without angle brackets.
  static String messageId({
    required String accountId,
    required int unixDate,
    required String? subject,
    required List<String> mailboxes,
    required String headerMessageId,
  }) {
    // mailcore sorts with String::compare, a UTF-16 code unit comparison like Dart's.
    final participants = (List<String>.of(mailboxes)..sort()).join();
    final source = '$accountId-$unixDate${subject ?? ''}-$participants-$headerMessageId';
    final hash = sha256.convert(utf8.encode(source)).bytes;
    return toBase58(Uint8List.fromList(hash.sublist(0, 30)));
  }

  /// Port of idForAccount in the desktop's onboarding-helpers.ts: the first 8 hex chars of
  /// sha256(email + JSON.stringify({imap_username, imap_host, smtp_username, smtp_host})).
  /// For Gmail both usernames are the address and the hosts come from the provider template.
  static String gmailAccountId(String emailAddress) {
    final settings = '{"imap_username":${jsonQuote(emailAddress)},"imap_host":"imap.gmail.com",'
        '"smtp_username":${jsonQuote(emailAddress)},"smtp_host":"smtp.gmail.com"}';
    return sha256.convert(utf8.encode(emailAddress + settings)).toString().substring(0, 8);
  }

  /// Port of MailUtils::toBase58 (Bitcoin's base58 encoder).
  static String toBase58(Uint8List input) {
    var start = 0;
    while (start < input.length && input[start] == 0) {
      start++;
    }
    final zeroes = start;
    final size = (input.length - start) * 138 ~/ 100 + 1;
    final b58 = List<int>.filled(size, 0);
    var length = 0;
    for (var index = start; index < input.length; index++) {
      var carry = input[index];
      var i = 0;
      var position = size - 1;
      while ((carry != 0 || i < length) && position >= 0) {
        carry += 256 * b58[position];
        b58[position] = carry % 58;
        carry ~/= 58;
        position--;
        i++;
      }
      length = i;
    }
    var first = size - length;
    while (first < size && b58[first] == 0) {
      first++;
    }
    return '1' * zeroes + b58.sublist(first).map((d) => _base58[d]).join();
  }
}
