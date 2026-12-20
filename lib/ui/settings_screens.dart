import 'package:material_ui/material_ui.dart';

import '../app/app_state.dart';
import '../app/models.dart';
import 'common.dart';
import 'setup_screens.dart';

class _SubScreen extends StatelessWidget {
  const _SubScreen({required this.state, required this.title, required this.children});

  final AppState state;
  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          leading: IconButton(tooltip: context.l10n.back, icon: const Icon(Icons.arrow_back), onPressed: state.back),
          title: Text(title),
        ),
        body: ListView(children: children),
      );
}

Future<void> _confirm(BuildContext context, String text, String action, VoidCallback onConfirm) => showDialog<void>(
      context: context,
      builder: (context) => AlertDialog(
        content: Text(text),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: Text(context.l10n.cancel)),
          TextButton(
            onPressed: () {
              Navigator.pop(context);
              onConfirm();
            },
            child: Text(action),
          ),
        ],
      ),
    );

class SettingsScreen extends StatelessWidget {
  const SettingsScreen(this.state, {super.key});

  final AppState state;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    return _SubScreen(
      state: state,
      title: l10n.settings,
      children: [
        SectionTitle(l10n.server),
        ListTile(
          title: Text(state.apiEmail ?? ''),
          subtitle: Text(state.config.serverUrl.replaceFirst('https://', '')),
          trailing: TextButton(
            onPressed: () => _confirm(context, l10n.signOutConfirm, l10n.signOut, state.signOutApi),
            child: Text(l10n.signOut),
          ),
        ),
        SectionTitle(l10n.gmailAccounts),
        for (final account in state.accounts)
          ListTile(
            leading: AccountAvatar(account, size: 40),
            title: Text(account.emailAddress),
            subtitle: Text('${methodLabel(context, account)} · ${account.accountId}'),
            trailing: const Icon(Icons.chevron_right),
            onTap: () => state.navigate(AccountRoute(account.emailAddress)),
          ),
        ListTile(
          leading: SizedBox(width: 40, child: Icon(Icons.add, color: theme.colorScheme.primary)),
          title: Text(l10n.addAccount, style: TextStyle(color: theme.colorScheme.primary)),
          onTap: () => state.navigate(const AddAccountRoute()),
        ),
        SectionTitle(l10n.appearance),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
          child: SegmentedButton<ThemePreference>(
            segments: [
              ButtonSegment(value: ThemePreference.system, icon: const Icon(Icons.brightness_auto), label: Text(l10n.themeSystem)),
              ButtonSegment(value: ThemePreference.light, icon: const Icon(Icons.light_mode), label: Text(l10n.themeLight)),
              ButtonSegment(value: ThemePreference.dark, icon: const Icon(Icons.dark_mode), label: Text(l10n.themeDark)),
            ],
            selected: {state.theme},
            onSelectionChanged: (selection) => state.setTheme(selection.single),
          ),
        ),
        SectionTitle(l10n.notifications),
        if (!state.config.pushConfigured)
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Text(l10n.pushNotConfigured, style: TextStyle(color: theme.colorScheme.error)),
          ),
        SwitchListTile(
          title: Text(l10n.notifyOpens),
          subtitle: Text(l10n.notifyOpensHint),
          value: state.notifyOpens,
          onChanged: state.setNotifyOpens,
        ),
        SwitchListTile(title: Text(l10n.notifyClicks), value: state.notifyClicks, onChanged: state.setNotifyClicks),
      ],
    );
  }
}

class AccountScreen extends StatefulWidget {
  const AccountScreen(this.state, this.route, {super.key});

  final AppState state;
  final AccountRoute route;

  @override
  State<AccountScreen> createState() => _AccountScreenState();
}

class _AccountScreenState extends State<AccountScreen> {
  late final GmailAccount? _account = widget.state.accounts.where((a) => a.emailAddress == widget.route.email).firstOrNull;
  late final _name = TextEditingController(text: _account?.displayName);
  late final _accountId = TextEditingController(text: _account?.accountId);

  @override
  void dispose() {
    _name.dispose();
    _accountId.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final state = widget.state;
    final account = state.accounts.where((a) => a.emailAddress == widget.route.email).firstOrNull;
    if (account == null) return const SizedBox.shrink();
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final count = state.metadataCounts[account.accountId];
    return _SubScreen(
      state: state,
      title: account.emailAddress,
      children: [
        Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(methodLabel(context, account), style: TextStyle(color: theme.colorScheme.onSurfaceVariant)),
              const SizedBox(height: 12),
              TextField(
                controller: _name,
                onChanged: (_) => setState(() {}),
                decoration: InputDecoration(labelText: l10n.displayName, border: const OutlineInputBorder()),
              ),
              const SizedBox(height: 8),
              OutlinedButton(
                onPressed: _name.text == account.displayName ? null : () => state.setDisplayName(account.emailAddress, _name.text),
                child: Text(l10n.save),
              ),
              const SizedBox(height: 24),
              Text(l10n.accountIdTitle, style: theme.textTheme.titleMedium),
              const SizedBox(height: 4),
              Text(l10n.accountIdHint, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
              const SizedBox(height: 12),
              TextField(
                controller: _accountId,
                onChanged: (_) => setState(() {}),
                autocorrect: false,
                decoration: InputDecoration(labelText: l10n.accountId, border: const OutlineInputBorder()),
              ),
              if (count != null) ...[
                const SizedBox(height: 8),
                Text(
                  count == 0 ? l10n.accountIdNoMetadata : l10n.accountIdMetadata(count),
                  style: theme.textTheme.bodySmall?.copyWith(color: count == 0 ? theme.colorScheme.error : null),
                ),
              ],
              const SizedBox(height: 8),
              OutlinedButton(
                onPressed: _accountId.text == account.accountId ? null : () => state.setAccountId(account.emailAddress, _accountId.text),
                child: Text(l10n.save),
              ),
              const SizedBox(height: 24),
              TextButton(
                onPressed: () => _confirm(
                  context,
                  l10n.removeAccountConfirm(account.emailAddress),
                  l10n.removeAccount,
                  () => state.removeAccount(account.emailAddress),
                ),
                child: Text(l10n.removeAccount, style: TextStyle(color: theme.colorScheme.error)),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class AddAccountScreen extends StatelessWidget {
  const AddAccountScreen(this.state, {super.key});

  final AppState state;

  @override
  Widget build(BuildContext context) => _SubScreen(
        state: state,
        title: context.l10n.addAccount,
        children: [
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(context.l10n.setupGmailText, style: TextStyle(color: Theme.of(context).colorScheme.onSurfaceVariant)),
                const SizedBox(height: 16),
                GmailAccountsEditor(state, showAccounts: false),
              ],
            ),
          ),
        ],
      );
}
