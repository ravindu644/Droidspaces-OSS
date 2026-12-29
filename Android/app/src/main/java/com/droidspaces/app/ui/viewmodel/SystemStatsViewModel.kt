package com.droidspaces.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerOSInfoManager
import kotlinx.coroutines.delay

/**
 * Keeps [ContainerOSInfoManager.live] up to date. The polling loop is a suspend function and not started
 * here: the Panel drives it with repeatOnLifecycle, so it runs only while the Panel is on screen
 * and the app in front, and comes back by itself.
 */
class SystemStatsViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val CONTAINER_INTERVAL_MS = 2000L
    }

    /**
     * Poll OS info for every running container until cancelled.  Returns
     * immediately when nothing is running; the caller re-invokes with a fresh
     * list whenever the running set changes. [onStopped] runs on a tick that found a
     * container gone, so the list can mark it stopped.
     */
    suspend fun monitorContainers(containers: List<ContainerInfo>, onStopped: () -> Unit) {
        val running = containers.filter { it.isRunning }
        if (running.isEmpty()) return

        while (true) {
            // One `show --json` call covers every container, so a tick costs the same
            // for ten containers as for one. Absence from the result means it died.
            // No result at all means nothing: the cards keep their last reading.
            val live = ContainerOSInfoManager.fetchAll(getApplication())
            if (live == null) {
                delay(CONTAINER_INTERVAL_MS)
                continue
            }
            val dead = running.filter { it.name !in live }
            dead.forEach { TerminalSessionService.stopContainerSessions(getApplication(), it.name) }
            if (dead.isNotEmpty()) onStopped()
            delay(CONTAINER_INTERVAL_MS)
        }
    }
}
