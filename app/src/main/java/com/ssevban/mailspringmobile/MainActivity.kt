package com.ssevban.mailspringmobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ssevban.mailspringmobile.ui.AccountScreen
import com.ssevban.mailspringmobile.ui.ActivityScreen
import com.ssevban.mailspringmobile.ui.AddAccountScreen
import com.ssevban.mailspringmobile.ui.AppTheme
import com.ssevban.mailspringmobile.ui.ComposeScreen
import com.ssevban.mailspringmobile.ui.DetailScreen
import com.ssevban.mailspringmobile.ui.SettingsScreen
import com.ssevban.mailspringmobile.ui.SetupGmailScreen
import com.ssevban.mailspringmobile.ui.SetupNotificationsScreen
import com.ssevban.mailspringmobile.ui.SetupServerScreen

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openNotification(intent)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) { App(viewModel) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openNotification(intent)
    }

    private fun openNotification(intent: Intent) {
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID) ?: return
        val messageId = intent.getStringExtra(EXTRA_MESSAGE_ID) ?: return
        viewModel.openFromNotification(accountId, messageId)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForegroundChanged(true)
    }

    override fun onPause() {
        viewModel.onForegroundChanged(false)
        super.onPause()
    }

    companion object {
        const val EXTRA_ACCOUNT_ID = "accountId"
        const val EXTRA_MESSAGE_ID = "messageId"
    }
}

@Composable
private fun App(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.oauthUrl) {
        state.oauthUrl?.let { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(it)) }
    }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(message, withDismissAction = true)
        viewModel.dismissMessage()
    }
    BackHandler(enabled = state.screen == Screen.Main && state.route != Route.Activity) { viewModel.back() }

    Box(Modifier.fillMaxSize()) {
        when (state.screen) {
            Screen.MissingConfig -> Text(stringResource(R.string.missing_config), Modifier.safeDrawingPadding().padding(32.dp))
            Screen.SetupServer -> SetupServerScreen(state, viewModel)
            Screen.SetupGmail -> SetupGmailScreen(state, viewModel)
            Screen.SetupNotifications -> SetupNotificationsScreen(viewModel)
            Screen.Main -> when (val route = state.route) {
                Route.Activity -> ActivityScreen(state, viewModel)
                is Route.Detail -> DetailScreen(state, route, viewModel)
                Route.Compose -> ComposeScreen(state, viewModel)
                Route.Settings -> SettingsScreen(state, viewModel)
                is Route.Account -> AccountScreen(state, route, viewModel)
                Route.AddAccount -> AddAccountScreen(state, viewModel)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}
