package com.droidspaces.app.ui.screen

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DialogListHeight
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.RadioRow
import com.droidspaces.app.ui.component.RowGroup
import com.droidspaces.app.ui.component.rememberSessionNotificationRequest
import com.droidspaces.app.ui.component.scrollbar
import com.droidspaces.app.ui.terminal.TerminalPane
import com.droidspaces.app.ui.terminal.TerminalTheme
import com.droidspaces.app.ui.terminal.hideTerminalKeyboard
import com.droidspaces.app.ui.terminal.rememberSessionBinder
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.ui.util.FullScreenLoading
import com.droidspaces.app.ui.util.LoadingSize
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.ContainerUsersManager
import com.droidspaces.app.util.PreferencesManager
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private data class TerminalTab(
    val id: String,
    val user: String,
    val label: String,
)

@Composable
fun ContainerTerminalScreen(
    containerName: String,
    onNavigateBack: () -> Unit,
) = TerminalTheme { TerminalTabs(containerName, onNavigateBack) }

@Composable
private fun TerminalTabs(containerName: String, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    // Read once at entry like the theme; re-enter to apply
    val confirmTabClose = remember { PreferencesManager.getInstance(context).terminalConfirmClose }

    val hideKeyboard = { (context as? Activity)?.hideTerminalKeyboard() }
    val binder = rememberSessionBinder()

    val requestNotifications = rememberSessionNotificationRequest()
    var notificationsAsked by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    var availableUsers by remember { mutableStateOf(listOf("root")) }
    var pickJob by remember { mutableStateOf<Job?>(null) }
    // Read inside snapshotFlow only, so the IME animation does not recompose the screen
    val ime = WindowInsets.ime
    val density = LocalDensity.current

    val tabs = remember { mutableStateListOf<TerminalTab>() }
    var activeTabId by rememberSaveable { mutableStateOf("") }
    var showUserPicker by remember { mutableStateOf(false) }
    // Tab whose X was tapped while Confirm Before Closing is on
    var tabPendingClose by remember { mutableStateOf<TerminalTab?>(null) }

    // Resolve hostname reactively; picker is shown only after binder+hostname are both ready
    var hostname by remember(containerName) {
        mutableStateOf(
            ContainerOSInfoManager.getCachedOSInfo(containerName, context)?.hostname
                ?: containerName.take(12)
        )
    }
    var hostnameReady by remember { mutableStateOf(hostname != containerName.take(12)) }
    LaunchedEffect(containerName) {
        val resolved = ContainerOSInfoManager.getCachedOSInfo(containerName, context)?.hostname
            ?: ContainerOSInfoManager.fetchAll(context)?.get(containerName)?.hostname
        if (resolved != null) hostname = resolved
        hostnameReady = true
    }

    // Sync UI tabs with background service reality.
    // If sessions are killed externally (e.g. Notification Exit), remove them here.
    LaunchedEffect(TerminalSessionService.globalSessionList.size) {
        val currentGlobalIds = TerminalSessionService.globalSessionList.keys
        val toRemove = tabs.filter { it.id !in currentGlobalIds }
        if (toRemove.isNotEmpty()) {
            val wasActiveRemoved = activeTabId in toRemove.map { it.id }
            tabs.removeAll(toRemove)
            if (tabs.isEmpty()) {
                hideKeyboard()
                onNavigateBack()
            } else if (wasActiveRemoved) {
                activeTabId = tabs.last().id
            }
        }
    }

    fun addTab(user: String) {
        TerminalSessionService.start(context)
        val id = "${containerName}_${UUID.randomUUID().toString().take(8)}"
        val newTab = TerminalTab(id = id, user = user, label = "$user@$hostname")
        val currentIndex = tabs.indexOfFirst { it.id == activeTabId }
        if (currentIndex != -1) {
            tabs.add(currentIndex + 1, newTab)
        } else {
            tabs.add(newTab)
        }
        activeTabId = id
    }

    // A dialog is its own window. Opened over the terminal's keyboard it sizes itself above
    // the IME, takes focus, the IME drops, and it jumps on screen. Put the keyboard away
    // first and open the dialog once the inset has settled at zero.
    suspend fun awaitKeyboardHidden() {
        if (ime.getBottom(density) == 0) return
        hideKeyboard()
        withTimeoutOrNull(1000) { snapshotFlow { ime.getBottom(density) }.first { it == 0 } }
    }

    // Users change from inside the container (adduser in another tab), so ask every time
    // instead of trusting the cache. A picker with root as its only row is skipped.
    // The fetch belongs to the screen, not the effect, so an effect restart neither cancels
    // it nor starts a second one.
    fun pickUserOrOpenRoot() {
        if (pickJob?.isActive == true) return
        pickJob = scope.launch {
            val users = ContainerUsersManager.getUsers(containerName)
                ?: ContainerUsersManager.saved(containerName, context)?.users.orEmpty()
            availableUsers = listOf("root") + users
            if (users.isEmpty()) {
                addTab("root")
                return@launch
            }
            awaitKeyboardHidden()
            showUserPicker = true
        }
    }

    LaunchedEffect(binder, hostnameReady) {
        binder ?: return@LaunchedEffect
        if (!hostnameReady) return@LaunchedEffect
        if (tabs.isNotEmpty()) return@LaunchedEffect
        val existing = TerminalSessionService.globalSessionList
            .filter { (_, info) -> info.containerName == containerName }
        if (existing.isNotEmpty()) {
            existing.forEach { (id, info) ->
                tabs.add(TerminalTab(id = id, user = info.user, label = "${info.user}@$hostname"))
            }
            if (activeTabId !in existing) activeTabId = existing.keys.last()
        } else if (notificationsAsked) {
            pickUserOrOpenRoot()
        } else {
            // Before the first session starts, not after: see rememberSessionNotificationRequest
            notificationsAsked = true
            requestNotifications { pickUserOrOpenRoot() }
        }
    }

    fun closeTab(tab: TerminalTab) {
        // terminateSession handles the immediate UI state update (globalSessionList.remove)
        // and internal cleanup delays (EOF propagation).
        binder?.terminateSession(tab.id)

        if (tabs.size == 1) hideKeyboard()
        val idx = tabs.indexOf(tab)
        tabs.remove(tab)
        if (tabs.isEmpty()) onNavigateBack()
        else activeTabId = tabs.getOrElse(idx.coerceAtMost(tabs.lastIndex)) { tabs.last() }.id
    }

    fun confirmCloseTab(tab: TerminalTab) {
        scope.launch {
            awaitKeyboardHidden()
            // The shell can exit, and take its tab along, while the keyboard is on its way down
            if (tab in tabs) tabPendingClose = tab
        }
    }

    val exitScreen = {
        hideKeyboard()
        onNavigateBack()
    }

    // Physical back leaves sessions alive in the service.
    BackHandler { exitScreen() }

    tabPendingClose?.let { tab ->
        DsDialog(
            onDismiss = { tabPendingClose = null },
            footer = {
                DialogFooterRow(
                    dismissLabel = context.getString(R.string.cancel),
                    confirmLabel = context.getString(R.string.ok),
                    onDismiss = { tabPendingClose = null },
                    onConfirm = {
                        closeTab(tab)
                        tabPendingClose = null
                    },
                )
            }
        ) {
            Text(
                text = context.getString(R.string.terminal_close_tab_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = context.getString(R.string.terminal_close_tab_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showUserPicker) {
        UserPickerDialog(
            users = availableUsers,
            // A user deleted since it was last opened falls back to root
            initialUser = PreferencesManager.getInstance(context).getLastTerminalUser(containerName)
                ?.takeIf { it in availableUsers } ?: "root",
            onConfirm = { user ->
                showUserPicker = false
                PreferencesManager.getInstance(context).setLastTerminalUser(containerName, user)
                addTab(user)
            },
            onDismiss = {
                showUserPicker = false
                if (tabs.isEmpty()) exitScreen()
            }
        )
    }

    Scaffold(
        topBar = {
            Column {
                DsTopBar(
                    title = containerName,
                    onBack = { exitScreen() },
                    low = true,
                    titleStyle = MaterialTheme.typography.titleMedium,
                    actions = {
                        IconButton(onClick = { pickUserOrOpenRoot() }) {
                            Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.terminal_new_tab))
                        }
                    }
                )

                if (tabs.isNotEmpty()) {
                    SecondaryScrollableTabRow(
                        selectedTabIndex = tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.primary,
                        edgePadding = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tabs.forEach { tab ->
                            Tab(
                                selected = tab.id == activeTabId,
                                onClick = { activeTabId = tab.id },
                                modifier = Modifier.height(40.dp),
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 120.dp)
                                    )
                                    IconButton(
                                        // Only the X asks for confirmation; a shell that already
                                        // exited closes through onClosed unasked
                                        onClick = { if (confirmTabClose) confirmCloseTab(tab) else closeTab(tab) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.terminal_close_tab, tab.label),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(Modifier.fillMaxSize().padding(top = paddingValues.calculateTopPadding())) {
            if (binder == null || tabs.isEmpty()) {
                FullScreenLoading(size = LoadingSize.Small)
            } else {
                tabs.forEach { tab ->
                    key(tab.id) {
                        AnimatedVisibility(
                            visible = tab.id == activeTabId,
                            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                        ) {
                            val sessions = TerminalSessionService.globalSessionList
                            TerminalPane(
                                session = { client ->
                                    binder.getSession(tab.id) ?: binder.createSession(
                                        containerName = containerName,
                                        client = client,
                                        containerUser = tab.user,
                                        sessionId = tab.id,
                                    )
                                },
                                fontSizePx = sessions[tab.id]?.fontSizePx
                                    ?: PreferencesManager.getInstance(context).terminalFontSizePx,
                                onFontSizeChanged = { size ->
                                    sessions[tab.id]?.let { sessions[tab.id] = it.copy(fontSizePx = size) }
                                },
                                onClosed = { closeTab(tab) },
                                modifier = Modifier.fillMaxSize(),
                                active = tab.id == activeTabId
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserPickerDialog(
    users: List<String>,
    initialUser: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(initialUser) }

    DsDialog(
        onDismiss = onDismiss,
        footer = {
            DialogFooterRow(
                dismissLabel = stringResource(R.string.cancel),
                confirmLabel = stringResource(R.string.open),
                onDismiss = onDismiss,
                onConfirm = { onConfirm(selected) }
            )
        }
    ) {
        Text(stringResource(R.string.open_terminal), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.select_user_to_enter),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val scroll = rememberScrollState()
        Box(
            Modifier
                .clip(MaterialTheme.shapes.largeIncreased)
                .heightIn(max = DialogListHeight)
                .scrollbar(scroll, beside = (-8).dp)
                .verticalScroll(scroll)
        ) {
            RowGroup(Modifier.selectableGroup()) {
                users.forEach { user ->
                    RadioRow(
                        title = user,
                        description = null,
                        selected = user == selected,
                        fontFamily = JetBrainsMono,
                        onClick = { selected = user }
                    )
                }
            }
        }
    }
}
