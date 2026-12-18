import 'package:material_ui/material_ui.dart';

import '../app/app_state.dart';
import '../app/models.dart';
import '../l10n/app_localizations.dart';
import 'common.dart';

extension on ActivityItem {
  String title(BuildContext context) {
    final record = this.record;
    if (record == null) return context.l10n.sentFromDesktop;
    return record.subject.trim().isEmpty ? context.l10n.noSubject : record.subject;
  }

  bool get muted => message.opens.isEmpty && message.clicks.isEmpty;

  /// "2 / 3 opened" when the recipients are known, otherwise the open and click counts.
  String summary(BuildContext context) {
    final l10n = context.l10n;
    final opens = message.opens.length;
    final clicks = message.clicks.length;
    if (muted) return l10n.notOpened;
    final known = record?.recipients;
    final first = known != null && known.length > 1
        ? l10n.recipientsOpened(known.where(openedBy.contains).length, known.length)
        : l10n.opens(opens);
    return clicks > 0 ? '$first · ${l10n.clicksShort(clicks)}' : first;
  }
}

class ActivityScreen extends StatefulWidget {
  const ActivityScreen(this.state, {super.key});

  final AppState state;

  @override
  State<ActivityScreen> createState() => _ActivityScreenState();
}

class _ActivityScreenState extends State<ActivityScreen> {
  String? _filter;

  @override
  Widget build(BuildContext context) {
    final state = widget.state;
    final l10n = context.l10n;
    final items = [for (final item in state.activity) if (_filter == null || item.accountId == _filter) item];
    final multiple = state.accounts.length > 1;
    return Scaffold(
      appBar: AppBar(
        title: Text(l10n.tabActivity),
        actions: [IconButton(tooltip: l10n.settings, icon: const Icon(Icons.settings), onPressed: () => state.navigate(const SettingsRoute()))],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => state.navigate(const ComposeRoute()),
        icon: const Icon(Icons.edit),
        label: Text(l10n.newMail),
      ),
      body: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (multiple)
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Row(
                children: [
                  FilterChip(label: Text(l10n.all), selected: _filter == null, onSelected: (_) => setState(() => _filter = null)),
                  for (final account in state.accounts) ...[
                    const SizedBox(width: 8),
                    FilterChip(
                      label: Text(account.emailAddress.split('@').first),
                      selected: _filter == account.accountId,
                      onSelected: (_) => setState(() => _filter = account.accountId),
                    ),
                  ],
                ],
              ),
            ),
          Expanded(
            child: RefreshIndicator(
              onRefresh: state.loadActivity,
              child: items.isEmpty && !state.activityLoaded
                  ? const Center(child: CircularProgressIndicator())
                  : items.isEmpty
                      ? ListView(
                          // Scrollable so pull-to-refresh still works on an empty list.
                          children: [
                            Padding(
                              padding: const EdgeInsets.all(32),
                              child: Text(
                                state.accounts.isEmpty ? l10n.noAccounts : l10n.noActivity,
                                style: Theme.of(context).textTheme.bodyLarge?.copyWith(color: Theme.of(context).colorScheme.onSurfaceVariant),
                              ),
                            ),
                          ],
                        )
                      : ListView.builder(
                          padding: const EdgeInsets.only(bottom: 96),
                          itemCount: items.length,
                          itemBuilder: (context, i) => _ActivityRow(items[i], showAccount: multiple, onTap: () {
                            state.navigate(DetailRoute(items[i].accountId, items[i].message.headerMessageId));
                          }),
                        ),
            ),
          ),
        ],
      ),
    );
  }
}

class _ActivityRow extends StatelessWidget {
  const _ActivityRow(this.item, {required this.showAccount, required this.onTap});

  final ActivityItem item;
  final bool showAccount;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final recipients = item.recipients;
    return ListTile(
      onTap: onTap,
      isThreeLine: showAccount && recipients.isNotEmpty,
      title: Text(
        item.title(context),
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: TextStyle(color: item.muted ? colors.onSurfaceVariant : colors.onSurface),
      ),
      subtitle: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (recipients.isNotEmpty) Text(recipients.join(', '), maxLines: 1, overflow: TextOverflow.ellipsis),
          if (showAccount && item.account != null)
            Text(item.account!.emailAddress, style: theme.textTheme.bodySmall?.copyWith(color: colors.outline)),
        ],
      ),
      trailing: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          Text(shortTime(context, item.latest), style: theme.textTheme.labelSmall),
          const SizedBox(height: 4),
          Text(
            item.summary(context),
            style: theme.textTheme.labelLarge?.copyWith(
              color: item.muted ? colors.onSurfaceVariant : colors.primary,
              fontWeight: item.muted ? FontWeight.normal : FontWeight.w500,
            ),
          ),
        ],
      ),
    );
  }
}

