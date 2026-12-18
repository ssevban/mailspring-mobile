package com.ssevban.mailspringmobile.core

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Store
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility

/**
 * Sends over real SMTP and IMAP against GreenMail. Gmail files a copy of every SMTP
 * submission in Sent and All Mail; the submit hook does the same so the cleanup the
 * desktop's sync engine performs is exercised.
 */
class TrackedSenderTest {
    private val server = "https://link.api.example.com"
    private val sender = "sender@example.com"
    private val folders = GmailFolders(sent = "[Gmail]/Sent Mail", all = "[Gmail]/All Mail", trash = "[Gmail]/Trash")
    private val recipients = listOf("ali@example.com", "zeynep@example.com", "gizli@example.com")
    private lateinit var greenMail: GreenMail
    private lateinit var session: MailSession

    @Before
    fun setUp() {
        greenMail = GreenMail(ServerSetupTest.SMTP_IMAP)
        greenMail.start()
        greenMail.setUser(sender, sender, "secret")
        recipients.forEach { greenMail.setUser(it, it, "secret") }
        session = MailSession(
            MailServers(smtpHost = "127.0.0.1", smtpPort = 3025, imapHost = "127.0.0.1", imapPort = 3143, secure = false),
            MailAuth.Password(sender, "secret"),
        )
        withStore(sender) { store ->
            listOf(folders.sent, folders.all!!, folders.trash!!).forEach { store.getFolder(it).create(Folder.HOLDS_MESSAGES) }
        }
    }

    @After
    fun tearDown() = greenMail.stop()

    private fun <T> withStore(user: String, block: (Store) -> T): T {
        val store = MailSession(
            MailServers(smtpHost = "127.0.0.1", smtpPort = 3025, imapHost = "127.0.0.1", imapPort = 3143, secure = false),
            MailAuth.Password(user, "secret"),
        ).connectImap()
        try {
            return block(store)
        } finally {
            store.close()
        }
    }

    private fun gmailLikeSender(): TrackedSender = TrackedSender(
        session, server,
        folders = { folders },
        sentCopyDelaysSeconds = listOf(0),
        submit = { transport, mime, to ->
            transport.sendMessage(mime, to)
            withStore(sender) { store ->
                for (name in listOf(folders.sent, folders.all!!)) {
                    store.getFolder(name).appendMessages(arrayOf(MimeMessage(mime)))
                }
            }
        },
    )

    private fun messagesIn(user: String, folder: String): List<MimeMessage> = withStore(user) { store ->
        val f = store.getFolder(folder)
        f.open(Folder.READ_ONLY)
        // Copy out of the folder so the content stays readable after it is closed.
        val result = f.messages.map { MimeMessage(it as MimeMessage).also { copy -> copy.setFlags(it.flags, true) } }
        f.close(false)
        result
    }

    private fun html(part: Part): String? {
        if (part.isMimeType("text/html")) return part.content as String
        if (part.isMimeType("multipart/*")) {
            val mp = part.content as Multipart
            for (i in 0 until mp.count) html(mp.getBodyPart(i))?.let { return it }
        }
        return null
    }

    private fun attachments(part: Part): List<Pair<String, ByteArray>> {
        if (part.isMimeType("multipart/*")) {
            val mp = part.content as Multipart
            return (0 until mp.count).flatMap { attachments(mp.getBodyPart(it)) }
        }
        if (Part.ATTACHMENT.equals(part.disposition, ignoreCase = true)) {
            return listOf(MimeUtility.decodeText(part.fileName) to part.inputStream.readBytes())
        }
        return emptyList()
    }

    private fun message(trackOpens: Boolean = true, trackLinks: Boolean = true) = OutgoingMessage(
        fromName = "Sevban",
        fromEmail = sender,
        to = listOf("ali@example.com"),
        cc = listOf("zeynep@example.com"),
        bcc = listOf("gizli@example.com"),
        subject = "Teklif: güncel fiyatlar ğüşıöç",
        body = MessageBody("Merhaba,\nfiyatlar: https://example.com/fiyat?x=1 ve https://example.org/b\nGörüşmek üzere"),
        attachments = listOf(
            Attachment("fotoğraf.jpg", "image/jpeg", ByteArray(50_000) { (it % 251).toByte() }),
            Attachment("teklif.pdf", "application/pdf", "%PDF-1.4 test".toByteArray()),
        ),
        trackOpens = trackOpens,
        trackLinks = trackLinks,
    )

