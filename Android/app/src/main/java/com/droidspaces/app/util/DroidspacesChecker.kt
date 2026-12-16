package com.droidspaces.app.util

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

enum class DroidspacesBackendStatus { Checking, Available, UpdateAvailable, NotInstalled, ModuleMissing }

object DroidspacesChecker {
    private const val DROIDSPACES_BINARY_PATH = Constants.DROIDSPACES_BINARY_PATH
    private const val BUSYBOX_BINARY_PATH = Constants.BUSYBOX_BINARY_PATH
    private const val MAGISK_MODULE_PATH = "/data/adb/modules/droidspaces"
    private const val MODULE_PROP_PATH = "$MAGISK_MODULE_PATH/module.prop"

    /**
     * Check if Magisk module is installed.
     * Returns true if both module directory and module.prop exist.
     *
     * Performance: ~10-20ms (runs in background, never blocks UI)
     */
    private suspend fun checkModuleInstalled(): Boolean = withContext(Dispatchers.IO) {
        Shell.cmd("test -d '$MAGISK_MODULE_PATH' && test -f '$MODULE_PROP_PATH'").exec().isSuccess
    }

    /**
     * Check if both droidspaces and busybox binaries are available and executable (non-blocking).
     * Returns status without blocking the calling thread.
     *
     * Performance: ~10-50ms (runs in background, never blocks UI)
     */
    suspend fun checkBackendStatus(): DroidspacesBackendStatus = withContext(Dispatchers.IO) {
        if (!checkModuleInstalled()) {
            return@withContext DroidspacesBackendStatus.ModuleMissing
        }

        fun checkBinary(binaryPath: String) =
            Shell.cmd("test -f '$binaryPath' -a -x '$binaryPath'").exec().isSuccess

        if (checkBinary(DROIDSPACES_BINARY_PATH) && checkBinary(BUSYBOX_BINARY_PATH))
            DroidspacesBackendStatus.Available
        else
            DroidspacesBackendStatus.NotInstalled
    }

    /**
     * Get droidspaces version by executing 'droidspaces version' command (non-blocking).
     * Returns version string or null if unavailable.
     *
     * Performance: ~10-50ms (runs in background, never blocks UI)
     */
    suspend fun getDroidspacesVersion(): String? = withContext(Dispatchers.IO) {
        val result = Shell.cmd("$DROIDSPACES_BINARY_PATH version 2>&1").exec()
        if (result.isSuccess) result.out.firstOrNull()?.trim() else null
    }

    /**
     * Check if backend update is available: one hash over the installed droidspaces and
     * busybox, read in that order, against the same over this APK's copies. BinaryInstaller
     * installs both, and a release can change BusyBox alone (the installer's jail runs its
     * ash). A missing file gives a hash that differs, which is the right answer too.
     *
     * The boot module goes in after them, so its files count as well, or an update that
     * got no further than the binaries would pass for a complete one. Not module.prop: the
     * module writes its state into the description there.
     *
     * Performance: ~50-200ms (reads the files and calculates hashes)
     */
    suspend fun checkUpdateAvailable(context: Context): Boolean = withContext(Dispatchers.IO) {
        val module = context.assets.list("boot-module").orEmpty().filter { it != "module.prop" }.sorted()
        val paths = listOf(DROIDSPACES_BINARY_PATH, BUSYBOX_BINARY_PATH) + module.map { "$MAGISK_MODULE_PATH/$it" }
        val installed = Shell.cmd("cat ${paths.joinToString(" ")} 2>/dev/null | md5sum | cut -d' ' -f1").exec()
        if (!installed.isSuccess || installed.out.isEmpty()) return@withContext false
        val arch = DeviceArch.suffix(context)
        val assetHash = try {
            val md5 = MessageDigest.getInstance("MD5")
            val assets = listOf("binaries/droidspaces-$arch", "binaries/busybox-$arch") + module.map { "boot-module/$it" }
            for (name in assets) {
                context.assets.open(name).use { md5.update(it.readBytes()) }
            }
            md5.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            return@withContext false
        }
        installed.out[0].trim() != assetHash
    }

}

