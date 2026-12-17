package com.ssevban.mailspringmobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingTest {
    private val server = "https://link.api.example.com"

    @Test
    fun openTokenMatchesTheDesktopEncoder() {
        // encodeOpenTrackingToken() from open-tracking-composer-extension.ts, run under Node.
        assertEquals(
            "eyJtZXNzYWdlSWQiOiIwRTZBOEY3Qy0xRDJCLTRDM0QtOUU4Ri1BQkNERUYxMjM0NTZAZ2V0bWFpbHNwcmluZy5jb20iLCJhY2NvdW50SWQiOiIzZjlhMDFiYyIsInJlY2lwaWVudCI6ImFsaUBleGFtcGxlLmNvbSJ9",
            Tracking.openToken("0E6A8F7C-1D2B-4C3D-9E8F-ABCDEF123456@getmailspring.com", "3f9a01bc", "ali@example.com"),
        )
        assertEquals(
            "eyJtZXNzYWdlSWQiOiJYQGdldG1haWxzcHJpbmcuY29tIiwiYWNjb3VudElkIjoiM2Y5YTAxYmMifQ",
            Tracking.openToken("X@getmailspring.com", "3f9a01bc", null),
        )
    }

    @Test
    fun encodeURIComponentMatchesJavaScript() {
        assertEquals("YWxpQGV4YW1wbGUuY29t", Tracking.encodeURIComponent("YWxpQGV4YW1wbGUuY29t"))
        assertEquals("https%3A%2F%2Fexample.com%2Fa%3Fb%3D1%26c%3D%C5%9F", Tracking.encodeURIComponent("https://example.com/a?b=1&c=ş"))
        assertEquals("a%20b!~*'()", Tracking.encodeURIComponent("a b!~*'()"))
        assertEquals("%2B%2F%3D", Tracking.encodeURIComponent("+/="))
    }

    @Test
    fun linkHrefHasTheDesktopFormat() {
        assertEquals(
            "$server/link/M@getmailspring.com/0?redirect=https%3A%2F%2Fexample.com%2F&recipient=YWxpQGV4YW1wbGUuY29t",
            Tracking.linkHref(server, "M@getmailspring.com", 0, "https://example.com/", "ali@example.com"),
        )
    }

    @Test
    fun linkMetadataListsEveryLinkInOrder() {
        val json = Json.stringify(Tracking.linkMetadata(server, "M@getmailspring.com", listOf("https://a.com", "https://b.com")))
        assertEquals(
            "{\"uid\":\"M@getmailspring.com\",\"links\":[" +
                "{\"url\":\"https://a.com\",\"click_count\":0,\"click_data\":[],\"redirect_url\":\"$server/link/M@getmailspring.com/0?redirect=https%3A%2F%2Fa.com\"}," +
                "{\"url\":\"https://b.com\",\"click_count\":0,\"click_data\":[],\"redirect_url\":\"$server/link/M@getmailspring.com/1?redirect=https%3A%2F%2Fb.com\"}]}",
            json,
        )
        assertEquals("{\"open_count\":0,\"open_data\":[],\"uid\":\"M@getmailspring.com\"}", Json.stringify(Tracking.openMetadata("M@getmailspring.com")))
    }

    @Test
    fun bodyFindsLinksAndEscapesText() {
        val body = MessageBody("Fiyat <listesi> & detay: https://example.com/a?b=1&c=2.\nİkinci: http://x.org)")
        assertEquals(listOf("https://example.com/a?b=1&c=2", "http://x.org"), body.links)
        val html = body.html()
        assertTrue(html, html.contains("Fiyat &lt;listesi&gt; &amp; detay: "))
        assertTrue(html, html.contains("<a href=\"https://example.com/a?b=1&amp;c=2\">https://example.com/a?b=1&amp;c=2</a>.<br>İkinci: "))
        val tracked = body.html(href = { i, _ -> "$server/link/M/$i" }, trailer = "<img alt=\"\" src=\"p\">")
        assertTrue(tracked, tracked.contains("href=\"$server/link/M/1\""))
        assertTrue(tracked, tracked.endsWith("</div><img alt=\"\" src=\"p\">"))
        assertFalse(tracked, tracked.contains("href=\"https://example.com"))
    }
}
