package com.droidspaces.app.ui.screen

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ButtonLabel
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.LogSheet
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.isShortHeight
import com.droidspaces.app.ui.component.rememberCodeScrollState
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.ContainerOperationExecutor
import com.droidspaces.app.util.DroidspacesBackendStatus
import com.droidspaces.app.util.ViewModelLogger
import com.droidspaces.app.util.copyText
import com.droidspaces.app.util.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

@Composable
fun RequirementsScreen(
    appStateViewModel: AppStateViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val isRootAvailable = appStateViewModel.isRootAvailable
    // Re-check on entry so a missing/corrupted backend is reflected here even if it
    // was nuked after the last check elsewhere.
    LaunchedEffect(Unit) { appStateViewModel.checkBackendStatus(force = true) }
    // The check runs the droidspaces binary, so it's only meaningful when the
    // backend is actually usable, so gate the button on that.
    val backendReady = appStateViewModel.backendStatus == DroidspacesBackendStatus.Available ||
        appStateViewModel.backendStatus == DroidspacesBackendStatus.UpdateAvailable
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Console state management
    var showLogViewer by remember { mutableStateOf(false) }
    val checkLogs = remember { mutableStateListOf<Pair<Int, String>>() }
    var isCheckRunning by remember { mutableStateOf(false) }
    var checkState by remember { mutableStateOf("") }

    fun runCheck() {
        scope.launch {
            isCheckRunning = true
            checkLogs.clear()
            checkState = context.getString(R.string.requirements_check_running)
            showLogViewer = true
            val logger = ViewModelLogger { level, message -> checkLogs.add(level to message) }
            try {
                val droidspacesCmd = withContext(Dispatchers.IO) { Constants.getDroidspacesCommand() }
                val success = ContainerOperationExecutor.executeCommand(
                    command = "$droidspacesCmd check",
                    operation = "check",
                    logger = logger,
                    skipHeader = true // Skip "Starting check operation..." message
                )
                logger.i("")
                if (success) logger.i(context.getString(R.string.requirements_check_completed_successfully))
                else logger.e(context.getString(R.string.requirements_check_completed_with_errors))
            } finally {
                // A missing feature fails the check too, but only after it printed its first heading
                val ran = checkLogs.any { "[MUST HAVE]" in it.second }
                checkState = context.getString(
                    if (ran) R.string.requirements_checked_at else R.string.requirements_check_failed_at,
                    DateFormat.getTimeFormat(context).format(Date())
                )
                isCheckRunning = false
            }
        }
    }

    Scaffold(
        topBar = { DsTopBar(context.getString(R.string.requirements), onBack = onNavigateBack) },
        bottomBar = {
            // Disabled without root or a usable backend, when there is nothing to run
            PrimaryActionBottomBar(
                label = context.getString(R.string.check_requirements),
                icon = Icons.Outlined.Checklist,
                onClick = ::runCheck,
                enabled = isRootAvailable && backendReady && !isCheckRunning
            )
        },
        snackbarHost = { DsSnackbarHost(snackbarHostState) }
    ) { padding ->
        // An open box goes down to the button, so its height comes from the page and the closed rows
        val density = LocalDensity.current
        var pageHeight by remember { mutableIntStateOf(0) }
        var rowHeight by remember { mutableIntStateOf(0) }
        val codeHeight = with(density) { (pageHeight - rowHeight * 2).toDp() } - CodeBoxFrame
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onSizeChanged { pageHeight = it.height }
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp)
        ) {
            SettingsGroup {
                KernelOptionsRow(
                    title = context.getString(R.string.kernel_4_19_and_older),
                    summary = context.getString(R.string.kernel_non_gki),
                    code = """# Droidspaces kernel options for non-GKI kernels
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>

# IPC
CONFIG_SYSCTL=y
CONFIG_SYSVIPC=y
CONFIG_POSIX_MQUEUE=y

# Namespaces
CONFIG_NAMESPACES=y
CONFIG_PID_NS=y
CONFIG_UTS_NS=y
CONFIG_IPC_NS=y

# System call filter
CONFIG_SECCOMP=y
CONFIG_SECCOMP_FILTER=y

# Cgroups
CONFIG_CGROUPS=y
CONFIG_CGROUP_DEVICE=y
CONFIG_CGROUP_SCHED=y
CONFIG_FAIR_GROUP_SCHED=y
CONFIG_CGROUP_FREEZER=y
CONFIG_CGROUP_NET_PRIO=y

# Optional: memory, swap, CPU and process limits, pinning to cores, CPU usage
CONFIG_MEMCG=y
CONFIG_MEMCG_SWAP=y
CONFIG_CFS_BANDWIDTH=y
CONFIG_CGROUP_PIDS=y
CONFIG_CPUSETS=y
CONFIG_CGROUP_CPUACCT=y

# Hardware access
CONFIG_DEVTMPFS=y

# Volatile mode
CONFIG_OVERLAY_FS=y

# NixOS
CONFIG_TMPFS_POSIX_ACL=y
CONFIG_TMPFS_XATTR=y

# Firmware loading
CONFIG_FW_LOADER=y
CONFIG_FW_LOADER_USER_HELPER=y
CONFIG_FW_LOADER_COMPRESS=y

# Network isolation: the NAT, gateway and none modes
CONFIG_NET_NS=y
CONFIG_VETH=y
CONFIG_BRIDGE=y
CONFIG_NETFILTER=y
CONFIG_BRIDGE_NETFILTER=y
CONFIG_NETFILTER_ADVANCED=y
CONFIG_NF_CONNTRACK=y
CONFIG_IP_NF_IPTABLES=y
CONFIG_IP_NF_FILTER=y
CONFIG_NF_NAT=y
CONFIG_NF_TABLES=y
CONFIG_IP_NF_TARGET_MASQUERADE=y
CONFIG_NETFILTER_XT_TARGET_MASQUERADE=y
CONFIG_NETFILTER_XT_TARGET_TCPMSS=y
CONFIG_NETFILTER_XT_MATCH_ADDRTYPE=y
CONFIG_NF_CONNTRACK_NETLINK=y
CONFIG_NF_NAT_REDIRECT=y
CONFIG_IP_ADVANCED_ROUTER=y
CONFIG_IP_MULTIPLE_TABLES=y

# The same on older kernels, where these are separate options
CONFIG_NF_CONNTRACK_IPV4=y
CONFIG_NF_NAT_IPV4=y
CONFIG_IP_NF_NAT=y

# Optional: IPv6 in NAT mode
CONFIG_IPV6=y
CONFIG_IPV6_MULTIPLE_TABLES=y
CONFIG_IP6_NF_IPTABLES=y
CONFIG_IP6_NF_FILTER=y
CONFIG_IP6_NF_MANGLE=y
CONFIG_IP6_NF_NAT=y
CONFIG_IP6_NF_TARGET_MASQUERADE=y

# The same on older kernels
CONFIG_NF_CONNTRACK_IPV6=y
CONFIG_NF_NAT_IPV6=y

# Optional: macvlan mode
CONFIG_MACVLAN=y

# Must be off, or containers have no internet
CONFIG_ANDROID_PARANOID_NETWORK=n

# Unprivileged containers, Allow sandboxing and Docker
CONFIG_USER_NS=y""",
                    guideUrl = "https://github.com/ravindu644/Droidspaces-OSS/blob/main/Documentation/Kernel-Configuration.md#non-gki-kernels-318-to-419",
                    codeHeight = codeHeight,
                    onRowHeight = { rowHeight = it },
                    snackbarHostState = snackbarHostState
                )
                KernelOptionsRow(
                    title = context.getString(R.string.kernel_5_4_and_newer),
                    summary = context.getString(R.string.kernel_gki),
                    code = """# Droidspaces kernel options for GKI kernels
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>

# Only together with the kABI patches from the guide. Without them the phone bootloops.

# IPC
CONFIG_SYSVIPC=y
CONFIG_POSIX_MQUEUE=y

# Namespaces
CONFIG_IPC_NS=y
CONFIG_PID_NS=y

# Hardware access
CONFIG_DEVTMPFS=y

# NAT mode
CONFIG_NETFILTER_XT_MATCH_ADDRTYPE=y

# Everything below is optional

# Unprivileged containers, Allow sandboxing and Docker
CONFIG_USER_NS=y

# IPv6 in NAT mode
CONFIG_IP6_NF_NAT=y
CONFIG_IP6_NF_TARGET_MASQUERADE=y

# Macvlan mode
CONFIG_MACVLAN=y

# UFW
CONFIG_IP_NF_TARGET_REJECT=y
CONFIG_IP6_NF_TARGET_REJECT=y
CONFIG_NETFILTER_XT_TARGET_LOG=y
CONFIG_NETFILTER_XT_MATCH_RECENT=y

# Fail2Ban
CONFIG_IP_SET=y
CONFIG_IP_SET_HASH_IP=y
CONFIG_IP_SET_HASH_NET=y
CONFIG_NETFILTER_XT_SET=y

# NixOS
CONFIG_TMPFS_POSIX_ACL=y
CONFIG_TMPFS_XATTR=y

# CPU and process limits. These two break the kABI and no patch covers that: leave them
# off unless you also rebuild and flash every kernel module, or the phone bootloops.
# CONFIG_CFS_BANDWIDTH=y
# CONFIG_CGROUP_PIDS=y""",
                    guideUrl = "https://github.com/ravindu644/Droidspaces-OSS/blob/main/Documentation/Kernel-Configuration.md#gki-kernels-54-and-newer",
                    codeHeight = codeHeight,
                    onRowHeight = { rowHeight = it },
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }

    if (showLogViewer) {
        LogSheet(
            title = context.getString(R.string.requirements_check_title),
            logs = checkLogs,
            onDismiss = { showLogViewer = false },
            subtitle = checkState,
            onClear = checkLogs::clear,
            locked = isCheckRunning
        )
    }
}

/** The kernel options for one range of kernels, which open in place under their row. */
@Composable
private fun KernelOptionsRow(
    title: String,
    summary: String,
    code: String,
    guideUrl: String,
    codeHeight: Dp,
    onRowHeight: (Int) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val motion = MaterialTheme.motionScheme
    var open by rememberSaveable { mutableStateOf(false) }
    val turn = animateFloatAsState(if (open) 180f else 0f, motion.defaultSpatialSpec(), label = "chevron")

    Column(Modifier.groupRow()) {
        GroupRow(
            title = title,
            supporting = summary,
            modifier = Modifier
                .onSizeChanged { onRowHeight(it.height) }
                .clickable(role = Role.Button) { open = !open }
                .semantics { if (open) collapse { open = false; true } else expand { open = true; true } }
        ) {
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = turn.value }
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
        ) {
            CodeBox(code, guideUrl, codeHeight, snackbarHostState)
        }
    }
}

/** What a page has beside the two rows and the code: the group's gaps, the box's padding and its buttons. */
private val CodeBoxFrame = 122.dp

/** Kernel options on a background of their own. They scroll both ways, so Guide and Copy stay in reach. */
@Composable
private fun CodeBox(code: String, guideUrl: String, height: Dp, snackbarHostState: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .padding(start = rowInset(), end = rowInset(), top = 4.dp, bottom = 16.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.large)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = code,
            style = MonoSmall,
            softWrap = false,
            modifier = Modifier
                .fillMaxWidth()
                // On a low screen both stop in half a line, which says that it goes on, and the page scrolls
                .heightIn(max = height.coerceAtLeast(if (isShortHeight()) 104.dp else 280.dp))
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberCodeScrollState())
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) {
            TextButton(onClick = { context.openUrl(guideUrl) }) {
                ButtonLabel(context.getString(R.string.guide), Icons.AutoMirrored.Outlined.OpenInNew)
            }
            TextButton(onClick = {
                context.copyText(context.getString(R.string.kernel_requirements), code)
                scope.showSuccess(snackbarHostState, context.getString(R.string.kernel_requirements_copied))
            }) {
                Text(context.getString(R.string.copy))
            }
        }
    }
}
