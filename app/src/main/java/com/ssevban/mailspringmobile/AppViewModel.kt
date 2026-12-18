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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class Screen { MissingConfig, SetupServer, SetupGmail, SetupNotifications, Main }

sealed interface Route {
    data object Activity : Route
    data class Detail(val accountId: String, val headerMessageId: String) : Route
    data object Compose : Route
    data object Settings : Route
    data class Account(val email: String) : Route
    data object AddAccount : Route
}

data class PickedFile(val uri: Uri, val name: String, val mimeType: String, val size: Long)

data class ComposeState(
    val from: String? = null,
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val subject: String = "",
    val body: String = "",
    val attachments: List<PickedFile> = emptyList(),
    val trackOpens: Boolean = true,
    val trackLinks: Boolean = true,
)

data class SendProgress(val recipients: List<String>, val sent: Set<String> = emptySet())

data class ActivityItem(
    val accountId: String,
    val account: GmailAccount?,
    val message: TrackedMessage,
    val record: SentRecord?,
) {
    val sentAt: Long get() = record?.sentAt ?: message.sentAt

    /** Who the message went to: known for phone-sent mail, otherwise only those who opened or clicked. */
    val recipients: List<String>
        get() = record?.recipients ?: (message.opens + message.clicks).map { it.recipient }.filter { it.isNotEmpty() }.distinct()

    val openedBy: Set<String> get() = message.opens.map { it.recipient }.filter { it.isNotEmpty() }.toSet()
}

