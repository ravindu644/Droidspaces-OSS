package com.droidspaces.app.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

const val TIMED_OUT = -1

// What a shell returns for a command it cannot find
const val NO_ROOT = 127

// A read asks the daemon, a monitor or a tool inside a container. Each answers in well under
// a second (show --json sleeps 250 ms for its CPU sample), so past this it is stuck
const val READ_TIMEOUT_MS = 15_000L

// A small change: a mkdir, a symlink, a flag file, the boot module's own files, a
// daemon-reload in a container. None of them moves real data, so past a minute it is stuck
const val CHANGE_TIMEOUT_MS = 60_000L

// The backend's own commands: start, stop, restart, scan, check. A stop alone waits 15 s for
// init, 5 s after its SIGKILL and 5 s for the monitor's helpers before it unmounts; a start
// waits up to 30 s for the boot
const val LIFECYCLE_TIMEOUT_MS = 5 * 60_000L

// A whole rootfs through tar, mkfs, resize2fs or rm, and the sync after one, all at the
// storage's own speed: hours on an SD card. No honest run comes near this, it only frees
// the lane from a command that is truly stuck
const val BULK_TIMEOUT_MS = 6 * 60 * 60_000L

// How often a running command's pipes and exit are looked at
private const val POLL_MS = 10L

// The shell's pid is its first line, a moment after it starts. Waited for before a kill
private const val PID_WAIT_MS = 1_000L

// The kill helper is one more root process on a system that is already stuck
private const val KILL_TIMEOUT_MS = 5_000L

data class RootResult(val code: Int, val out: List<String>, val err: List<String>) {
    val isSuccess get() = code == 0
    val timedOut get() = code == TIMED_OUT

    /** What a failed root command said, or its exit code when it said nothing. */
    fun errorText(): String =
        (out + err).joinToString("\n").trim().ifEmpty { "Unknown error (exit code: $code)" }
}

// The one root runner for every command that can block or that changes something. The global
// mount namespace, like the libsu shell DroidspacesApplication builds for the quick reads
val Root = RootExec { ProcessBuilder("su", "--mount-master", "-c", it).start() }

/*
 * Root commands, so that one stuck command can never freeze the app (issue #359):
 * - every call runs in its own su process, which ends with it;
 * - every call has a timeout, and a timeout kills the shell and everything under it, not
 *   only the su client. A command the droidspaces client handed to the daemon is not under
 *   it: the daemon ends its own copy when our client's socket closes, and what already runs
 *   inside a container is left to finish;
 * - commands that change something queue in order, one lane per container and one for the host,
 *   so containers start, stop and restart side by side. A timeout kills its command and frees
 *   the lane;
 * - reads never wait on a lane, and a read whose caller is cancelled is killed.
 *
 * The pipes are polled, never read blocking: a daemon a command forks can hold them open for
 * hours, and a blocked read cannot be interrupted.
 *
 * [launch] starts `sh -c SCRIPT` as root. Each script prints its shell's pid first: with Magisk
 * the root shell is not our child, so its pid is the only handle on it.
 *
 * The same design as USB Arsenal's RootExec, without the streams nothing here needs.
 */
class RootExec(private val launch: (String) -> Process) {
    private val lanes = ConcurrentHashMap<String, Mutex>()

    private fun lane(container: String) = lanes.getOrPut(container) { Mutex() }

    suspend fun read(cmd: String, timeoutMs: Long = READ_TIMEOUT_MS) = run(cmd, timeoutMs, null)

    /*
     * [container] is the one this changes, and nothing else changes it meanwhile. Without a name
     * the change is one to the host. The backend itself guards what containers share.
     *
     * [onLine] gets each line of stdout as it arrives, for a caller that shows the output live.
     *
     * Once asked for, a change happens: its caller going away neither drops it from the queue
     * nor cuts it short, only its deadline does. That is what the shared shell did, and the
     * screens start changes from composition scopes: a switch flipped just before leaving
     * Settings must still be written, and a start, an extraction or a migrate killed halfway
     * because the activity was destroyed leaves more behind than one that ends.
     */
    suspend fun change(
        cmd: String, timeoutMs: Long = CHANGE_TIMEOUT_MS, container: String = "", onLine: ((String) -> Unit)? = null
    ) = withContext(NonCancellable) { lane(container).withLock { run(cmd, timeoutMs, onLine) } }

    private suspend fun run(cmd: String, timeoutMs: Long, onLine: ((String) -> Unit)?): RootResult = withContext(Dispatchers.IO) {
        val p = try {
            launch("echo $$; $cmd")
        } catch (e: IOException) {
            // No su at all is how KernelSU says no: it hides su from apps it has not granted root
            return@withContext RootResult(NO_ROOT, emptyList(), listOfNotNull(e.message))
        }
        p.outputStream.close()
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        // Lines handed to onLine so far. The pid line is not output
        var shown = 1
        fun pump() {
            val before = out.size()
            p.inputStream.pumpInto(out, buf)
            p.errorStream.pumpInto(err, buf)
            if (onLine == null || out.size() == before) return
            // ponytail: splits the whole output again on every new chunk, fine for a start
            // or an export log; track a byte offset if a command ever prints megabytes
            val whole = out.toString(Charsets.UTF_8.name()).substringBeforeLast('\n', "").split('\n')
            while (shown < whole.size) onLine(whole[shown++])
        }
        // The shell's pid, the first line. Under Magisk the shell is not our child, so a kill
        // before that line came would free the lane while the command runs on: wait for it
        suspend fun pid(): Int {
            repeat((PID_WAIT_MS / POLL_MS).toInt()) {
                pump()
                out.lines().firstOrNull()?.toIntOrNull()?.let { return it }
                if (!p.isAlive) return 0
                delay(POLL_MS)
            }
            return 0
        }
        val code = try {
            withTimeoutOrNull(timeoutMs) {
                while (p.isAlive) {
                    pump()
                    delay(POLL_MS)
                }
                p.exitValue()
                // The deadline runs on the app's clock, which keeps counting while Android has
                // the app frozen in the cache: a command that ended meanwhile did not time out
            } ?: if (p.isAlive) TIMED_OUT.also { kill(p, pid()) } else p.exitValue()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { kill(p, pid()) }
            throw e
        }
        // Once the shell has exited, what is still in the pipes is the rest of its output
        pump()
        val lines = out.lines()
        // A last line with no newline never counted as whole above
        if (onLine != null) while (shown < lines.size) onLine(lines[shown++])
        RootResult(code, lines.drop(1), err.lines())
    }

    /*
     * As root: stop each process before touching its children, so nothing in the tree can fork
     * a replacement, then kill the stopped tree. The client goes last.
     * ponytail: under Magisk the su client can outlive its shell by a moment, so a pid freed in
     * that moment could be reused; a pid file descriptor (pidfd) closes the gap if it ever bites
     */
    private fun kill(p: Process, pid: Int) {
        if (!p.isAlive) return
        if (pid > 0) {
            try {
                launch("k() { kill -STOP $1; for c in $(pgrep -P $1); do k \$c; done; kill -9 $1; }; k $pid")
                    .waitFor(KILL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: IOException) {
            }
        }
        p.destroyForcibly()
    }
}

// Reads only what is already there, so it never blocks. destroyForcibly() closes the pipes after a kill
private fun InputStream.pumpInto(to: ByteArrayOutputStream, buf: ByteArray) {
    runCatching { while (available() > 0) to.write(buf, 0, read(buf).takeIf { it > 0 } ?: break) }
}

private fun ByteArrayOutputStream.lines() = toString(Charsets.UTF_8.name()).lines().dropLastWhile(String::isEmpty)
