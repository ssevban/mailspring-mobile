package com.ssevban.mailspringmobile.core

import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import javax.mail.Address
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Store
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.search.MessageIDTerm

/** Gmail's special-use folders; their names depend on the account's language. */
data class GmailFolders(val sent: String, val all: String?, val trash: String?) {
    companion object {
        fun resolve(store: Store): GmailFolders {
            val byAttribute = mutableMapOf<String, String>()
            for (folder in store.defaultFolder.list("*")) {
                val attributes = (folder as IMAPFolder).attributes.toSet()
                for (attribute in listOf("\\Sent", "\\All", "\\Trash")) {
                    if (attribute in attributes) byAttribute.putIfAbsent(attribute, folder.fullName)
                }
            }
            val sent = byAttribute["\\Sent"]
                ?: throw IllegalStateException("No Sent folder is visible over IMAP. Enable \"Show in IMAP\" for Sent Mail in Gmail settings.")
            return GmailFolders(sent, byAttribute["\\All"], byAttribute["\\Trash"])
        }
    }
}

data class PreparedMessage(
    val message: OutgoingMessage,
    val accountId: String,
    val headerMessageId: String,
    val unixDate: Long,
) {
    /** The sync engine's id for the Sent copy, under which the desktop looks up metadata. */
    val mailspringId: String = MailspringIds.messageId(
        accountId = accountId,
        unixDate = unixDate,
        subject = message.subject,
        mailboxes = message.to + message.cc + message.bcc,
        headerMessageId = headerMessageId,
    )

    companion object {
        fun create(message: OutgoingMessage, accountId: String, nowMillis: Long = System.currentTimeMillis()) =
            PreparedMessage(message, accountId, MailspringIds.newHeaderMessageId(), nowMillis / 1000)
    }
}

/**
 * Sends a message the way the sync engine's performRemoteSendDraft does (TaskProcessor.cpp):
 *
 * - untracked: one SMTP submission; Gmail files the Sent copy itself.
 * - tracked ("multisend"): one SMTP submission per recipient, each body carrying that
 *   recipient's pixel and link redirects. Gmail files a copy of each, so those are deleted
 *   from Sent and again from All Mail (a move to Trash + expunge leaves Gmail copies in All
 *   Mail), and one clean copy without tracking is appended to Sent. That copy is the one the
 *   desktops sync and match the metadata to.
 */
