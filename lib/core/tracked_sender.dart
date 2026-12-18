import 'package:enough_mail/enough_mail.dart';

import 'mail_session.dart';
import 'mailspring_ids.dart';
import 'outgoing_message.dart';
import 'tracking.dart';

/// Gmail's special-use folders; their names depend on the account's language.
class GmailFolders {
  const GmailFolders({required this.sent, this.all, this.trash});

  final String sent;
  final String? all;
  final String? trash;

  static Future<GmailFolders> resolve(ImapClient client) async {
    final boxes = await client.listMailboxes(recursive: true);
    String? find(MailboxFlag flag) => boxes.where((b) => b.hasFlag(flag)).firstOrNull?.path;
    final sent = find(MailboxFlag.sent);
    if (sent == null) {
      throw StateError('No Sent folder is visible over IMAP. Enable "Show in IMAP" for Sent Mail in Gmail settings.');
    }
    return GmailFolders(sent: sent, all: find(MailboxFlag.all), trash: find(MailboxFlag.trash));
  }
}

class PreparedMessage {
  PreparedMessage(this.message, this.accountId, this.headerMessageId, this.unixDate);

  factory PreparedMessage.create(OutgoingMessage message, String accountId, {DateTime? now}) => PreparedMessage(
        message,
        accountId,
        MailspringIds.newHeaderMessageId(),
        (now ?? DateTime.now()).millisecondsSinceEpoch ~/ 1000,
      );

  final OutgoingMessage message;
  final String accountId;
  final String headerMessageId;
  final int unixDate;

  /// The sync engine's id for the Sent copy, under which the desktop looks up metadata.
  late final String mailspringId = MailspringIds.messageId(
    accountId: accountId,
    unixDate: unixDate,
    subject: message.subject,
    mailboxes: [...message.to, ...message.cc, ...message.bcc],
    headerMessageId: headerMessageId,
  );
}

typedef Submit = Future<void> Function(SmtpClient client, String mime, String from, List<String> recipients);

Future<void> _smtpSubmit(SmtpClient client, String mime, String from, List<String> recipients) =>
    client.sendMessageText(mime, MailAddress(null, from), [for (final r in recipients) MailAddress(null, r)]);

/// Sends a message the way the sync engine's performRemoteSendDraft does (TaskProcessor.cpp):
///
/// - untracked: one SMTP submission; Gmail files the Sent copy itself.
/// - tracked ("multisend"): one SMTP submission per recipient, each body carrying that
///   recipient's pixel and link redirects. Gmail files a copy of each, so those are deleted
///   from Sent and again from All Mail (a move to Trash + expunge leaves Gmail copies in All
///   Mail), and one clean copy without tracking is appended to Sent. That copy is the one the
///   desktops sync and match the metadata to.
class TrackedSender {
  TrackedSender(
    this.session,
    this.serverUrl, {
    Future<GmailFolders> Function(ImapClient client)? folders,
    this.sentCopyDelaysSeconds = const [0, 1, 1, 2, 2, 3, 3],
    Submit? submit,
  })  : folders = folders ?? GmailFolders.resolve,
        submit = submit ?? _smtpSubmit;

  final MailSession session;
  final String serverUrl;
  final Future<GmailFolders> Function(ImapClient client) folders;
  final List<int> sentCopyDelaysSeconds;
  final Submit submit;

  /// The per-recipient copies are dated one second later than the clean Sent copy, so the
  /// sync engine gives the copies Gmail files in Sent a different id. Otherwise a desktop
  /// that syncs one of them before it is deleted attaches the waiting metadata to it
  /// (MailModel::beforeSave consumes DetatchedPluginMetadata on a message's first save) and
  /// loses it when that message is removed; the clean copy then has none.
  static const trackedCopyDateOffset = 1;

