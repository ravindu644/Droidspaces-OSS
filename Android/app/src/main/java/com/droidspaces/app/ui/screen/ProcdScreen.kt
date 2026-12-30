package com.droidspaces.app.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.util.ContainerProcdManager
import com.droidspaces.app.util.ServiceInfo
import com.droidspaces.app.util.ServiceStatus

private fun ServiceInfo.toRow(containerName: String) = InitServiceRow(
    this,
    buildList {
        add(if (isRunning) ServiceAction.STOP to { ContainerProcdManager.stopService(containerName, name) } else ServiceAction.START to { ContainerProcdManager.startService(containerName, name) })
        add(ServiceAction.RESTART to { ContainerProcdManager.restartService(containerName, name) })
        add(ServiceAction.RELOAD to { ContainerProcdManager.reloadService(containerName, name) })
        add(if (isEnabled) ServiceAction.DISABLE to { ContainerProcdManager.disableService(containerName, name) } else ServiceAction.ENABLE to { ContainerProcdManager.enableService(containerName, name) })
    }
)

@Composable
fun ProcdScreen(
    containerName: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ContainerProcdManager.initialize(context) }

    val filters = listOf(
        InitServiceFilterChip("RUNNING", R.string.running, R.string.no_running_services) { it.isRunning && it.isEnabled },
        InitServiceFilterChip("ENABLED", R.string.enabled_legend, R.string.no_enabled_services, StateWord.SHORT) { it.isEnabled && it.status != ServiceStatus.UNKNOWN },
        InitServiceFilterChip("DISABLED", R.string.disabled_legend, R.string.no_disabled_services) { !it.isEnabled && !it.isRunning && it.status != ServiceStatus.UNKNOWN },
        InitServiceFilterChip("NOT_ENABLED", R.string.running_not_enabled_legend, R.string.no_running_not_enabled_services) { it.isRunning && !it.isEnabled },
        InitServiceFilterChip("UNKNOWN", R.string.unknown_legend, R.string.no_unknown_services) { it.status == ServiceStatus.UNKNOWN },
        InitServiceFilterChip("ALL", R.string.all_legend, R.string.no_services_found, StateWord.FULL) { true },
    )

    InitServiceScreen(
        containerName = containerName,
        titleRes = R.string.openwrt_services,
        onNavigateBack = onNavigateBack,
        isAvailable = { cn -> ContainerProcdManager.isAvailable(cn) },
        fetchServices = { cn -> ContainerProcdManager.getAllServices(cn) },
        toRow = { it.toRow(containerName) },
        filters = filters,
        defaultFilterId = "RUNNING",
    )
}
