package com.droidspaces.app.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.droidspaces.app.MainActivity
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class RootStatus {
    Checking,
    Granted,
    Denied
}

object RootChecker {
    /** Runs a command as root, which asks the root manager on first use. */
    suspend fun checkRootAccess(): RootStatus = withContext(Dispatchers.IO) {
        if (Shell.cmd("id").exec().isSuccess && Shell.isAppGrantedRoot() == true) RootStatus.Granted
        else RootStatus.Denied
    }

    /** libsu keeps the shell it first got for as long as the process lives, so after a no only a new process can ask again. */
    fun restartApp(context: Context) {
        context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }
}

