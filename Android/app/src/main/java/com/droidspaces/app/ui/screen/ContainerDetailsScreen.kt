package com.droidspaces.app.ui.screen

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cable
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.droidspaces.app.R
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.ui.component.AddressLines
import com.droidspaces.app.ui.component.DistroIcon
import com.droidspaces.app.ui.component.DistroIconState
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.FactLine
import com.droidspaces.app.ui.component.FactRow
import com.droidspaces.app.ui.component.GroupBlock
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.LoginUserRow
import com.droidspaces.app.ui.component.NavRow
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.UsageMeter
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.util.AnimatedListEntry
import com.droidspaces.app.ui.util.rememberAnimatedEntries
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.util.AnlandUtils
import com.droidspaces.app.util.ContainerDiskUsageManager
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.ContainerOpenRCManager
import com.droidspaces.app.util.ContainerProcdManager
import com.droidspaces.app.util.ContainerRunitManager
import com.droidspaces.app.util.ContainerSystemdManager
import com.droidspaces.app.util.ContainerUsersManager
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.ResourceLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One running container: the ways into it, what it uses and what it is. Every value starts from
 * the last one of this run, dimmed when that is from an earlier visit, and changes when a new
 * answer differs. What nobody has read since the container started waits, see LiveText, and
 * "Unknown" is for what the backend could not say.
 */
