package com.ssevban.mailspringmobile.core

/**
 * A plain-text body as typed on the phone, split into text and links so the same body can
 * be rendered once with the original links (the sender's own Sent copy) and once per
 * recipient with tracking redirects and pixel, like the desktop's per-recipient bodies.
 */
class MessageBody(val plainText: String) {
    sealed interface Segment {
        data class Text(val text: String) : Segment
        data class Link(val url: String) : Segment
    }

    val segments: List<Segment> = split(plainText)
    val links: List<String> = segments.filterIsInstance<Segment.Link>().map { it.url }

    fun html(href: (index: Int, url: String) -> String = { _, url -> url }, trailer: String = ""): String {
        var linkIndex = 0
        val content = segments.joinToString("") { segment ->
            when (segment) {
                is Segment.Text -> escape(segment.text).replace("\r\n", "\n").replace("\n", "<br>")
                is Segment.Link -> {
                    val index = linkIndex++
                    "<a href=\"${escape(href(index, segment.url))}\">${escape(segment.url)}</a>"
                }
            }
        }
        return "<div>$content</div>$trailer"
    }

    companion object {
        // http(s) URLs; trailing punctuation that usually ends a sentence is left out.
        private val URL = Regex("""https?://[^\s<>"]+[^\s<>".,;:!?)\]'}]""", RegexOption.IGNORE_CASE)

        private fun split(text: String): List<Segment> {
            val result = mutableListOf<Segment>()
            var last = 0
            for (match in URL.findAll(text)) {
                if (match.range.first > last) result += Segment.Text(text.substring(last, match.range.first))
                result += Segment.Link(match.value)
                last = match.range.last + 1
            }
            if (last < text.length) result += Segment.Text(text.substring(last))
            return result
        }

        fun escape(value: String): String = value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
