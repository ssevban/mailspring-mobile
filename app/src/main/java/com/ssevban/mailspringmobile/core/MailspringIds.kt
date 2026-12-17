package com.ssevban.mailspringmobile.core

import java.security.MessageDigest
import java.util.UUID

/**
 * The ids the Mailspring desktop app and its sync engine derive from a message and an
 * account. Open/link metadata is stored on the server under these ids, so a message sent
 * from the phone shows its opens and clicks on every desktop only if they match exactly.
 */
object MailspringIds {
    private const val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /** Same format as the desktop's DraftFactory: `<UUID uppercased>@getmailspring.com`. */
    fun newHeaderMessageId(): String = "${UUID.randomUUID().toString().uppercase()}@getmailspring.com"

    /**
     * Port of MailUtils::idForMessage in Mailspring-Sync (ID scheme 1, used for every
     * message dated after 2018-02-15):
     * base58(sha256(accountId-<unix date><subject>-<sorted to+cc+bcc mailboxes>-<Message-ID>)[0..30]).
     *
     * [unixDate] is the Date header in seconds, [subject] the decoded subject (null when the
     * header is absent), [headerMessageId] without angle brackets.
     */
    fun messageId(
        accountId: String,
        unixDate: Long,
        subject: String?,
        mailboxes: List<String>,
        headerMessageId: String,
    ): String {
        // mailcore sorts with String::compare, a UTF-16 code unit comparison like Kotlin's.
        val participants = mailboxes.sorted().joinToString("")
        val source = buildString {
            append(accountId).append('-')
            append(unixDate)
            if (subject != null) append(subject)
            append('-').append(participants)
            append('-').append(headerMessageId)
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(source.toByteArray(Charsets.UTF_8))
        return toBase58(hash.copyOf(30))
    }

    /**
     * Port of idForAccount in the desktop's onboarding-helpers.ts: the first 8 hex chars of
     * sha256(email + JSON.stringify({imap_username, imap_host, smtp_username, smtp_host})).
     * For Gmail both usernames are the address and the hosts come from the provider template.
     */
    fun gmailAccountId(emailAddress: String): String {
        val settings = "{" +
            "\"imap_username\":${Json.quote(emailAddress)}," +
            "\"imap_host\":\"imap.gmail.com\"," +
            "\"smtp_username\":${Json.quote(emailAddress)}," +
            "\"smtp_host\":\"smtp.gmail.com\"" +
            "}"
        val hash = MessageDigest.getInstance("SHA-256").digest((emailAddress + settings).toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }.substring(0, 8)
    }

    /** Port of MailUtils::toBase58 (Bitcoin's base58 encoder). */
    fun toBase58(input: ByteArray): String {
        var start = 0
        while (start < input.size && input[start].toInt() == 0) start++
        val zeroes = start
        val size = (input.size - start) * 138 / 100 + 1
        val b58 = IntArray(size)
        var length = 0
        for (index in start until input.size) {
            var carry = input[index].toInt() and 0xff
            var i = 0
            var position = size - 1
            while ((carry != 0 || i < length) && position >= 0) {
                carry += 256 * b58[position]
                b58[position] = carry % 58
                carry /= 58
                position--
                i++
            }
            length = i
        }
        var first = size - length
        while (first < size && b58[first] == 0) first++
        return buildString {
            repeat(zeroes) { append('1') }
            for (i in first until size) append(BASE58[b58[i]])
        }
    }
}
