import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:mailspring_mobile/core/http.dart';
import 'package:mailspring_mobile/core/mailspring_api.dart';
import 'package:mailspring_mobile/core/mailspring_ids.dart';
import 'package:mailspring_mobile/core/message_body.dart';
import 'package:mailspring_mobile/core/outgoing_message.dart';
import 'package:mailspring_mobile/core/send_flow.dart';
import 'package:mailspring_mobile/core/tracked_sender.dart';
import 'package:mailspring_mobile/core/tracking.dart';
import 'package:mailspring_mobile/core/tracking_activity.dart';

import '../support/greenmail.dart';

/// The whole path from the phone to a desktop, against a real Mailspring-API checkout (set
/// MAILSPRING_API_DIR to it, with `npm ci` done) and GreenMail standing in for Gmail: send
/// from the app's code, open the pixel and click a link as the recipient, then read the
/// result the way the app's activity screen and a desktop's /deltas stream do.
void main() {
  final source = Platform.environment['MAILSPRING_API_DIR'];
  final skip = source == null || !File('$source/index.js').existsSync() ? 'MAILSPRING_API_DIR not set' : null;

  const port = 5196;
  const server = 'http://127.0.0.1:$port';
  const apiUser = 'phone@example.com';
  const apiPassword = 'correct horse battery';
  const me = 'sender@example.com';
  Process? api;
  Directory? workdir;
  final log = StringBuffer();

  setUpAll(() async {
    if (skip != null) return;
    final dir = await Directory.systemTemp.createTemp('mailspring-api-e2e');
    workdir = dir;
    for (final f in ['index.js', 'manage.js', 'push.js', 'package.json']) {
      File('$source/$f').copySync('${dir.path}/$f');
    }
    await Process.run('cp', ['-r', '$source/static', '${dir.path}/static']);
    Link('${dir.path}/node_modules').createSync('$source/node_modules');
    await Process.run(
      'node',
      ['manage.js', 'user', 'add', '--fullName', 'Phone User', '--email', apiUser, '--password', apiPassword],
      workingDirectory: dir.path,
    );
    final process = await Process.start(
      'node',
      ['index.js'],
      workingDirectory: dir.path,
      environment: {'API_PORT': '$port'},
    );
    api = process;
    process.stdout.transform(utf8.decoder).listen(log.write);
    process.stderr.transform(utf8.decoder).listen(log.write);
    final deadline = DateTime.now().add(const Duration(seconds: 15));
    while (true) {
      try {
        await Http.request('$server/robots.txt');
        break;
      } catch (_) {
        if (DateTime.now().isAfter(deadline)) throw StateError('API did not start:\n$log');
        await Future<void>.delayed(const Duration(milliseconds: 100));
      }
    }
  });

  tearDownAll(() async {
    api?.kill();
    final dir = workdir;
    if (dir != null) {
      // Remove the node_modules link itself first so the checkout's real one stays intact.
      Link('${dir.path}/node_modules').deleteSync();
      dir.deleteSync(recursive: true);
    }
  });

  Future<int> get(String url) async {
    final client = HttpClient();
    try {
      final request = await client.getUrl(Uri.parse(url));
      request.followRedirects = false;
      final response = await request.close();
      await response.drain<void>();
      return response.statusCode;
    } finally {
      client.close();
    }
  }

  Future<List<Map<String, dynamic>>> deltaEvents(String token, String accountId, int count) async {
    final client = HttpClient();
    try {
      final request = await client.getUrl(Uri.parse('$server/deltas/$accountId/streaming?cursor=0'));
      request.headers.set('Authorization', 'Basic ${base64.encode(utf8.encode('$token:'))}');
      final response = await request.close();
      final events = <Map<String, dynamic>>[];
      await for (final line in response.transform(utf8.decoder).transform(const LineSplitter()).timeout(const Duration(seconds: 5))) {
        if (line.trim().isEmpty) continue;
        events.add(jsonDecode(line) as Map<String, dynamic>);
        if (events.length >= count) break;
      }
      return events;
    } finally {
      client.close(force: true);
    }
  }

  test('phone send is counted and reaches the desktops under the sync engine id', () async {
    final greenMail = await GreenMail.start([me, 'ali@example.com']);
    try {
      await greenMail.createFolders(me, ['Sent']);

      final token = await MailspringApi(server).login(apiUser, apiPassword);
      final client = MailspringApi(server, token);
      expect((await client.me())['emailAddress'], apiUser);
      await client.registerPushDevice('fcm-token-from-phone');

      final accountId = MailspringIds.gmailAccountId(me);
      final sender = TrackedSender(
        greenMail.session(me),
        server,
        folders: (_) async => const GmailFolders(sent: 'Sent'),
        sentCopyDelaysSeconds: const [0],
      );
      final prepared = await SendFlow(client, sender, server).send(
        OutgoingMessage(
          fromName: 'Phone',
          fromEmail: me,
          to: ['ali@example.com'],
          subject: 'Uçtan uca',
          body: MessageBody('Detaylar: https://example.com/detay'),
        ),
        accountId,
      );

      // The recipient's mail client loads the pixel and follows the link.
      final body = (await greenMail.messagesIn('ali@example.com', 'INBOX')).single.decodeTextHtmlPart()!;
      final pixel = RegExp(r'src="([^"]+/o/[^"]+\.png)"').firstMatch(body)!.group(1)!;
      final link = RegExp(r'href="([^"]+/link/[^"]+)"').firstMatch(body)!.group(1)!.replaceAll('&amp;', '&');
      expect(await get(pixel), 200);
      expect(await get(link), 302);

      final metadata = await client.listMetadata(accountId);
      final open = metadata.singleWhere((m) => m['plugin_id'] == openTrackingPlugin);
      expect(open['object_id'], prepared.mailspringId);
      expect(open['value']['open_count'], 1);

      final activity = TrackingActivity.fromMetadata(metadata).single;
      expect(activity.headerMessageId, prepared.headerMessageId);
      expect(activity.opens.single.recipient, 'ali@example.com');
      expect(activity.clicks.single.url, 'https://example.com/detay');
      expect(activity.clicks.single.recipient, 'ali@example.com');

      // What a desktop's MetadataWorker reads from /deltas/<accountId>/streaming.
      final deltas = await deltaEvents(token, accountId, 4);
      expect(deltas.every((d) => d['attributes']['object_id'] == prepared.mailspringId), isTrue, reason: '$deltas');
      final lastOpen = deltas.lastWhere((d) => d['attributes']['plugin_id'] == openTrackingPlugin);
      expect(lastOpen['attributes']['value']['open_count'], 1);
    } finally {
      await greenMail.stop();
    }
  }, skip: skip);
}
