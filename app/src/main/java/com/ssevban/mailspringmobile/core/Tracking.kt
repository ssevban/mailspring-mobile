package com.ssevban.mailspringmobile.core

import java.util.Base64

const val OPEN_TRACKING_PLUGIN = "open-tracking"
const val LINK_TRACKING_PLUGIN = "link-tracking"

/**
 * The URLs and metadata the desktop's open-tracking and link-tracking composer extensions
 * produce, so the server and every desktop treat a message sent from the phone the same way.
 */
object Tracking {
    /** encodeOpenTrackingToken() in open-tracking-composer-extension.ts: base64url of the JSON. */
    fun openToken(headerMessageId: String, accountId: String, recipient: String?): String {
        val params = linkedMapOf<String, Any?>("messageId" to headerMessageId, "accountId" to accountId)
        if (recipient != null) params["recipient"] = recipient
        return Base64.getUrlEncoder().withoutPadding().encodeToString(Json.stringify(params).toByteArray(Charsets.UTF_8))
    }

    /** The extension's markup: no size attributes or class names, which pixel blockers key on. */
    fun pixelHtml(serverUrl: String, headerMessageId: String, accountId: String, recipient: String?): String =
        "<img alt=\"\" src=\"$serverUrl/o/${openToken(headerMessageId, accountId, recipient)}.png\">"

    /** The redirect link without the recipient, as stored in the metadata's `redirect_url`. */
    fun linkRedirectUrl(serverUrl: String, headerMessageId: String, index: Int, url: String): String =
        "$serverUrl/link/$headerMessageId/$index?redirect=${encodeURIComponent(url)}"

    fun linkHref(serverUrl: String, headerMessageId: String, index: Int, url: String, recipient: String?): String {
        val base = linkRedirectUrl(serverUrl, headerMessageId, index, url)
        if (recipient == null) return base
        val encodedRecipient = Base64.getEncoder().encodeToString(recipient.toByteArray(Charsets.UTF_8))
        return "$base&recipient=${encodeURIComponent(encodedRecipient)}"
    }

    fun openMetadata(headerMessageId: String): Map<String, Any?> = linkedMapOf(
        "open_count" to 0,
        "open_data" to emptyList<Any>(),
        "uid" to headerMessageId,
    )

    fun linkMetadata(serverUrl: String, headerMessageId: String, urls: List<String>): Map<String, Any?> = linkedMapOf(
        "uid" to headerMessageId,
        "links" to urls.mapIndexed { index, url ->
            linkedMapOf(
                "url" to url,
                "click_count" to 0,
                "click_data" to emptyList<Any>(),
                "redirect_url" to linkRedirectUrl(serverUrl, headerMessageId, index, url),
            )
        },
    )

    /** JavaScript's encodeURIComponent: everything but A-Z a-z 0-9 - _ . ! ~ * ' ( ) is escaped. */
    fun encodeURIComponent(value: String): String = buildString {
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xff
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.!~*'()") {
                append(ch)
            } else {
                append('%').append("%02X".format(c))
            }
        }
    }
}
