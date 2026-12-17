package com.ssevban.mailspringmobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reference values come from Mailspring-Sync's own code: idForMessage's string building,
 * its sha256.h and MailUtils::toBase58 compiled as a C++ harness; account ids from
 * idForAccount() in the desktop's onboarding-helpers.ts run under Node.
 */
class MailspringIdsTest {
    @Test
    fun messageIdMatchesTheSyncEngine() {
        assertEquals(
            "ks4m2H7mjtbVe7PmXDegGHqqV8K8yHr6xzD29FVfW",
            MailspringIds.messageId("abcd1234", 1765000000, "Hello", listOf("b@x.com", "a@x.com"), "A1B2C3D4-0000-4000-8000-000000000001@getmailspring.com"),
        )
        assertEquals(
            "qgBGMDRR2XwNz5k7WnSkpGmtRPDVNMZN46YijTdxo",
            MailspringIds.messageId(
                "3f9a01bc", 1798000123, "Teklif: güncel fiyatlar ğüşıöç ĞÜŞİÖÇ",
                listOf("Zeynep@Example.com", "ali@example.com", "bob@example.org"),
                "0E6A8F7C-1D2B-4C3D-9E8F-ABCDEF123456@getmailspring.com",
            ),
        )
        assertEquals(
            "TMn6tJCEUvboEtWWefWDKKoH4SD9BGR98DMwj3s91",
            MailspringIds.messageId("3f9a01bc", 1798000124, "", listOf("only@example.com"), "11111111-2222-3333-4444-555555555555@getmailspring.com"),
        )
        assertEquals(
            "B5C6nHE2SQgYhNho335epNiGCkJAu6fyAxVzcTLEB",
            MailspringIds.messageId(
                "3f9a01bc", 1798000125, "emoji \uD83D\uDE80 subject — with dash",
                listOf("c@c.com", "B@b.com", "a@a.com", "bcc-person@hidden.net"),
                "99999999-AAAA-BBBB-CCCC-DDDDDDDDDDDD@getmailspring.com",
            ),
        )
    }

    @Test
    fun recipientOrderDoesNotMatter() {
        val a = MailspringIds.messageId("x", 1, "s", listOf("b@b.com", "a@a.com"), "m@getmailspring.com")
        val b = MailspringIds.messageId("x", 1, "s", listOf("a@a.com", "b@b.com"), "m@getmailspring.com")
        assertEquals(a, b)
    }

    @Test
    fun gmailAccountIdMatchesTheDesktop() {
        assertEquals("ed39df46", MailspringIds.gmailAccountId("tester@gmail.com"))
        assertEquals("1c19b70f", MailspringIds.gmailAccountId("Sevban.Test@gmail.com"))
    }

    @Test
    fun base58KeepsLeadingZeroBytes() {
        assertEquals("11", MailspringIds.toBase58(byteArrayOf(0, 0)))
        assertEquals("1z", MailspringIds.toBase58(byteArrayOf(0, 57)))
    }

    @Test
    fun headerMessageIdHasTheDesktopFormat() {
        val id = MailspringIds.newHeaderMessageId()
        assertTrue(id, Regex("^[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}@getmailspring\\.com$").matches(id))
    }
}
