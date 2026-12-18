package com.ssevban.mailspringmobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ssevban.mailspringmobile.AppViewModel
import com.ssevban.mailspringmobile.BuildConfig
import com.ssevban.mailspringmobile.R
import com.ssevban.mailspringmobile.Route
import com.ssevban.mailspringmobile.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubScreen(title: String, viewModel: AppViewModel, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = { viewModel.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
private fun ConfirmDialog(text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SettingsScreen(state: UiState, viewModel: AppViewModel) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    SubScreen(stringResource(R.string.settings), viewModel) {
        SectionTitle(stringResource(R.string.server))
        ListItem(
            headlineContent = { Text(state.apiEmail.orEmpty()) },
            supportingContent = { Text(BuildConfig.MAILSPRING_SERVER_URL.removePrefix("https://")) },
            trailingContent = { TextButton(onClick = { confirmSignOut = true }) { Text(stringResource(R.string.sign_out)) } },
        )

        SectionTitle(stringResource(R.string.gmail_accounts))
        state.accounts.forEach { account ->
            ListItem(
                modifier = Modifier.clickable { viewModel.navigate(Route.Account(account.emailAddress)) },
                leadingContent = { AccountAvatar(account, 40) },
                headlineContent = { Text(account.emailAddress) },
                supportingContent = { Text(stringResource(account.methodLabel()) + " · " + account.accountId) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
        }
        ListItem(
            modifier = Modifier.clickable { viewModel.navigate(Route.AddAccount) },
            leadingContent = { Icon(Icons.Filled.Add, null, Modifier.width(40.dp), tint = MaterialTheme.colorScheme.primary) },
            headlineContent = { Text(stringResource(R.string.add_account), color = MaterialTheme.colorScheme.primary) },
        )

        SectionTitle(stringResource(R.string.notifications))
        if (!BuildConfig.PUSH_CONFIGURED) {
            Text(stringResource(R.string.push_not_configured), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        }
        ListItem(
            headlineContent = { Text(stringResource(R.string.notify_opens)) },
            supportingContent = { Text(stringResource(R.string.notify_opens_hint)) },
            trailingContent = { Switch(state.notifyOpens, viewModel::setNotifyOpens) },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.notify_clicks)) },
            trailingContent = { Switch(state.notifyClicks, viewModel::setNotifyClicks) },
        )
        Text("v${BuildConfig.VERSION_NAME}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (confirmSignOut) {
        ConfirmDialog(stringResource(R.string.sign_out_confirm), stringResource(R.string.sign_out), viewModel::signOutApi) { confirmSignOut = false }
    }
}

@Composable
fun AccountScreen(state: UiState, route: Route.Account, viewModel: AppViewModel) {
    val account = state.accounts.firstOrNull { it.emailAddress == route.email }
    if (account == null) {
        LaunchedEffect(Unit) { viewModel.back() }
        return
    }
    var name by rememberSaveable(account.displayName) { mutableStateOf(account.displayName) }
    var accountId by rememberSaveable(account.accountId) { mutableStateOf(account.accountId) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    SubScreen(account.emailAddress, viewModel) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(account.methodLabel()), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.display_name)) }, singleLine = true)
            OutlinedButton(onClick = { viewModel.setDisplayName(account.emailAddress, name) }, enabled = name != account.displayName) { Text(stringResource(R.string.save)) }

            Text(stringResource(R.string.account_id_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.account_id_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(accountId, { accountId = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_id)) }, singleLine = true)
            state.metadataCounts[account.accountId]?.let { count ->
                if (count == 0) {
                    Text(stringResource(R.string.account_id_no_metadata), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(pluralStringResource(R.plurals.account_id_metadata, count, count), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(onClick = { viewModel.setAccountId(account.emailAddress, accountId) }, enabled = accountId != account.accountId) {
                Text(stringResource(R.string.save))
            }

            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.remove_account), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmRemove) {
        ConfirmDialog(stringResource(R.string.remove_account_confirm, account.emailAddress), stringResource(R.string.remove_account), {
            viewModel.removeAccount(account.emailAddress)
        }) { confirmRemove = false }
    }
}

@Composable
fun AddAccountScreen(state: UiState, viewModel: AppViewModel) {
    SubScreen(stringResource(R.string.add_account), viewModel) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.setup_gmail_text), Modifier.padding(bottom = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            GmailAccountsEditor(state.copy(accounts = emptyList()), viewModel)
        }
    }
}
