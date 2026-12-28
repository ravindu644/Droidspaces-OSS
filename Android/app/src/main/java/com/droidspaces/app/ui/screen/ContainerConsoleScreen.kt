package com.droidspaces.app.ui.screen

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.droidspaces.app.R
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.rememberSessionNotificationRequest
import com.droidspaces.app.ui.terminal.TerminalPane
import com.droidspaces.app.ui.terminal.TerminalTheme
import com.droidspaces.app.ui.terminal.hideTerminalKeyboard
import com.droidspaces.app.ui.terminal.rememberSessionBinder
import com.droidspaces.app.ui.terminal.terminalFontSizeFor
import com.droidspaces.app.ui.util.FullScreenLoading
import com.droidspaces.app.ui.util.LoadingSize
import java.util.UUID

/**
 * The container's own console, where its init prints the boot and its login prompt is. Leaving the
 * page detaches, and the container keeps running. When the container stops, the page stays with
 * what the backend said about it, until Enter, Detach or back.
 */
@Composable
fun ContainerConsoleScreen(containerName: String, onNavigateBack: () -> Unit) = TerminalTheme {
    val context = LocalContext.current
    val binder = rememberSessionBinder()
    // New for every visit: the session of the last one stays registered for a moment after it ends
    val sessionId = rememberSaveable { "console_${UUID.randomUUID()}" }
    // Null until a pinch: then the size is the user's, on this visit alone
    var pinchedSize by rememberSaveable { mutableStateOf<Int?>(null) }

    val requestNotifications = rememberSessionNotificationRequest()
    var allowed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!allowed) requestNotifications { granted -> if (granted) allowed = true else onNavigateBack() }
    }

    DisposableEffect(binder) {
        // A light or dark switch builds the page anew, and what the console printed stays on it
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) binder?.terminateSession(sessionId) }
    }

    val leave = {
        (context as? Activity)?.hideTerminalKeyboard()
        onNavigateBack()
    }
    BackHandler(onBack = leave)

    Scaffold(
        topBar = {
            Column {
                DsTopBar(
                    title = containerName,
                    onBack = leave,
                    low = true,
                    titleStyle = MaterialTheme.typography.titleMedium,
                    actions = { TextButton(onClick = leave) { Text(stringResource(R.string.detach)) } }
                )
                HorizontalDivider()
            }
        }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            // Boot messages are laid out for 80 columns, and wrapped ones are hard to read
            val density = LocalDensity.current
            val fittingSize = remember(maxWidth, density) { density.terminalFontSizeFor(columns = 80, maxWidth, context) }
            if (binder == null || !allowed) {
                FullScreenLoading(size = LoadingSize.Small)
            } else {
                TerminalPane(
                    session = { client ->
                        binder.getSession(sessionId) ?: run {
                            TerminalSessionService.start(context)
                            binder.createConsole(containerName, client, sessionId)
                        }
                    },
                    fontSizePx = pinchedSize ?: fittingSize,
                    onFontSizeChanged = { pinchedSize = it },
                    onClosed = leave,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
