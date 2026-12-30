package com.droidspaces.app.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.util.ContainerOpenRCManager
import com.droidspaces.app.util.ServiceInfo

private fun ServiceInfo.toRow(containerName: String) = InitServiceRow(
    this,
    buildList {
        add(if (isRunning) ServiceAction.STOP to { ContainerOpenRCManager.stopService(containerName, name) } else ServiceAction.START to { ContainerOpenRCManager.startService(containerName, name) })
        if (isRunning) add(ServiceAction.RESTART to { ContainerOpenRCManager.restartService(containerName, name) })
        add(if (isEnabled) ServiceAction.DISABLE to { ContainerOpenRCManager.disableService(containerName, name) } else ServiceAction.ENABLE to { ContainerOpenRCManager.enableService(containerName, name) })
    }
)

@Composable
fun OpenRCScreen(
    containerName: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ContainerOpenRCManager.initialize(context) }

    val filters = listOf(
        InitServiceFilterChip("RUNNING", R.string.running, R.string.no_running_services) { it.isRunning && it.isEnabled },
        InitServiceFilterChip("ENABLED", R.string.enabled_legend, R.string.no_enabled_services, StateWord.SHORT) { it.isEnabled },
        InitServiceFilterChip("DISABLED", R.string.disabled_legend, R.string.no_disabled_services) { !it.isEnabled && !it.isRunning },
        InitServiceFilterChip("NOT_ENABLED", R.string.running_not_enabled_legend, R.string.no_running_not_enabled_services) { it.isRunning && !it.isEnabled },
        InitServiceFilterChip("ALL", R.string.all_legend, R.string.no_services_found, StateWord.FULL) { true },
    )

    InitServiceScreen(
        containerName = containerName,
        titleRes = R.string.openrc_services,
        onNavigateBack = onNavigateBack,
        isAvailable = { cn -> ContainerOpenRCManager.isAvailable(cn) },
        fetchServices = { cn -> ContainerOpenRCManager.getAllServices(cn) },
        toRow = { it.toRow(containerName) },
        filters = filters,
        defaultFilterId = "RUNNING",
    )
}
