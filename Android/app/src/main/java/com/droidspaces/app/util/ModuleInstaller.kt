package com.droidspaces.app.util

import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ModuleInstaller {
    private const val MODULE_PATH = "/data/adb/modules/droidspaces"

    // Same filesystem as the module, so the swap is a rename, and outside modules/, where
    // the root manager would take a leftover for a module.
    private const val NEW_PATH = "/data/adb/droidspaces.new"

    /**
     * The boot-module assets, staged in cacheDir. The new module is complete before the old
     * one goes: an install that is cut off must not leave the phone without one, or no
     * container starts at the next boot.
     */
    suspend fun install(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // The module carries the system/bin symlink, so replacing it removes the link.
            val wasSymlinkEnabled = SymlinkInstaller.isSymlinkEnabled()
            val staging = File(context.cacheDir, "boot-module-temp")
            try {
                staging.deleteRecursively()
                copyAssetDir(context.assets, "boot-module", staging)
                // Not cp -a: it would keep the app as the owner of scripts root runs at boot.
                val result = Root.change(
                    "{ rm -rf '$NEW_PATH' && mkdir -p '$NEW_PATH' '${MODULE_PATH.substringBeforeLast('/')}' && " +
                        "cp -rf ${ContainerCommandBuilder.quote(staging.absolutePath)}/* '$NEW_PATH/' && " +
                        "chmod 755 '$NEW_PATH'/*.sh && chmod 644 '$NEW_PATH'/*.prop '$NEW_PATH/sepolicy.rule' && " +
                        "test -f '$NEW_PATH/module.prop' -a -f '$NEW_PATH/sepolicy.rule' && sync && " +
                        "rm -rf '$MODULE_PATH' && mv '$NEW_PATH' '$MODULE_PATH'; } 2>&1",
                    BULK_TIMEOUT_MS // sync writes out whatever the whole device has waiting
                )
                check(result.isSuccess) { "Module install failed: ${result.errorText()}" }
            } finally {
                staging.deleteRecursively()
            }
            if (wasSymlinkEnabled) SymlinkInstaller.enable()
        }
    }

    /** An asset file, or an asset directory tree, copied to [dest]. */
    private fun copyAssetDir(assets: AssetManager, path: String, dest: File) {
        val children = assets.list(path).orEmpty()
        if (children.isEmpty()) {
            assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
            return
        }
        dest.mkdirs()
        children.forEach { copyAssetDir(assets, "$path/$it", File(dest, it)) }
    }
}
