package com.ssevban.mailspringmobile.core

import java.net.HttpURLConnection
import java.net.URL

class HttpException(val status: Int, val body: String) : Exception("HTTP $status: ${body.take(300)}")

class HttpResponse(val status: Int, val body: String)

internal object Http {
    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String = "application/json",
    ): HttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = false
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status >= 400) throw HttpException(status, text)
            return HttpResponse(status, text)
        } finally {
            connection.disconnect()
        }
    }

    fun form(values: Map<String, String>): String =
        values.entries.joinToString("&") { (k, v) -> Tracking.encodeURIComponent(k) + "=" + Tracking.encodeURIComponent(v) }
}
