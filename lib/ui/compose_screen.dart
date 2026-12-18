import 'package:file_picker/file_picker.dart';
import 'package:material_ui/material_ui.dart';

import '../app/app_state.dart';
import '../app/models.dart';
import 'common.dart';

class ComposeScreen extends StatefulWidget {
  const ComposeScreen(this.state, {super.key});

  final AppState state;

  @override
  State<ComposeScreen> createState() => _ComposeScreenState();
}

class _ComposeScreenState extends State<ComposeScreen> {
  AppState get state => widget.state;
  late final _to = TextEditingController(text: state.compose.to);
  late final _cc = TextEditingController(text: state.compose.cc);
  late final _bcc = TextEditingController(text: state.compose.bcc);
  late final _subject = TextEditingController(text: state.compose.subject);
  late final _body = TextEditingController(text: state.compose.body);
  late bool _showCc = state.compose.cc.isNotEmpty || state.compose.bcc.isNotEmpty;

  @override
  void dispose() {
    for (final c in [_to, _cc, _bcc, _subject, _body]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _pick(FileType type) async {
    final files = await FilePicker.pickFiles(type: type);
    await state.addAttachments(files);
  }

  void _senderSheet() {
    showModalBottomSheet<void>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 0, 24, 8),
              child: Text(context.l10n.fromLabel, style: Theme.of(context).textTheme.titleLarge),
            ),
            RadioGroup<String>(
              groupValue: state.compose.from,
              onChanged: (email) {
                state.updateCompose((c) => c.copyWith(from: email));
                Navigator.pop(context);
              },
              child: Column(
                children: [
                  for (final account in state.accounts)
                    RadioListTile<String>(
                      value: account.emailAddress,
                      controlAffinity: ListTileControlAffinity.trailing,
                      secondary: AccountAvatar(account, size: 40),
                      title: Text(account.emailAddress),
                      subtitle: account.displayName.isEmpty ? null : Text(account.displayName),
                    ),
                ],
              ),
            ),
            ListTile(
              leading: SizedBox(width: 40, child: Icon(Icons.add, color: Theme.of(context).colorScheme.primary)),
              title: Text(context.l10n.addAccount, style: TextStyle(color: Theme.of(context).colorScheme.primary)),
              onTap: () {
                Navigator.pop(context);
                state.navigate(const AddAccountRoute());
              },
            ),
            const SizedBox(height: 16),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final theme = Theme.of(context);
    final compose = state.compose;
    final sending = state.sending;
    final editable = sending == null;
    if (state.accounts.isEmpty) {
      return Scaffold(
        appBar: AppBar(
          leading: IconButton(tooltip: l10n.close, icon: const Icon(Icons.close), onPressed: state.back),
          title: Text(l10n.newMail),
        ),
        body: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.composeNeedsGmail, style: theme.textTheme.bodyLarge),
              const SizedBox(height: 16),
              FilledButton(onPressed: () => state.navigate(const AddAccountRoute()), child: Text(l10n.connectGmail)),
            ],
          ),
        ),
      );
    }
    return Scaffold(
      appBar: AppBar(
        leading: IconButton(tooltip: l10n.close, icon: const Icon(Icons.close), onPressed: state.back),
        title: Text(l10n.newMail),
        actions: [
          if (editable)
            PopupMenuButton<FileType>(
              tooltip: l10n.attach,
              icon: const Icon(Icons.attach_file),
              onSelected: _pick,
              itemBuilder: (context) => [
                PopupMenuItem(value: FileType.media, child: Text(l10n.addPhoto)),
                PopupMenuItem(value: FileType.any, child: Text(l10n.addFile)),
              ],
            ),
        ],
      ),
      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: EdgeInsets.fromLTRB(16, 12, 16, 12 + MediaQuery.viewInsetsOf(context).bottom),
          child: sending != null
              ? _SendingProgress(sending)
              : SizedBox(
                  height: 48,
                  child: FilledButton.icon(onPressed: state.send, icon: const Icon(Icons.send, size: 18), label: Text(l10n.send)),
                ),
        ),
      ),
      body: ListView(
        children: [
          _LineRow(
            label: l10n.fromLabel,
            onTap: editable ? _senderSheet : null,
            child: Row(
              children: [
                Expanded(child: Text(compose.from ?? '', style: theme.textTheme.bodyLarge)),
                Icon(Icons.arrow_drop_down, color: theme.colorScheme.onSurfaceVariant),
              ],
            ),
          ),
          _LineField(
            label: l10n.to,
            controller: _to,
            enabled: editable,
            email: true,
            onChanged: (v) => state.updateCompose((c) => c.copyWith(to: v)),
            trailing: _showCc ? null : TextButton(onPressed: () => setState(() => _showCc = true), child: Text(l10n.ccBcc)),
          ),
          if (_showCc) ...[
            _LineField(label: l10n.cc, controller: _cc, enabled: editable, email: true, onChanged: (v) => state.updateCompose((c) => c.copyWith(cc: v))),
            _LineField(label: l10n.bcc, controller: _bcc, enabled: editable, email: true, onChanged: (v) => state.updateCompose((c) => c.copyWith(bcc: v))),
          ],
          _LineField(label: l10n.subject, controller: _subject, enabled: editable, onChanged: (v) => state.updateCompose((c) => c.copyWith(subject: v))),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            child: TextField(
              controller: _body,
              enabled: editable,
              minLines: 6,
              maxLines: null,
              keyboardType: TextInputType.multiline,
              onChanged: (v) => state.updateCompose((c) => c.copyWith(body: v)),
              decoration: InputDecoration.collapsed(hintText: l10n.body),
            ),
          ),
          if (compose.attachments.isNotEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  for (final file in compose.attachments)
                    InputChip(
                      avatar: const Icon(Icons.attach_file, size: 16),
                      label: Text('${file.name} · ${file.size ~/ 1024} KB'),
                      deleteButtonTooltipMessage: l10n.remove,
                      onDeleted: editable ? () => state.removeAttachment(file) : null,
                    ),
                ],
              ),
            ),
          SwitchListTile(
            title: Text(l10n.trackOpens),
            value: compose.trackOpens,
            onChanged: editable ? (v) => state.updateCompose((c) => c.copyWith(trackOpens: v)) : null,
          ),
          SwitchListTile(
            title: Text(l10n.trackLinks),
            value: compose.trackLinks,
            onChanged: editable ? (v) => state.updateCompose((c) => c.copyWith(trackLinks: v)) : null,
          ),
          const SizedBox(height: 16),
        ],
      ),
    );
  }
}

