import 'package:material_ui/material_ui.dart';

import '../app/app_state.dart';
import 'common.dart';

class _SetupStep extends StatelessWidget {
  const _SetupStep({required this.step, required this.title, required this.text, required this.bottom, required this.children});

  final int step;
  final String title;
  final String text;
  final List<Widget> bottom;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              LinearProgressIndicator(value: step / 3),
              Expanded(
                child: ListView(
                  children: [
                    const SizedBox(height: 24),
                    Text(context.l10n.setupStep(step, 3), style: theme.textTheme.labelLarge?.copyWith(color: theme.colorScheme.primary)),
                    const SizedBox(height: 8),
                    Text(title, style: theme.textTheme.headlineMedium),
                    const SizedBox(height: 8),
                    Text(text, style: theme.textTheme.bodyLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                    const SizedBox(height: 20),
                    ...children,
                  ],
                ),
              ),
              const SizedBox(height: 12),
              ...bottom,
            ],
          ),
        ),
      ),
    );
  }
}

class SetupServerScreen extends StatefulWidget {
  const SetupServerScreen(this.state, {super.key});

  final AppState state;

  @override
  State<SetupServerScreen> createState() => _SetupServerScreenState();
}

class _SetupServerScreenState extends State<SetupServerScreen> {
  late final _email = TextEditingController(text: widget.state.apiEmail);
  final _password = TextEditingController();

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final state = widget.state;
    final ready = _email.text.trim().isNotEmpty && _password.text.isNotEmpty;
    return _SetupStep(
      step: 1,
      title: context.l10n.setupServerTitle,
      text: context.l10n.setupServerText(state.config.serverUrl.replaceFirst('https://', '')),
      bottom: [
        BusyButton(
          text: context.l10n.signIn,
          busy: state.busy,
          onPressed: ready ? () => state.loginToApi(_email.text, _password.text) : null,
        ),
      ],
      children: [
        TextField(
          controller: _email,
          onChanged: (_) => setState(() {}),
          keyboardType: TextInputType.emailAddress,
          autocorrect: false,
          textInputAction: TextInputAction.next,
          decoration: InputDecoration(labelText: context.l10n.email, border: const OutlineInputBorder()),
        ),
        const SizedBox(height: 12),
        PasswordField(controller: _password, label: context.l10n.password, onChanged: (_) => setState(() {})),
      ],
    );
  }
}

class SetupGmailScreen extends StatelessWidget {
  const SetupGmailScreen(this.state, {super.key});

  final AppState state;

  @override
  Widget build(BuildContext context) => _SetupStep(
        step: 2,
        title: context.l10n.setupGmailTitle,
        text: context.l10n.setupGmailText,
        bottom: [
          SizedBox(
            height: 48,
            child: FilledButton(
              onPressed: state.busy ? null : state.finishGmailStep,
              child: Text(state.accounts.isEmpty ? context.l10n.skipForNow : context.l10n.continueAction),
            ),
          ),
        ],
        children: [GmailAccountsEditor(state, showAccounts: true)],
      );
}

class SetupNotificationsScreen extends StatelessWidget {
  const SetupNotificationsScreen(this.state, {super.key});

  final AppState state;

  @override
  Widget build(BuildContext context) => _SetupStep(
        step: 3,
        title: context.l10n.setupNotificationsTitle,
        text: context.l10n.setupNotificationsText,
        bottom: [
          SizedBox(height: 48, child: FilledButton(onPressed: state.finishNotificationStep, child: Text(context.l10n.allowNotifications))),
          TextButton(onPressed: state.skipNotificationStep, child: Text(context.l10n.later)),
        ],
        children: const [],
      );
}

/// The connected accounts plus both ways to add one; used in setup and in settings.
class GmailAccountsEditor extends StatefulWidget {
  const GmailAccountsEditor(this.state, {super.key, required this.showAccounts});

  final AppState state;
  final bool showAccounts;

  @override
  State<GmailAccountsEditor> createState() => _GmailAccountsEditorState();
}

class _GmailAccountsEditorState extends State<GmailAccountsEditor> {
  late bool _appPasswordForm = !widget.state.config.googleSignInAvailable;
  final _email = TextEditingController();
  final _name = TextEditingController();
  final _appPassword = TextEditingController();

  @override
  void dispose() {
    _email.dispose();
    _name.dispose();
    _appPassword.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final state = widget.state;
    final theme = Theme.of(context);
    final l10n = context.l10n;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (widget.showAccounts && state.accounts.isNotEmpty) ...[
          DecoratedBox(
            decoration: BoxDecoration(
              border: Border.all(color: theme.colorScheme.outlineVariant),
              borderRadius: BorderRadius.circular(12),
            ),
            child: Column(
              children: [
                for (final (i, account) in state.accounts.indexed) ...[
                  if (i > 0) Divider(height: 1, color: theme.colorScheme.outlineVariant),
                  ListTile(
                    leading: AccountAvatar(account),
                    title: Text(account.emailAddress),
                    subtitle: Text(methodLabel(context, account)),
                    trailing: Icon(Icons.check, color: theme.colorScheme.primary),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: 16),
        ],
        if (state.config.googleSignInAvailable)
          if (state.oauthUrl != null)
            Row(
              children: [
                const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2)),
                const SizedBox(width: 12),
                Expanded(child: Text(l10n.oauthWaiting)),
                TextButton(onPressed: state.cancelGoogleSignIn, child: Text(l10n.cancel)),
              ],
            )
          else
            SizedBox(
              height: 48,
              child: OutlinedButton.icon(
                onPressed: state.busy ? null : state.startGoogleSignIn,
                icon: const Icon(Icons.add, size: 18),
                label: Text(l10n.addWithGoogle),
              ),
            ),
        if (!_appPasswordForm)
          TextButton(onPressed: () => setState(() => _appPasswordForm = true), child: Text(l10n.addWithAppPassword))
        else ...[
          const SizedBox(height: 16),
          Text(l10n.appPasswordTitle, style: theme.textTheme.titleMedium),
          const SizedBox(height: 8),
          Text(l10n.appPasswordHint, style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          const SizedBox(height: 12),
          TextField(
            controller: _email,
            onChanged: (_) => setState(() {}),
            keyboardType: TextInputType.emailAddress,
            autocorrect: false,
            decoration: InputDecoration(labelText: l10n.gmailAddress, border: const OutlineInputBorder()),
          ),
          const SizedBox(height: 12),
          TextField(controller: _name, decoration: InputDecoration(labelText: l10n.displayName, border: const OutlineInputBorder())),
          const SizedBox(height: 12),
          PasswordField(controller: _appPassword, label: l10n.appPassword, onChanged: (_) => setState(() {})),
          const SizedBox(height: 12),
          SizedBox(
            height: 48,
            child: OutlinedButton(
              onPressed: state.busy || _email.text.trim().isEmpty || _appPassword.text.trim().isEmpty
                  ? null
                  : () => state.addAppPasswordAccount(_email.text, _name.text, _appPassword.text),
              child: state.busy && state.oauthUrl == null
                  ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                  : Text(l10n.connect),
            ),
          ),
        ],
      ],
    );
  }
}
