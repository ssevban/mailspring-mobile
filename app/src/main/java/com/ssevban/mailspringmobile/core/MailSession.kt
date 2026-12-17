package com.ssevban.mailspringmobile.core

import java.util.Properties
import javax.mail.Session
import javax.mail.Store
import javax.mail.Transport

data class MailServers(
    val smtpHost: String = "smtp.gmail.com",
    val smtpPort: Int = 587,
    val imapHost: String = "imap.gmail.com",
    val imapPort: Int = 993,
    /** STARTTLS for SMTP and implicit TLS for IMAP, as Gmail requires. */
    val secure: Boolean = true,
)

sealed interface MailAuth {
    val emailAddress: String

    /** Same scope as the desktop (https://mail.google.com/), sent as SASL XOAUTH2. */
    data class OAuth(override val emailAddress: String, val accessToken: String) : MailAuth

    /** A Google app password, or a plain password for a test server. */
    data class Password(override val emailAddress: String, val password: String) : MailAuth
}

class MailSession(private val servers: MailServers, private val auth: MailAuth) {
    private val imapProtocol = if (servers.secure) "imaps" else "imap"

    private val session: Session = Session.getInstance(Properties().apply {
        put("mail.smtp.host", servers.smtpHost)
        put("mail.smtp.port", servers.smtpPort.toString())
        put("mail.smtp.auth", "true")
        put("mail.smtp.connectiontimeout", "20000")
        put("mail.smtp.timeout", "60000")
        put("mail.$imapProtocol.host", servers.imapHost)
        put("mail.$imapProtocol.port", servers.imapPort.toString())
        put("mail.$imapProtocol.connectiontimeout", "20000")
        put("mail.$imapProtocol.timeout", "60000")
        if (servers.secure) {
            put("mail.smtp.starttls.enable", "true")
            put("mail.smtp.starttls.required", "true")
            put("mail.imaps.ssl.checkserveridentity", "true")
            put("mail.smtp.ssl.checkserveridentity", "true")
        }
        if (auth is MailAuth.OAuth) {
            put("mail.smtp.auth.mechanisms", "XOAUTH2")
            put("mail.$imapProtocol.auth.mechanisms", "XOAUTH2")
        }
    })

    val javaMailSession: Session get() = session

    private val secret: String
        get() = when (auth) {
            is MailAuth.OAuth -> auth.accessToken
            is MailAuth.Password -> auth.password
        }

    fun connectSmtp(): Transport = session.getTransport("smtp").apply {
        connect(servers.smtpHost, servers.smtpPort, auth.emailAddress, secret)
    }

    fun connectImap(): Store = session.getStore(imapProtocol).apply {
        connect(servers.imapHost, servers.imapPort, auth.emailAddress, secret)
    }
}