    @Test
    fun trackedSendGivesEachRecipientTheirOwnTrackingAndLeavesOneCleanSentCopy() {
        val prepared = PreparedMessage.create(message(), "3f9a01bc")
        gmailLikeSender().send(prepared)
        val hmid = prepared.headerMessageId

        for (recipient in recipients) {
            val inbox = messagesIn(recipient, "INBOX")
            assertEquals(recipient, 1, inbox.size)
            val received = inbox.single()
            assertNull("Bcc must not reach recipients", received.getHeader("Bcc"))
            assertEquals("<$hmid>", received.getHeader("Message-ID")[0])

            val body = html(received)!!
            val token = Tracking.openToken(hmid, "3f9a01bc", recipient)
            assertTrue(body, body.contains("<img alt=\"\" src=\"$server/o/$token.png\">"))
            val decoded = String(Base64.getUrlDecoder().decode(token))
            assertEquals("{\"messageId\":\"$hmid\",\"accountId\":\"3f9a01bc\",\"recipient\":\"$recipient\"}", decoded)
            val encodedRecipient = Tracking.encodeURIComponent(Base64.getEncoder().encodeToString(recipient.toByteArray()))
            assertTrue(body, body.contains("href=\"$server/link/$hmid/0?redirect=https%3A%2F%2Fexample.com%2Ffiyat%3Fx%3D1&amp;recipient=$encodedRecipient\""))
            assertTrue(body, body.contains("href=\"$server/link/$hmid/1?redirect=https%3A%2F%2Fexample.org%2Fb&amp;recipient=$encodedRecipient\""))

            // A different sync engine id than the clean Sent copy (see TRACKED_COPY_DATE_OFFSET).
            assertEquals(prepared.unixDate + TrackedSender.TRACKED_COPY_DATE_OFFSET, received.sentDate.time / 1000)
            val receivedId = MailspringIds.messageId(
                "3f9a01bc", received.sentDate.time / 1000, received.subject,
                listOf("ali@example.com", "zeynep@example.com", "gizli@example.com"), hmid,
            )
            assertNotEquals(prepared.mailspringId, receivedId)

            val files = attachments(received)
            assertEquals(listOf("fotoğraf.jpg", "teklif.pdf"), files.map { it.first })
            assertArrayEquals(ByteArray(50_000) { (it % 251).toByte() }, files[0].second)
        }

        val sent = messagesIn(sender, folders.sent)
        assertEquals(1, sent.size)
        val copy = sent.single()
        val sentHtml = html(copy)!!
        assertFalse(sentHtml, sentHtml.contains("/o/"))
        assertFalse(sentHtml, sentHtml.contains("/link/"))
        assertTrue(sentHtml, sentHtml.contains("href=\"https://example.com/fiyat?x=1\""))
        assertTrue(copy.flags.contains(Flags.Flag.SEEN))
        assertEquals("gizli@example.com", (copy.getRecipients(Message.RecipientType.BCC).single() as InternetAddress).address)
        assertEquals(2, attachments(copy).size)

        assertEquals(0, messagesIn(sender, folders.all!!).size)
        assertEquals(0, messagesIn(sender, folders.trash!!).size)

        // The id a desktop's sync engine derives from the Sent copy it downloads.
        val mailboxes = listOf(Message.RecipientType.TO, Message.RecipientType.CC, Message.RecipientType.BCC)
            .flatMap { type -> copy.getRecipients(type)?.map { (it as InternetAddress).address }.orEmpty() }
        val idFromSentCopy = MailspringIds.messageId(
            accountId = "3f9a01bc",
            unixDate = copy.sentDate.time / 1000,
            subject = copy.subject,
            mailboxes = mailboxes,
            headerMessageId = copy.getHeader("Message-ID")[0].removeSurrounding("<", ">"),
        )
        assertEquals(prepared.mailspringId, idFromSentCopy)
    }

    @Test
    fun untrackedSendIsOneSubmissionWithTheOriginalBody() {
        val submissions = mutableListOf<Int>()
        val untracked = TrackedSender(
            session, server,
            folders = { folders },
            submit = { transport, mime, to -> submissions += to.size; transport.sendMessage(mime, to) },
        )
        untracked.send(PreparedMessage.create(message(trackOpens = false, trackLinks = false), "3f9a01bc"))

        assertEquals(listOf(3), submissions)
        for (recipient in recipients) {
            val body = html(messagesIn(recipient, "INBOX").single())!!
            assertFalse(body, body.contains("/o/"))
            assertTrue(body, body.contains("href=\"https://example.com/fiyat?x=1\""))
        }
        assertEquals(0, messagesIn(sender, folders.sent).size)
    }

    @Test
    fun openTrackingAloneLeavesLinksUntouched() {
        val prepared = PreparedMessage.create(message(trackOpens = true, trackLinks = false), "3f9a01bc")
        gmailLikeSender().send(prepared)
        val body = html(messagesIn("ali@example.com", "INBOX").single())!!
        assertTrue(body, body.contains("/o/"))
        assertTrue(body, body.contains("href=\"https://example.com/fiyat?x=1\""))
    }
}
