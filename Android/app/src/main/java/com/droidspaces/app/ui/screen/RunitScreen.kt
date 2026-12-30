package com.droidspaces.app.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.util.ContainerRunitManager
import com.droidspaces.app.util.ServiceInfo

private fun ServiceInfo.toRow(containerName: String) = InitServiceRow(
    this,
    buildList {
        add(if (isRunning) ServiceAction.STOP to { ContainerRunitManager.stopService(containerName, name) } else ServiceAction.START to { ContainerRunitManager.startService(containerName, name) })
        if (isRunning) add(ServiceAction.RESTART to { ContainerRunitManager.restartService(containerName, name) })
        add(if (isEnabled) ServiceAction.DISABLE to { ContainerRunitManager.disableService(containerName, name) } else ServiceAction.ENABLE to { ContainerRunitManager.enableService(containerName, name) })
        add((if (runsAtBoot) ServiceAction.BOOT_OFF else ServiceAction.BOOT_ON) to { ContainerRunitManager.toggleDefaultState(containerName, name) })
    }
)

@Composable
fun RunitScreen(
    containerName: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ContainerRunitManager.initialize(context) }

    val filters = listOf(
        InitServiceFilterChip("RUNNING", R.string.running, R.string.no_running_services) { it.isRunning && it.isEnabled },
        InitServiceFilterChip("ENABLED", R.string.enabled_legend, R.string.no_enabled_services, StateWord.SHORT) { it.isEnabled },
        InitServiceFilterChip("DISABLED", R.string.disabled_legend, R.string.no_disabled_services) { !it.isEnabled && !it.isRunning },
        InitServiceFilterChip("ALL", R.string.all_legend, R.string.no_services_found, StateWord.FULL) { true },
    )

    InitServiceScreen(
        containerName = containerName,
        titleRes = R.string.runit_services,
        onNavigateBack = onNavigateBack,
        isAvailable = { cn -> ContainerRunitManager.isAvailable(cn) },
        fetchServices = { cn -> ContainerRunitManager.getAllServices(cn) },
        toRow = { it.toRow(containerName) },
        filters = filters,
        defaultFilterId = "RUNNING",
    )
}
