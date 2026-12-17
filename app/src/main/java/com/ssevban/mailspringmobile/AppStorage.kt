package com.ssevban.mailspringmobile

import android.content.Context
import com.ssevban.mailspringmobile.core.MailspringIds
import org.json.JSONArray
import org.json.JSONObject

data class GmailAccount(
    val emailAddress: String,
    val displayName: String,
    val usesOAuth: Boolean,
    /** Mailspring account id; derived like the desktop's unless set by hand in settings. */
    val accountId: String,
)

data class SentRecord(val headerMessageId: String, val subject: String, val recipients: List<String>, val sentAt: Long)

class AppStorage(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val secure = SecureStore(context)

    var apiToken: String?
        get() = secure.get("apiToken")
        set(value) = secure.put("apiToken", value)

    var apiEmail: String?
        get() = prefs.getString("apiEmail", null)
        set(value) = prefs.edit().putString("apiEmail", value).apply()

    /** Refresh token for OAuth accounts, app password otherwise. */
    var gmailSecret: String?
        get() = secure.get("gmailSecret")
        set(value) = secure.put("gmailSecret", value)

    var account: GmailAccount?
        get() {
            val email = prefs.getString("gmailEmail", null) ?: return null
            return GmailAccount(
                emailAddress = email,
                displayName = prefs.getString("gmailName", "") ?: "",
                usesOAuth = prefs.getBoolean("gmailOAuth", true),
                accountId = prefs.getString("accountId", null) ?: MailspringIds.gmailAccountId(email),
            )
        }
        set(value) {
            val edit = prefs.edit()
            if (value == null) {
                edit.remove("gmailEmail").remove("gmailName").remove("gmailOAuth").remove("accountId")
            } else {
                edit.putString("gmailEmail", value.emailAddress)
                    .putString("gmailName", value.displayName)
                    .putBoolean("gmailOAuth", value.usesOAuth)
                    .putString("accountId", value.accountId)
            }
            edit.apply()
        }

    var pushToken: String?
        get() = prefs.getString("pushToken", null)
        set(value) = prefs.edit().putString("pushToken", value).apply()

    /** What the phone sent, so the activity list can show subjects (the server has none). */
    var sentRecords: List<SentRecord>
        get() {
            val array = JSONArray(prefs.getString("sent", "[]"))
            return (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val recipients = o.getJSONArray("recipients")
                SentRecord(
                    o.getString("headerMessageId"),
                    o.getString("subject"),
                    (0 until recipients.length()).map { recipients.getString(it) },
                    o.getLong("sentAt"),
                )
            }
        }
        set(value) {
            val array = JSONArray()
            value.takeLast(MAX_SENT_RECORDS).forEach { r ->
                array.put(JSONObject().put("headerMessageId", r.headerMessageId).put("subject", r.subject)
                    .put("recipients", JSONArray(r.recipients)).put("sentAt", r.sentAt))
            }
            prefs.edit().putString("sent", array.toString()).apply()
        }

    private companion object {
        const val MAX_SENT_RECORDS = 500
    }
}
