package com.ssevban.mailspringmobile

import android.content.Context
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

    var accounts: List<GmailAccount>
        get() {
            val array = JSONArray(prefs.getString("accounts", "[]"))
            return (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                GmailAccount(o.getString("email"), o.getString("name"), o.getBoolean("oauth"), o.getString("accountId"))
            }
        }
        set(value) {
            val array = JSONArray()
            value.forEach { a ->
                array.put(JSONObject().put("email", a.emailAddress).put("name", a.displayName).put("oauth", a.usesOAuth).put("accountId", a.accountId))
            }
            prefs.edit().putString("accounts", array.toString()).apply()
        }

    /** Refresh token for OAuth accounts, app password otherwise. */
    fun gmailSecret(email: String): String? = secure.get("gmail:$email")

    fun setGmailSecret(email: String, value: String?) = secure.put("gmail:$email", value)

    var gmailStepDone: Boolean
        get() = prefs.getBoolean("gmailStepDone", false)
        set(value) = prefs.edit().putBoolean("gmailStepDone", value).apply()

    var notificationStepDone: Boolean
        get() = prefs.getBoolean("notificationStepDone", false)
        set(value) = prefs.edit().putBoolean("notificationStepDone", value).apply()

    var lastSender: String?
        get() = prefs.getString("lastSender", null)
        set(value) = prefs.edit().putString("lastSender", value).apply()

    var trackOpens: Boolean
        get() = prefs.getBoolean("trackOpens", true)
        set(value) = prefs.edit().putBoolean("trackOpens", value).apply()

    var trackLinks: Boolean
        get() = prefs.getBoolean("trackLinks", true)
        set(value) = prefs.edit().putBoolean("trackLinks", value).apply()

    var notifyOpens: Boolean
        get() = prefs.getBoolean("notifyOpens", true)
        set(value) = prefs.edit().putBoolean("notifyOpens", value).apply()

    var notifyClicks: Boolean
        get() = prefs.getBoolean("notifyClicks", true)
        set(value) = prefs.edit().putBoolean("notifyClicks", value).apply()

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
