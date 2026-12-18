import 'dart:async';
import 'dart:io';

import 'package:enough_mail/enough_mail.dart';
import 'package:mailspring_mobile/core/mail_session.dart';

/// GreenMail (the SMTP/IMAP test server the Kotlin tests used) run as a separate Java
/// process on free ports. Needs `java` on PATH; the jar is downloaded once into .dart_tool.
class GreenMail {
  GreenMail._(this._process, this.smtpPort, this.imapPort);

  static const _version = '1.6.15';
  static const password = 'secret';

  final Process _process;
  final int smtpPort;
  final int imapPort;

  MailServers get servers =>
      MailServers(smtpHost: '127.0.0.1', smtpPort: smtpPort, imapHost: '127.0.0.1', imapPort: imapPort, secure: false);

  MailSession session(String user) => MailSession(servers, PasswordAuth(user, password));

  static Future<GreenMail> start(List<String> users) async {
    final jar = await _jar();
    final ports = [for (var i = 0; i < 3; i++) await _freePort()];
    final process = await Process.start('java', [
      '-Dgreenmail.hostname=127.0.0.1',
      '-Dgreenmail.smtp.port=${ports[0]}',
      '-Dgreenmail.imap.port=${ports[1]}',
      '-Dgreenmail.api.port=${ports[2]}',
      '-Dgreenmail.users=${users.map((u) => '${u.split('@')[0]}:$password@${u.split('@')[1]}').join(',')}',
      '-Dgreenmail.users.login=email',
      '-jar',
      jar,
    ]);
    final log = StringBuffer();
    process.stdout.transform(const SystemEncoding().decoder).listen(log.write);
    process.stderr.transform(const SystemEncoding().decoder).listen(log.write);
    final greenMail = GreenMail._(process, ports[0], ports[1]);
    final deadline = DateTime.now().add(const Duration(seconds: 30));
    for (final port in [ports[0], ports[1]]) {
      while (true) {
        try {
          (await Socket.connect('127.0.0.1', port)).destroy();
          break;
        } on SocketException {
          if (DateTime.now().isAfter(deadline)) {
            process.kill();
            throw StateError('GreenMail did not start:\n$log');
          }
          await Future<void>.delayed(const Duration(milliseconds: 200));
        }
      }
    }
    return greenMail;
  }

  Future<void> stop() async {
    _process.kill();
    await _process.exitCode;
  }

  Future<T> withImap<T>(String user, Future<T> Function(ImapClient client) block) async {
    final client = await session(user).connectImap();
    try {
      return await block(client);
    } finally {
      await closeImap(client);
    }
  }

  Future<void> createFolders(String user, List<String> folders) => withImap(user, (client) async {
        for (final folder in folders) {
          try {
            await client.createMailbox(folder);
          } on ImapException catch (e) {
            // CREATE succeeded; enough_mail's follow-up LIST does not find names with spaces.
            if (!e.message!.startsWith('Unable to find just created mailbox')) rethrow;
          }
        }
      });

  Future<void> append(String user, String folder, String mime) =>
      withImap(user, (client) => client.appendMessageText(mime, targetMailboxPath: folder));

  /// Every message in [folder] with its flags, parsed.
  Future<List<MimeMessage>> messagesIn(String user, String folder) => withImap(user, (client) async {
        final box = await client.selectMailboxByPath(folder);
        if (box.messagesExists == 0) return <MimeMessage>[];
        final result = await client.fetchMessages(MessageSequence.fromAll(), '(FLAGS BODY.PEEK[])');
        return result.messages;
      });

  static Future<int> _freePort() async {
    final socket = await ServerSocket.bind(InternetAddress.loopbackIPv4, 0);
    final port = socket.port;
    await socket.close();
    return port;
  }

  static Future<String> _jar() async {
    final fromEnv = Platform.environment['GREENMAIL_JAR'];
    if (fromEnv != null) return fromEnv;
    final file = File('.dart_tool/greenmail/greenmail-standalone-$_version.jar');
    if (file.existsSync()) return file.path;
    file.parent.createSync(recursive: true);
    final client = HttpClient()..findProxy = HttpClient.findProxyFromEnvironment;
    final path = 'com/icegreen/greenmail-standalone/$_version/greenmail-standalone-$_version.jar';
    try {
      // Google's mirror of Maven Central first: repo1 answers 429 to busy CI runners.
      for (final base in ['https://maven-central.storage-download.googleapis.com/maven2', 'https://repo1.maven.org/maven2']) {
        final response = await (await client.getUrl(Uri.parse('$base/$path'))).close();
        if (response.statusCode != 200) {
          await response.drain<void>();
          continue;
        }
        final partial = File('${file.path}.part');
        await response.pipe(partial.openWrite());
        partial.renameSync(file.path);
        return file.path;
      }
      throw StateError('GreenMail $_version could not be downloaded');
    } finally {
      client.close();
    }
  }
}
