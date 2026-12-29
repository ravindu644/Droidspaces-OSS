package com.droidspaces.app.util

import android.content.Context
import android.util.Log
import com.droidspaces.app.R
import java.io.File
import java.io.IOException

/**
 * Runs the scripts that each do a whole job on a container: install, export, migrate, resize,
 * convert, uninstall. What they promise is written down in assets/operation.sh.
 */
object ContainerScripts {
    private const val BUSYBOX = Constants.BUSYBOX_BINARY_PATH
    private val SCRIPTS = listOf(
        "operation.sh", "install_container.sh", "export_container.sh", "sparsemgr.sh", "convert_rootfs.sh",
        "uninstall_container.sh", "tidy_container.sh", "check_storage.sh", "validate_rootfs.sh", "rootfs_jail.sh",
        "post_extract_fixes.sh"
    )

    // The script gets a signal first, so that it can clean up, and is only killed when that does not end it
    private const val TIDY_SECONDS = 120

    /**
     * The scripts in a folder of the app's own, never the cache: Android may empty that while an
     * install still needs its next script. Each is put in place with a rename, because a shell
     * reads its script piece by piece while it runs. One that is there already is left alone, so that
     * a phone without any space left can still uninstall a container.
     */
    @Synchronized
    private fun deploy(context: Context): File {
        val folder = File(context.filesDir, "scripts").apply { mkdirs() }
        SCRIPTS.forEach { name ->
            val file = File(folder, name)
            val script = context.assets.open(name).use { it.readBytes() }
            if (file.exists() && file.readBytes().contentEquals(script)) return@forEach
            val new = File(folder, "$name.new").apply { writeBytes(script) }
            if (!new.renameTo(file)) throw IOException("Could not put $name in place")
        }
        return folder
    }

    /**
     * Runs [script] on [container] and hands [output] each line as it comes. With a [log] the lines go to that
     * file as well, and keep going there when this app is killed; the script then runs to its end
     * and [follow] can pick it up.
     *
     * Throws an [IOException] when it never began: no root, or no room for the scripts.
     */
    suspend fun run(
        context: Context, container: String, script: String, args: List<String>, output: ScriptOutput, log: File? = null
    ) {
        val command = command(File(deploy(context), script).absolutePath, args, log?.absolutePath)
        Root.change(command, BULK_TIMEOUT_MS + 2 * TIDY_SECONDS * 1000L, container, output::line)
        if (!output.began && output.exitCode == null) throw IOException(context.getString(R.string.root_unavailable))
    }

    /** Runs a [script] that only answers a question, so it waits for no job. Throws when there is no room for the scripts. */
    suspend fun ask(context: Context, script: String, args: List<String>): RootResult =
        Root.read((listOf("sh", File(deploy(context), script).absolutePath) + args).joinToString(" ") { ContainerCommandBuilder.quote(it) })

    internal fun command(script: String, args: List<String>, log: String?, busybox: String = BUSYBOX): String {
        val quoted = (listOf(script) + args).joinToString(" ") { ContainerCommandBuilder.quote(it) }
        // A session of its own, so that the script can find everything it started
        val job = "{ $busybox timeout -k $TIDY_SECONDS ${BULK_TIMEOUT_MS / 1000} $busybox setsid sh $quoted 2>&1; echo \"[EXIT] \$?\"; }"
        // Without the trap, the first line after this app is gone ends tee, and then the script
        return if (log == null) job
        else "$job | (trap '' PIPE; exec $busybox tee -a ${ContainerCommandBuilder.quote(log)})"
    }

    /** Hands [output] everything in the [log] of a script that an earlier process of this app started on [container], until it ends. */
    suspend fun follow(container: String, log: File, output: ScriptOutput) {
        val file = ContainerCommandBuilder.quote(log.absolutePath)
        Root.change(
            "p=\$($BUSYBOX sed -n 's/^\\[PID] //p' $file | $BUSYBOX tail -n 1); $BUSYBOX tail -n +1 -f $file & t=\$!; " +
                // The pid may be someone else's by now, after a reboot most of all
                "while [ -n \"\$p\" ] && $BUSYBOX grep -q /files/scripts/ /proc/\$p/cmdline 2>/dev/null; do sleep 1; done; " +
                "sleep 2; kill \$t",
            BULK_TIMEOUT_MS, container, output::line
        )
    }
}

/** Takes a script's output apart: lines for the log go to [onLine], and what it says about itself is kept. */
class ScriptOutput(private val onLine: (Int, String) -> Unit) {
    /** The one plain reason a failed script ends with. */
    var reason: String? = null
        private set

    /** Null for a script that never got to its end, because something killed it or nothing ran it. */
    var exitCode: Int? = null
        private set

    val succeeded get() = exitCode == 0

    /** The first thing every script prints is its pid. */
    var began = false
        private set

    /** Said once the script has stopped the container. */
    var onStopped: () -> Unit = {}

    /** The distro's own name for itself, out of the archive that was just unpacked. */
    var onDistro: (String) -> Unit = {}

    fun line(raw: String) {
        val text = raw.substringAfter("] ", "")
        when (raw.substringBefore(' ')) {
            "[JOB]" -> {}
            "[PID]" -> began = true
            "[EXIT]" -> exitCode = text.toIntOrNull()
            "[FAILED]" -> reason = text
            "[STOPPED]" -> onStopped()
            "[DISTRO]" -> onDistro(text)
            else -> logLine(raw).let { (level, message) -> onLine(level, message) }
        }
    }
}

/**
 * A line with the level that whoever wrote it gave it: our scripts write [ERROR] and [WARN] in
 * front, the backend [-] and [!]. The words in it say nothing, "0 errors" is good news.
 */
fun logLine(line: String): Pair<Int, String> = when {
    line.startsWith("[ERROR] ") -> Log.ERROR to line.removePrefix("[ERROR] ")
    line.startsWith("[WARN] ") -> Log.WARN to line.removePrefix("[WARN] ")
    else -> when (AnsiColorParser.stripAnsi(line).take(4)) {
        "[-] " -> Log.ERROR
        "[!] " -> Log.WARN
        else -> Log.INFO
    } to line
}