  /// [onRecipientSent] runs after each recipient's SMTP submission (once per recipient, all
  /// together, when untracked).
  Future<void> send(PreparedMessage prepared, {void Function(String recipient)? onRecipientSent}) async {
    final message = prepared.message;
    final selfHtml = message.body.html();
    final smtp = await session.connectSmtp();
    try {
      if (!message.isTracked) {
        await submit(smtp, _build(prepared, selfHtml, withBcc: false), message.fromEmail, message.recipients);
        message.recipients.forEach(onRecipientSent ?? (_) {});
        return;
      }
      for (final recipient in message.recipients) {
        final html = message.body.html(
          href: (index, url) =>
              message.trackLinks ? Tracking.linkHref(serverUrl, prepared.headerMessageId, index, url, recipient) : url,
          trailer:
              message.trackOpens ? Tracking.pixelHtml(serverUrl, prepared.headerMessageId, prepared.accountId, recipient) : '',
        );
        final mime = _build(prepared, html, withBcc: false, unixDate: prepared.unixDate + trackedCopyDateOffset);
        await submit(smtp, mime, message.fromEmail, [recipient]);
        onRecipientSent?.call(recipient);
      }
    } finally {
      await _quit(smtp);
    }
    await _replaceSentCopies(prepared, selfHtml);
  }

  String _build(PreparedMessage prepared, String html, {required bool withBcc, int? unixDate}) => MimeFactory.build(
        prepared.message,
        headerMessageId: prepared.headerMessageId,
        unixDate: unixDate ?? prepared.unixDate,
        html: html,
        withBcc: withBcc,
      );

  Future<void> _quit(SmtpClient smtp) async {
    try {
      await smtp.quit();
    } finally {
      await smtp.disconnect();
    }
  }

  Future<void> _replaceSentCopies(PreparedMessage prepared, String selfHtml) async {
    final imap = await session.connectImap();
    try {
      final names = await folders(imap);
      final copies = await _waitForSentCopies(imap, names.sent, prepared.headerMessageId, prepared.message.recipients.length);
      if (copies.isNotEmpty) {
        await _remove(imap, names.sent, copies, names.trash);
        final all = names.all;
        if (all != null) {
          final inAll = await _findUids(imap, all, prepared.headerMessageId);
          if (inAll.isNotEmpty) await _remove(imap, all, inAll, names.trash);
        }
      }
      await imap.appendMessageText(
        _build(prepared, selfHtml, withBcc: true),
        targetMailboxPath: names.sent,
        flags: [MessageFlags.seen],
      );
    } finally {
      await closeImap(imap);
    }
  }

  Future<List<int>> _waitForSentCopies(ImapClient imap, String sent, String headerMessageId, int expected) async {
    var uids = <int>[];
    for (final delay in sentCopyDelaysSeconds) {
      if (delay > 0) await Future<void>.delayed(Duration(seconds: delay));
      uids = await _findUids(imap, sent, headerMessageId);
      if (uids.length >= expected) break;
    }
    return uids;
  }

  Future<List<int>> _findUids(ImapClient imap, String folder, String headerMessageId) async {
    await imap.selectMailboxByPath(folder);
    try {
      final result = await imap.uidSearchMessages(searchCriteria: 'HEADER Message-ID "$headerMessageId"');
      return result.matchingSequence?.toList() ?? [];
    } finally {
      await imap.closeMailbox();
    }
  }

  /// _removeMessagesResilient: flag deleted, move to Trash when MOVE is supported, expunge there.
  Future<void> _remove(ImapClient imap, String folder, List<int> uids, String? trash) async {
    await imap.selectMailboxByPath(folder);
    try {
      final sequence = MessageSequence.fromIds(uids, isUid: true);
      await imap.uidStore(sequence, [MessageFlags.deleted], action: StoreAction.add, silent: true);
      if (trash == null || !imap.serverInfo.supportsMove) {
        await imap.uidExpunge(sequence);
        return;
      }
      final moved = await imap.uidMove(sequence, targetMailboxPath: trash);
      // Without COPYUID the copies stay in Trash, which Gmail empties after 30 days.
      final trashUids = moved.responseCodeCopyUid?.targetSequence;
      if (trashUids == null || trashUids.isEmpty) return;
      // Gmail clears \Deleted on move, so it is set again before expunging the copies.
      await imap.closeMailbox();
      await imap.selectMailboxByPath(trash);
      await imap.uidStore(trashUids, [MessageFlags.deleted], action: StoreAction.add, silent: true);
      await imap.uidExpunge(trashUids);
    } finally {
      await imap.closeMailbox();
    }
  }
}
