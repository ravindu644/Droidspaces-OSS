package com.droidspaces.app.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.droidspaces.app.ui.screen.InitServiceRow
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.ContainerUsersManager
import com.droidspaces.app.util.ServiceInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async

sealed class InitScreenState {
    data object Loading : InitScreenState()
    data object NotAvailable : InitScreenState()
    /** The container didn't answer in time, which says nothing about its init system. */
    data object NoAnswer : InitScreenState()
    data class Ready(val rows: List<InitServiceRow>) : InitScreenState()
}

/**
 * List state for the shared init-system services screen (systemd / OpenRC / procd / runit).
 * Scoped to the screen's back stack entry, so opening a child screen (unit
 * inspection, journal, override editor) and coming back keeps the fetched rows,
 * the search text and the selected filter instead of refetching from a root shell.
 */
class InitServiceViewModel : ViewModel() {
    var screenState by mutableStateOf<InitScreenState>(InitScreenState.Loading)
        private set
    /** A list is on screen and a newer one is on its way. */
    var reloading by mutableStateOf(false)
        private set
    var selectedFilterId by mutableStateOf("")
    var searchQuery by mutableStateOf("")

    private var opened = false
    private var started = false
    private var fetchJob: Job? = null

    /** Shows the list the container's page has read, once. Called in composition, so that it is there from the first frame. */
    fun open(containerName: String, defaultFilterId: String, toRow: (ServiceInfo) -> InitServiceRow) {
        if (opened) return
        opened = true
        selectedFilterId = defaultFilterId
        ContainerUsersManager.services[containerName]?.let { screenState = InitScreenState.Ready(it.list.map(toRow)) }
    }

    /**
     * First-composition fetch. Guarded by [started] rather than by the state so a
     * NotAvailable result is not silently retried every time the screen comes back.
     *
     * Null when there is nothing to fetch. The list that [open] has shown is read again only when it
     * is of an earlier visit, or of a container that is still starting its services.
     */
    fun loadOnce(
        containerName: String,
        isAvailable: suspend (String) -> Boolean,
        fetchServices: suspend (String) -> List<ServiceInfo>,
        toRow: (ServiceInfo) -> InitServiceRow,
    ): Deferred<Boolean>? {
        if (started) return null
        started = true
        if (screenState is InitScreenState.Ready && ContainerUsersManager.services[containerName]?.isOld == false &&
            !ContainerUsersManager.isReadingServices(containerName) && ContainerOSInfoManager.live[containerName]?.isSettling != true
        ) return null
        return fetchRows(containerName, isAvailable, fetchServices, toRow, anew = false)
    }

    /**
     * Reads the services. A list that is there stays until the new one replaces it, also when no
     * new one comes: then the answer is false, and the screen has to say that the list is old.
     * Without [anew] a reading that the container's page has begun will do.
     */
    fun fetchRows(
        containerName: String,
        isAvailable: suspend (String) -> Boolean,
        fetchServices: suspend (String) -> List<ServiceInfo>,
        toRow: (ServiceInfo) -> InitServiceRow,
        anew: Boolean = true,
    ): Deferred<Boolean> {
        fetchJob?.cancel()
        val hasList = screenState is InitScreenState.Ready
        if (!hasList) screenState = InitScreenState.Loading
        reloading = hasList
        return viewModelScope.async {
            try {
                val available = hasList || !anew && ContainerUsersManager.isReadingServices(containerName) || isAvailable(containerName)
                screenState = if (available) InitScreenState.Ready(ContainerUsersManager.readServices(containerName, anew, fetchServices).map(toRow))
                else InitScreenState.NotAvailable
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!hasList) screenState = InitScreenState.NoAnswer
                !hasList
            } finally {
                // Unless a newer fetch cancelled this one and goes on
                if (fetchJob === coroutineContext[Job]) reloading = false
            }
        }.also { fetchJob = it }
    }

    fun cancelFetch() {
        fetchJob?.cancel()
    }
}
