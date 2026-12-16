package com.droidspaces.app.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.droidspaces.app.ui.theme.JetBrainsMono
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.TerminalDialog
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.DroidspacesBackendStatus
import com.droidspaces.app.util.ContainerOperationExecutor
import com.droidspaces.app.util.ViewModelLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import com.droidspaces.app.ui.util.showSuccess
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import com.droidspaces.app.ui.component.CardButton
import com.droidspaces.app.util.AnimationUtils
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip

@OptIn(ExperimentalMaterial3Api::class)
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
    // backend is actually usable, so gate the button on that (see test plan §2).
    val backendReady = appStateViewModel.backendStatus == DroidspacesBackendStatus.Available ||
        appStateViewModel.backendStatus == DroidspacesBackendStatus.UpdateAvailable
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Console state management
    var showLogViewer by remember { mutableStateOf(false) }
    var checkLogs by remember { mutableStateOf(androidx.compose.runtime.mutableStateListOf<Pair<Int, String>>()) }
    var isCheckRunning by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = context.getString(R.string.requirements),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = context.getString(R.string.back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Termux Requirements Section
                ExpandableKernelRequirementsSection(
                    title = context.getString(R.string.termux_requirements),
                    code = "# Run this command inside Termux to install dependencies needed for Termux:X11, VirGL and PulseAudio\n\ncurl -fsSL https://github.com/ravindu644/Droidspaces-OSS/raw/refs/heads/dev/scripts/setup-termux.sh | bash",
                    guideUrl = null,
                    snackbarHostState = snackbarHostState
                )

                // non-GKI Kernel Requirements Section
                ExpandableKernelRequirementsSection(
                    title = context.getString(R.string.kernel_requirements_nongki),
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

# Unprivileged containers, Allow Sandboxing and Docker
CONFIG_USER_NS=y""",
                    guideUrl = "https://github.com/ravindu644/Droidspaces-OSS/blob/main/Documentation/Kernel-Configuration.md#non-gki-kernels-318-to-419",
                    snackbarHostState = snackbarHostState
                )

                // GKI Kernel Requirements Section
                ExpandableKernelRequirementsSection(
                    title = context.getString(R.string.kernel_requirements_gki),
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

# Unprivileged containers, Allow Sandboxing and Docker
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
                    snackbarHostState = snackbarHostState
                )

                // Check Requirements Button, disabled without root or a usable backend.
                CheckRequirementsButton(
                    enabled = isRootAvailable && backendReady,
                    isRunning = isCheckRunning,
                    onClick = {
                    scope.launch {
                        isCheckRunning = true
                        checkLogs.clear()
                        showLogViewer = true

                        // Create logger
                        val logger = ViewModelLogger { level, message ->
                            checkLogs.add(level to message)
                        }

                        try {
                            // Get droidspaces command
                            val droidspacesCmd = withContext(Dispatchers.IO) {
                                Constants.getDroidspacesCommand()
                            }

                            // Execute check command
                            val command = "$droidspacesCmd check"
                            val success = ContainerOperationExecutor.executeCommand(
                                command = command,
                                operation = "check",
                                logger = logger,
                                skipHeader = true // Skip "Starting check operation..." message
                            )

                            // Add newline before completion message
                            if (success) {
                                logger.i("")
                                logger.i(context.getString(R.string.requirements_check_completed_successfully))
                            } else {
                                logger.e("")
                                logger.e(context.getString(R.string.requirements_check_completed_with_errors))
                            }
                        } catch (e: Exception) {
                            logger.e("Exception: ${e.message}")
                            logger.e(e.stackTraceToString())
                        } finally {
                            isCheckRunning = false
                        }
                    }
                }
            )
            }

            // Snackbar host
            DsSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    // Console viewer dialog
    if (showLogViewer) {
        TerminalDialog(
            title = context.getString(R.string.requirements_check_title),
            logs = checkLogs.toList(),
            onDismiss = {
                showLogViewer = false
            },
            isBlocking = isCheckRunning
        )
    }
}

/**
 * Expandable Kernel Requirements Section - like HTML <details> tag
 */
@Composable
private fun ExpandableKernelRequirementsSection(
    title: String,
    code: String,
    guideUrl: String? = null,
    snackbarHostState: SnackbarHostState
) {
    var isExpanded by remember { mutableStateOf(false) }

    val rotationAngle by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = AnimationUtils.mediumSpec(),
        label = "chevron_rotation"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = AnimationUtils.mediumSpec()
                )
        ) {
            // Clickable header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = { isExpanded = !isExpanded })
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.rotate(rotationAngle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Expandable content
            if (isExpanded) {
                CodeBox(
                    code = code,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    guideUrl = guideUrl,
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }
}

/**
 * Code box component with copy functionality - no word wrap, horizontal scrolling enabled
 */
@Composable
private fun CodeBox(
    code: String,
    modifier: Modifier = Modifier,
    guideUrl: String? = null,
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val horizontalScrollState = rememberScrollState()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest, // Level up for depth
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Code content - no word wrap, horizontal scrolling
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(horizontalScrollState)
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false, // No word wrap - allows horizontal scrolling
                    modifier = Modifier.wrapContentWidth() // Allow text to be as wide as needed
                )
            }

            // Copy button - matching "Copy login" button style
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (guideUrl != null) {
                    TextButton(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(guideUrl))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Failed to open link", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = context.getString(R.string.guide),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                CardButton(context.getString(R.string.copy), Icons.Default.ContentCopy) {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.kernel_requirements), code))
                    scope.showSuccess(snackbarHostState, context.getString(R.string.kernel_requirements_copied))
                }
            }
        }
    }
}

/**
 * Check Requirements Button - runs droidspaces check command
 */
@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun CheckRequirementsButton(
    enabled: Boolean,
    isRunning: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(20.dp)
    val alpha = if (enabled && !isRunning) 1f else 0.5f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .alpha(alpha)
            .clip(shape)
            .clickable(enabled = enabled && !isRunning, onClick = onClick),
        shape = shape,
        color = if (enabled && !isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isRunning) {
                LoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = context.getString(R.string.check_requirements),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (enabled && !isRunning) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
            if (!isRunning) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }
        }
    }
}
