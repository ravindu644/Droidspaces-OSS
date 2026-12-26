package com.droidspaces.app.util

import android.content.Context
import com.droidspaces.app.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What a filesystem can hold.
 *
 * A directory rootfs stores ownership, modes and symlinks directly, so it needs a
 * filesystem that implements the Linux permission model. A sparse image carries its own
 * ext4 inside a single file, so the filesystem underneath only has to store that file.
 */
enum class StorageSupport {
    /** Directory rootfs and sparse image both work. */
    FULL,

    /** Sparse image only. The filesystem cannot represent a rootfs directly. */
    IMAGE_ONLY,

    /** Neither works. */
    UNUSABLE,
}

/**
 * A probed storage destination. [reason] explains anything short of [StorageSupport.FULL]
 * and is written to be shown to the user unchanged. [freeGB] is null when it cannot be told,
 * and an install is refused below [neededGB].
 */
data class StorageTarget(
    val fsType: String,
    val support: StorageSupport,
    val reason: String,
    val freeGB: Int?,
    val neededGB: Int,
)

/** Asks check_storage in assets/operation.sh, which the installer asks as well: the rules are there. */
object StorageChecker {
    /**
     * What the folder [path], or the nearest one above it that exists, can hold. [unprivileged] also
     * asks whether that container's root could walk to a rootfs directory there.
     */
    suspend fun probe(context: Context, path: String, unprivileged: Boolean): StorageTarget = withContext(Dispatchers.IO) {
        val out = try {
            ContainerScripts.ask(context, "check_storage.sh", listOf(path, if (unprivileged) "1" else "0")).out
        } catch (e: IOException) {
            emptyList()
        }
        val said = out.associate { it.substringBefore(' ') to it.substringAfter(' ', "") }
        // No answer is not a yes
        StorageTarget(
            fsType = said["[FS]"] ?: "unknown",
            support = when (said["[SUPPORT]"]) {
                "full" -> StorageSupport.FULL
                "image" -> StorageSupport.IMAGE_ONLY
                else -> StorageSupport.UNUSABLE
            },
            reason = said["[WHY]"] ?: context.getString(R.string.storage_location_unchecked),
            freeGB = said["[FREE]"]?.toIntOrNull(),
            neededGB = said["[NEEDED]"]?.toIntOrNull() ?: 0,
        )
    }
}
