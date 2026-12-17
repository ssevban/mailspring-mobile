package com.ssevban.mailspringmobile.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** The self-hosted Mailspring-API, called with the same requests the desktop makes. */
class MailspringApi(serverUrl: String, private val sessionToken: String? = null) {
    private val base = serverUrl.trimEnd('/')

    private fun authHeaders(): Map<String, String> {
        val token = sessionToken ?: throw IllegalStateException("Not signed in to Mailspring-API")
        // mailspring-api-request.ts: Basic auth with the session token as user and no password.
        return mapOf(
            "Authorization" to "Basic " + Base64.getEncoder().encodeToString("$token:".toByteArray()),
            "Accept" to "application/json",
        )
    }

    /** POST /login. Returns the session token; each login is a separate session. */
    fun login(emailAddress: String, password: String): String {
        val response = Http.request(
            "$base/login", "POST",
            body = Json.stringify(mapOf("emailAddress" to emailAddress, "password" to password)),
        )
        return JSONObject(response.body).getString("token")
    }

    /** GET /api/me also extends the session, which otherwise expires a month after login. */
    fun me(): JSONObject = JSONObject(Http.request("$base/api/me", headers = authHeaders()).body)

    /** Same payload as the sync engine's SyncbackMetadataTask. */
    fun postMetadata(accountId: String, objectId: String, pluginId: String, headerMessageId: String, value: Map<String, Any?>) {
        Http.request(
            "$base/metadata/$accountId/$objectId/$pluginId", "POST",
            headers = authHeaders(),
            body = Json.stringify(linkedMapOf(
                "objectType" to "message",
                "version" to 1,
                "value" to value,
                "headerMessageId" to headerMessageId,
            )),
        )
    }

    fun listMetadata(accountId: String): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val pageSize = 500
        var offset = 0
        while (true) {
            val page = JSONArray(Http.request("$base/metadata/$accountId?limit=$pageSize&offset=$offset", headers = authHeaders()).body)
            for (i in 0 until page.length()) result += page.getJSONObject(i)
            if (page.length() < pageSize) return result
            offset += pageSize
        }
    }

    fun registerPushDevice(fcmToken: String) {
        Http.request("$base/api/push/devices", "POST", headers = authHeaders(), body = Json.stringify(mapOf("token" to fcmToken)))
    }

    fun unregisterPushDevice(fcmToken: String) {
        Http.request("$base/api/push/devices", "DELETE", headers = authHeaders(), body = Json.stringify(mapOf("token" to fcmToken)))
    }
}
