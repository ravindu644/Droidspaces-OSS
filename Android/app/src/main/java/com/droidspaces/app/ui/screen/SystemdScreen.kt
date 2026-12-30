package com.droidspaces.app.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.util.ContainerSystemdManager
import com.droidspaces.app.util.ServiceInfo

private fun ServiceInfo.toRow(containerName: String) = InitServiceRow(
    this,
    buildList {
        if (isMasked) {
            add(ServiceAction.UNMASK to { ContainerSystemdManager.unmaskService(containerName, name) })
        } else {
            // A bare template (getty@.service) has no instance to start
            if (!isTemplate()) {
                add(if (isRunning) ServiceAction.STOP to { ContainerSystemdManager.stopService(containerName, name) } else ServiceAction.START to { ContainerSystemdManager.startService(containerName, name) })
                if (isRunning) add(ServiceAction.RESTART to { ContainerSystemdManager.restartService(containerName, name) })
            }
            if (!isStatic) add(if (isEnabled) ServiceAction.DISABLE to { ContainerSystemdManager.disableService(containerName, name) } else ServiceAction.ENABLE to { ContainerSystemdManager.enableService(containerName, name) })
            add(ServiceAction.MASK to { ContainerSystemdManager.maskService(containerName, name) })
        }
    }
)

@Composable
fun SystemdScreen(
    containerName: String,
    onNavigateBack: () -> Unit,
    onInspectUnit: (String) -> Unit,
    onEditOverride: (String) -> Unit,
    onViewLogs: (String) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ContainerSystemdManager.initialize(context) }

    val filters = listOf(
        InitServiceFilterChip("RUNNING", R.string.running, R.string.no_running_services) { it.isRunning && it.isEnabled && !it.isMasked },
        InitServiceFilterChip("ENABLED", R.string.enabled_legend, R.string.no_enabled_services, StateWord.SHORT) { it.isEnabled && !it.isMasked },
        InitServiceFilterChip("DISABLED", R.string.disabled_legend, R.string.no_disabled_services) { !it.isEnabled && !it.isRunning && !it.isMasked && !it.isStatic },
        InitServiceFilterChip("NOT_ENABLED", R.string.running_not_enabled_legend, R.string.no_running_not_enabled_services) { it.isRunning && !it.isEnabled && !it.isStatic && !it.isMasked },
        InitServiceFilterChip("STATIC", R.string.static_legend, R.string.no_static_services, StateWord.SHORT) { it.isStatic },
        InitServiceFilterChip("MASKED", R.string.masked_legend, R.string.no_masked_services) { it.isMasked },
        InitServiceFilterChip("ALL", R.string.all_legend, R.string.no_services_found, StateWord.FULL) { true },
    )

    InitServiceScreen(
        containerName = containerName,
        titleRes = R.string.systemd_services,
        onNavigateBack = onNavigateBack,
        isAvailable = { cn -> ContainerSystemdManager.isAvailable(cn) },
        fetchServices = { cn -> ContainerSystemdManager.getAllServices(cn) },
        toRow = { it.toRow(containerName) },
        filters = filters,
        defaultFilterId = "RUNNING",
        unitPages = UnitPages(inspect = onInspectUnit, logs = onViewLogs, editOverride = onEditOverride),
    )
}
