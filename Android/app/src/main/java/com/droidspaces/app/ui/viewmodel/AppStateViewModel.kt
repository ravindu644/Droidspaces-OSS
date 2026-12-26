package com.droidspaces.app.ui.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.droidspaces.app.R
import com.droidspaces.app.util.AppUpdateChecker
import com.droidspaces.app.util.AppUpdateInfo
import com.droidspaces.app.util.BinaryInstaller
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.DroidspacesBackendStatus
import com.droidspaces.app.util.DroidspacesChecker
import com.droidspaces.app.util.ModuleInstaller
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.Root
import com.droidspaces.app.util.RootChecker
import com.droidspaces.app.util.RootStatus
import com.droidspaces.app.util.SystemInfoManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.droidspaces.app.util.HostCapabilities

/** The backend update the app starts by itself after an app update. */
enum class BackendUpdate { None, Running, Done, Failed }

/**
 * Root, the backend and its installation, for every screen. It outlives them, so going back to one
 * checks nothing again, and a new start shows the last known state until the first check is in.
 */
class AppStateViewModel(application: Application) : AndroidViewModel(application) {
    private val prefsManager = PreferencesManager.getInstance(application)

    // Backend status - persists across navigation
    // Explicit type annotation required for sealed class
    // Initialize with cached status to prevent UI glitches on boot
    var backendStatus: DroidspacesBackendStatus by mutableStateOf(
        prefsManager.cachedBackendStatus?.let { cached ->
            // Older builds cached Available as ""
            if (cached == "") DroidspacesBackendStatus.Available
            else DroidspacesBackendStatus.entries.firstOrNull { it.name == cached }
        } ?: DroidspacesBackendStatus.Checking
    )
        private set

    // Track if initial check has been completed (persists across navigation)
    var hasCompletedInitialCheck by mutableStateOf(prefsManager.cachedBackendStatus != null)
        private set

    // Root access status - initialize with cached status
    var rootStatus: RootStatus by mutableStateOf(
        if (prefsManager.rootAvailable) RootStatus.Granted else RootStatus.Denied
    )
        private set

    // Current refresh job for cancellation
    private var refreshJob: Job? = null

    // Runs from the first ring to the last word on the update. Until it ends, it alone sets
    // backendUpdate: a check that comes in between finds a working backend and would say Ready
    private var updateJob: Job? = null
    private val isUpdating get() = updateJob?.isActive == true

    // The installation, as its page shows it
    var isInstalling by mutableStateOf(false)
        private set
    var isInstallSuccess by mutableStateOf(false)
        private set
    var installErrorMessage by mutableStateOf<String?>(null)
        private set
    var isInstallingModule by mutableStateOf(false)
        private set
    var installRebootRecommended by mutableStateOf(false)
        private set

    // Changes with every install of the app, also one of the same version
    private val apkId = application.packageManager.getPackageInfo(application.packageName, 0).lastUpdateTime.toString()

    // A new app brings a new backend, so the first thing shown is Updating. The first check
    // starts the update, or takes this back if there is nothing to do.
    var backendUpdate by mutableStateOf(
        if (prefsManager.isSetupCompleted && isBackendAvailable && prefsManager.backendApk != apkId) BackendUpdate.Running
        else BackendUpdate.None
    )
        private set

    /**
     * This APK's backend has not been in place yet. The installer and the converter run on
     * its BusyBox, so they wait for it. Once it has been, a backend that differs is one
     * somebody put there by hand, and it is left alone.
     */
    val needsBackendUpdate: Boolean
        get() = backendUpdate == BackendUpdate.Running || prefsManager.backendApk != apkId

