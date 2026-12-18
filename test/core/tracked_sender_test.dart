import 'dart:convert';
import 'dart:typed_data';

import 'package:enough_mail/enough_mail.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mailspring_mobile/core/mailspring_ids.dart';
import 'package:mailspring_mobile/core/message_body.dart';
import 'package:mailspring_mobile/core/outgoing_message.dart';
import 'package:mailspring_mobile/core/tracked_sender.dart';
import 'package:mailspring_mobile/core/tracking.dart';

import '../support/greenmail.dart';

/// Sends over real SMTP and IMAP against GreenMail. Gmail files a copy of every SMTP
/// submission in Sent and All Mail; the submit hook does the same so the cleanup the
/// desktop's sync engine performs is exercised.
void main() {
  const server = 'https://link.api.example.com';
  const sender = 'sender@example.com';
  const folders = GmailFolders(sent: 'Sent Mail', all: 'All Mail', trash: 'Trash');
  const recipients = ['ali@example.com', 'zeynep@example.com', 'gizli@example.com'];
  final photo = Uint8List.fromList(List.generate(50000, (i) => i % 251));
  late GreenMail greenMail;

  setUp(() async {
    greenMail = await GreenMail.start([sender, ...recipients]);
    await greenMail.createFolders(sender, [folders.sent, folders.all!, folders.trash!]);
  });

  tearDown(() => greenMail.stop());

  TrackedSender gmailLikeSender() => TrackedSender(
        greenMail.session(sender),
        server,
        folders: (_) async => folders,
        sentCopyDelaysSeconds: const [0],
        submit: (client, mime, from, to) async {
          await client.sendMessageText(mime, MailAddress(null, from), [for (final r in to) MailAddress(null, r)]);
          for (final folder in [folders.sent, folders.all!]) {
            await greenMail.append(sender, folder, mime);
          }
        },
      );

  OutgoingMessage message({bool trackOpens = true, bool trackLinks = true}) => OutgoingMessage(
        fromName: 'Sevban',
        fromEmail: sender,
        to: ['ali@example.com'],
        cc: ['zeynep@example.com'],
        bcc: ['gizli@example.com'],
        subject: 'Teklif: güncel fiyatlar ğüşıöç',
        body: MessageBody('Merhaba,\nfiyatlar: https://example.com/fiyat?x=1 ve https://example.org/b\nGörüşmek üzere'),
        attachments: [
          Attachment('fotoğraf.jpg', 'image/jpeg', photo),
          Attachment('teklif.pdf', 'application/pdf', Uint8List.fromList(utf8.encode('%PDF-1.4 test'))),
        ],
        trackOpens: trackOpens,
        trackLinks: trackLinks,
      );

  List<(String, Uint8List)> attachments(MimeMessage mime) => [
        for (final info in mime.findContentInfo(disposition: ContentDisposition.attachment))
          (info.fileName ?? '', mime.getPart(info.fetchId)!.decodeContentBinary()!),
      ];

  int seconds(MimeMessage mime) => mime.decodeDate()!.millisecondsSinceEpoch ~/ 1000;

  test('tracked send gives each recipient their own tracking and leaves one clean Sent copy', () async {
    final prepared = PreparedMessage.create(message(), '3f9a01bc');
    final sent = <String>[];
    await gmailLikeSender().send(prepared, onRecipientSent: sent.add);
    final hmid = prepared.headerMessageId;
    expect(sent, recipients);

    for (final recipient in recipients) {
      final inbox = await greenMail.messagesIn(recipient, 'INBOX');
      expect(inbox, hasLength(1), reason: recipient);
      final received = inbox.single;
      expect(received.getHeaderValue('bcc'), isNull, reason: 'Bcc must not reach recipients');
      expect(received.getHeaderValue('message-id'), '<$hmid>');

      final body = received.decodeTextHtmlPart()!;
      final token = Tracking.openToken(hmid, '3f9a01bc', recipient);
      expect(body, contains('<img alt="" src="$server/o/$token.png">'));
      expect(
        utf8.decode(base64Url.decode(base64Url.normalize(token))),
        '{"messageId":"$hmid","accountId":"3f9a01bc","recipient":"$recipient"}',
      );
      final encodedRecipient = Tracking.encodeURIComponent(base64.encode(utf8.encode(recipient)));
      expect(body, contains('href="$server/link/$hmid/0?redirect=https%3A%2F%2Fexample.com%2Ffiyat%3Fx%3D1&amp;recipient=$encodedRecipient"'));
      expect(body, contains('href="$server/link/$hmid/1?redirect=https%3A%2F%2Fexample.org%2Fb&amp;recipient=$encodedRecipient"'));

      // A different sync engine id than the clean Sent copy (see trackedCopyDateOffset).
      expect(seconds(received), prepared.unixDate + TrackedSender.trackedCopyDateOffset);
      final receivedId = MailspringIds.messageId(
        accountId: '3f9a01bc',
        unixDate: seconds(received),
        subject: received.decodeSubject(),
        mailboxes: recipients,
        headerMessageId: hmid,
      );
      expect(receivedId, isNot(prepared.mailspringId));

      final files = attachments(received);
      expect(files.map((f) => f.$1), ['fotoğraf.jpg', 'teklif.pdf']);
      expect(files[0].$2, photo);
    }

    final sentCopies = await greenMail.messagesIn(sender, folders.sent);
    expect(sentCopies, hasLength(1));
    final copy = sentCopies.single;
    final sentHtml = copy.decodeTextHtmlPart()!;
    expect(sentHtml, isNot(contains('/o/')));
    expect(sentHtml, isNot(contains('/link/')));
    expect(sentHtml, contains('href="https://example.com/fiyat?x=1"'));
    expect(copy.isSeen, isTrue);
    expect(copy.decodeHeaderMailAddressValue('bcc')!.map((a) => a.email), ['gizli@example.com']);
    expect(attachments(copy), hasLength(2));

    expect(await greenMail.messagesIn(sender, folders.all!), isEmpty);
    expect(await greenMail.messagesIn(sender, folders.trash!), isEmpty);

    // The id a desktop's sync engine derives from the Sent copy it downloads.
    final mailboxes = [
      for (final header in ['to', 'cc', 'bcc']) ...?copy.decodeHeaderMailAddressValue(header)?.map((a) => a.email),
    ];
    final idFromSentCopy = MailspringIds.messageId(
      accountId: '3f9a01bc',
      unixDate: seconds(copy),
      subject: copy.decodeSubject(),
      mailboxes: mailboxes,
      headerMessageId: copy.getHeaderValue('message-id')!.replaceAll(RegExp('^<|>\$'), ''),
    );
    expect(idFromSentCopy, prepared.mailspringId);
  });

  test('untracked send is one submission with the original body', () async {
    final submissions = <int>[];
    final untracked = TrackedSender(
      greenMail.session(sender),
      server,
      folders: (_) async => folders,
      submit: (client, mime, from, to) async {
        submissions.add(to.length);
        await client.sendMessageText(mime, MailAddress(null, from), [for (final r in to) MailAddress(null, r)]);
      },
    );
    await untracked.send(PreparedMessage.create(message(trackOpens: false, trackLinks: false), '3f9a01bc'));

    expect(submissions, [3]);
    for (final recipient in recipients) {
      final body = (await greenMail.messagesIn(recipient, 'INBOX')).single.decodeTextHtmlPart()!;
      expect(body, isNot(contains('/o/')));
      expect(body, contains('href="https://example.com/fiyat?x=1"'));
    }
    expect(await greenMail.messagesIn(sender, folders.sent), isEmpty);
  });

  test('open tracking alone leaves links untouched', () async {
    await gmailLikeSender().send(PreparedMessage.create(message(trackOpens: true, trackLinks: false), '3f9a01bc'));
    final body = (await greenMail.messagesIn('ali@example.com', 'INBOX')).single.decodeTextHtmlPart()!;
    expect(body, contains('/o/'));
    expect(body, contains('href="https://example.com/fiyat?x=1"'));
  });
}
