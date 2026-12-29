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
    // A plain sync Handler on purpose: every line and the summary go through it, and
    // Dispatchers.Main is an async Handler on API 28+, which may jump a frame's
    // sync barrier and land the summary above lines still queued behind it.
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Execute a container command with real-time output streaming.
     *
     * Each line from the binary appears in the terminal as it's printed. The coroutine
     * waits until the process exits or [LIFECYCLE_TIMEOUT_MS] kills it, which reads as a failure
     * with exit code -1.
     *
     * Final log lines ("Command executed", operationCompletedMessage) are posted via
     * Handler.post() - which enqueues them AFTER every line already posted to the main
     * thread's message queue. This guarantees they always appear at the bottom.
     *
     * @param operationCompletedMessage Optional message to log after success.
     *        Logged in guaranteed order after all binary output, before the function returns.
     *        Pass null to skip (e.g. for internal checks).
     * @param skipSummary Says nothing of our own when it worked, for a log that is only what the
     *        backend printed. A failure still says its exit code: a timeout prints nothing else.
     * @param container The one it changes, see [RootExec.change].
     */
    suspend fun executeCommand(
        command: String,
        operation: String, // "start", "stop", "restart", "check"
        logger: ViewModelLogger,
        skipHeader: Boolean = false,
        skipSummary: Boolean = false,
        operationCompletedMessage: String? = null,
        container: String = ""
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
                    val (level, message) = logLine(s)
                    logger.logImmediate(level, message)
                    lastLineWasEmpty.set(false)
                }
            }

            val result = Root.change("$command 2>&1", LIFECYCLE_TIMEOUT_MS, container) { line -> mainHandler.post { show(line) } }

            // Lines may still be queued on the main looper when the command has ended.
            // A post through the same Handler lands behind every one of them, so the
            // summary stays last.
            suspendCancellableCoroutine<Unit> { continuation ->
                mainHandler.post {
                    if (result.isSuccess && skipSummary) {
                        continuation.resume(Unit)
                        return@post
                    }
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
            Log.e("ContainerOperationExecutor", "Could not run $operation", e)
            logger.e("The command could not be run: ${e.message}")
            false
        }
    }
}