    fun checkBackendStatus(force: Boolean = false) {
        if (hasCompletedInitialCheck && !force) return

        refreshJob?.cancel()

        refreshJob = viewModelScope.launch {
            val previousStatus = backendStatus
            try {
                val status = withContext(Dispatchers.IO) {
                    DroidspacesChecker.checkBackendStatus()
                }

                val finalStatus = if (status == DroidspacesBackendStatus.Available) {
                    val updateAvailable = withContext(Dispatchers.IO) {
                        DroidspacesChecker.checkUpdateAvailable(getApplication())
                    }
                    if (updateAvailable) DroidspacesBackendStatus.UpdateAvailable else DroidspacesBackendStatus.Available
                } else {
                    status
                }

                if (finalStatus != previousStatus) {
                    backendStatus = finalStatus
                }
                if (finalStatus == DroidspacesBackendStatus.Available) prefsManager.backendApk = apkId
                if (!isInstalling && !isUpdating) {
                    if (finalStatus == DroidspacesBackendStatus.UpdateAvailable) {
                        if (needsBackendUpdate && backendUpdate != BackendUpdate.Failed && prefsManager.isSetupCompleted) updateBackend()
                    } else if (backendUpdate != BackendUpdate.Done) {
                        backendUpdate = BackendUpdate.None
                    }
                }

                hasCompletedInitialCheck = true

                // Only cache non-Checking statuses to prevent UI glitches
                if (finalStatus != DroidspacesBackendStatus.Checking)
                    prefsManager.cachedBackendStatus = finalStatus.name
            } catch (e: CancellationException) {
                // A newer check took over, and it has the answer
                throw e
            } catch (e: Exception) {
                if (previousStatus != DroidspacesBackendStatus.NotInstalled) {
                    backendStatus = DroidspacesBackendStatus.NotInstalled
                }
                hasCompletedInitialCheck = true
                if (!isInstalling && !isUpdating) backendUpdate = BackendUpdate.None
            }
        }
    }

    /** Tried once per start of the app: after a failure the card asks for a tap. */
    private fun updateBackend() {
        backendUpdate = BackendUpdate.Running
        updateJob = viewModelScope.launch {
            // Long enough to be read, also when the update takes no time
            val shown = launch { delay(1500) }
            performInstallation()
            shown.join()
            // The check of what is in place now, so that nothing it finds changes the card afterwards
            refreshJob?.join()
            backendUpdate = if (isInstallSuccess) BackendUpdate.Done else BackendUpdate.Failed
            // The card says so for a moment. A reboot it asks for stays on it.
            if (isInstallSuccess && !installRebootRecommended) {
                delay(4000)
                backendUpdate = BackendUpdate.None
            }
        }
    }

    /**
     * Puts the other build of the backend in place, after [PreferencesManager.treatAs64Bit] changed.
     * Not while an update runs: that one may have copied the old build already.
     */
    fun replaceBackendArch() {
        // What is in place came from this APK, so it is ours to replace. One that already
        // differed was put there by hand, and stays.
        if (backendStatus == DroidspacesBackendStatus.Available) prefsManager.backendApk = null
        // Only its last word on the card can still be up, and the new update waits for no word
        updateJob?.cancel()
        backendUpdate = BackendUpdate.None
        checkBackendStatus(force = true)
    }

    /**
     * Reset state for post-installation refresh.
     * This forces a new check on next composition.
     */
    fun resetForPostInstallation() {
        hasCompletedInitialCheck = false
        // What is known stands until the new answer is in
        if (!isBackendAvailable) backendStatus = DroidspacesBackendStatus.Checking
        // Clear version cache to force refresh after backend installation/update
        SystemInfoManager.resetCache()
    }

