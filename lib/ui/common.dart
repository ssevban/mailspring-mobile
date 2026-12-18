import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../app/models.dart';
import '../l10n/app_localizations.dart';

extension L10nContext on BuildContext {
  AppLocalizations get l10n => AppLocalizations.of(this);
}

/// "14:02" today, "yesterday" the day before, "16 Dec" this year, a short date before that.
String shortTime(BuildContext context, int unixSeconds) {
  if (unixSeconds <= 0) return '';
  final locale = Localizations.localeOf(context).toLanguageTag();
  final time = DateTime.fromMillisecondsSinceEpoch(unixSeconds * 1000);
  final now = DateTime.now();
  final today = DateTime(now.year, now.month, now.day);
  final day = DateTime(time.year, time.month, time.day);
  if (day == today) return DateFormat.Hm(locale).format(time);
  if (day == today.subtract(const Duration(days: 1))) return context.l10n.yesterday;
  if (time.year == now.year) return DateFormat('d MMM', locale).format(time);
  return DateFormat.yMd(locale).format(time);
}

String fullTime(BuildContext context, int unixSeconds) =>
    DateFormat.yMMMd(Localizations.localeOf(context).toLanguageTag()).add_Hm().format(DateTime.fromMillisecondsSinceEpoch(unixSeconds * 1000));

String methodLabel(BuildContext context, GmailAccount account) =>
    account.usesOAuth ? context.l10n.methodGoogle : context.l10n.methodAppPassword;

class AccountAvatar extends StatelessWidget {
  const AccountAvatar(this.account, {super.key, this.size = 32});

  final GmailAccount account;
  final double size;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final palette = [
      (colors.primaryContainer, colors.onPrimaryContainer),
      (colors.secondaryContainer, colors.onSecondaryContainer),
      (colors.tertiaryContainer, colors.onTertiaryContainer),
    ];
    final (background, foreground) = palette[account.emailAddress.hashCode % palette.length];
    return CircleAvatar(
      radius: size / 2,
      backgroundColor: background,
      child: Text(account.emailAddress.substring(0, 1).toUpperCase(), style: Theme.of(context).textTheme.labelLarge?.copyWith(color: foreground)),
    );
  }
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key});

  final String text;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
        child: Text(text, style: Theme.of(context).textTheme.titleSmall?.copyWith(color: Theme.of(context).colorScheme.primary)),
      );
}

class BusyButton extends StatelessWidget {
  const BusyButton({super.key, required this.text, required this.busy, required this.onPressed});

  final String text;
  final bool busy;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) => SizedBox(
        width: double.infinity,
        height: 48,
        child: FilledButton(
          onPressed: busy ? null : onPressed,
          child: busy ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2)) : Text(text),
        ),
      );
}

class PasswordField extends StatefulWidget {
  const PasswordField({super.key, required this.controller, required this.label, this.onChanged});

  final TextEditingController controller;
  final String label;
  final ValueChanged<String>? onChanged;

  @override
  State<PasswordField> createState() => _PasswordFieldState();
}

class _PasswordFieldState extends State<PasswordField> {
  bool _visible = false;

  @override
  Widget build(BuildContext context) => TextField(
        controller: widget.controller,
        onChanged: widget.onChanged,
        obscureText: !_visible,
        keyboardType: TextInputType.visiblePassword,
        autocorrect: false,
        enableSuggestions: false,
        decoration: InputDecoration(
          labelText: widget.label,
          border: const OutlineInputBorder(),
          suffixIcon: IconButton(
            tooltip: _visible ? context.l10n.hidePassword : context.l10n.showPassword,
            icon: Icon(_visible ? Icons.visibility_off : Icons.visibility),
            onPressed: () => setState(() => _visible = !_visible),
          ),
        ),
      );
}
