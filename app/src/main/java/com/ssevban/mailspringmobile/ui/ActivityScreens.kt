package com.ssevban.mailspringmobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ssevban.mailspringmobile.ActivityItem
import com.ssevban.mailspringmobile.AppViewModel
import com.ssevban.mailspringmobile.GmailAccount
import com.ssevban.mailspringmobile.R
import com.ssevban.mailspringmobile.Route
import com.ssevban.mailspringmobile.UiState

@Composable
fun AccountAvatar(account: GmailAccount, size: Int = 32) {
    val colors = MaterialTheme.colorScheme
    val palette = listOf(
        colors.primaryContainer to colors.onPrimaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer,
    )
    val (bg, fg) = palette[Math.floorMod(account.emailAddress.hashCode(), palette.size)]
    Box(Modifier.size(size.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Text(account.emailAddress.take(1).uppercase(), color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ActivityItem.title(): String =
    record?.subject?.ifBlank { stringResource(R.string.no_subject) } ?: stringResource(R.string.sent_from_desktop)

/** "2 / 3 opened" when the recipients are known, otherwise the open and click counts. */
@Composable
private fun ActivityItem.summary(): String {
    val opens = message.opens.size
    val clicks = message.clicks.size
    if (opens == 0 && clicks == 0) return stringResource(R.string.not_opened)
    val known = record?.recipients
    val first = if (known != null && known.size > 1) {
        stringResource(R.string.recipients_opened, known.count { it in openedBy }, known.size)
    } else {
        pluralStringResource(R.plurals.opens, opens, opens)
    }
    return if (clicks > 0) first + " · " + pluralStringResource(R.plurals.clicks_short, clicks, clicks) else first
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(state: UiState, viewModel: AppViewModel) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val items = state.activity.filter { filter == null || it.accountId == filter }
    val yesterday = stringResource(R.string.yesterday)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_activity)) },
                actions = { IconButton(onClick = { viewModel.navigate(Route.Settings) }) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.new_mail)) },
                icon = { Icon(Icons.Filled.Create, null) },
                onClick = { viewModel.navigate(Route.Compose) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (state.accounts.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.all)) })
                    state.accounts.forEach { account ->
                        FilterChip(filter == account.accountId, { filter = account.accountId }, label = { Text(account.emailAddress.substringBefore('@')) })
                    }
                }
            }
            PullToRefreshBox(state.refreshing, viewModel::loadActivity, Modifier.fillMaxSize()) {
                when {
                    items.isEmpty() && !state.activityLoaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    items.isEmpty() -> EmptyActivity(state.accounts.isEmpty())
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                        items(items, key = { it.accountId + it.message.headerMessageId }) { item ->
                            ActivityRow(item, showAccount = state.accounts.size > 1, yesterday) {
                                viewModel.navigate(Route.Detail(item.accountId, item.message.headerMessageId))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyActivity(noAccounts: Boolean) {
    // Scrollable so pull-to-refresh still works on an empty list.
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                stringResource(if (noAccounts) R.string.no_accounts else R.string.no_activity),
                Modifier.fillMaxWidth().padding(32.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActivityRow(item: ActivityItem, showAccount: Boolean, yesterday: String, onClick: () -> Unit) {
    val muted = item.message.opens.isEmpty() && item.message.clicks.isEmpty()
    val colors = MaterialTheme.colorScheme
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(item.title(), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (muted) colors.onSurfaceVariant else colors.onSurface) },
        supportingContent = {
            Column {
                val recipients = item.recipients
                if (recipients.isNotEmpty()) Text(recipients.joinToString(", "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (showAccount && item.account != null) {
                    Text(item.account.emailAddress, style = MaterialTheme.typography.bodySmall, color = colors.outline)
                }
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(shortTime(maxOf(item.message.lastActivity, item.sentAt), yesterday), style = MaterialTheme.typography.labelSmall)
                Text(
                    item.summary(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (muted) colors.onSurfaceVariant else colors.primary,
                    fontWeight = if (muted) FontWeight.Normal else FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
    )
}

private data class Event(val time: Long, val recipient: String, val url: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(state: UiState, route: Route.Detail, viewModel: AppViewModel) {
    val item = state.activity.firstOrNull { it.accountId == route.accountId && it.message.headerMessageId == route.headerMessageId }
    val yesterday = stringResource(R.string.yesterday)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(item?.title().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { viewModel.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        if (item == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.refreshing || !state.activityLoaded) CircularProgressIndicator() else Text(stringResource(R.string.message_not_found))
            }
            return@Scaffold
        }
        val message = item.message
        val events = (message.opens.map { Event(it.timestamp, it.recipient, null) } + message.clicks.map { Event(it.timestamp, it.recipient, it.url) })
            .sortedByDescending { it.time }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    item.account?.let { Text(stringResource(R.string.from, it.emailAddress), style = MaterialTheme.typography.bodyMedium) }
                    if (item.sentAt > 0) {
                        Text(
                            fullTime(item.sentAt) + if (item.record == null) " · " + stringResource(R.string.from_desktop) else "",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val known = item.record?.recipients
                    if (known != null && known.size > 1) {
                        Stat("${known.count { it in item.openedBy }}/${known.size}", stringResource(R.string.stat_recipients_opened), Modifier.weight(1f))
                    }
                    Stat(message.opens.size.toString(), stringResource(R.string.stat_opens), Modifier.weight(1f))
                    Stat(message.clicks.size.toString(), stringResource(R.string.stat_clicks), Modifier.weight(1f))
                }
            }
            if (item.recipients.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.recipients)) }
                items(item.recipients) { recipient ->
                    val opens = message.opens.filter { it.recipient == recipient }
                    ListItem(
                        headlineContent = { Text(recipient) },
                        supportingContent = {
                            Text(
                                opens.maxOfOrNull { it.timestamp }?.let { stringResource(R.string.last_opened, shortTime(it, yesterday)) }
                                    ?: stringResource(R.string.not_opened_yet),
                            )
                        },
                        trailingContent = {
                            Text(
                                if (opens.isEmpty()) "-" else pluralStringResource(R.plurals.opens, opens.size, opens.size),
                                color = if (opens.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                    )
                }
            }
            item { SectionTitle(stringResource(R.string.events)) }
            if (events.isEmpty()) {
                item { Text(stringResource(R.string.no_events), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(events) { event ->
                val who = event.recipient.ifEmpty { stringResource(R.string.someone) }
                ListItem(
                    leadingContent = { EventIcon(if (event.url == null) AppIcons.Visibility else AppIcons.Link) },
                    headlineContent = { Text(stringResource(if (event.url == null) R.string.event_opened else R.string.event_clicked, who)) },
                    supportingContent = event.url?.let { url -> { Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    trailingContent = { Text(shortTime(event.time, yesterday), style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun EventIcon(icon: ImageVector) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
