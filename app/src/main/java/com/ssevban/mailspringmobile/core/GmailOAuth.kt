package com.ssevban.mailspringmobile.core

import org.json.JSONObject

/**
 * Google sign-in for Gmail, the same installed-app flow the desktop uses
 * (onboarding-helpers.ts): authorization code to a loopback redirect, exchanged with the
 * client id and secret for a refresh token.
 */
class GmailOAuth(private val clientId: String, private val clientSecret: String) {
    class Tokens(val accessToken: String, val refreshToken: String?, val expiresInSeconds: Long)

    val redirectUri = "http://127.0.0.1:$LOOPBACK_PORT"

    fun authorizationUrl(state: String): String = "https://accounts.google.com/o/oauth2/auth?" + Http.form(linkedMapOf(
        "client_id" to clientId,
        "redirect_uri" to redirectUri,
        "response_type" to "code",
        "scope" to SCOPES.joinToString(" "),
        "access_type" to "offline",
        "prompt" to "select_account consent",
        "state" to state,
    ))

    fun exchangeCode(code: String): Tokens = token(linkedMapOf(
        "code" to code,
        "client_id" to clientId,
        "client_secret" to clientSecret,
        "redirect_uri" to redirectUri,
        "grant_type" to "authorization_code",
    ))

    fun refresh(refreshToken: String): Tokens = token(linkedMapOf(
        "refresh_token" to refreshToken,
        "client_id" to clientId,
        "client_secret" to clientSecret,
        "grant_type" to "refresh_token",
    ))

    fun emailAddress(accessToken: String): String {
        val response = Http.request(
            "https://www.googleapis.com/oauth2/v1/userinfo?alt=json",
            headers = mapOf("Authorization" to "Bearer $accessToken"),
        )
        return JSONObject(response.body).getString("email")
    }

    private fun token(form: Map<String, String>): Tokens {
        val response = Http.request(
            TOKEN_URL, "POST", body = Http.form(form),
            contentType = "application/x-www-form-urlencoded;charset=UTF-8",
        )
        val json = JSONObject(response.body)
        return Tokens(
            accessToken = json.getString("access_token"),
            refreshToken = json.optString("refresh_token").ifEmpty { null },
            expiresInSeconds = json.optLong("expires_in", 3600),
        )
    }

    companion object {
        /** LOCAL_SERVER_PORT in the desktop's onboarding-constants.ts. */
        const val LOOPBACK_PORT = 12141
        const val TOKEN_URL = "https://www.googleapis.com/oauth2/v4/token"

        /** Only mail and the address; the desktop also asks for contacts and calendar. */
        val SCOPES = listOf(
            "https://mail.google.com/",
            "https://www.googleapis.com/auth/userinfo.email",
        )
    }
}
