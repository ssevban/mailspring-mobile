package com.ssevban.mailspringmobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ssevban.mailspringmobile.AppViewModel
import com.ssevban.mailspringmobile.R
import com.ssevban.mailspringmobile.Route
import com.ssevban.mailspringmobile.SendProgress
import com.ssevban.mailspringmobile.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposeScreen(state: UiState, viewModel: AppViewModel) {
    val compose = state.compose
    val sending = state.sending
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { viewModel.addAttachments(it) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.addAttachments(it) }
    var attachMenu by remember { mutableStateOf(false) }
    var senderSheet by remember { mutableStateOf(false) }
    var showCc by rememberSaveable { mutableStateOf(compose.cc.isNotEmpty() || compose.bcc.isNotEmpty()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.new_mail)) },
                navigationIcon = { IconButton(onClick = { viewModel.back() }) { Icon(Icons.Filled.Close, stringResource(R.string.close)) } },
                actions = {
                    if (state.accounts.isNotEmpty() && sending == null) {
                        Box {
                            IconButton(onClick = { attachMenu = true }) { Icon(AppIcons.AttachFile, stringResource(R.string.attach)) }
                            DropdownMenu(attachMenu, { attachMenu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.add_photo)) }, onClick = {
                                    attachMenu = false
                                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.add_file)) }, onClick = {
                                    attachMenu = false
                                    pickFiles.launch(arrayOf("*/*"))
                                })
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (state.accounts.isNotEmpty()) {
                Column(Modifier.imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (sending != null) {
                        SendingProgress(sending)
                    } else {
                        Button(onClick = viewModel::send, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.send), Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (state.accounts.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.compose_needs_gmail), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { viewModel.navigate(Route.AddAccount) }) { Text(stringResource(R.string.connect_gmail)) }
            }
            return@Scaffold
        }
        val editable = sending == null
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            LineRow(stringResource(R.string.from_label), Modifier.clickable(enabled = editable) { senderSheet = true }) {
                Text(compose.from.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LineField(stringResource(R.string.to), compose.to, editable, KeyboardType.Email, trailing = {
                if (!showCc) TextButton(onClick = { showCc = true }) { Text(stringResource(R.string.cc_bcc)) }
            }) { v -> viewModel.updateCompose { it.copy(to = v) } }
            if (showCc) {
                LineField(stringResource(R.string.cc), compose.cc, editable, KeyboardType.Email) { v -> viewModel.updateCompose { it.copy(cc = v) } }
                LineField(stringResource(R.string.bcc), compose.bcc, editable, KeyboardType.Email) { v -> viewModel.updateCompose { it.copy(bcc = v) } }
            }
            LineField(stringResource(R.string.subject), compose.subject, editable, KeyboardType.Text) { v -> viewModel.updateCompose { it.copy(subject = v) } }
            TextField(
                compose.body, { v -> viewModel.updateCompose { it.copy(body = v) } },
                Modifier.fillMaxWidth().heightIn(min = 160.dp),
                enabled = editable,
                placeholder = { Text(stringResource(R.string.body)) },
                colors = plainFieldColors(),
            )
            if (compose.attachments.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    compose.attachments.forEach { file ->
                        InputChip(
                            selected = false,
                            onClick = { if (editable) viewModel.removeAttachment(file) },
                            label = { Text("${file.name} · ${file.size / 1024} KB") },
                            leadingIcon = { Icon(AppIcons.AttachFile, null, Modifier.size(16.dp)) },
                            trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            SwitchRow(stringResource(R.string.track_opens), compose.trackOpens, editable) { v -> viewModel.updateCompose { it.copy(trackOpens = v) } }
            SwitchRow(stringResource(R.string.track_links), compose.trackLinks, editable) { v -> viewModel.updateCompose { it.copy(trackLinks = v) } }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (senderSheet) {
        ModalBottomSheet(onDismissRequest = { senderSheet = false }) {
            Text(stringResource(R.string.from_label), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            state.accounts.forEach { account ->
                ListItem(
                    modifier = Modifier.clickable {
                        viewModel.updateCompose { it.copy(from = account.emailAddress) }
                        senderSheet = false
                    },
                    leadingContent = { AccountAvatar(account, 40) },
                    headlineContent = { Text(account.emailAddress) },
                    supportingContent = account.displayName.takeIf { it.isNotEmpty() }?.let { name -> { Text(name) } },
                    trailingContent = { RadioButton(selected = compose.from == account.emailAddress, onClick = null) },
                )
            }
            ListItem(
                modifier = Modifier.clickable {
                    senderSheet = false
                    viewModel.navigate(Route.AddAccount)
                },
                leadingContent = { Icon(Icons.Filled.Add, null, Modifier.width(40.dp), tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(R.string.add_account), color = MaterialTheme.colorScheme.primary) },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun plainFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
)

@Composable
private fun LineRow(label: String, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column {
        Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.width(72.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun LineField(
    label: String,
    value: String,
    enabled: Boolean,
    keyboardType: KeyboardType,
    trailing: @Composable () -> Unit = {},
    onChange: (String) -> Unit,
) {
    LineRow(label) {
        TextField(
            value, onChange, Modifier.weight(1f),
            enabled = enabled,
            singleLine = keyboardType != KeyboardType.Email,
            colors = plainFieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
        )
        trailing()
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange, enabled = enabled)
    }
}

@Composable
private fun SendingProgress(progress: SendProgress) {
    val total = progress.recipients.size.coerceAtLeast(1)
    LinearProgressIndicator(progress = { progress.sent.size / total.toFloat() }, Modifier.fillMaxWidth())
    Text(
        stringResource(R.string.sending_progress, progress.sent.size, progress.recipients.size),
        Modifier.padding(top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall,
    )
    progress.recipients.forEach { recipient ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (recipient in progress.sent) {
                Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            } else {
                Spacer(Modifier.size(16.dp))
            }
            Text(recipient, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Text(stringResource(R.string.sending_hint), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

