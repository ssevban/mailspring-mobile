package com.ssevban.mailspringmobile

import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder

/**
 * Receives Google's redirect to http://127.0.0.1:12141 the way the desktop's local server
 * does, so the same installed-app OAuth client works on the phone.
 */
class LoopbackRedirect(port: Int) : AutoCloseable {
    class Result(val code: String?, val state: String?, val error: String?)

    private val socket = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))

    /** Blocks until the redirect arrives or [timeoutMillis] passes (then returns null). */
    fun await(timeoutMillis: Int, page: String): Result? {
        socket.soTimeout = timeoutMillis
        while (true) {
            val client = try {
                socket.accept()
            } catch (e: SocketTimeoutException) {
                return null
            }
            client.use {
                val requestLine = it.getInputStream().bufferedReader().readLine() ?: return@use
                val target = requestLine.split(" ").getOrNull(1) ?: return@use
                val query = target.substringAfter('?', "")
                val params = query.split('&').filter { p -> p.contains('=') }.associate { p ->
                    URLDecoder.decode(p.substringBefore('='), "UTF-8") to URLDecoder.decode(p.substringAfter('='), "UTF-8")
                }
                val body = page.toByteArray(Charsets.UTF_8)
                it.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(body)
                    flush()
                }
                // Browsers also ask for /favicon.ico; only the redirect carries code or error.
                if (params.containsKey("code") || params.containsKey("error")) {
                    return Result(params["code"], params["state"], params["error"])
                }
            }
        }
    }

    override fun close() = socket.close()
}
