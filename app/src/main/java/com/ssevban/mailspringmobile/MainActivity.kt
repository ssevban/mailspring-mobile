package com.ssevban.mailspringmobile

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ssevban.mailspringmobile.core.TrackedMessage
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                App(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForegroundChanged(true)
    }

    override fun onPause() {
        viewModel.onForegroundChanged(false)
        super.onPause()
    }
}

@Composable
private fun App(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(state.screen) {
        if (state.screen == Screen.Main && Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(state.oauthUrl) {
        state.oauthUrl?.let { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(it)) }
    }

    state.message?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            confirmButton = { TextButton(onClick = viewModel::dismissMessage) { Text(stringResource(R.string.ok)) } },
            text = { Text(message) },
        )
    }

    when (state.screen) {
        Screen.MissingConfig -> CenteredText(stringResource(R.string.missing_config))
        Screen.ApiLogin -> ApiLoginScreen(state, viewModel)
        Screen.GmailSetup -> GmailSetupScreen(state, viewModel)
        Screen.Main -> MainScreen(state, viewModel)
    }
}

@Composable
private fun CenteredText(text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) { Text(text) }
}

@Composable
private fun FormColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        content()
    }
}

@Composable
private fun ApiLoginScreen(state: UiState, viewModel: AppViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    FormColumn {
        Text(stringResource(R.string.api_login_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.api_login_hint, BuildConfig.MAILSPRING_SERVER_URL), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.email)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.password)) },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Button(onClick = { viewModel.loginToApi(email, password) }, enabled = !state.busy && email.isNotBlank() && password.isNotEmpty()) {
            Text(stringResource(R.string.sign_in))
        }
        if (state.busy) CircularProgressIndicator()
    }
}

@Composable
private fun GmailSetupScreen(state: UiState, viewModel: AppViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var appPassword by rememberSaveable { mutableStateOf("") }
    FormColumn {
        Text(stringResource(R.string.gmail_title), style = MaterialTheme.typography.headlineSmall)
        if (viewModel.googleSignInAvailable) {
            Button(onClick = viewModel::startGoogleSignIn, enabled = !state.busy) { Text(stringResource(R.string.google_sign_in)) }
            if (state.oauthUrl != null) {
                Text(stringResource(R.string.oauth_waiting))
                TextButton(onClick = viewModel::cancelGoogleSignIn) { Text(stringResource(R.string.cancel)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        Text(stringResource(R.string.app_password_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.app_password_hint), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.gmail_address)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.display_name)) }, singleLine = true)
        OutlinedTextField(appPassword, { appPassword = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.app_password)) },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedButton(
            onClick = { viewModel.useAppPassword(email, name, appPassword) },
            enabled = !state.busy && email.isNotBlank() && appPassword.isNotBlank(),
        ) { Text(stringResource(R.string.connect)) }
        if (state.busy && state.oauthUrl == null) CircularProgressIndicator()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(state: UiState, viewModel: AppViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    if (showSettings) {
        SettingsScreen(state, viewModel, onBack = { showSettings = false })
        return
    }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        if (tab == 0) {
                            IconButton(onClick = viewModel::loadActivity, enabled = !state.busy) {
                                Icon(Icons.Filled.Refresh, stringResource(R.string.refresh))
                            }
                        }
                        IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                    },
                )
                TabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.tab_activity)) })
                    Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.tab_compose)) })
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            when (tab) {
                0 -> ActivityList(state)
                else -> ComposeScreen(state, viewModel)
            }
        }
    }
}

private fun formatTime(unixSeconds: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(unixSeconds * 1000))

@Composable
private fun ActivityList(state: UiState) {
    if (state.activity.isEmpty()) {
        CenteredText(stringResource(if (state.busy) R.string.loading else R.string.no_activity))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.activity, key = { it.headerMessageId }) { message ->
            ActivityCard(message, state.sentRecords[message.headerMessageId])
        }
    }
}

