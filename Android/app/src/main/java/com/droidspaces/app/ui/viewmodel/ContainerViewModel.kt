package com.droidspaces.app.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.LIFECYCLE_TIMEOUT_MS
import com.droidspaces.app.util.Root
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The container list, shared by every screen that shows or changes a container. */
class ContainerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "ContainerViewModel"
    }

    private val prefsManager = PreferencesManager.getInstance(application)

    // Seeded from the cache so a restart shows the last list at once, then replaced by
    // the first fetch. An empty list here really means no containers.
    private var _containers by mutableStateOf(prefsManager.cachedContainers)

    // Cached configs all read as stopped, so until the first fetch lands the running
    // count comes from the number saved with them.
    private var loaded by mutableStateOf(false)

    private var isRefreshing by mutableStateOf(false)

    // Current refresh job for cancellation
    private var refreshJob: Job? = null

    private var readingAhead: Job? = null

    // Reads are numbered as they begin. Actions on several containers end side by side and each
    // reads the list, so the one that comes in last need not be the newest
    private var lastLoad = 0
    private var lastRead = 0
    private var shownRead = 0

    val containerList: List<ContainerInfo>
        get() = _containers

    val containerCount by derivedStateOf { _containers.size }

    val runningCount by derivedStateOf {
        if (loaded) _containers.count { it.isRunning } else prefsManager.cachedRunningCount
    }

    /** The very first answer is still on its way. A later refresh leaves the page as it is. */
    val isFirstLoad get() = isRefreshing && !loaded

    /** Reads the list again, in place of a read that is still on its way. Returns at once. */
    fun fetchContainerList() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch { load() }
    }

    /** The same, and returns when the new list is in, or false when the backend gave none. */
    suspend fun reload(): Boolean {
        refreshJob?.cancel()
        return load()
    }

    private suspend fun load(): Boolean {
        val mine = ++lastLoad
        isRefreshing = true
        try {
            readList()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the containers we have
            Log.e(TAG, "Failed to fetch container list", e)
            return false
        } finally {
            // Unless another load took over, and the flag is its own to clear
            if (mine == lastLoad) isRefreshing = false
        }
    }

    private suspend fun readList() {
        val read = ++lastRead
        val result = withContext(Dispatchers.IO) { ContainerManager.listContainers() }
        if (read < shownRead) return
        shownRead = read
        updateState(result)
        Log.i(TAG, "Container list refreshed: ${result.size} containers, ${result.count { it.isRunning }} running")
    }

    /**
     * Updates the internal state and cache. Main-thread safe.
     */
    private fun updateState(result: List<ContainerInfo>) {
        ContainerOSInfoManager.endRuns(result.associate { it.name to it.pid })
        _containers = result
        loaded = true
        prefsManager.saveCachedContainers(result)
        prefsManager.cachedRunningCount = result.count { it.isRunning }

        // One reading ahead, so that the Panel opens with it. From then on the Panel reads for itself
        val running = result.filter { it.isRunning }
        if (readingAhead?.isActive != true && running.any { ContainerOSInfoManager.live[it.name]?.isOld != false }) {
            readingAhead = viewModelScope.launch { ContainerOSInfoManager.readAhead(running.map { it.name }, getApplication()) }
        }
    }

    /** The backend's scan, then a fresh list. The indicator is for the user's own pull. */
    suspend fun scan(showIndicator: Boolean) {
        if (showIndicator) isRefreshing = true
        try {
            // A change: scan rewrites pidfiles and unmounts orphans. The backend skips a container
            // that is in the middle of something. The list below is read whatever it did
            Root.change("${Constants.DROIDSPACES_BINARY_PATH} scan", LIFECYCLE_TIMEOUT_MS)
            readList()
        } catch (e: Exception) {
            Log.e(TAG, "Scan failed", e)
        } finally {
            if (showIndicator) isRefreshing = false
        }
    }

    /**
     * Alias for fetchContainerList() for semantic clarity.
     */
    fun refresh() = fetchContainerList()

    /** Somebody comes to the app, or back to it: containers may have stopped or restarted meanwhile. */
    fun startVisit() {
        ContainerOSInfoManager.startVisit()
        fetchContainerList()
    }

    init {
        // A swipe from recents ends this ViewModel and not always the process
        startVisit()
    }
}
