package com.ssevban.mailspringmobile

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ssevban.mailspringmobile.core.Attachment
import com.ssevban.mailspringmobile.core.GmailOAuth
import com.ssevban.mailspringmobile.core.HttpException
import com.ssevban.mailspringmobile.core.MailAuth
import com.ssevban.mailspringmobile.core.MailServers
import com.ssevban.mailspringmobile.core.MailSession
import com.ssevban.mailspringmobile.core.MailspringApi
import com.ssevban.mailspringmobile.core.MailspringIds
import com.ssevban.mailspringmobile.core.MessageBody
import com.ssevban.mailspringmobile.core.OutgoingMessage
import com.ssevban.mailspringmobile.core.SendFlow
import com.ssevban.mailspringmobile.core.TrackedMessage
import com.ssevban.mailspringmobile.core.TrackedSender
import com.ssevban.mailspringmobile.core.TrackingActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class Screen { MissingConfig, ApiLogin, GmailSetup, Main }

data class PickedFile(val uri: Uri, val name: String, val mimeType: String, val size: Long)

data class ComposeState(
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val subject: String = "",
    val body: String = "",
    val attachments: List<PickedFile> = emptyList(),
    val trackOpens: Boolean = true,
    val trackLinks: Boolean = true,
    val sending: Boolean = false,
)

