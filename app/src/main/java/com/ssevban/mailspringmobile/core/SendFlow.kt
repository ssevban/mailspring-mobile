package com.ssevban.mailspringmobile.core

/**
 * Posts the tracking metadata, then sends. The desktop posts it only after the Sent copy
 * synced; posting first means an open right after delivery already finds its metadata.
 * The desktops get it over /deltas and attach it when the Sent copy syncs (a metadata for an
 * unknown message waits in the sync engine's DetatchedPluginMetadata table).
 */
class SendFlow(
    private val api: MailspringApi,
    private val sender: TrackedSender,
    private val serverUrl: String,
) {
    fun send(message: OutgoingMessage, accountId: String, onRecipientSent: (String) -> Unit = {}): PreparedMessage {
        val prepared = PreparedMessage.create(message, accountId)
        val hmid = prepared.headerMessageId
        if (message.trackOpens) {
            api.postMetadata(accountId, prepared.mailspringId, OPEN_TRACKING_PLUGIN, hmid, Tracking.openMetadata(hmid))
        }
        if (message.trackLinks) {
            api.postMetadata(accountId, prepared.mailspringId, LINK_TRACKING_PLUGIN, hmid, Tracking.linkMetadata(serverUrl, hmid, message.body.links))
        }
        sender.send(prepared, onRecipientSent)
        return prepared
    }
}