    /**
     * Installs or updates the backend. Drives the install* state above.
     *
     * Guards against a concurrent run only, not a repeat one. This ViewModel is shared
     * across the nav graph, so its state outlives the installation screen; short-circuiting
     * on a previous success made "Reinstall Backend" a no-op every time after the first,
     * showing the earlier run's completed screen without copying anything. The screen is
     * popped when it is left, so arriving here always means someone asked for an install.
     *
     * Every field is cleared up front rather than left to be overwritten, so a retry after
     * a failure does not render the previous error alongside the new result. The reboot stays
     * recommended: a second install finds the rules of the first, which are not loaded yet.
     */
    private suspend fun performInstallation() {
        if (isInstalling) return
        isInstalling = true

        isInstallingModule = false
        isInstallSuccess = false
        installErrorMessage = null

        val context = getApplication<Application>()

        val whichBackendMode = withContext(Dispatchers.IO) {
            SystemInfoManager.getBackendMode(context)
        }
        val wasDaemon = whichBackendMode == "DAEMON"

        // Before the new module brings its own
        val sepolicyExists = withContext(Dispatchers.IO) {
            Shell.cmd("test -f ${Constants.MAGISK_MODULE_PATH}/sepolicy.rule").exec().isSuccess
        }
        if (!sepolicyExists) {
            installRebootRecommended = true
        }

        // Step 1: Install binaries (atomic mv to canonical path)
        val binaryResult = BinaryInstaller.install(context)
        binaryResult.fold(
            onSuccess = {
                if (wasDaemon) {
                    BinaryInstaller.signalDaemon()
                }
                // Step 2: Install module, which keeps the symlink setting
                isInstallingModule = true
                val moduleResult = ModuleInstaller.install(context)
                moduleResult.fold(
                    onSuccess = {
                        val daemonFileExists = withContext(Dispatchers.IO) {
                            Shell.cmd("test -f '${Constants.DAEMON_MODE_FILE}'").exec().isSuccess
                        }
                        if (!daemonFileExists) {
                            PreferencesManager.getInstance(context).setDaemonModeEnabled(true)
                        }
                        // Ask the fresh backend what this kernel can do, so the
                        // success screen can say so before the user moves on.
                        HostCapabilities.refresh(context)
                        isInstallSuccess = true
                        prefsManager.backendApk = apkId
                        isInstalling = false
                        isInstallingModule = false
                        resetForPostInstallation()
                        checkBackendStatus(force = true)
                    },
                    onFailure = { error ->
                        installErrorMessage = error.message ?: context.getString(R.string.module_installation_failed)
                        isInstalling = false
                        isInstallingModule = false
                        resetForPostInstallation()
                        checkBackendStatus(force = true)
                    }
                )
            },
            onFailure = { error ->
                installErrorMessage = error.message ?: context.getString(R.string.binary_installation_failed)
                isInstalling = false
                resetForPostInstallation()
                checkBackendStatus(force = true)
            }
        )
    }

    /** For the installer's page. The work outlives it, as a light or dark switch builds a new one. */
    fun install() {
        if (isInstalling) return
        viewModelScope.launch {
            performInstallation()
            // It came before the update the app starts by itself. That one would now run over the
            // page that says why this one failed.
            if (!isInstallSuccess && backendUpdate == BackendUpdate.Running) backendUpdate = BackendUpdate.Failed
        }
    }

    /**
     * Check if backend is available (working or update available).
     */
    val isBackendAvailable: Boolean
        get() = backendStatus == DroidspacesBackendStatus.Available ||
                backendStatus == DroidspacesBackendStatus.UpdateAvailable

    /**
     * Check root access status.
     */
    fun checkRootStatus() {
        viewModelScope.launch {
            rootStatus = withContext(Dispatchers.IO) {
                RootChecker.checkRootAccess()
            }
            prefsManager.rootAvailable = rootStatus == RootStatus.Granted
        }
    }

    /**
     * Check if root is available.
     */
    val isRootAvailable: Boolean
        get() = rootStatus == RootStatus.Granted

    // Latest GitHub release, or null when the check is off, offline, or failed.
    var appUpdate: AppUpdateInfo? by mutableStateOf(null)
        private set

    fun checkAppUpdate() {
        if (!prefsManager.checkAppUpdates) {
            appUpdate = null
            return
        }
        viewModelScope.launch {
            appUpdate = withContext(Dispatchers.IO) {
                AppUpdateChecker.fetchLatest(getApplication())
            }
        }
    }

    init {
        // Check root status on initialization
        checkRootStatus()
        checkAppUpdate()
    }
}

