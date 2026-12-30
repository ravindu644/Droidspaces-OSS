package com.droidspaces.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import java.util.Date
import kotlinx.coroutines.launch

/** What the card can do to a container while the app goes on, and the words for each stage of it. */
enum class ContainerAction(
    @param:StringRes val running: Int,
    @param:StringRes val failed: Int,
    @param:StringRes val failedAt: Int,
    // Uninstall needs neither: its dialog covers the log while it runs, and after it there is no card
    @param:StringRes val runningNow: Int? = null,
    @param:StringRes val endedAt: Int? = null,
) {
    START(R.string.action_starting, R.string.action_start_failed, R.string.log_start_failed_at, R.string.log_starting_now, R.string.log_started_at),
    STOP(R.string.action_stopping, R.string.action_stop_failed, R.string.log_stop_failed_at, R.string.log_stopping_now, R.string.log_stopped_at),
    RESTART(R.string.action_restarting, R.string.action_restart_failed, R.string.log_restart_failed_at, R.string.log_restarting_now, R.string.log_restarted_at),
    UNINSTALL(R.string.uninstalling_container, R.string.action_uninstall_failed, R.string.log_uninstall_failed_at),
}

/**
 * The last action on one container. [wasRunning] is what the container was when it began: a list
 * read halfway through a restart says stopped, and the card would move twice.
 */
data class ActionState(
    val action: ContainerAction,
    val wasRunning: Boolean,
    /** Null while it runs. */
    val endedAt: Long? = null,
    val failed: Boolean = false,
    /** It failed, and nobody has opened the log since. */
    val unread: Boolean = false,
) {
    val busy get() = endedAt == null

    /** The line under the name in the log sheet: "Restarting now", then "Restarted at 17:54". */
    fun logLine(context: Context): String? {
        if (endedAt == null) return action.runningNow?.let(context::getString)
        val line = if (failed) action.failedAt else action.endedAt ?: return null
        return context.getString(line, DateFormat.getTimeFormat(context).format(Date(endedAt)))
    }
}

/**
 * Start, stop, restart and uninstall, one at a time per container. They run here and not in the
 * screen, so that leaving it stops nothing. The long operations are [LongOperationService]'s.
 */
class ContainerOperationsViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext get() = getApplication<Application>()
    private val prefsManager get() = PreferencesManager.getInstance(appContext)

    private val _actions = mutableStateMapOf<String, ActionState>()
    val actions: Map<String, ActionState> get() = _actions

    /** What each container's last action printed, since the app started. Before that, see [savedLog]. */
    private val _logs = mutableStateMapOf<String, SnapshotStateList<Pair<Int, String>>>()
    val logs: Map<String, List<Pair<Int, String>>> get() = _logs

    /** The container whose log is open. */
    var openLog by mutableStateOf<String?>(null)
        private set

    /** A container that has just been uninstalled, until the screen has said so. */
    var uninstalled by mutableStateOf<String?>(null)

    /** The container being uninstalled has to stop first. */
    var stoppingFirst by mutableStateOf(false)
        private set

    init {
        // A long operation saves its own log. What this has in memory is of the action before it.
        viewModelScope.launch {
            LongOperationService.state.collect {
                if (it != null) {
                    _logs.remove(it.containerName)
                    _actions.remove(it.containerName)
                }
            }
        }
    }

    fun showLog(name: String) {
        openLog = name
        _actions[name]?.let { _actions[name] = it.copy(unread = false) }
    }

    fun closeLog() { openLog = null }

    fun savedLog(name: String) = prefsManager.loadContainerLogs(name)

    fun clearLog(name: String) {
        _logs.getOrPut(name) { mutableStateListOf() }.clear()
        prefsManager.clearContainerLogs(name)
    }

    /**
     * Runs [action], unless the container is busy with another. [reload] reads the container list
     * again: the new list and the end of the action have to reach the card together.
     */
    fun run(container: ContainerInfo, action: ContainerAction, reload: suspend () -> Unit) {
        val name = container.name
        if (_actions[name]?.busy == true) return
        val state = ActionState(action, container.isRunning)
        _actions[name] = state
        clearLog(name)
        val log = _logs.getValue(name)

        viewModelScope.launch {
            if (container.isRunning) TerminalSessionService.stopContainerSessions(appContext, name)
            val succeeded = when (action) {
                ContainerAction.START -> execute(name, ContainerCommandBuilder.buildStartCommand(container), "start", log)
                ContainerAction.STOP -> execute(name, ContainerCommandBuilder.buildStopCommand(container), "stop", log)
                ContainerAction.RESTART -> execute(name, ContainerCommandBuilder.buildRestartCommand(container), "restart", log)
                ContainerAction.UNINSTALL -> uninstall(container, log)
            }
            val ended = System.currentTimeMillis()
            SystemInfoManager.refreshSELinuxStatus()
            reload()
            if (action == ContainerAction.UNINSTALL && succeeded) {
                _logs.remove(name)
                _actions.remove(name)
                uninstalled = name
                return@launch
            }
            _actions[name] = state.copy(endedAt = ended, failed = !succeeded, unread = !succeeded && openLog != name)
            if (action == ContainerAction.UNINSTALL) showLog(name)
        }
    }

    // Only what the backend printed goes into the log, so no header and no summary of ours
    private suspend fun execute(name: String, command: String, operation: String, log: MutableList<Pair<Int, String>>): Boolean =
        try {
            ContainerOperationExecutor.executeCommand(
                command = command,
                operation = operation,
                logger = ViewModelLogger { level, message -> log.add(level to message) },
                skipHeader = true,
                skipSummary = true,
                container = name
            )
        } finally {
            prefsManager.saveContainerLogs(name, log.toList())
        }

    /** The script forgets the container's saved log with the rest, so only a failure leaves one. */
    private suspend fun uninstall(container: ContainerInfo, log: MutableList<Pair<Int, String>>): Boolean {
        stoppingFirst = container.isRunning
        val result = ContainerManager.uninstall(appContext, container, onStopped = { stoppingFirst = false })
        stoppingFirst = false
        val reason = result.reason ?: return true
        log.addAll(result.log + (Log.ERROR to reason))
        prefsManager.saveContainerLogs(container.name, log.toList())
        return false
    }
}