@Composable
fun ContainerDetailsScreen(
    container: ContainerInfo,
    onNavigateBack: () -> Unit,
    onNavigateToServices: (InitSystem) -> Unit,
    onNavigateToConsole: () -> Unit,
    onNavigateToTerminal: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // The distribution outlasts a run, so it is there before the first reading of this one
    val known = remember { ContainerOSInfoManager.getCachedOSInfo(container.name, context) }
    var asked by remember { mutableStateOf(false) }

    // The sparse image's footprint on the phone's storage
    var diskUsage by remember { mutableStateOf(ContainerDiskUsageManager.getCached(container.rootfsPath)) }
    var diskAsked by remember { mutableStateOf(false) }

    var inside by remember { mutableStateOf(ContainerUsersManager.saved(container.name, context)) }
    var insideAsked by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val initPid by remember(container) { derivedStateOf { ContainerOSInfoManager.live[container.name]?.pid ?: container.pid } }
    // Per run, and again for somebody who comes back to the page
    LaunchedEffect(container.name, initPid) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Not where nothing could be told: the row that waits would come and go again
            if (inside != null) insideAsked = false
            while (true) {
                val answer = ContainerUsersManager.probe(container.name)
                if (answer != null) {
                    inside = answer
                    ContainerUsersManager.save(container.name, answer, context)
                    // The last count stands until the new one is in
                    if (initSystemOf(answer.initSystem)?.readServices(context, container.name) != true)
                        ContainerUsersManager.forgetServices(container.name)
                } else if (ContainerUsersManager.services[container.name]?.isOld == true) {
                    // Nothing is on its way to replace it
                    ContainerUsersManager.forgetServices(container.name)
                }
                // In its first minute a container is still starting them, and systemd answers with none
                // at all before it is up. Not read yet can be that minute too
                val settling = ContainerOSInfoManager.live[container.name]?.isSettling ?: !ContainerOSInfoManager.noAnswer
                if (!settling) break
                delay(5000)
            }
            insideAsked = true
        }
    }

    // Polls only while the app is in front
    LaunchedEffect(container.name) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            asked = false
            launch { ContainerOSInfoManager.endRunsThatAreOver() }
            while (true) {
                // Missing from `show` means the container died. No answer from `show` says
                // nothing, so the page keeps its last reading
                val live = ContainerOSInfoManager.fetchAll(context)
                val fresh = live?.get(container.name)
                if (live != null && fresh == null) {
                    TerminalSessionService.stopContainerSessions(context, container.name)
                    onNavigateBack()
                    break
                }
                asked = true
                delay(2000)
            }
        }
    }

    if (container.useSparseImage) {
        LaunchedEffect(container.name) {
            ContainerDiskUsageManager.getUsage(container.rootfsPath)?.let { diskUsage = it }
            diskAsked = true
        }
    }

    Scaffold(
        topBar = { DsTopBar(container.name, onBack = onNavigateBack) },
        snackbarHost = { DsSnackbarHost(snackbarHostState) }
    ) { padding ->
        val live = ContainerOSInfoManager.live[container.name]
        val distro = live?.prettyName ?: known?.prettyName ?: known?.name
        val unreadable = asked && live == null
        val read = live != null
        val old = live?.isOld == true
        val missing = stringResource(if (read) R.string.unknown else R.string.checking)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(top = 8.dp)
        ) {
            SettingsGroup {
                GroupRow(
                    title = distro ?: "Linux",
                    modifier = Modifier.groupRow().semantics(mergeDescendants = true) {},
                    leading = { DistroIcon(IconUtils.getDistroIcon(distro), DistroIconState.Running) },
                    // One reading fills most of the page, so its loading indicator stands here and nowhere else
                    supporting = live?.runningFor(context) ?: stringResource(if (asked) R.string.running else R.string.checking),
                    live = read || asked,
                    old = old
                )
                rememberAnimatedEntries(listOfNotNull(live?.anlandSocket)) { it }.forEach { entry ->
                    AnimatedListEntry(entry) {
                        NavRow(
                            title = stringResource(R.string.anland_desktop),
                            icon = Icons.Outlined.DesktopWindows,
                            tinted = false,
                            summary = stringResource(R.string.anland_desktop_summary),
                            external = true,
                            onClick = {
                                if (!AnlandUtils.launchWindow(context, container.name, entry.item))
                                    scope.showError(snackbarHostState, context.getString(R.string.anland_not_installed))
                            }
                        )
                    }
                }
                NavRow(
                    title = stringResource(R.string.console),
                    icon = Icons.Outlined.Cable,
                    tinted = false,
                    summary = stringResource(R.string.console_summary),
                    onClick = onNavigateToConsole
                )
                val sessions by remember {
                    derivedStateOf { TerminalSessionService.globalSessionList.values.count { it.containerName == container.name } }
                }
                NavRow(
                    title = stringResource(R.string.terminal),
                    icon = Icons.Outlined.Terminal,
                    tinted = false,
                    summary = if (sessions == 0) stringResource(R.string.terminal_summary)
                    else pluralStringResource(R.plurals.notification_sessions_running, sessions, sessions),
                    onClick = onNavigateToTerminal
                )
            }

            if (!unreadable || container.useSparseImage) {
                GroupHeader(stringResource(R.string.usage))
                SettingsGroup {
                    GroupBlock {
                        if (!unreadable) {
                            UsageMeter(stringResource(R.string.cpu_label), live?.cpuLabel() ?: missing, percent(live?.cpuUsage), live = read, old = old)
                            UsageMeter(
                                stringResource(R.string.property_memory), live?.ramLabel(context) ?: missing,
                                percent(live?.ramPercent), Modifier.padding(top = 8.dp), live = read, old = old
                            )
                        }
                        if (container.useSparseImage) {
                            UsageMeter(
                                stringResource(R.string.disk),
                                diskUsage?.let { ResourceLimits.usageLabel(context, it.usedBytes / 1024, it.totalBytes / 1024) }
                                    ?: stringResource(if (diskAsked) R.string.unknown else R.string.checking),
                                diskUsage?.let { it.usedBytes.toFloat() / it.totalBytes } ?: 0f,
                                if (unreadable) Modifier else Modifier.padding(top = 8.dp),
                                live = diskUsage != null || diskAsked
                            )
                        }
                    }
                }
            }

            GroupHeader(stringResource(R.string.details))
            SettingsGroup {
                if (unreadable) {
                    GroupBlock {
                        Text(
                            stringResource(R.string.unable_to_read_container_info),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    // Laid out as a GroupBlock, whose padding would cut the ripple of the addresses short
                    Column(Modifier.groupRow()) {
                        FactLine(
                            stringResource(R.string.hostname), live?.hostname ?: missing,
                            Modifier.padding(start = rowInset(), end = rowInset(), top = 16.dp),
                            mono = live?.hostname != null, live = read, old = old
                        )
                        AddressLines(
                            live, waiting = !read,
                            onCopied = { address ->
                                snackbarHostState.currentSnackbarData?.dismiss()
                                scope.showSuccess(snackbarHostState, context.getString(R.string.address_copied, address))
                            },
                            Modifier.padding(start = rowInset(), end = rowInset(), top = 8.dp, bottom = 16.dp)
                        )
                    }
                }
            }

            SettingsGroup {
                val known = inside
                LoginUserRow(
                    containerName = container.name,
                    users = known?.users ?: if (insideAsked) emptyList() else null,
                    onOpen = {
                        scope.launch {
                            val users = ContainerUsersManager.getUsers(container.name)
                            if (users != null) inside = inside?.copy(users = users)
                        }
                    },
                    onCopied = { user ->
                        scope.showSuccess(snackbarHostState, context.getString(R.string.login_command_copied, user))
                    }
                )
                val initSystem = known?.let { initSystemOf(it.initSystem) }
                if (initSystem != null) {
                    val services = ContainerUsersManager.services[container.name]
                    NavRow(
                        title = stringResource(initSystem.services),
                        icon = Icons.Outlined.Settings,
                        summary = services?.let { stringResource(R.string.services_running, it.running) }
                            ?: stringResource(if (insideAsked) R.string.unknown else R.string.checking),
                        live = services != null || insideAsked,
                        old = services?.isOld == true,
                        onClick = { onNavigateToServices(initSystem) }
                    )
                } else if (known == null && !insideAsked) {
                    FactRow(Icons.Outlined.Settings, stringResource(R.string.init_system), stringResource(R.string.checking), live = false)
                }
            }
        }
    }
}

/** The init systems whose services the app can manage. [services] titles the row that leads to them. */
enum class InitSystem(val services: Int) {
    SYSTEMD(R.string.systemd_services),
    PROCD(R.string.openwrt_services),
    OPENRC(R.string.openrc_services),
    RUNIT(R.string.runit_services)
}

/** Null for a container without one of them, which [ContainerUsersManager.probe] calls "none". */
private fun initSystemOf(name: String): InitSystem? = InitSystem.entries.find { it.name.equals(name, ignoreCase = true) }

/** Reads what the services row counts and the services page lists. False when the container gave no answer. */
private suspend fun InitSystem.readServices(context: Context, containerName: String): Boolean = try {
    ContainerUsersManager.readServices(containerName) {
        when (this) {
            InitSystem.SYSTEMD -> ContainerSystemdManager.run { initialize(context); getAllServices(it) }
            InitSystem.PROCD -> ContainerProcdManager.run { initialize(context); getAllServices(it) }
            InitSystem.OPENRC -> ContainerOpenRCManager.run { initialize(context); getAllServices(it) }
            InitSystem.RUNIT -> ContainerRunitManager.run { initialize(context); getAllServices(it) }
        }
    }
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

private fun percent(value: Double?): Float = ((value ?: 0.0) / 100).toFloat()
