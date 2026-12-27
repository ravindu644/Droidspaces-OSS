package com.droidspaces.app.ui.terminal

import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.ContainerCommandBuilder
import com.droidspaces.app.util.ContainerUsersManager
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient

/**
 * Creates a [TerminalSession] that opens a shell inside a Droidspaces container, or attaches to
 * its console.
 *
 * ── How TerminalSession passes args to execvp ────────────────────────────────
 *
 * termux.c JNI creates:  execvp(shellPath, argv)
 * where argv IS the Java args array - shellPath is NOT prepended as argv[0].
 *
 * Therefore args[0] MUST be the shell path (argv[0] convention), otherwise:
 *   args = ["-c", "cmd"]  →  execvp(sh, ["-c", "cmd"])
 *   shell sees argv[0]="-c" (its own name), treats "cmd" as a script FILE path
 *   → error: "c: cmd: No such file or directory"   ← exactly what we saw
 *
 * Correct:
 *   args = ["/system/bin/sh", "-c", "cmd"]  →  execvp(sh, ["sh", "-c", "cmd"])
 *   shell sees argv[0]="sh", argv[1]="-c", argv[2]="cmd"  ← works correctly
 *
 * ── Working command (confirmed on device) ───────────────────────────────────
 *
 *   sh -c "su -c 'droidspaces -n "Name" enter user'"
 *
 * Mapped to TerminalSession:
 *   shell = "/system/bin/sh"
 *   args  = ["/system/bin/sh", "-c", "su -c 'droidspaces -n \"Name\" enter user'"]
 */
object DroidspacesTerminalSession {

    // Container names allow letters, digits, spaces, '_', '.', '-' (mirrors
    // ValidationUtils.validateContainerName), none are shell metacharacters, so
    // a validated name is safe inside the "..." payload. A username comes from
    // the container's /etc/passwd. ContainerUsersManager already drops unsafe
    // ones, and it is checked here again, where it reaches the shell.
    private val SAFE_NAME = Regex("^[a-zA-Z0-9_\\s.-]+$")
    private val SAFE_USER = ContainerUsersManager.SAFE_USER

    fun create(
        sessionClient: TerminalSessionClient,
        containerName: String?,
        containerUser: String? = null,
    ): TerminalSession {
        val safeName = containerName?.takeIf { SAFE_NAME.matches(it) }
        // No container, or a name carrying shell metacharacters: a bare root shell
        // rather than an injectable payload. A username with metacharacters falls
        // back to root the same way. safeName cannot hold " ' $ or `, the escape is
        // belt-and-suspenders.
        val shArg = if (safeName == null) "su" else {
            val user = containerUser?.takeIf { SAFE_USER.matches(it) } ?: "root"
            "su -c 'droidspaces -n \"${safeName.replace("\"", "\\\"")}\" enter $user'"
        }
        return session(sessionClient, shArg)
    }

    /**
     * The container's own console. The command ends by itself, saying why, when the container
     * stops. [DETACH] leaves it and the container keeps running.
     */
    fun createConsole(sessionClient: TerminalSessionClient, containerName: String): TerminalSession {
        val command = "${Constants.DROIDSPACES_BINARY_PATH} --name=${ContainerCommandBuilder.quote(containerName)} console"
        return session(sessionClient, "su -c ${ContainerCommandBuilder.quote(command)}")
    }

    /** Ctrl+Alt+Q, in one write: the backend looks for both bytes at the start of what it reads. */
    const val DETACH = "\u001b\u0011"

    private fun session(sessionClient: TerminalSessionClient, shArg: String) = TerminalSession(
        /* shell      = */ "/system/bin/sh",
        /* workingDir = */ "/sdcard",
        // args[0] MUST be the shell path - the JNI uses args directly as argv,
        // it does NOT prepend shellPath as argv[0].
        /* args       = */ arrayOf("/system/bin/sh", "-c", shArg),
        /* env        = */ buildEnv().toTypedArray(),
        /* rows       = */ TerminalEmulator.DEFAULT_TERMINAL_TRANSCRIPT_ROWS,
        /* client     = */ sessionClient,
    )

    private fun buildEnv(): List<String> {
        val systemPath = System.getenv("PATH") ?: "/sbin:/system/bin:/system/xbin"
        val env = mutableListOf(
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=C.UTF-8",
            "HOME=/root",
            "PATH=${Constants.INSTALL_PATH}:$systemPath",
            "EXTERNAL_STORAGE=${System.getenv("EXTERNAL_STORAGE") ?: "/sdcard"}",
        )
        listOf(
            "ANDROID_ART_ROOT", "ANDROID_DATA", "ANDROID_I18N_ROOT",
            "ANDROID_ROOT", "ANDROID_RUNTIME_ROOT", "ANDROID_TZDATA_ROOT",
        ).forEach { key ->
            System.getenv(key)?.let { env.add("$key=$it") }
        }
        return env
    }
}
