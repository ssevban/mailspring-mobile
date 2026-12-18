import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:mailspring_mobile/core/mailspring_ids.dart';

/// Reference values come from Mailspring-Sync's own code: idForMessage's string building,
/// its sha256.h and MailUtils::toBase58 compiled as a C++ harness; account ids from
/// idForAccount() in the desktop's onboarding-helpers.ts run under Node.
void main() {
  test('message id matches the sync engine', () {
    expect(
      MailspringIds.messageId(
        accountId: 'abcd1234',
        unixDate: 1765000000,
        subject: 'Hello',
        mailboxes: ['b@x.com', 'a@x.com'],
        headerMessageId: 'A1B2C3D4-0000-4000-8000-000000000001@getmailspring.com',
      ),
      'ks4m2H7mjtbVe7PmXDegGHqqV8K8yHr6xzD29FVfW',
    );
    expect(
      MailspringIds.messageId(
        accountId: '3f9a01bc',
        unixDate: 1798000123,
        subject: 'Teklif: güncel fiyatlar ğüşıöç ĞÜŞİÖÇ',
        mailboxes: ['Zeynep@Example.com', 'ali@example.com', 'bob@example.org'],
        headerMessageId: '0E6A8F7C-1D2B-4C3D-9E8F-ABCDEF123456@getmailspring.com',
      ),
      'qgBGMDRR2XwNz5k7WnSkpGmtRPDVNMZN46YijTdxo',
    );
    expect(
      MailspringIds.messageId(
        accountId: '3f9a01bc',
        unixDate: 1798000124,
        subject: '',
        mailboxes: ['only@example.com'],
        headerMessageId: '11111111-2222-3333-4444-555555555555@getmailspring.com',
      ),
      'TMn6tJCEUvboEtWWefWDKKoH4SD9BGR98DMwj3s91',
    );
    expect(
      MailspringIds.messageId(
        accountId: '3f9a01bc',
        unixDate: 1798000125,
        subject: 'emoji \u{1F680} subject — with dash',
        mailboxes: ['c@c.com', 'B@b.com', 'a@a.com', 'bcc-person@hidden.net'],
        headerMessageId: '99999999-AAAA-BBBB-CCCC-DDDDDDDDDDDD@getmailspring.com',
      ),
      'B5C6nHE2SQgYhNho335epNiGCkJAu6fyAxVzcTLEB',
    );
  });

  test('recipient order does not matter', () {
    String id(List<String> mailboxes) => MailspringIds.messageId(
          accountId: 'x',
          unixDate: 1,
          subject: 's',
          mailboxes: mailboxes,
          headerMessageId: 'm@getmailspring.com',
        );
    expect(id(['b@b.com', 'a@a.com']), id(['a@a.com', 'b@b.com']));
  });

  test('gmail account id matches the desktop', () {
    expect(MailspringIds.gmailAccountId('tester@gmail.com'), 'ed39df46');
    expect(MailspringIds.gmailAccountId('Sevban.Test@gmail.com'), '1c19b70f');
  });

  test('base58 keeps leading zero bytes', () {
    expect(MailspringIds.toBase58(Uint8List.fromList([0, 0])), '11');
    expect(MailspringIds.toBase58(Uint8List.fromList([0, 57])), '1z');
  });

  test('header message id has the desktop format', () {
    final id = MailspringIds.newHeaderMessageId();
    expect(
      RegExp(r'^[0-9A-F]{8}-[0-9A-F]{4}-4[0-9A-F]{3}-[89AB][0-9A-F]{3}-[0-9A-F]{12}@getmailspring\.com$').hasMatch(id),
      isTrue,
      reason: id,
    );
  });
}
