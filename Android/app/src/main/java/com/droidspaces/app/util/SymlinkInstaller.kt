package com.droidspaces.app.util

import com.topjohnwu.superuser.Shell

object SymlinkInstaller {

    /** Returns true if the symlink exists at the module system/bin path. */
    fun isSymlinkEnabled(): Boolean =
        Shell.cmd("test -L '${Constants.SYSTEM_BIN_SYMLINK_PATH}'").exec().isSuccess

    /** Creates system/bin dir, symlink, and sets permissions. Returns success. */
    suspend fun enable(): Boolean {
        val binDir = Constants.MODULE_SYSTEM_BIN_PATH
        val link = Constants.SYSTEM_BIN_SYMLINK_PATH
        val target = Constants.DROIDSPACES_BINARY_PATH

        Root.change("mkdir -p '$binDir'").takeIf { it.isSuccess } ?: return false
        Root.change("rm -f '$link'")
        Root.change("ln -sf '$target' '$link'").takeIf { it.isSuccess } ?: return false
        Root.change("chmod 755 '$link'")
        return true
    }

    /** Nukes the entire system/bin folder from the module. Returns success. */
    suspend fun disable(): Boolean =
        Root.change("rm -rf '${Constants.MODULE_SYSTEM_BIN_PATH}'").isSuccess
}