data class UiState(
    val screen: Screen,
    val route: Route = Route.Activity,
    val busy: Boolean = false,
    val refreshing: Boolean = false,
    val message: String? = null,
    val accounts: List<GmailAccount> = emptyList(),
    val apiEmail: String? = null,
    val activity: List<ActivityItem> = emptyList(),
    val activityLoaded: Boolean = false,
    val metadataCounts: Map<String, Int> = emptyMap(),
    val compose: ComposeState = ComposeState(),
    val sending: SendProgress? = null,
    val notifyOpens: Boolean = true,
    val notifyClicks: Boolean = true,
    /** Set while Google sign-in waits for its redirect; the UI opens it in a Custom Tab. */
    val oauthUrl: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MailspringApp
    private val storage = app.storage
    private val oauth = GmailOAuth(BuildConfig.GMAIL_CLIENT_ID, BuildConfig.GMAIL_CLIENT_SECRET)
    private val cachedAccessTokens = mutableMapOf<String, Pair<String, Long>>()

    /**
     * Whether an activity is resumed. Android cuts off network for an app in the background
     * when data saver or battery restrictions apply (DNS then fails with "No address
     * associated with hostname"), and during Google sign-in the browser is in front.
     */
    private val foreground = MutableStateFlow(false)

    fun onForegroundChanged(resumed: Boolean) {
        foreground.value = resumed
    }

    private val _state = MutableStateFlow(
        UiState(screen = currentScreen(), compose = newCompose(), notifyOpens = storage.notifyOpens, notifyClicks = storage.notifyClicks),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val googleSignInAvailable: Boolean get() = BuildConfig.GMAIL_CLIENT_ID.isNotEmpty() && BuildConfig.GMAIL_CLIENT_SECRET.isNotEmpty()

    init {
        refreshIdentity()
        if (_state.value.screen == Screen.Main) onMainShown()
    }

    private fun currentScreen(): Screen = when {
        app.serverUrl.isEmpty() -> Screen.MissingConfig
        storage.apiToken == null -> Screen.SetupServer
        !storage.gmailStepDone -> Screen.SetupGmail
        !storage.notificationStepDone -> Screen.SetupNotifications
        else -> Screen.Main
    }

    private fun refreshIdentity() {
        val before = _state.value.screen
        _state.update { it.copy(screen = currentScreen(), accounts = storage.accounts, apiEmail = storage.apiEmail) }
        if (before != Screen.Main && _state.value.screen == Screen.Main) onMainShown()
    }

    private fun newCompose(): ComposeState {
        val accounts = storage.accounts
        val from = storage.lastSender?.takeIf { last -> accounts.any { it.emailAddress == last } } ?: accounts.firstOrNull()?.emailAddress
        return ComposeState(from = from, trackOpens = storage.trackOpens, trackLinks = storage.trackLinks)
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun navigate(route: Route) = _state.update { it.copy(route = route) }

    /** Returns false when there is nowhere to go back to inside the app. */
    fun back(): Boolean {
        val route = _state.value.route
        val parent = when (route) {
            Route.Activity -> return false
            is Route.Account, Route.AddAccount -> Route.Settings
            else -> Route.Activity
        }
        navigate(parent)
        return true
    }

    fun openFromNotification(accountId: String, headerMessageId: String) {
        if (_state.value.screen != Screen.Main) return
        navigate(Route.Detail(accountId, headerMessageId))
        loadActivity()
    }

    private fun errorText(e: Throwable): String = when (e) {
        is HttpException -> when (e.status) {
            401 -> app.getString(R.string.error_unauthorized)
            else -> app.getString(R.string.error_http, e.status)
        }
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun handleError(e: Exception) {
        if (e is HttpException && e.status == 401 && storage.apiToken != null) storage.apiToken = null
        _state.update { it.copy(message = errorText(e)) }
    }

    /** Runs [block] off the main thread, shows its error, and signs out of the API on a 401. */
    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = null) }
            try {
                block()
            } catch (e: Exception) {
                handleError(e)
            } finally {
                _state.update { it.copy(busy = false) }
                refreshIdentity()
            }
        }
    }

    fun loginToApi(email: String, password: String) = run {
        val token = try {
            withContext(Dispatchers.IO) { MailspringApi(app.serverUrl).login(email.trim(), password) }
        } catch (e: HttpException) {
            if (e.status == 401 || e.status == 403) throw IllegalStateException(app.getString(R.string.error_login_failed))
            throw e
        }
        storage.apiToken = token
        storage.apiEmail = email.trim()
        registerPushQuietly()
    }

    fun finishGmailStep() {
        storage.gmailStepDone = true
        refreshIdentity()
    }

    fun finishNotificationStep() {
        storage.notificationStepDone = true
        refreshIdentity()
    }

    private fun saveAccount(account: GmailAccount, secret: String) {
        storage.setGmailSecret(account.emailAddress, secret)
        storage.accounts = storage.accounts.filter { it.emailAddress != account.emailAddress } + account
        if (_state.value.compose.from == null) _state.update { it.copy(compose = it.compose.copy(from = account.emailAddress)) }
        if (_state.value.route == Route.AddAccount) navigate(Route.Settings)
        if (_state.value.screen == Screen.Main) loadActivity()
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
        val existing = storage.accounts.firstOrNull { it.emailAddress == email }
        cachedAccessTokens[email] = tokens.accessToken to (System.currentTimeMillis() + tokens.expiresInSeconds * 1000)
        saveAccount(
            GmailAccount(email, existing?.displayName.orEmpty(), usesOAuth = true, accountId = existing?.accountId ?: MailspringIds.gmailAccountId(email)),
            refreshToken,
        )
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

    fun addAppPasswordAccount(email: String, displayName: String, appPassword: String) = run {
        val trimmed = email.trim()
        val auth = MailAuth.Password(trimmed, appPassword.replace(" ", ""))
        // Fails here, not at the first send, when the app password is wrong.
        withContext(Dispatchers.IO) { MailSession(MailServers(), auth).connectImap().close() }
        val existing = storage.accounts.firstOrNull { it.emailAddress == trimmed }
        saveAccount(
            GmailAccount(trimmed, displayName.trim(), usesOAuth = false, accountId = existing?.accountId ?: MailspringIds.gmailAccountId(trimmed)),
            auth.password,
        )
    }

    private fun onMainShown() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                app.api().me()
                registerPushQuietly()
            } catch (e: Exception) {
                if (e is HttpException && e.status == 401) {
                    storage.apiToken = null
                    withContext(Dispatchers.Main) { refreshIdentity() }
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
        if (_state.value.refreshing) return
        val accounts = storage.accounts
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val records = storage.sentRecords.associateBy { it.headerMessageId }
                val perAccount = withContext(Dispatchers.IO) {
                    accounts.map { account -> async { account to app.api().listMetadata(account.accountId) } }.awaitAll()
                }
                val items = perAccount.flatMap { (account, metadata) ->
                    TrackingActivity.fromMetadata(metadata).map { ActivityItem(account.accountId, account, it, records[it.headerMessageId]) }
                }.sortedByDescending { maxOf(it.message.lastActivity, it.sentAt) }
                _state.update {
                    it.copy(
                        activity = items,
                        activityLoaded = true,
                        metadataCounts = perAccount.associate { (account, metadata) -> account.accountId to metadata.size },
                    )
                }
            } catch (e: Exception) {
                handleError(e)
                refreshIdentity()
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    private fun updateAccount(email: String, transform: (GmailAccount) -> GmailAccount) {
        storage.accounts = storage.accounts.map { if (it.emailAddress == email) transform(it) else it }
        refreshIdentity()
    }

    fun setAccountId(email: String, accountId: String) {
        updateAccount(email) { it.copy(accountId = accountId.trim().ifEmpty { MailspringIds.gmailAccountId(email) }) }
        loadActivity()
    }

    fun setDisplayName(email: String, name: String) = updateAccount(email) { it.copy(displayName = name.trim()) }

    fun removeAccount(email: String) {
        storage.setGmailSecret(email, null)
        storage.accounts = storage.accounts.filter { it.emailAddress != email }
        cachedAccessTokens.remove(email)
        if (storage.lastSender == email) storage.lastSender = null
        _state.update { it.copy(route = Route.Settings, compose = it.compose.copy(from = newCompose().from)) }
        refreshIdentity()
        loadActivity()
    }

    fun setNotifyOpens(value: Boolean) {
        storage.notifyOpens = value
        _state.update { it.copy(notifyOpens = value) }
    }

    fun setNotifyClicks(value: Boolean) {
        storage.notifyClicks = value
        _state.update { it.copy(notifyClicks = value) }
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
        _state.update { it.copy(route = Route.Activity, activity = emptyList(), activityLoaded = false) }
    }

    fun updateCompose(transform: (ComposeState) -> ComposeState) {
        _state.update { it.copy(compose = transform(it.compose)) }
        val compose = _state.value.compose
        storage.trackOpens = compose.trackOpens
        storage.trackLinks = compose.trackLinks
    }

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
        val email = account.emailAddress
        val secret = storage.gmailSecret(email) ?: throw IllegalStateException(app.getString(R.string.error_no_account))
        if (!account.usesOAuth) return MailAuth.Password(email, secret)
        val cached = cachedAccessTokens[email]
        if (cached != null && cached.second > System.currentTimeMillis() + 60_000) return MailAuth.OAuth(email, cached.first)
        val tokens = oauth.refresh(secret)
        cachedAccessTokens[email] = tokens.accessToken to (System.currentTimeMillis() + tokens.expiresInSeconds * 1000)
        return MailAuth.OAuth(email, tokens.accessToken)
    }

    fun send() {
        val compose = _state.value.compose
        val account = storage.accounts.firstOrNull { it.emailAddress == compose.from }
        if (account == null) {
            _state.update { it.copy(message = app.getString(R.string.error_no_account)) }
            return
        }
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
        storage.lastSender = account.emailAddress
        _state.update { it.copy(sending = SendProgress(to + cc + bcc)) }
        viewModelScope.launch {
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
                    SendFlow(app.api(), sender, app.serverUrl).send(message, account.accountId) { recipient ->
                        _state.update { s -> s.copy(sending = s.sending?.let { it.copy(sent = it.sent + recipient) }) }
                    }
                }
                storage.sentRecords = storage.sentRecords + SentRecord(
                    prepared.headerMessageId, compose.subject, to + cc + bcc, System.currentTimeMillis() / 1000,
                )
                _state.update { it.copy(compose = newCompose(), route = Route.Activity, message = app.getString(R.string.sent)) }
                loadActivity()
            } catch (e: Exception) {
                handleError(e)
                refreshIdentity()
            } finally {
                _state.update { it.copy(sending = null) }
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
