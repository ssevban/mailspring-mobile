import 'dart:async';
import 'dart:io';
import 'dart:math';
import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/widgets.dart';
import 'package:url_launcher/url_launcher.dart';

import '../core/gmail_oauth.dart';
import '../core/http.dart';
import '../core/loopback_redirect.dart';
import '../core/mail_session.dart';
import '../core/mailspring_api.dart';
import '../core/mailspring_ids.dart';
import '../core/message_body.dart';
import '../core/outgoing_message.dart';
import '../core/send_flow.dart';
import '../core/tracked_sender.dart';
import '../core/tracking_activity.dart';
import '../l10n/app_localizations.dart';
import 'models.dart';
import 'platform.dart';
import 'push.dart';
import 'storage.dart';

/// The app's state and actions; screens read it and call its methods.
class AppState extends ChangeNotifier {
  AppState(this.config, this.storage) : _oauth = GmailOAuth(config.gmailClientId, config.gmailClientSecret) {
    _lifecycle = AppLifecycleListener(
      onResume: () => _foreground.value = true,
      onPause: () => _foreground.value = false,
    );
  }

  final AppConfig config;
  final AppStorage storage;
  final GmailOAuth _oauth;
  late final AppLifecycleListener _lifecycle;
  AppLocalizations l10n = lookupAppLocalizations(const Locale('en'));

  /// Whether the app is in front. Android cuts off network for an app in the background
  /// when data saver or battery restrictions apply (DNS then fails), and during Google
  /// sign-in the browser is in front.
  final _foreground = ValueNotifier<bool>(true);

  final _accessTokens = <String, (String, DateTime)>{};
  StreamSubscription<String>? _tokenRefresh;

  Screen screen = Screen.setupServer;
  AppRoute route = const ActivityRoute();
  bool busy = false;
  bool refreshing = false;
  String? message;
  List<GmailAccount> accounts = [];
  String? apiEmail;
  List<ActivityItem> activity = [];
  bool activityLoaded = false;
  Map<String, int> metadataCounts = {};
  ComposeState compose = const ComposeState();
  SendProgress? sending;
  bool notifyOpens = true;
  bool notifyClicks = true;
  ThemePreference theme = ThemePreference.system;

  /// Set while Google sign-in waits for its redirect.
  String? oauthUrl;
  LoopbackRedirect? _loopback;
  bool _oauthCancelled = false;

  String? _apiToken;

  MailspringApi get _api => MailspringApi(config.serverUrl, _apiToken);

  Future<void> start() async {
    notifyOpens = await storage.notifyOpens();
    notifyClicks = await storage.notifyClicks();
    theme = await storage.themePreference();
    compose = await _newCompose();
    await _refreshIdentity();
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    _tokenRefresh?.cancel();
    super.dispose();
  }

  Future<Screen> _currentScreen() async {
    if (config.serverUrl.isEmpty) return Screen.missingConfig;
    if (_apiToken == null) return Screen.setupServer;
    if (!await storage.gmailStepDone()) return Screen.setupGmail;
    if (!await storage.notificationStepDone()) return Screen.setupNotifications;
    return Screen.main;
  }

  Future<void> _refreshIdentity() async {
    final before = screen;
    _apiToken = await storage.apiToken();
    accounts = await storage.accounts();
    apiEmail = await storage.apiEmail();
    screen = await _currentScreen();
    notifyListeners();
    if (before != Screen.main && screen == Screen.main) _onMainShown();
  }

  Future<ComposeState> _newCompose() async {
    final all = await storage.accounts();
    final last = await storage.lastSender();
    final from = all.any((a) => a.emailAddress == last) ? last : all.firstOrNull?.emailAddress;
    return ComposeState(from: from, trackOpens: await storage.trackOpens(), trackLinks: await storage.trackLinks());
  }

  void dismissMessage() {
    message = null;
  }

  void navigate(AppRoute next) {
    route = next;
    notifyListeners();
  }

  /// Returns false when there is nowhere to go back to inside the app.
  bool back() {
    switch (route) {
      case ActivityRoute():
        return false;
      case AccountRoute() || AddAccountRoute():
        navigate(const SettingsRoute());
      default:
        navigate(const ActivityRoute());
    }
    return true;
  }

  void openFromNotification(NotificationTarget target) {
    if (screen != Screen.main) return;
    navigate(DetailRoute(target.accountId, target.headerMessageId));
    loadActivity();
  }

  String _errorText(Object e) {
    if (e is HttpStatusException) return e.status == 401 ? l10n.errorUnauthorized : l10n.errorHttp(e.status);
    if (e is SocketException) return e.message.isEmpty ? e.toString() : '${e.message} (${e.address?.host ?? e.osError?.message ?? ''})';
    if (e is StateError) return e.message;
    return e.toString();
  }

