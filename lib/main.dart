import 'package:dynamic_color/dynamic_color.dart';
import 'package:flutter/services.dart';
import 'package:flutter_localizations/flutter_localizations.dart' show GlobalWidgetsLocalizations;
import 'package:intl/date_symbol_data_local.dart';
import 'package:material_ui/material_ui.dart';

import 'app/app_state.dart';
import 'app/models.dart';
import 'app/platform.dart';
import 'app/push.dart';
import 'app/storage.dart';
import 'l10n/app_localizations.dart';
import 'ui/activity_screens.dart';
import 'ui/common.dart';
import 'ui/compose_screen.dart';
import 'ui/settings_screens.dart';
import 'ui/setup_screens.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(statusBarColor: Colors.transparent, systemNavigationBarColor: Colors.transparent),
  );
  await initializeDateFormatting();
  await useDeviceProxy();
  final config = await loadConfig();
  final state = AppState(config, AppStorage());
  final launchedFrom = await Push.init(pushConfigured: config.pushConfigured, onTap: state.openFromNotification);
  await state.start();
  if (launchedFrom != null) state.openFromNotification(launchedFrom);
  runApp(MailspringMobile(state));
}

/// Fallback when the device offers no wallpaper colors (before Android 12).
const _seed = Color(0xFF00658E);

class MailspringMobile extends StatelessWidget {
  const MailspringMobile(this.state, {super.key});

  final AppState state;

  @override
  Widget build(BuildContext context) => DynamicColorBuilder(
    builder: (light, dark) => ListenableBuilder(
      listenable: state,
      builder: (context, _) => MaterialApp(
        title: 'Mailspring Mobile',
        themeMode: switch (state.theme) {
          ThemePreference.system => ThemeMode.system,
          ThemePreference.light => ThemeMode.light,
          ThemePreference.dark => ThemeMode.dark,
        },
        theme: ThemeData(colorScheme: light ?? ColorScheme.fromSeed(seedColor: _seed)),
        darkTheme: ThemeData(
          colorScheme: dark ?? ColorScheme.fromSeed(seedColor: _seed, brightness: Brightness.dark),
        ),
        localizationsDelegates: const [
          AppLocalizations.delegate,
          GlobalMaterialLocalizations.delegate,
          GlobalWidgetsLocalizations.delegate,
        ],
        supportedLocales: AppLocalizations.supportedLocales,
        home: _Shell(state),
      ),
    ),
  );
}

class _Shell extends StatefulWidget {
  const _Shell(this.state);

  final AppState state;

  @override
  State<_Shell> createState() => _ShellState();
}

class _ShellState extends State<_Shell> {
  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    state.addListener(_onChange);
  }

  @override
  void dispose() {
    state.removeListener(_onChange);
    super.dispose();
  }

  void _onChange() {
    final message = state.message;
    if (message != null) {
      state.dismissMessage();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(message), showCloseIcon: true, behavior: SnackBarBehavior.floating));
    }
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    state.l10n = context.l10n;
    return PopScope(
      canPop: state.screen != Screen.main || state.route is ActivityRoute,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) state.back();
      },
      child: switch (state.screen) {
        Screen.missingConfig => Scaffold(
          body: SafeArea(
            child: Padding(padding: const EdgeInsets.all(32), child: Text(context.l10n.missingConfig)),
          ),
        ),
        Screen.setupServer => SetupServerScreen(state),
        Screen.setupGmail => SetupGmailScreen(state),
        Screen.setupNotifications => SetupNotificationsScreen(state),
        Screen.main => switch (state.route) {
          ActivityRoute() => ActivityScreen(state),
          DetailRoute route => DetailScreen(state, route),
          ComposeRoute() => ComposeScreen(state),
          SettingsRoute() => SettingsScreen(state),
          AccountRoute route => AccountScreen(state, route, key: ValueKey(route.email)),
          AddAccountRoute() => AddAccountScreen(state),
        },
      },
    );
  }
}