class _LineRow extends StatelessWidget {
  const _LineRow({required this.label, required this.child, this.onTap});

  final String label;
  final Widget child;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return InkWell(
      onTap: onTap,
      child: DecoratedBox(
        decoration: BoxDecoration(border: Border(bottom: BorderSide(color: theme.colorScheme.outlineVariant))),
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 52),
          child: Padding(
            padding: const EdgeInsets.only(left: 16, right: 8),
            child: Row(
              children: [
                SizedBox(
                  width: 72,
                  child: Text(label, style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                ),
                Expanded(child: child),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _LineField extends StatelessWidget {
  const _LineField({
    required this.label,
    required this.controller,
    required this.enabled,
    required this.onChanged,
    this.email = false,
    this.trailing,
  });

  final String label;
  final TextEditingController controller;
  final bool enabled;
  final bool email;
  final ValueChanged<String> onChanged;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) => _LineRow(
        label: label,
        child: Row(
          children: [
            Expanded(
              child: TextField(
                controller: controller,
                enabled: enabled,
                onChanged: onChanged,
                keyboardType: email ? TextInputType.emailAddress : TextInputType.text,
                autocorrect: !email,
                maxLines: email ? null : 1,
                textInputAction: TextInputAction.next,
                decoration: const InputDecoration.collapsed(hintText: ''),
              ),
            ),
            ?trailing,
          ],
        ),
      );
}

class _SendingProgress extends StatelessWidget {
  const _SendingProgress(this.progress);

  final SendProgress progress;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final total = progress.recipients.isEmpty ? 1 : progress.recipients.length;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        LinearProgressIndicator(value: progress.sent.length / total),
        const SizedBox(height: 10),
        Text(context.l10n.sendingProgress(progress.sent.length, progress.recipients.length), style: theme.textTheme.titleSmall),
        const SizedBox(height: 4),
        for (final recipient in progress.recipients)
          Row(
            children: [
              SizedBox(
                width: 16,
                child: progress.sent.contains(recipient) ? Icon(Icons.check, size: 16, color: theme.colorScheme.primary) : null,
              ),
              const SizedBox(width: 8),
              Text(recipient, style: theme.textTheme.bodyMedium),
            ],
          ),
        const SizedBox(height: 6),
        Text(context.l10n.sendingHint, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
      ],
    );
  }
}
