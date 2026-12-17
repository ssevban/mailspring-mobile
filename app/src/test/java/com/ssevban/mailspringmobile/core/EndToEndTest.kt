package com.ssevban.mailspringmobile.core

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import javax.mail.Folder
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.internet.MimeMessage

/**
 * The whole path from the phone to a desktop, against a real Mailspring-API checkout
 * (set MAILSPRING_API_DIR to it, with `npm ci` done) and GreenMail standing in for Gmail:
 * send from the app's code, open the pixel and click a link as the recipient, then read the
 * result the way the app's activity screen and a desktop's /deltas stream do.
 */
class EndToEndTest {
    companion object {
        private const val PORT = 5196
        private const val SERVER = "http://127.0.0.1:$PORT"
        private const val API_USER = "phone@example.com"
        private const val API_PASSWORD = "correct horse battery"
        private var api: Process? = null
        private var workdir: File? = null
        private val log = StringBuilder()

        @BeforeClass
        @JvmStatic
        fun startApi() {
            val source = System.getenv("MAILSPRING_API_DIR")?.let(::File)
            assumeTrue("MAILSPRING_API_DIR not set", source != null && File(source, "index.js").exists())
            val dir = Files.createTempDirectory("mailspring-api-e2e").toFile()
            workdir = dir
            for (f in listOf("index.js", "manage.js", "push.js", "package.json")) File(source, f).copyTo(File(dir, f))
            File(source, "static").copyRecursively(File(dir, "static"))
            Files.createSymbolicLink(File(dir, "node_modules").toPath(), File(source, "node_modules").toPath())

            ProcessBuilder("node", "manage.js", "user", "add", "--fullName", "Phone User", "--email", API_USER, "--password", API_PASSWORD)
                .directory(dir).redirectErrorStream(true).start().apply { inputStream.readBytes(); waitFor() }
            val process = ProcessBuilder("node", "index.js").directory(dir).redirectErrorStream(true)
                .apply { environment()["API_PORT"] = PORT.toString() }
                .start()
            api = process
            Thread { process.inputStream.bufferedReader().forEachLine { synchronized(log) { log.appendLine(it) } } }.start()

            val deadline = System.currentTimeMillis() + 15_000
            while (true) {
                try {
                    Http.request("$SERVER/robots.txt")
                    break
                } catch (e: Exception) {
                    if (System.currentTimeMillis() > deadline) throw IllegalStateException("API did not start:\n$log", e)
                    Thread.sleep(100)
                }
            }
        }

        @AfterClass
        @JvmStatic
        fun stopApi() {
            api?.destroy()
            workdir?.let { dir ->
                // Remove the node_modules symlink itself first: deleteRecursively follows it
                // and would empty the checkout's real node_modules.
                Files.deleteIfExists(File(dir, "node_modules").toPath())
                dir.deleteRecursively()
            }
        }
    }

    private fun html(part: Part): String? {
        if (part.isMimeType("text/html")) return part.content as String
        if (part.isMimeType("multipart/*")) {
            val mp = part.content as Multipart
            for (i in 0 until mp.count) html(mp.getBodyPart(i))?.let { return it }
        }
        return null
    }

    private fun get(url: String): Int {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        return connection.responseCode.also { connection.disconnect() }
    }

    @Test
    fun phoneSendIsCountedAndReachesTheDesktopsUnderTheSyncEngineId() {
        val greenMail = GreenMail(ServerSetupTest.SMTP_IMAP).apply { start() }
        try {
            val me = "sender@example.com"
            greenMail.setUser(me, me, "secret")
            greenMail.setUser("ali@example.com", "ali@example.com", "secret")
            val servers = MailServers(smtpHost = "127.0.0.1", smtpPort = 3025, imapHost = "127.0.0.1", imapPort = 3143, secure = false)
            val folders = GmailFolders(sent = "Sent", all = null, trash = null)
            MailSession(servers, MailAuth.Password(me, "secret")).connectImap().use { it.getFolder("Sent").create(Folder.HOLDS_MESSAGES) }

            val token = MailspringApi(SERVER).login(API_USER, API_PASSWORD)
            val client = MailspringApi(SERVER, token)
            assertEquals(API_USER, client.me().getString("emailAddress"))
            client.registerPushDevice("fcm-token-from-phone")

            val accountId = MailspringIds.gmailAccountId(me)
            val sender = TrackedSender(MailSession(servers, MailAuth.Password(me, "secret")), SERVER, folders = { folders }, sentCopyDelaysSeconds = listOf(0))
            val prepared = SendFlow(client, sender, SERVER).send(
                OutgoingMessage(
                    fromName = "Phone",
                    fromEmail = me,
                    to = listOf("ali@example.com"),
                    subject = "Uçtan uca",
                    body = MessageBody("Detaylar: https://example.com/detay"),
                ),
                accountId,
            )

            // The recipient's mail client loads the pixel and follows the link.
            val received = MailSession(servers, MailAuth.Password("ali@example.com", "secret")).connectImap().use { store ->
                val inbox = store.getFolder("INBOX").apply { open(Folder.READ_ONLY) }
                MimeMessage(inbox.messages.single() as MimeMessage).also { inbox.close(false) }
            }
            val body = html(received)!!
            val pixel = Regex("src=\"([^\"]+/o/[^\"]+\\.png)\"").find(body)!!.groupValues[1]
            val link = Regex("href=\"([^\"]+/link/[^\"]+)\"").find(body)!!.groupValues[1].replace("&amp;", "&")
            assertEquals(200, get(pixel))
            assertEquals(302, get(link))

            val metadata = client.listMetadata(accountId)
            val open = metadata.single { it.getString("plugin_id") == OPEN_TRACKING_PLUGIN }
            assertEquals(prepared.mailspringId, open.getString("object_id"))
            assertEquals(1, open.getJSONObject("value").getInt("open_count"))

            val activity = TrackingActivity.fromMetadata(metadata).single()
            assertEquals(prepared.headerMessageId, activity.headerMessageId)
            assertEquals("ali@example.com", activity.opens.single().recipient)
            assertEquals("https://example.com/detay", activity.clicks.single().url)
            assertEquals("ali@example.com", activity.clicks.single().recipient)

            // What a desktop's MetadataWorker reads from /deltas/<accountId>/streaming.
            val deltas = deltaEvents(token, accountId, count = 4)
            assertTrue(deltas.toString(), deltas.all { it.getJSONObject("attributes").getString("object_id") == prepared.mailspringId })
            val lastOpen = deltas.last { it.getJSONObject("attributes").getString("plugin_id") == OPEN_TRACKING_PLUGIN }
            assertEquals(1, lastOpen.getJSONObject("attributes").getJSONObject("value").getInt("open_count"))
        } finally {
            greenMail.stop()
        }
    }

    private fun deltaEvents(token: String, accountId: String, count: Int): List<JSONObject> {
        val connection = URL("$SERVER/deltas/$accountId/streaming?cursor=0").openConnection() as HttpURLConnection
        connection.setRequestProperty("Authorization", "Basic " + java.util.Base64.getEncoder().encodeToString("$token:".toByteArray()))
        connection.readTimeout = 5000
        val events = mutableListOf<JSONObject>()
        connection.inputStream.bufferedReader().use { reader ->
            while (events.size < count) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) events += JSONObject(line)
            }
        }
        connection.disconnect()
        return events
    }
}