  Future<void> _handleError(Object e) async {
    if (e is HttpStatusException && e.status == 401 && _apiToken != null) await storage.setApiToken(null);
    message = _errorText(e);
    notifyListeners();
  }

  /// Runs [block], shows its error, and signs out of the API on a 401.
  Future<void> _run(Future<void> Function() block) async {
    busy = true;
    message = null;
    notifyListeners();
    try {
      await block();
    } catch (e) {
      await _handleError(e);
    } finally {
      busy = false;
      await _refreshIdentity();
    }
  }

  Future<void> loginToApi(String email, String password) => _run(() async {
        final String token;
        try {
          token = await MailspringApi(config.serverUrl).login(email.trim(), password);
        } on HttpStatusException catch (e) {
          if (e.status == 401 || e.status == 403) throw StateError(l10n.errorLoginFailed);
          rethrow;
        }
        await storage.setApiToken(token);
        await storage.setApiEmail(email.trim());
        _apiToken = token;
        await _registerPushQuietly();
      });

  Future<void> finishGmailStep() async {
    await storage.setGmailStepDone();
    await _refreshIdentity();
  }

  Future<void> finishNotificationStep() async {
    await Push.requestPermission();
    await storage.setNotificationStepDone();
    await _refreshIdentity();
  }

  Future<void> skipNotificationStep() async {
    await storage.setNotificationStepDone();
    await _refreshIdentity();
  }

  Future<void> _saveAccount(GmailAccount account, String secret) async {
    await storage.setGmailSecret(account.emailAddress, secret);
    final all = await storage.accounts();
    await storage.setAccounts([...all.where((a) => a.emailAddress != account.emailAddress), account]);
    if (compose.from == null) compose = compose.copyWith(from: account.emailAddress);
    if (route is AddAccountRoute) route = const SettingsRoute();
    if (screen == Screen.main) loadActivity();
  }

  Future<void> startGoogleSignIn() => _run(() async {
        final state = List.generate(16, (_) => Random.secure().nextInt(256).toRadixString(16).padLeft(2, '0')).join();
        final loopback = await LoopbackRedirect.bind(GmailOAuth.loopbackPort);
        _loopback = loopback;
        _oauthCancelled = false;
        final RedirectResult? result;
        try {
          oauthUrl = _oauth.authorizationUrl(state);
          notifyListeners();
          await launchUrl(Uri.parse(oauthUrl!), mode: LaunchMode.inAppBrowserView);
          result = await loopback.waitForRedirect(timeout: const Duration(minutes: 5), page: _oauthDonePage());
        } finally {
          await loopback.close();
          _loopback = null;
          oauthUrl = null;
        }
        if (_oauthCancelled) return;
        if (result == null) throw StateError(l10n.errorOauthTimeout);
        if (result.error != null) throw StateError(result.error!);
        if (result.state != state || result.code == null) throw StateError(l10n.errorOauthState);

        // The code is single-use, so it is exchanged only once the app is back in front.
        await _whenForeground();
        final tokens = await _oauth.exchangeCode(result.code!);
        final refreshToken = tokens.refreshToken;
        if (refreshToken == null) throw StateError(l10n.errorNoRefreshToken);
        final email = await _oauth.emailAddress(tokens.accessToken);
        final existing = (await storage.accounts()).where((a) => a.emailAddress == email).firstOrNull;
        _accessTokens[email] = (tokens.accessToken, DateTime.now().add(Duration(seconds: tokens.expiresInSeconds)));
        await _saveAccount(
          GmailAccount(
            emailAddress: email,
            displayName: existing?.displayName ?? '',
            usesOAuth: true,
            accountId: existing?.accountId ?? MailspringIds.gmailAccountId(email),
          ),
          refreshToken,
        );
      });

  Future<void> _whenForeground() async {
    if (_foreground.value) return;
    final done = Completer<void>();
    void listener() {
      if (_foreground.value && !done.isCompleted) done.complete();
    }

    _foreground.addListener(listener);
    await done.future;
    _foreground.removeListener(listener);
  }

  String _oauthDonePage() {
    const returnLink = 'intent://oauth#Intent;scheme=mailspringmobile;package=com.ssevban.mailspringmobile;end';
    return '<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>'
        '<body style="font-family:sans-serif;text-align:center;padding:48px 16px">'
        '<p>${MessageBody.escape(l10n.oauthDone)}</p>'
        '<p><a href="$returnLink" style="font-size:18px">${MessageBody.escape(l10n.oauthReturn)}</a></p>'
        '</body></html>';
  }

  void cancelGoogleSignIn() {
    _oauthCancelled = true;
    _loopback?.close();
  }