class DetailScreen extends StatelessWidget {
  const DetailScreen(this.state, this.route, {super.key});

  final AppState state;
  final DetailRoute route;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final item = state.activity
        .where((a) => a.accountId == route.accountId && a.message.headerMessageId == route.headerMessageId)
        .firstOrNull;
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(tooltip: l10n.back, icon: const Icon(Icons.arrow_back), onPressed: state.back),
        title: Text(item?.title(context) ?? '', maxLines: 1, overflow: TextOverflow.ellipsis),
      ),
      body: item == null
          ? Center(child: state.refreshing || !state.activityLoaded ? const CircularProgressIndicator() : Text(l10n.messageNotFound))
          : _details(context, item, l10n, theme),
    );
  }

  Widget _details(BuildContext context, ActivityItem item, AppLocalizations l10n, ThemeData theme) {
    final message = item.message;
    final events = [
      for (final e in message.opens) (e.timestamp, e.recipient, null as String?),
      for (final e in message.clicks) (e.timestamp, e.recipient, e.url),
    ]..sort((a, b) => b.$1.compareTo(a.$1));
    final known = item.record?.recipients;
    return ListView(
      padding: const EdgeInsets.only(bottom: 24),
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (item.account != null) Text(l10n.fromAccount(item.account!.emailAddress), style: theme.textTheme.bodyMedium),
              if (item.sentAt > 0)
                Text(
                  fullTime(context, item.sentAt) + (item.record == null ? ' · ${l10n.fromDesktop}' : ''),
                  style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant),
                ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.all(16),
          child: Row(
            children: [
              if (known != null && known.length > 1) ...[
                Expanded(child: _Stat('${known.where(item.openedBy.contains).length}/${known.length}', l10n.statRecipientsOpened)),
                const SizedBox(width: 8),
              ],
              Expanded(child: _Stat('${message.opens.length}', l10n.statOpens)),
              const SizedBox(width: 8),
              Expanded(child: _Stat('${message.clicks.length}', l10n.statClicks)),
            ],
          ),
        ),
        if (item.recipients.isNotEmpty) ...[
          SectionTitle(l10n.recipients),
          for (final recipient in item.recipients)
            Builder(builder: (context) {
              final opens = message.opens.where((o) => o.recipient == recipient).toList();
              final last = opens.isEmpty ? null : opens.map((o) => o.timestamp).reduce((a, b) => a > b ? a : b);
              return ListTile(
                title: Text(recipient),
                subtitle: Text(last == null ? l10n.notOpenedYet : l10n.lastOpened(shortTime(context, last))),
                trailing: Text(
                  opens.isEmpty ? '-' : l10n.opens(opens.length),
                  style: theme.textTheme.labelLarge?.copyWith(
                    color: opens.isEmpty ? theme.colorScheme.onSurfaceVariant : theme.colorScheme.primary,
                  ),
                ),
              );
            }),
        ],
        SectionTitle(l10n.events),
        if (events.isEmpty)
          Padding(
            padding: const EdgeInsets.all(16),
            child: Text(l10n.noEvents, style: TextStyle(color: theme.colorScheme.onSurfaceVariant)),
          ),
        for (final (time, recipient, url) in events)
          ListTile(
            leading: CircleAvatar(
              backgroundColor: theme.colorScheme.primaryContainer,
              foregroundColor: theme.colorScheme.onPrimaryContainer,
              child: Icon(url == null ? Icons.visibility : Icons.link, size: 20),
            ),
            title: Text(url == null
                ? l10n.eventOpened(recipient.isEmpty ? l10n.someone : recipient)
                : l10n.eventClicked(recipient.isEmpty ? l10n.someone : recipient)),
            subtitle: url == null ? null : Text(url, maxLines: 1, overflow: TextOverflow.ellipsis),
            trailing: Text(shortTime(context, time), style: theme.textTheme.labelSmall),
          ),
      ],
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat(this.value, this.label);

  final String value;
  final String label;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return DecoratedBox(
      decoration: BoxDecoration(border: Border.all(color: theme.colorScheme.outlineVariant), borderRadius: BorderRadius.circular(12)),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(value, style: theme.textTheme.headlineSmall),
            Text(label, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          ],
        ),
      ),
    );
  }
}
