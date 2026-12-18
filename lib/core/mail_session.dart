import 'package:enough_mail/enough_mail.dart';

class MailServers {
  const MailServers({
    this.smtpHost = 'smtp.gmail.com',
    this.smtpPort = 587,
    this.imapHost = 'imap.gmail.com',
    this.imapPort = 993,
    this.secure = true,
  });

  final String smtpHost;
  final int smtpPort;
  final String imapHost;
  final int imapPort;

  /// STARTTLS for SMTP and implicit TLS for IMAP, as Gmail requires.
  final bool secure;
}

sealed class MailAuth {
  const MailAuth(this.emailAddress);
  final String emailAddress;
}

/// Same scope as the desktop (https://mail.google.com/), sent as SASL XOAUTH2.
final class OAuthAuth extends MailAuth {
  const OAuthAuth(super.emailAddress, this.accessToken);
  final String accessToken;
}

/// A Google app password, or a plain password for a test server.
final class PasswordAuth extends MailAuth {
  const PasswordAuth(super.emailAddress, this.password);
  final String password;
}

class MailSession {
  MailSession(this.servers, this.auth);

  final MailServers servers;
  final MailAuth auth;

  static const _timeout = Duration(seconds: 20);

  Future<SmtpClient> connectSmtp() async {
    final client = SmtpClient('mailspring-mobile');
    await client.connectToServer(servers.smtpHost, servers.smtpPort, isSecure: false, timeout: _timeout);
    await client.ehlo();
    if (servers.secure) {
      await client.startTls();
    }
    switch (auth) {
      case OAuthAuth(:final emailAddress, :final accessToken):
        await client.authenticate(emailAddress, accessToken, AuthMechanism.xoauth2);
      case PasswordAuth(:final emailAddress, :final password):
        await client.authenticate(emailAddress, password, AuthMechanism.plain);
    }
    return client;
  }

  Future<ImapClient> connectImap() async {
    final client = ImapClient(defaultResponseTimeout: const Duration(seconds: 60));
    await client.connectToServer(servers.imapHost, servers.imapPort, isSecure: servers.secure, timeout: _timeout);
    switch (auth) {
      case OAuthAuth(:final emailAddress, :final accessToken):
        await client.authenticateWithOAuth2(emailAddress, accessToken);
      case PasswordAuth(:final emailAddress, :final password):
        await client.login(emailAddress, password);
    }
    return client;
  }
}

Future<void> closeImap(ImapClient client) async {
  try {
    await client.logout();
  } finally {
    await client.disconnect();
  }
}