class TrackedSender(
    private val session: MailSession,
    private val serverUrl: String,
    private val folders: (Store) -> GmailFolders = GmailFolders::resolve,
    private val sentCopyDelaysSeconds: List<Int> = listOf(0, 1, 1, 2, 2, 3, 3),
    private val submit: (Transport, MimeMessage, Array<Address>) -> Unit = { transport, mime, to -> transport.sendMessage(mime, to) },
) {
    /** [onRecipientSent] runs after each recipient's SMTP submission (once, with every recipient, when untracked). */
    fun send(prepared: PreparedMessage, onRecipientSent: (String) -> Unit = {}) {
        val message = prepared.message
        val selfHtml = message.body.html()
        val transport = session.connectSmtp()
        try {
            if (!message.isTracked) {
                val mime = build(prepared, selfHtml)
                submit(transport, mime, mime.allRecipients)
                message.recipients.forEach(onRecipientSent)
                return
            }
            for (recipient in message.recipients) {
                val html = message.body.html(
                    href = { index, url ->
                        if (message.trackLinks) Tracking.linkHref(serverUrl, prepared.headerMessageId, index, url, recipient) else url
                    },
                    trailer = if (message.trackOpens) Tracking.pixelHtml(serverUrl, prepared.headerMessageId, prepared.accountId, recipient) else "",
                )
                submit(transport, build(prepared, html, unixDate = prepared.unixDate + TRACKED_COPY_DATE_OFFSET), arrayOf(InternetAddress(recipient)))
                onRecipientSent(recipient)
            }
        } finally {
            transport.close()
        }
        replaceSentCopies(prepared, selfHtml)
    }

    private fun build(prepared: PreparedMessage, html: String, unixDate: Long = prepared.unixDate) =
        MimeFactory.build(session.javaMailSession, prepared.message, prepared.headerMessageId, unixDate, html)

    private fun replaceSentCopies(prepared: PreparedMessage, selfHtml: String) {
        val store = session.connectImap()
        try {
            val names = folders(store)
            val sent = store.getFolder(names.sent) as IMAPFolder
            val trash = names.trash?.let { store.getFolder(it) as IMAPFolder }

            val copies = waitForSentCopies(sent, prepared.headerMessageId, prepared.message.recipients.size)
            if (copies.isNotEmpty()) {
                remove(store, sent, copies, trash)
                names.all?.let { allName ->
                    val all = store.getFolder(allName) as IMAPFolder
                    val inAll = findUids(all, prepared.headerMessageId)
                    if (inAll.isNotEmpty()) remove(store, all, inAll, trash)
                }
            }

            val clean = build(prepared, selfHtml)
            clean.setFlag(Flags.Flag.SEEN, true)
            sent.appendMessages(arrayOf(clean))
        } finally {
            store.close()
        }
    }

    private fun waitForSentCopies(sent: IMAPFolder, headerMessageId: String, expected: Int): LongArray {
        var uids = LongArray(0)
        for (delay in sentCopyDelaysSeconds) {
            if (delay > 0) Thread.sleep(delay * 1000L)
            uids = findUids(sent, headerMessageId)
            if (uids.size >= expected) break
        }
        return uids
    }

    private fun findUids(folder: IMAPFolder, headerMessageId: String): LongArray {
        folder.open(Folder.READ_ONLY)
        try {
            val found = folder.search(MessageIDTerm(headerMessageId))
            return found.map { folder.getUID(it) }.toLongArray()
        } finally {
            folder.close(false)
        }
    }

    /** _removeMessagesResilient: flag deleted, move to Trash when MOVE is supported, expunge there. */
    private fun remove(store: Store, folder: IMAPFolder, uids: LongArray, trash: IMAPFolder?) {
        folder.open(Folder.READ_WRITE)
        try {
            val messages = folder.getMessagesByUID(uids).filterNotNull().toTypedArray()
            if (messages.isEmpty()) return
            folder.setFlags(messages, Flags(Flags.Flag.DELETED), true)
            val canMove = trash != null && (store as IMAPStore).hasCapability("MOVE")
            if (!canMove) {
                folder.expunge(messages)
                return
            }
            val moved = folder.moveUIDMessages(messages, trash)
            // Without COPYUID the copies stay in Trash, which Gmail empties after 30 days.
            val trashUids = moved?.mapNotNull { it?.uid }?.toLongArray() ?: LongArray(0)
            if (trashUids.isEmpty()) return
            // Gmail clears \Deleted on move, so it is set again before expunging the copies.
            trash!!.open(Folder.READ_WRITE)
            try {
                val inTrash = trash.getMessagesByUID(trashUids).filterNotNull().toTypedArray()
                trash.setFlags(inTrash, Flags(Flags.Flag.DELETED), true)
                trash.expunge(inTrash)
            } finally {
                trash.close(false)
            }
        } finally {
            if (folder.isOpen) folder.close(false)
        }
    }

    companion object {
        /**
         * The per-recipient copies are dated one second later than the clean Sent copy, so
         * the sync engine gives the copies Gmail files in Sent a different id. Otherwise a
         * desktop that syncs one of them before it is deleted attaches the waiting metadata to
         * it (MailModel::beforeSave consumes DetatchedPluginMetadata on a message's first
         * save) and loses it when that message is removed; the clean copy then has none.
         */
        const val TRACKED_COPY_DATE_OFFSET = 1L
    }
}
