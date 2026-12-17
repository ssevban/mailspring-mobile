package com.ssevban.mailspringmobile.core

import java.util.Date
import javax.activation.DataHandler
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import javax.mail.util.ByteArrayDataSource

class Attachment(val fileName: String, val mimeType: String, val bytes: ByteArray)

data class OutgoingMessage(
    val fromName: String,
    val fromEmail: String,
    val to: List<String>,
    val cc: List<String> = emptyList(),
    val bcc: List<String> = emptyList(),
    val subject: String,
    val body: MessageBody,
    val attachments: List<Attachment> = emptyList(),
    val trackOpens: Boolean = true,
    val trackLinks: Boolean = true,
) {
    /** Every envelope recipient once, in the order the desktop's participants() lists them. */
    val recipients: List<String> get() = (to + cc + bcc).distinctBy { it.lowercase() }

    /** Like the desktop, either tracking option on means per-recipient bodies (multisend). */
    val isTracked: Boolean get() = trackOpens || trackLinks
}

/** JavaMail replaces Message-ID on every saveChanges(); the id has to stay the one we hashed. */
private class FixedIdMimeMessage(session: Session, private val headerMessageId: String) : MimeMessage(session) {
    override fun updateMessageID() {
        setHeader("Message-ID", "<$headerMessageId>")
    }
}

object MimeFactory {
    /**
     * One copy of the message: the headers are identical for every copy (the sync engine's
     * message id is derived from them), only [html] differs. Bcc is written here and dropped by
     * SMTPTransport on the wire, so it reaches only the Sent copy, like mailcore does.
     */
    fun build(
        session: Session,
        message: OutgoingMessage,
        headerMessageId: String,
        unixDate: Long,
        html: String,
    ): MimeMessage {
        val mime = FixedIdMimeMessage(session, headerMessageId)
        mime.setFrom(InternetAddress(message.fromEmail, message.fromName.ifBlank { null }, "UTF-8"))
        if (message.to.isNotEmpty()) mime.setRecipients(Message.RecipientType.TO, message.to.map { InternetAddress(it) }.toTypedArray())
        if (message.cc.isNotEmpty()) mime.setRecipients(Message.RecipientType.CC, message.cc.map { InternetAddress(it) }.toTypedArray())
        if (message.bcc.isNotEmpty()) mime.setRecipients(Message.RecipientType.BCC, message.bcc.map { InternetAddress(it) }.toTypedArray())
        mime.setSubject(message.subject, "UTF-8")
        mime.sentDate = Date(unixDate * 1000)

        val alternative = MimeMultipart("alternative").apply {
            addBodyPart(MimeBodyPart().apply { setText(message.body.plainText, "UTF-8", "plain") })
            addBodyPart(MimeBodyPart().apply { setText(html, "UTF-8", "html") })
        }
        if (message.attachments.isEmpty()) {
            mime.setContent(alternative)
        } else {
            val mixed = MimeMultipart("mixed")
            mixed.addBodyPart(MimeBodyPart().apply { setContent(alternative) })
            for (attachment in message.attachments) {
                mixed.addBodyPart(MimeBodyPart().apply {
                    dataHandler = DataHandler(ByteArrayDataSource(attachment.bytes, attachment.mimeType))
                    // RFC 2047 encoded, which Gmail and the desktop decode; raw UTF-8 is not allowed here.
                    fileName = MimeUtility.encodeText(attachment.fileName, "UTF-8", null)
                    disposition = MimeBodyPart.ATTACHMENT
                })
            }
            mime.setContent(mixed)
        }
        mime.saveChanges()
        return mime
    }
}
