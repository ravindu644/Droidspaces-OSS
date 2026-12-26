package com.droidspaces.app.ui.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.droidspaces.app.R
import com.droidspaces.app.service.LongOperationService
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.util.ContainerCommandBuilder
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.ContainerOperationExecutor
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.SystemInfoManager
import com.droidspaces.app.util.ViewModelLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Progress state for the stop/uninstall flow (drives the ProgressDialog). */
sealed class UninstallState {
    data object Idle : UninstallState()
    data class InProgress(val containerName: String, val message: String) : UninstallState()
}

/** A sparse-image operation awaiting a size from the user. */
enum class SparseOp { MIGRATE, RESIZE }

/**
 * Owns the container lifecycle operations (start/stop/restart, uninstall) that
 * used to live as suspend functions inside `ContainersScreen`. The long ones are
 * [LongOperationService]'s. The composable observes the state below and passes UI
 * concerns (snackbar, list refresh, usage-cache clear) back as callbacks.
 */
class ContainerOperationsViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext get() = getApplication<Application>()
    private val prefsManager get() = PreferencesManager.getInstance(appContext)

    /** Container whose operation is currently running (shows the terminal icon / blocks the log dialog). */
    var runningOperationContainer by mutableStateOf<String?>(null)
        private set

    /** Per-container streaming log buffers. */
    var containerLogs by mutableStateOf<Map<String, SnapshotStateList<Pair<Int, String>>>>(emptyMap())
        private set

    init {
        // A long operation saves its own log. What this has in memory is of the action before it.
        viewModelScope.launch { LongOperationService.state.collect { if (it != null) containerLogs = containerLogs - it.containerName } }
    }

    /** Container whose log viewer dialog is open (set from UI and from operations). */
    var showLogViewerFor by mutableStateOf<String?>(null)

    /** Stop/uninstall progress. */
    var uninstallState by mutableStateOf<UninstallState>(UninstallState.Idle)
        private set

    /** Non-null when an uninstall failed and its logs should be shown (dismissed from UI). */
    var uninstallLogsDialog by mutableStateOf<List<String>?>(null)

    fun dismissUninstallLogs() { uninstallLogsDialog = null }

    /** Get-or-create the streaming log buffer for [name] (matches the previous inline pattern). */
    private fun logsFor(name: String): SnapshotStateList<Pair<Int, String>> {
        containerLogs[name]?.let { return it }
        val newLogs = mutableStateListOf<Pair<Int, String>>()
        containerLogs = containerLogs.toMutableMap().apply { put(name, newLogs) }
        return newLogs
    }

    /** Clear the in-memory + cached logs for [name] (log dialog "clear" action). */
    fun clearLogsBuffer(name: String) {
        val buffer = containerLogs[name] ?: mutableStateListOf<Pair<Int, String>>().also {
            containerLogs = containerLogs.toMutableMap().apply { put(name, it) }
        }
        buffer.clear()
        prefsManager.clearContainerLogs(name)
        containerLogs = containerLogs.toMutableMap()
    }

    private fun string(resId: Int, vararg args: Any): String =
        if (args.isEmpty()) appContext.getString(resId) else appContext.getString(resId, *args)

    // ── Uninstall ───────────────────────────────────────────────────────────────
    suspend fun executeUninstall(
        container: ContainerInfo,
        onSuccess: (String) -> Unit,
        onRefresh: () -> Unit,
    ) {
        uninstallState = UninstallState.InProgress(container.name, string(R.string.uninstalling_container))
        val result = ContainerManager.uninstall(appContext, container)
        uninstallState = UninstallState.Idle
        if (result.reason != null) {
            uninstallLogsDialog = result.log.map { it.second } + result.reason
        } else {
            containerLogs = containerLogs - container.name
            onSuccess(string(R.string.container_uninstalled_success, container.name))
        }
        onRefresh()
    }

    // ── Start / Stop / Restart ────────────────────────────────────────────────
    suspend fun executeOperation(
        container: ContainerInfo,
        operation: String,
        onRefresh: () -> Unit,
        onClearUsage: (String) -> Unit,
        onFailureSnackbar: (String) -> Unit,
    ) {
        runningOperationContainer = container.name
        val logs = logsFor(container.name)
        logs.clear()
        prefsManager.clearContainerLogs(container.name)
        showLogViewerFor = container.name

        val logger = ViewModelLogger { level, message -> logs.add(level to message) }

        try {
            if (operation == "stop" || operation == "restart") {
                TerminalSessionService.stopContainerSessions(appContext, container.name)
                onClearUsage(container.name)
            }

            val command = when (operation) {
                "start" -> ContainerCommandBuilder.buildStartCommand(container)
                "stop" -> ContainerCommandBuilder.buildStopCommand(container)
                "restart" -> ContainerCommandBuilder.buildRestartCommand(container)
                else -> {
                    runningOperationContainer = null
                    return
                }
            }

            val success = ContainerOperationExecutor.executeCommand(
                command = command,
                operation = operation,
                logger = logger,
                operationCompletedMessage = string(R.string.operation_completed_success)
            )

            if (!success) {
                logger.e("")
                logger.e(string(R.string.operation_failed))
                onFailureSnackbar(string(R.string.failure_in_operation, operation, container.name))
                onRefresh()
                SystemInfoManager.refreshSELinuxStatus()
            } else {
                onRefresh()
                SystemInfoManager.refreshSELinuxStatus()
            }
        } catch (e: Exception) {
            android.util.Log.e("ContainerOperations", "$operation failed", e)
            logger.e("Error: ${e.message}")
            onFailureSnackbar(string(R.string.failure_in_operation, operation, container.name))
            onRefresh()
        } finally {
            prefsManager.saveContainerLogs(container.name, logs.toList())
            delay(500)
            runningOperationContainer = null
        }
    }
}
