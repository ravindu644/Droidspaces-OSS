package com.droidspaces.app.util

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Executes container operations (start/stop/restart) with real-time output streaming.
 *
 * The command runs in its own root process ([Root]), so a stuck one costs its timeout
 * and nothing else. Each line of output is posted to the main thread as it arrives and
 * goes to the logger via logImmediate() - no coroutines, no detached scopes, no races.
 *
 * Flow: Binary stdout → RootExec's onLine [IO thread] → Handler.post → logImmediate() → TerminalConsole
 */
object ContainerOperationExecutor {
    // Pre-compiled error pattern for efficient matching
    private val errorPattern = Regex("""(?i)(error|failed|fail)""")

    // A plain sync Handler on purpose: every line and the summary go through it, and
    // Dispatchers.Main is an async Handler on API 28+, which may jump a frame's
    // sync barrier and land the summary above lines still queued behind it.
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Execute a container command with real-time output streaming.
     *
     * Each line from the binary appears in the terminal as it's printed. The coroutine
     * waits until the process exits or [timeoutMs] kills it, which reads as a failure
     * with exit code -1.
     *
     * Final log lines ("Command executed", operationCompletedMessage) are posted via
     * Handler.post() - which enqueues them AFTER every line already posted to the main
     * thread's message queue. This guarantees they always appear at the bottom.
     *
     * @param operationCompletedMessage Optional message to log after success.
     *        Logged in guaranteed order after all binary output, before the function returns.
     *        Pass null to skip (e.g. for internal checks).
     * @param timeoutMs What the command may take: [LIFECYCLE_TIMEOUT_MS] for the backend's
     *        own commands, [BULK_TIMEOUT_MS] for a script that walks a whole rootfs.
     */
    suspend fun executeCommand(
        command: String,
        operation: String, // "start", "stop", "restart", "check"
        logger: ViewModelLogger,
        skipHeader: Boolean = false,
        operationCompletedMessage: String? = null,
        timeoutMs: Long = LIFECYCLE_TIMEOUT_MS
    ) = withContext(Dispatchers.IO) {
        try {
            if (!skipHeader) {
                logger.i("Starting $operation operation...")
                logger.i("Command: $command")
                logger.i("")
            }

            val lastLineWasEmpty = java.util.concurrent.atomic.AtomicBoolean(false)

            fun show(s: String) {
                val trimmed = s.trim()
                if (trimmed.isEmpty()) {
                    logger.logImmediate(Log.INFO, "")
                    lastLineWasEmpty.set(true)
                } else {
                    if (errorPattern.containsMatchIn(trimmed)) {
                        logger.logImmediate(Log.ERROR, s)
                    } else {
                        logger.logImmediate(Log.INFO, s)
                    }
                    lastLineWasEmpty.set(false)
                }
            }

            val result = Root.change("$command 2>&1", timeoutMs) { line -> mainHandler.post { show(line) } }

            // Lines may still be queued on the main looper when the command has ended.
            // A post through the same Handler lands behind every one of them, so the
            // summary stays last.
            suspendCancellableCoroutine<Unit> { continuation ->
                mainHandler.post {
                    if (!lastLineWasEmpty.get()) {
                        logger.logImmediate(Log.INFO, "")
                    }
                    if (result.isSuccess) {
                        logger.logImmediate(Log.INFO, "Command executed (exit code: ${result.code})")
                        if (operationCompletedMessage != null) {
                            logger.logImmediate(Log.INFO, "")
                            logger.logImmediate(Log.INFO, operationCompletedMessage)
                        }
                    } else {
                        logger.logImmediate(Log.ERROR, "Command failed (exit code: ${result.code})")
                    }
                    continuation.resume(Unit)
                }
            }

            result.isSuccess
        } catch (e: Exception) {
            // The screen that asked is gone, so nothing is left to log to
            if (e is CancellationException) throw e
            logger.e("Exception executing command: ${e.message}")
            logger.e(e.stackTraceToString())
            false
        }
    }
}
