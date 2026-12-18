import 'mailspring_api.dart';
import 'outgoing_message.dart';
import 'tracked_sender.dart';
import 'tracking.dart';

/// Posts the tracking metadata, then sends. The desktop posts it only after the Sent copy
/// synced; posting first means an open right after delivery already finds its metadata.
/// The desktops get it over /deltas and attach it when the Sent copy syncs (a metadata for an
/// unknown message waits in the sync engine's DetatchedPluginMetadata table).
class SendFlow {
  SendFlow(this.api, this.sender, this.serverUrl);

  final MailspringApi api;
  final TrackedSender sender;
  final String serverUrl;

  Future<PreparedMessage> send(
    OutgoingMessage message,
    String accountId, {
    void Function(String recipient)? onRecipientSent,
  }) async {
    final prepared = PreparedMessage.create(message, accountId);
    final hmid = prepared.headerMessageId;
    if (message.trackOpens) {
      await api.postMetadata(accountId, prepared.mailspringId, openTrackingPlugin, hmid, Tracking.openMetadata(hmid));
    }
    if (message.trackLinks) {
      await api.postMetadata(
        accountId,
        prepared.mailspringId,
        linkTrackingPlugin,
        hmid,
        Tracking.linkMetadata(serverUrl, hmid, message.body.links),
      );
    }
    await sender.send(prepared, onRecipientSent: onRecipientSent);
    return prepared;
  }
}