@Composable
private fun ActivityCard(message: TrackedMessage, record: SentRecord?) {
    var expanded by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                record?.subject?.ifBlank { stringResource(R.string.no_subject) } ?: stringResource(R.string.sent_from_desktop),
                style = MaterialTheme.typography.titleSmall,
            )
            record?.let { Text(it.recipients.joinToString(", "), style = MaterialTheme.typography.bodySmall) }
            Text(
                pluralStringResource(R.plurals.opens, message.opens.size, message.opens.size) + " · " +
                    pluralStringResource(R.plurals.clicks, message.clicks.size, message.clicks.size),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (message.lastActivity > 0) {
                Text(stringResource(R.string.last_activity, formatTime(message.lastActivity)), style = MaterialTheme.typography.bodySmall)
            }
            if (expanded) {
                HorizontalDivider()
                message.opens.forEach { Text(stringResource(R.string.event_open, it.recipient.ifEmpty { "?" }, formatTime(it.timestamp)), style = MaterialTheme.typography.bodySmall) }
                message.clicks.forEach { Text(stringResource(R.string.event_click, it.recipient.ifEmpty { "?" }, it.url.orEmpty(), formatTime(it.timestamp)), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun ComposeScreen(state: UiState, viewModel: AppViewModel) {
    val compose = state.compose
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { viewModel.addAttachments(it) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.addAttachments(it) }
    var showCc by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.from, state.account?.emailAddress.orEmpty()), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(compose.to, { v -> viewModel.updateCompose { it.copy(to = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.to)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        if (showCc || compose.cc.isNotEmpty() || compose.bcc.isNotEmpty()) {
            OutlinedTextField(compose.cc, { v -> viewModel.updateCompose { it.copy(cc = v) } }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.cc)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(compose.bcc, { v -> viewModel.updateCompose { it.copy(bcc = v) } }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.bcc)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        } else {
            TextButton(onClick = { showCc = true }) { Text(stringResource(R.string.add_cc_bcc)) }
        }
        OutlinedTextField(compose.subject, { v -> viewModel.updateCompose { it.copy(subject = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.subject)) }, singleLine = true)
        OutlinedTextField(compose.body, { v -> viewModel.updateCompose { it.copy(body = v) } }, Modifier.fillMaxWidth().height(220.dp),
            label = { Text(stringResource(R.string.body)) })

        compose.attachments.forEach { file ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${file.name} (${file.size / 1024} KB)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { viewModel.removeAttachment(file) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(18.dp)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) {
                Text(stringResource(R.string.add_photo))
            }
            OutlinedButton(onClick = { pickFiles.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.add_file)) }
        }

        SwitchRow(stringResource(R.string.track_opens), compose.trackOpens) { v -> viewModel.updateCompose { it.copy(trackOpens = v) } }
        SwitchRow(stringResource(R.string.track_links), compose.trackLinks) { v -> viewModel.updateCompose { it.copy(trackLinks = v) } }

        Button(onClick = viewModel::send, enabled = !compose.sending, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (compose.sending) R.string.sending else R.string.send))
        }
        if (compose.sending) Text(stringResource(R.string.sending_hint), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(state: UiState, viewModel: AppViewModel, onBack: () -> Unit) {
    val account = state.account
    var accountId by rememberSaveable(account?.accountId) { mutableStateOf(account?.accountId.orEmpty()) }
    var name by rememberSaveable(account?.displayName) { mutableStateOf(account?.displayName.orEmpty()) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.server, BuildConfig.MAILSPRING_SERVER_URL))
            Text(stringResource(R.string.signed_in_as, state.apiEmail.orEmpty()))
            Text(stringResource(R.string.gmail_account, account?.emailAddress.orEmpty()))
            if (!BuildConfig.PUSH_CONFIGURED) Text(stringResource(R.string.push_not_configured), color = MaterialTheme.colorScheme.error)

            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.display_name)) }, singleLine = true)
            OutlinedButton(onClick = { viewModel.setDisplayName(name) }) { Text(stringResource(R.string.save)) }

            HorizontalDivider()
            Text(stringResource(R.string.account_id_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.account_id_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(accountId, { accountId = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_id)) }, singleLine = true)
            state.accountMetadataCount?.let { count ->
                if (count == 0) {
                    Text(stringResource(R.string.account_id_no_metadata), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(pluralStringResource(R.plurals.account_id_metadata, count, count), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(onClick = { viewModel.setAccountId(accountId) }) { Text(stringResource(R.string.save)) }

            HorizontalDivider()
            OutlinedButton(onClick = viewModel::signOutGmail) { Text(stringResource(R.string.sign_out_gmail)) }
            OutlinedButton(onClick = viewModel::signOutApi) { Text(stringResource(R.string.sign_out_api)) }
            Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
