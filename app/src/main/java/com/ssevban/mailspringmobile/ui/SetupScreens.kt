package com.ssevban.mailspringmobile.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ssevban.mailspringmobile.AppViewModel
import com.ssevban.mailspringmobile.BuildConfig
import com.ssevban.mailspringmobile.GmailAccount
import com.ssevban.mailspringmobile.R
import com.ssevban.mailspringmobile.UiState

@Composable
private fun SetupStep(
    step: Int,
    title: String,
    text: String,
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        LinearProgressIndicator(progress = { step / 3f }, Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.setup_step, step, 3), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
            content()
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = bottom)
    }
}

@Composable
fun BusyButton(text: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(text)
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, imeAction: ImeAction = ImeAction.Done) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) AppIcons.VisibilityOff else AppIcons.Visibility, stringResource(if (visible) R.string.hide_password else R.string.show_password))
            }
        },
    )
}

@Composable
fun SetupServerScreen(state: UiState, viewModel: AppViewModel) {
    var email by rememberSaveable { mutableStateOf(state.apiEmail.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    SetupStep(
        step = 1,
        title = stringResource(R.string.setup_server_title),
        text = stringResource(R.string.setup_server_text, BuildConfig.MAILSPRING_SERVER_URL.removePrefix("https://")),
        bottom = {
            BusyButton(stringResource(R.string.sign_in), state.busy, email.isNotBlank() && password.isNotEmpty()) { viewModel.loginToApi(email, password) }
        },
    ) {
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.email)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Spacer(Modifier.height(12.dp))
        PasswordField(password, { password = it }, stringResource(R.string.password))
    }
}

@Composable
fun SetupGmailScreen(state: UiState, viewModel: AppViewModel) {
    SetupStep(
        step = 2,
        title = stringResource(R.string.setup_gmail_title),
        text = stringResource(R.string.setup_gmail_text),
        bottom = {
            Button(onClick = viewModel::finishGmailStep, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(stringResource(if (state.accounts.isEmpty()) R.string.skip_for_now else R.string.continue_))
            }
        },
    ) {
        GmailAccountsEditor(state, viewModel)
    }
}

@Composable
fun SetupNotificationsScreen(viewModel: AppViewModel) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.finishNotificationStep() }
    SetupStep(
        step = 3,
        title = stringResource(R.string.setup_notifications_title),
        text = stringResource(R.string.setup_notifications_text),
        bottom = {
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.finishNotificationStep()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(stringResource(R.string.allow_notifications)) }
            TextButton(onClick = viewModel::finishNotificationStep, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.later)) }
        },
    ) {}
}

/** The connected accounts plus both ways to add one; used in setup and in settings. */
@Composable
fun GmailAccountsEditor(state: UiState, viewModel: AppViewModel) {
    var appPasswordForm by rememberSaveable { mutableStateOf(!viewModel.googleSignInAvailable) }
    if (state.accounts.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))) {
            state.accounts.forEachIndexed { i, account ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountAvatar(account)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(account.emailAddress, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(account.methodLabel()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (viewModel.googleSignInAvailable) {
        if (state.oauthUrl != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.oauth_waiting), Modifier.weight(1f).padding(start = 12.dp))
                TextButton(onClick = viewModel::cancelGoogleSignIn) { Text(stringResource(R.string.cancel)) }
            }
        } else {
            OutlinedButton(onClick = viewModel::startGoogleSignIn, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Text(stringResource(R.string.add_with_google), Modifier.padding(start = 8.dp))
            }
        }
    }
    if (!appPasswordForm) {
        TextButton(onClick = { appPasswordForm = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_with_app_password)) }
    } else {
        AppPasswordForm(state, viewModel)
    }
}

@Composable
private fun AppPasswordForm(state: UiState, viewModel: AppViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var appPassword by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.app_password_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.app_password_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.gmail_address)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.display_name)) }, singleLine = true)
        PasswordField(appPassword, { appPassword = it }, stringResource(R.string.app_password))
        OutlinedButton(
            onClick = { viewModel.addAppPasswordAccount(email, name, appPassword) },
            enabled = !state.busy && email.isNotBlank() && appPassword.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            if (state.busy && state.oauthUrl == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.connect))
        }
    }
}

fun GmailAccount.methodLabel(): Int = if (usesOAuth) R.string.method_google else R.string.method_app_password
