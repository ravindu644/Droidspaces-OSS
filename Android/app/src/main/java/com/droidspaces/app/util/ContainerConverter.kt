package com.droidspaces.app.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Converts an installed container between privileged and unprivileged: its rootfs is
 * shifted by convert_rootfs.sh and container.config says which side it is on.
 *
 * The order of the two is the safety. The backend refuses a shifted rootfs without
 * the key and an unshifted one with it, so:
 *
 *  - to unprivileged, the rootfs is shifted first and the key written last;
 *  - to privileged, the key is cleared first and the rootfs shifted back last.
 *
 * Whatever stops in between leaves a container that does not start, never one that
 * runs a rootfs on the wrong side. Once it has begun it runs to the end even when the
 * screen that asked is gone: a conversion cut off between its steps is exactly the
 * half state the order exists to make harmless, and there is no reason to cause one.
 */
object ContainerConverter {
    /** How long the script's own checks may keep refusing after `stop` before that is the answer. */
    private const val RELEASE_WAIT_MS = 10_000

    suspend fun convert(
        context: Context,
        container: ContainerInfo,
        toUnprivileged: Boolean,
        logger: ViewModelLogger
    ): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        var script: File? = null
        try {
            logger.i("Converting ${container.name} to ${if (toUnprivileged) "an unprivileged" else "a privileged"} container...")

            // container.config is the only record of where the rootfs is.
            val rootfsPath = ContainerManager.readRootfsPath(container.name)
            if (rootfsPath == null) {
                logger.e("Could not read rootfs_path from ${container.name}'s container.config")
                return@withContext false
            }

            val quote = ContainerCommandBuilder::quote

            // Asked before the stop, so a container that cannot be converted keeps running.
            // Of the rootfs itself: use_sparse_image is the app's key, and an image started
            // from the command line has none. Volatile mode would get past the folder, but
            // only until it is turned off, so it does not count.
            if (toUnprivileged && Root.read("[ -d ${quote(rootfsPath)} ]").isSuccess) {
                StorageChecker.closedFolder(rootfsPath.substringBeforeLast('/'))?.let {
                    // Short lines: the log does not wrap.
                    logger.e("Its root could not enter $it")
                    logger.e("once it is an ordinary user. Nothing was changed.")
                    logger.e("Migrate it to a sparse image, then convert.")
                    return@withContext false
                }
            }

            // No answer is not "stopped", and what follows rewrites every owner in the
            // rootfs: try the stop then, which fails when there is nothing to stop.
            if (ContainerManager.checkContainerStatus(container.name)?.first != false) {
                logger.i("Stopping the container...")
                // The stop's own output is the backend's, not this job's: only a failure shows it
                val stopped = Root.change("${ContainerCommandBuilder.buildStopCommand(container)} 2>&1", LIFECYCLE_TIMEOUT_MS)
                if (!stopped.isSuccess) {
                    // The output when there is some, the exit code when there is none
                    stopped.errorText().lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { logger.e(it) }
                    logger.e("The container could not be stopped. Nothing was changed.")
                    return@withContext false
                }
                // `stop` returns when init has exited, the monitor unmounts the rootfs after that.
                delay(1000)
            }

            // Everything that can refuse comes before the first write, so a refusal
            // really changes nothing: the script on disk, and its own checks. It will
            // not touch an image that is still attached, and `stop` returns before the
            // monitor has let go of one, so that answer gets a little time to change.
            val deployed = ContainerInstaller.deployAsset(context, "convert_rootfs.sh")
            script = deployed
            val check = "${quote(deployed.absolutePath)} check ${Constants.IDMAP_BASE} ${quote(rootfsPath)} 2>&1"
            var ready = Root.change(check)
            // By the clock: each try is a root process of its own and takes its time.
            val giveUp = System.currentTimeMillis() + RELEASE_WAIT_MS
            while (!ready.isSuccess && System.currentTimeMillis() < giveUp) {
                delay(500)
                ready = Root.change(check)
            }
            if (!ready.isSuccess) {
                ready.out.map { it.trim() }.filter { it.isNotEmpty() }.forEach { logger.e(it) }
                logger.e("Nothing was changed.")
                return@withContext false
            }

            // From here on things change. The note stays until the last step is done, so
            // a conversion that stops in between can be offered again, the same way.
            val marker = quote(ContainerManager.conversionMarkerPath(container.name))
            if (!Root.change("echo ${if (toUnprivileged) "up" else "down"} > $marker").isSuccess) {
                logger.e("Could not write to the container's directory. Nothing was changed.")
                return@withContext false
            }

            if (!toUnprivileged) {
                // Said with its reason: before the rootfs moves, this order reads as a bug.
                logger.i("Updating container configuration first, so that")
                logger.i("a half converted rootfs can never start...")
                val cleared = ContainerManager.updateContainerConfig(context, container.name, container.copy(unprivileged = false))
                if (cleared.isFailure) {
                    logger.e("Failed to update container.config: ${cleared.exceptionOrNull()?.message}. Nothing was changed.")
                    Root.change("rm -f $marker")
                    return@withContext false
                }
            }

            suspend fun shift(up: Boolean) = ContainerOperationExecutor.executeCommand(
                command = "${quote(deployed.absolutePath)} ${if (up) "up" else "down"} " +
                    "${Constants.IDMAP_BASE} ${quote(rootfsPath)}",
                operation = "convert",
                logger = logger,
                skipHeader = true,
                timeoutMs = BULK_TIMEOUT_MS
            )
            if (!shift(toUnprivileged)) {
                // A file that refuses (chattr +i, which a privileged guest can set) refuses
                // every rerun the same way, but the way back never has to move it: it is
                // still on the side it started on. So undo what moved, and the container
                // is the one it was before.
                logger.e("The conversion did not finish. Putting the container back as it was...")
                val back = shift(!toUnprivileged) &&
                    // The rootfs is back on its first side, so a failure from here on is
                    // finished by converting that way.
                    Root.change("echo ${if (toUnprivileged) "down" else "up"} > $marker").isSuccess &&
                    // Said outright: on a rerun the first one had already cleared it in the file.
                    (toUnprivileged || ContainerManager.updateContainerConfig(context, container.name, container.copy(unprivileged = true)).isSuccess)
                if (back) {
                    Root.change("rm -f $marker")
                    logger.e("${container.name} is as it was and starts as before. Fix what is named above, then convert again.")
                } else {
                    logger.e("The container stays stopped and will not start like this.")
                    logger.e("Open Container Type again and convert once more to finish it.")
                }
                return@withContext false
            }

            if (toUnprivileged) {
                logger.i("Updating container configuration...")
                // With what an unprivileged container cannot have turned off, in the same write.
                val state = HostCapabilities.coerce(
                    HostCapabilities.state.value, container.toConfigState().copy(unprivileged = true)
                )
                val written = ContainerManager.updateContainerConfig(context, container.name, container.withConfig(state))
                if (written.isFailure) {
                    logger.e("The rootfs is converted, but container.config could not be written: ${written.exceptionOrNull()?.message}")
                    logger.e("Open Container Type again and convert once more to finish it.")
                    return@withContext false
                }
            }

            Root.change("rm -f $marker")
            logger.i("Conversion completed successfully!")
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            logger.e("Conversion failed: ${e.message}")
            false
        } finally {
            script?.delete()
        }
    }
}