data class UiState(
    val screen: Screen,
    val busy: Boolean = false,
    val message: String? = null,
    val account: GmailAccount? = null,
    val apiEmail: String? = null,
    val activity: List<TrackedMessage> = emptyList(),
    val sentRecords: Map<String, SentRecord> = emptyMap(),
    val accountMetadataCount: Int? = null,
    val compose: ComposeState = ComposeState(),
    /** Set while Google sign-in waits for its redirect; the UI opens it in a Custom Tab. */
    val oauthUrl: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MailspringApp
    private val storage = app.storage
    private val oauth = GmailOAuth(BuildConfig.GMAIL_CLIENT_ID, BuildConfig.GMAIL_CLIENT_SECRET)
    private var cachedAccessToken: Pair<String, Long>? = null

    /**
     * Whether an activity is resumed. Android cuts off network for an app in the background
     * when data saver or battery restrictions apply (DNS then fails with "No address
     * associated with hostname"), and during Google sign-in the browser is in front.
     */
    private val foreground = MutableStateFlow(false)

    fun onForegroundChanged(resumed: Boolean) {
        foreground.value = resumed
    }

    private val _state = MutableStateFlow(UiState(screen = currentScreen()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val googleSignInAvailable: Boolean get() = BuildConfig.GMAIL_CLIENT_ID.isNotEmpty() && BuildConfig.GMAIL_CLIENT_SECRET.isNotEmpty()

    init {
        refreshIdentity()
        if (_state.value.screen == Screen.Main) onMainShown()
    }

    private fun currentScreen(): Screen = when {
        app.serverUrl.isEmpty() -> Screen.MissingConfig
        storage.apiToken == null -> Screen.ApiLogin
        storage.account == null || storage.gmailSecret == null -> Screen.GmailSetup
        else -> Screen.Main
    }

    private fun refreshIdentity() = _state.update {
        it.copy(
            screen = currentScreen(),
            account = storage.account,
            apiEmail = storage.apiEmail,
            sentRecords = storage.sentRecords.associateBy { r -> r.headerMessageId },
        )
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun errorText(e: Throwable): String = when (e) {
        is HttpException -> when (e.status) {
            401 -> app.getString(R.string.error_unauthorized)
            else -> app.getString(R.string.error_http, e.status)
        }
        else -> e.message ?: e.javaClass.simpleName
    }

    /** Runs [block] off the main thread, shows its error, and signs out of the API on a 401. */
    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = null) }
            try {
                block()
            } catch (e: Exception) {
                if (e is HttpException && e.status == 401 && storage.apiToken != null) storage.apiToken = null
                _state.update { it.copy(message = errorText(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
                refreshIdentity()
            }
        }
    }

    fun loginToApi(email: String, password: String) = run {
        val token = withContext(Dispatchers.IO) { MailspringApi(app.serverUrl).login(email.trim(), password) }
        storage.apiToken = token
        storage.apiEmail = email.trim()
        registerPushQuietly()
    }

    fun startGoogleSignIn() = run {
        val state = UUID.randomUUID().toString()
        val result = withContext(Dispatchers.IO) {
            LoopbackRedirect(GmailOAuth.LOOPBACK_PORT).use { loopback ->
                _state.update { it.copy(oauthUrl = oauth.authorizationUrl(state)) }
                loopback.await(timeoutMillis = 5 * 60_000, page = oauthDonePage())
            }
        }
        _state.update { it.copy(oauthUrl = null) }
        if (result == null) throw IllegalStateException(app.getString(R.string.error_oauth_timeout))
        if (result.error != null) throw IllegalStateException(result.error)
        if (result.state != state || result.code == null) throw IllegalStateException(app.getString(R.string.error_oauth_state))

        // The code is single-use, so it is exchanged only once the app is back in front.
        foreground.first { it }
        val tokens = withContext(Dispatchers.IO) { oauth.exchangeCode(result.code) }
        val refreshToken = tokens.refreshToken ?: throw IllegalStateException(app.getString(R.string.error_no_refresh_token))
        val email = withContext(Dispatchers.IO) { oauth.emailAddress(tokens.accessToken) }
        storage.gmailSecret = refreshToken
        storage.account = GmailAccount(email, "", usesOAuth = true, accountId = MailspringIds.gmailAccountId(email))
        cachedAccessToken = tokens.accessToken to (System.currentTimeMillis() + tokens.expiresInSeconds * 1000)
        onMainShown()
    }

    private fun oauthDonePage(): String {
        val returnLink = "intent://oauth#Intent;scheme=$RETURN_SCHEME;package=${app.packageName};end"
        return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>" +
            "<body style=\"font-family:sans-serif;text-align:center;padding:48px 16px\">" +
            "<p>${MessageBody.escape(app.getString(R.string.oauth_done))}</p>" +
            "<p><a href=\"$returnLink\" style=\"font-size:18px\">${MessageBody.escape(app.getString(R.string.oauth_return))}</a></p>" +
            "</body></html>"
    }

    fun cancelGoogleSignIn() = _state.update { it.copy(oauthUrl = null) }

    fun useAppPassword(email: String, displayName: String, appPassword: String) = run {
        val trimmed = email.trim()
        val auth = MailAuth.Password(trimmed, appPassword.replace(" ", ""))
        // Fails here, not at the first send, when the app password is wrong.
        withContext(Dispatchers.IO) { MailSession(MailServers(), auth).connectImap().close() }
        storage.gmailSecret = auth.password
        storage.account = GmailAccount(trimmed, displayName.trim(), usesOAuth = false, accountId = MailspringIds.gmailAccountId(trimmed))
        onMainShown()
    }

    private fun onMainShown() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                app.api().me()
                registerPushQuietly()
            } catch (e: Exception) {
                if (e is HttpException && e.status == 401) {
                    storage.apiToken = null
                    refreshIdentity()
                }
            }
        }
        loadActivity()
    }

    private suspend fun registerPushQuietly() = withContext(Dispatchers.IO) {
        try {
            app.registerPush()
        } catch (e: Exception) {
            // Push is optional; the activity list still works.
        }
    }

    fun loadActivity() {
        val account = storage.account ?: return
        run {
            val metadata = withContext(Dispatchers.IO) { app.api().listMetadata(account.accountId) }
            _state.update { it.copy(activity = TrackingActivity.fromMetadata(metadata), accountMetadataCount = metadata.size) }
        }
    }

    fun setAccountId(accountId: String) {
        val account = storage.account ?: return
        storage.account = account.copy(accountId = accountId.trim().ifEmpty { MailspringIds.gmailAccountId(account.emailAddress) })
        refreshIdentity()
        loadActivity()
    }

    fun setDisplayName(name: String) {
        val account = storage.account ?: return
        storage.account = account.copy(displayName = name.trim())
        refreshIdentity()
    }

    fun signOutGmail() {
        storage.gmailSecret = null
        storage.account = null
        cachedAccessToken = null
        refreshIdentity()
    }

    fun signOutApi() = run {
        val token = storage.pushToken
        if (token != null) {
            try {
                withContext(Dispatchers.IO) { app.api().unregisterPushDevice(token) }
            } catch (e: Exception) {
                // The session may already be gone; FCM tokens of signed-out devices go stale.
            }
        }
        storage.apiToken = null
        storage.pushToken = null
    }

    fun updateCompose(transform: (ComposeState) -> ComposeState) = _state.update { it.copy(compose = transform(it.compose)) }

    fun addAttachments(uris: List<Uri>) {
        val resolver = app.contentResolver
        val files = uris.mapNotNull { uri ->
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                PickedFile(
                    uri = uri,
                    name = cursor.getString(0) ?: "attachment",
                    mimeType = resolver.getType(uri) ?: "application/octet-stream",
                    size = cursor.getLong(1),
                )
            }
        }
        updateCompose { it.copy(attachments = it.attachments + files) }
    }

    fun removeAttachment(file: PickedFile) = updateCompose { it.copy(attachments = it.attachments - file) }

    private fun addresses(field: String) = field.split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun mailAuth(account: GmailAccount): MailAuth {
        val secret = storage.gmailSecret ?: throw IllegalStateException(app.getString(R.string.error_no_account))
        if (!account.usesOAuth) return MailAuth.Password(account.emailAddress, secret)
        val cached = cachedAccessToken
        if (cached != null && cached.second > System.currentTimeMillis() + 60_000) return MailAuth.OAuth(account.emailAddress, cached.first)
        val tokens = oauth.refresh(secret)
        cachedAccessToken = tokens.accessToken to (System.currentTimeMillis() + tokens.expiresInSeconds * 1000)
        return MailAuth.OAuth(account.emailAddress, tokens.accessToken)
    }

    fun send() {
        val account = storage.account ?: return
        val compose = _state.value.compose
        val to = addresses(compose.to)
        val cc = addresses(compose.cc)
        val bcc = addresses(compose.bcc)
        if (to.isEmpty() && cc.isEmpty() && bcc.isEmpty()) {
            _state.update { it.copy(message = app.getString(R.string.error_no_recipients)) }
            return
        }
        if (compose.attachments.sumOf { it.size } > MAX_ATTACHMENT_BYTES) {
            _state.update { it.copy(message = app.getString(R.string.error_attachments_too_large)) }
            return
        }
        updateCompose { it.copy(sending = true) }
        run {
            try {
                val prepared = withContext(Dispatchers.IO) {
                    val attachments = compose.attachments.map { file ->
                        val bytes = app.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException(app.getString(R.string.error_read_attachment, file.name))
                        Attachment(file.name, file.mimeType, bytes)
                    }
                    val message = OutgoingMessage(
                        fromName = account.displayName,
                        fromEmail = account.emailAddress,
                        to = to, cc = cc, bcc = bcc,
                        subject = compose.subject,
                        body = MessageBody(compose.body),
                        attachments = attachments,
                        trackOpens = compose.trackOpens,
                        trackLinks = compose.trackLinks,
                    )
                    val sender = TrackedSender(MailSession(MailServers(), mailAuth(account)), app.serverUrl)
                    SendFlow(app.api(), sender, app.serverUrl).send(message, account.accountId)
                }
                storage.sentRecords = storage.sentRecords + SentRecord(
                    prepared.headerMessageId, compose.subject, to + cc + bcc, System.currentTimeMillis() / 1000,
                )
                _state.update { it.copy(compose = ComposeState(), message = app.getString(R.string.sent)) }
                loadActivity()
            } finally {
                updateCompose { it.copy(sending = false) }
            }
        }
    }

    companion object {
        /** Opens MainActivity from the sign-in page; see the intent filter in the manifest. */
        const val RETURN_SCHEME = "mailspringmobile"

        /** Gmail rejects messages over 25 MB; base64 adds a third. */
        private const val MAX_ATTACHMENT_BYTES = 18L * 1024 * 1024
    }
}