  Future<void> addAppPasswordAccount(String email, String displayName, String appPassword) => _run(() async {
        final trimmed = email.trim();
        final auth = PasswordAuth(trimmed, appPassword.replaceAll(' ', ''));
        // Fails here, not at the first send, when the app password is wrong.
        await closeImap(await MailSession(const MailServers(), auth).connectImap());
        final existing = (await storage.accounts()).where((a) => a.emailAddress == trimmed).firstOrNull;
        await _saveAccount(
          GmailAccount(
            emailAddress: trimmed,
            displayName: displayName.trim(),
            usesOAuth: false,
            accountId: existing?.accountId ?? MailspringIds.gmailAccountId(trimmed),
          ),
          auth.password,
        );
      });

  void _onMainShown() {
    unawaited(() async {
      try {
        await _api.me();
        await _registerPushQuietly();
      } on HttpStatusException catch (e) {
        if (e.status == 401) {
          await storage.setApiToken(null);
          await _refreshIdentity();
        }
      } catch (_) {
        // Offline: the activity list shows its own error.
      }
    }());
    loadActivity();
  }

  Future<void> _registerPushQuietly() async {
    if (!config.pushConfigured || _apiToken == null) return;
    try {
      final token = await Push.token();
      if (token == null) return;
      await _api.registerPushDevice(token);
      await storage.setPushToken(token);
      _tokenRefresh ??= Push.tokenRefresh.listen((fresh) async {
        if (_apiToken == null) return;
        try {
          await _api.registerPushDevice(fresh);
          await storage.setPushToken(fresh);
        } catch (_) {
          // Registered again on the next app start.
        }
      });
    } catch (_) {
      // Push is optional; the activity list still works.
    }
  }

  Future<void> loadActivity() async {
    if (refreshing) return;
    refreshing = true;
    notifyListeners();
    try {
      final all = await storage.accounts();
      final records = {for (final r in await storage.sentRecords()) r.headerMessageId: r};
      final perAccount = await Future.wait(all.map((a) async => (a, await _api.listMetadata(a.accountId))));
      activity = [
        for (final (account, metadata) in perAccount)
          for (final message in TrackingActivity.fromMetadata(metadata))
            ActivityItem(account.accountId, account, message, records[message.headerMessageId]),
      ]..sort((a, b) => b.latest.compareTo(a.latest));
      metadataCounts = {for (final (account, metadata) in perAccount) account.accountId: metadata.length};
      activityLoaded = true;
    } catch (e) {
      await _handleError(e);
      await _refreshIdentity();
    } finally {
      refreshing = false;
      notifyListeners();
    }
  }

  Future<void> _updateAccount(String email, GmailAccount Function(GmailAccount) transform) async {
    await storage.setAccounts([for (final a in await storage.accounts()) a.emailAddress == email ? transform(a) : a]);
    await _refreshIdentity();
  }

  Future<void> setAccountId(String email, String accountId) async {
    final trimmed = accountId.trim();
    await _updateAccount(email, (a) => a.copyWith(accountId: trimmed.isEmpty ? MailspringIds.gmailAccountId(email) : trimmed));
    await loadActivity();
  }

  Future<void> setDisplayName(String email, String name) => _updateAccount(email, (a) => a.copyWith(displayName: name.trim()));

  Future<void> removeAccount(String email) async {
    await storage.setGmailSecret(email, null);
    await storage.setAccounts([for (final a in await storage.accounts()) if (a.emailAddress != email) a]);
    _accessTokens.remove(email);
    if (await storage.lastSender() == email) await storage.setLastSender(null);
    route = const SettingsRoute();
    compose = compose.copyWith(from: (await _newCompose()).from);
    await _refreshIdentity();
    await loadActivity();
  }

  Future<void> setNotifyOpens(bool value) async {
    await storage.setNotifyOpens(value);
    notifyOpens = value;
    notifyListeners();
  }

  Future<void> setNotifyClicks(bool value) async {
    await storage.setNotifyClicks(value);
    notifyClicks = value;
    notifyListeners();
  }

  Future<void> setTheme(ThemePreference value) async {
    await storage.setThemePreference(value);
    theme = value;
    notifyListeners();
  }

  Future<void> signOutApi() => _run(() async {
        final token = await storage.pushToken();
        if (token != null) {
          try {
            await _api.unregisterPushDevice(token);
          } catch (_) {
            // The session may already be gone; FCM tokens of signed-out devices go stale.
          }
        }
        await storage.setApiToken(null);
        await storage.setPushToken(null);
        route = const ActivityRoute();
        activity = [];
        activityLoaded = false;
      });

  void updateCompose(ComposeState Function(ComposeState) transform) {
    compose = transform(compose);
    notifyListeners();
    unawaited(storage.setTracking(compose.trackOpens, compose.trackLinks));
  }

