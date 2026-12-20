import 'dart:convert';
import 'dart:typed_data';

import '../core/tracking_activity.dart';

class GmailAccount {
  const GmailAccount({required this.emailAddress, required this.displayName, required this.usesOAuth, required this.accountId});

  factory GmailAccount.fromJson(Map<String, dynamic> json) => GmailAccount(
        emailAddress: json['email'] as String,
        displayName: json['name'] as String,
        usesOAuth: json['oauth'] as bool,
        accountId: json['accountId'] as String,
      );

  final String emailAddress;
  final String displayName;
  final bool usesOAuth;

  /// Mailspring account id; derived like the desktop's unless set by hand in settings.
  final String accountId;

  Map<String, Object?> toJson() => {'email': emailAddress, 'name': displayName, 'oauth': usesOAuth, 'accountId': accountId};

  GmailAccount copyWith({String? displayName, String? accountId}) => GmailAccount(
        emailAddress: emailAddress,
        displayName: displayName ?? this.displayName,
        usesOAuth: usesOAuth,
        accountId: accountId ?? this.accountId,
      );
}

/// What the phone sent, so the activity list can show subjects (the server has none).
class SentRecord {
  const SentRecord(this.headerMessageId, this.subject, this.recipients, this.sentAt);

  factory SentRecord.fromJson(Map<String, dynamic> json) => SentRecord(
        json['headerMessageId'] as String,
        json['subject'] as String,
        (json['recipients'] as List).cast<String>(),
        json['sentAt'] as int,
      );

  final String headerMessageId;
  final String subject;
  final List<String> recipients;
  final int sentAt;

  Map<String, Object?> toJson() => {'headerMessageId': headerMessageId, 'subject': subject, 'recipients': recipients, 'sentAt': sentAt};

  static String encodeList(List<SentRecord> records) => jsonEncode([for (final r in records) r.toJson()]);
}

class ActivityItem {
  ActivityItem(this.accountId, this.account, this.message, this.record);

  final String accountId;
  final GmailAccount? account;
  final TrackedMessage message;
  final SentRecord? record;

  int get sentAt => record?.sentAt ?? message.sentAt;

  int get latest => message.lastActivity > sentAt ? message.lastActivity : sentAt;

  /// Who the message went to: known for phone-sent mail, otherwise only those who opened or clicked.
  List<String> get recipients =>
      record?.recipients ?? {for (final e in [...message.opens, ...message.clicks]) if (e.recipient.isNotEmpty) e.recipient}.toList();

  Set<String> get openedBy => {for (final e in message.opens) if (e.recipient.isNotEmpty) e.recipient};
}

/// A file picked for the message; read only when it is sent.
class PickedFile {
  PickedFile(this.name, this.size, this.read);

  final String name;
  final int size;
  final Future<Uint8List> Function() read;
}

class ComposeState {
  const ComposeState({
    this.from,
    this.to = '',
    this.cc = '',
    this.bcc = '',
    this.subject = '',
    this.body = '',
    this.attachments = const [],
    this.trackOpens = true,
    this.trackLinks = true,
  });

  final String? from;
  final String to;
  final String cc;
  final String bcc;
  final String subject;
  final String body;
  final List<PickedFile> attachments;
  final bool trackOpens;
  final bool trackLinks;

  ComposeState copyWith({
    String? from,
    String? to,
    String? cc,
    String? bcc,
    String? subject,
    String? body,
    List<PickedFile>? attachments,
    bool? trackOpens,
    bool? trackLinks,
  }) =>
      ComposeState(
        from: from ?? this.from,
        to: to ?? this.to,
        cc: cc ?? this.cc,
        bcc: bcc ?? this.bcc,
        subject: subject ?? this.subject,
        body: body ?? this.body,
        attachments: attachments ?? this.attachments,
        trackOpens: trackOpens ?? this.trackOpens,
        trackLinks: trackLinks ?? this.trackLinks,
      );
}

class SendProgress {
  const SendProgress(this.recipients, [this.sent = const {}]);

  final List<String> recipients;
  final Set<String> sent;
}

/// Light, dark or whatever the system uses; chosen in settings.
enum ThemePreference { system, light, dark }

enum Screen { missingConfig, setupServer, setupGmail, setupNotifications, main }

sealed class AppRoute {
  const AppRoute();
}

final class ActivityRoute extends AppRoute {
  const ActivityRoute();
}

final class DetailRoute extends AppRoute {
  const DetailRoute(this.accountId, this.headerMessageId);
  final String accountId;
  final String headerMessageId;
}

final class ComposeRoute extends AppRoute {
  const ComposeRoute();
}

final class SettingsRoute extends AppRoute {
  const SettingsRoute();
}

final class AccountRoute extends AppRoute {
  const AccountRoute(this.email);
  final String email;
}

final class AddAccountRoute extends AppRoute {
  const AddAccountRoute();
}