  Future<void> addAttachments(List<PlatformFile> files) async {
    final picked = [for (final f in files) PickedFile(f.name, await f.length() ?? 0, f.readAsBytes)];
    updateCompose((c) => c.copyWith(attachments: [...c.attachments, ...picked]));
  }

  void removeAttachment(PickedFile file) => updateCompose((c) => c.copyWith(attachments: [...c.attachments]..remove(file)));

  List<String> _addresses(String field) => field.split(RegExp(r'[,;\s]+')).where((a) => a.isNotEmpty).toList();

  Future<MailAuth> _mailAuth(GmailAccount account) async {
    final email = account.emailAddress;
    final secret = await storage.gmailSecret(email);
    if (secret == null) throw StateError(l10n.errorNoAccount);
    if (!account.usesOAuth) return PasswordAuth(email, secret);
    final cached = _accessTokens[email];
    if (cached != null && cached.$2.isAfter(DateTime.now().add(const Duration(minutes: 1)))) return OAuthAuth(email, cached.$1);
    final tokens = await _oauth.refresh(secret);
    _accessTokens[email] = (tokens.accessToken, DateTime.now().add(Duration(seconds: tokens.expiresInSeconds)));
    return OAuthAuth(email, tokens.accessToken);
  }

  /// Gmail rejects messages over 25 MB; base64 adds a third.
  static const _maxAttachmentBytes = 18 * 1024 * 1024;

  Future<void> send() async {
    final draft = compose;
    final account = accounts.where((a) => a.emailAddress == draft.from).firstOrNull;
    if (account == null) {
      message = l10n.errorNoAccount;
      notifyListeners();
      return;
    }
    final to = _addresses(draft.to);
    final cc = _addresses(draft.cc);
    final bcc = _addresses(draft.bcc);
    if (to.isEmpty && cc.isEmpty && bcc.isEmpty) {
      message = l10n.errorNoRecipients;
      notifyListeners();
      return;
    }
    if (draft.attachments.fold<int>(0, (sum, f) => sum + f.size) > _maxAttachmentBytes) {
      message = l10n.errorAttachmentsTooLarge;
      notifyListeners();
      return;
    }
    await storage.setLastSender(account.emailAddress);
    sending = SendProgress([...to, ...cc, ...bcc]);
    notifyListeners();
    try {
      final attachments = <Attachment>[];
      for (final file in draft.attachments) {
        final Uint8List bytes;
        try {
          bytes = await file.read();
        } catch (_) {
          throw StateError(l10n.errorReadAttachment(file.name));
        }
        attachments.add(Attachment(file.name, _mimeType(file.name), bytes));
      }
      final outgoing = OutgoingMessage(
        fromName: account.displayName,
        fromEmail: account.emailAddress,
        to: to,
        cc: cc,
        bcc: bcc,
        subject: draft.subject,
        body: MessageBody(draft.body),
        attachments: attachments,
        trackOpens: draft.trackOpens,
        trackLinks: draft.trackLinks,
      );
      final sender = TrackedSender(MailSession(const MailServers(), await _mailAuth(account)), config.serverUrl);
      final prepared = await SendFlow(_api, sender, config.serverUrl).send(
        outgoing,
        account.accountId,
        onRecipientSent: (recipient) {
          final progress = sending;
          if (progress == null) return;
          sending = SendProgress(progress.recipients, {...progress.sent, recipient});
          notifyListeners();
        },
      );
      await storage.addSentRecord(SentRecord(prepared.headerMessageId, draft.subject, [...to, ...cc, ...bcc], prepared.unixDate));
      compose = await _newCompose();
      route = const ActivityRoute();
      message = l10n.sent;
      unawaited(loadActivity());
    } catch (e) {
      await _handleError(e);
      await _refreshIdentity();
    } finally {
      sending = null;
      notifyListeners();
    }
  }

  static String _mimeType(String name) {
    final ext = name.contains('.') ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : '';
    return const {
          'jpg': 'image/jpeg',
          'jpeg': 'image/jpeg',
          'png': 'image/png',
          'gif': 'image/gif',
          'webp': 'image/webp',
          'heic': 'image/heic',
          'mp4': 'video/mp4',
          'mov': 'video/quicktime',
          'pdf': 'application/pdf',
          'txt': 'text/plain',
          'csv': 'text/csv',
          'zip': 'application/zip',
          'doc': 'application/msword',
          'docx': 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
          'xls': 'application/vnd.ms-excel',
          'xlsx': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
          'ppt': 'application/vnd.ms-powerpoint',
          'pptx': 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        }[ext] ??
        'application/octet-stream';
  }
}
