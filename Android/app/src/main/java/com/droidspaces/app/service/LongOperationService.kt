package com.droidspaces.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.droidspaces.app.MainActivity
import com.droidspaces.app.R
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.ContainerScripts
import com.droidspaces.app.util.FilePickerUtils
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.RootfsAsset
import com.droidspaces.app.util.ScriptOutput
import com.droidspaces.app.util.ValidationUtils
import com.droidspaces.app.util.toConfigState
import com.droidspaces.app.util.withConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** A job on one container that nobody leaves until it ends. */
sealed class LongOperation(val kind: OperationKind) {
    abstract val containerName: String

    /** [archive] is what the picker handed over. */
    data class Install(val config: ContainerInfo, val archive: Uri) : LongOperation(OperationKind.INSTALL) {
        override val containerName get() = config.name
    }

    data class Convert(override val containerName: String, val toUnprivileged: Boolean) : LongOperation(OperationKind.CONVERT)

    /** [output] is the document Android made for the archive. */
    data class Export(override val containerName: String, val output: Uri, val withEnv: Boolean) : LongOperation(OperationKind.EXPORT)

    data class Migrate(override val containerName: String, val sizeGB: Int) : LongOperation(OperationKind.MIGRATE)

    data class Resize(override val containerName: String, val sizeGB: Int) : LongOperation(OperationKind.RESIZE)
}

enum class OperationKind(@param:StringRes val running: Int, @param:StringRes val done: Int, @param:StringRes val failed: Int) {
    INSTALL(R.string.operation_installing, R.string.operation_installed, R.string.operation_install_failed),
    CONVERT(R.string.operation_converting, R.string.operation_converted, R.string.operation_convert_failed),
    EXPORT(R.string.operation_exporting, R.string.operation_exported, R.string.operation_export_failed),
    MIGRATE(R.string.operation_migrating, R.string.operation_migrated, R.string.operation_migrate_failed),
    RESIZE(R.string.operation_resizing, R.string.operation_resized, R.string.operation_resize_failed),
}

enum class OperationPhase { RUNNING, DONE, FAILED }

/** The operation that runs, or the last one until its page is closed. */
data class OperationState(
    val kind: OperationKind,
    val containerName: String,
    val phase: OperationPhase = OperationPhase.RUNNING,
    /** Why it failed, in plain words. It is not in the log. */
    val reason: String? = null,
    /** The distro whose icon stands for the container, for IconUtils. */
    val distro: String? = null,
    /** It had to stop the container for this. */
    val stopped: Boolean = false,
)

/**
 * Runs one [LongOperation] at a time and keeps the app alive meanwhile. The work itself hangs on
 * the process and not on this service, or on any screen: a switch between light and dark, or a
 * phone that ends the service early, changes nothing about it. If Android kills the whole app, the
 * script runs on and writes its log to a file, and [resume] picks that up on the next start.
 */
class LongOperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.operation_channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        // startForegroundService() demands this promptly, even for an operation that ended already
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        if (wakeLock == null) {
            // Without it the CPU sleeps with the screen off, in the middle of an install
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "droidspaces:operation")
                .apply { acquire() }
        }
        scope.launch {
            state.first { it?.phase != OperationPhase.RUNNING }
            ServiceCompat.stopForeground(this@LongOperationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(state.value?.let { getString(it.kind.running) })
        .setContentText(state.value?.containerName)
        .setProgress(0, 0, true)
        .setOngoing(true)
        .setContentIntent(
            PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        )
        .build()

    companion object {
        private const val TAG = "LongOperation"
        private const val CHANNEL_ID = "droidspaces_operations"
        private const val NOTIFICATION_ID = 44

        // All of this lives in the process, not in the service
        private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _state = MutableStateFlow<OperationState?>(null)
        val state = _state.asStateFlow()

        // A private path of the archive, and the name the log has in its place, because people share it
        private var archive: Pair<String, String>? = null

        /** What the operation in [state] has printed so far, each line with its android.util.Log level. */
        val logs = mutableStateListOf<Pair<Int, String>>()

        /** Starts [operation]. Does nothing while another one runs: its page covers everything else. */
        fun start(context: Context, operation: LongOperation) {
            if (_state.value?.phase == OperationPhase.RUNNING) return
            val app = context.applicationContext
            val name = operation.containerName
            begin(app, OperationState(operation.kind, name, distro = ContainerOSInfoManager.getCachedOSInfo(name, app)?.let { it.prettyName ?: it.name })) {
                Job(app, operation).run()
            }
        }

        /** Forgets an operation that has ended, once its page is closed. */
        fun clear() {
            if (_state.value?.phase != OperationPhase.RUNNING) _state.value = null
        }

        /**
         * Picks up what an earlier process of this app started and did not see the end of. The page
         * then shows how it ended, or the rest of it. Call it before the first screen.
         */
        fun resume(context: Context) {
            val app = context.applicationContext
            val folder = folder(app)
            if (_state.value != null || !folder.exists()) return
            val note = runCatching { File(folder, LOG).useLines { it.first() } }.getOrNull()?.split('\t')
            val kind = OperationKind.entries.find { "[JOB] ${it.name}" == note?.getOrNull(0) }
            if (note == null || kind == null || note.size < 4) {
                folder.deleteRecursively()
                return
            }
            begin(app, OperationState(kind, note[1], distro = note[2].ifEmpty { null })) {
                archive = if (note.size > 5) note[4] to note[5] else null
                val output = output(app)
                ContainerScripts.follow(note[1], File(folder, LOG), output)
                // An archive that was not written into the document itself: the way there is gone with the old process
                val lost = note[3] == "staged"
                if (output.succeeded && !lost) null else reason(app, output.takeIf { !lost })
            }
        }

        private fun folder(app: Context) = File(app.filesDir, "operation")
        private const val LOG = "log"

        /** [run] answers null when it worked, else the reason. */
        private fun begin(app: Context, state: OperationState, run: suspend () -> String?) {
            logs.clear()
            archive = null
            _state.value = state
            try {
                ContextCompat.startForegroundService(app, Intent(app, LongOperationService::class.java))
            } catch (e: RuntimeException) {
                // Not allowed to right now. The operation runs all the same, only less protected.
                Log.w(TAG, "No foreground service", e)
            }
            work.launch {
                val reason = try {
                    run()
                } catch (e: Exception) {
                    // Whatever it was, the page has to end: nobody can leave it before
                    Log.e(TAG, "${state.kind} of ${state.containerName}", e)
                    app.getString(R.string.operation_not_started, e.message.orEmpty())
                }
                end(app, reason)
            }
        }

        private fun end(app: Context, reason: String?) {
            val ended = _state.value ?: return
            val name = ended.containerName
            val installing = ended.kind == OperationKind.INSTALL
            // The card's log, for when the page is gone. There the reason has no box of its own. After
            // a failed install there is no card.
            if (!installing || reason == null) {
                PreferencesManager.getInstance(app)
                    .saveContainerLogs(name, logs.toList() + listOfNotNull(reason?.let { Log.ERROR to it }))
            }
            if (installing && reason == null && ended.distro != null) ContainerOSInfoManager.saveDistro(name, ended.distro, app)
            folder(app).deleteRecursively()
            _state.value = ended.copy(phase = if (reason == null) OperationPhase.DONE else OperationPhase.FAILED, reason = reason)
        }

        private fun output(app: Context) = ScriptOutput { level, message ->
            logs.add(level to (archive?.let { (path, name) -> message.replace(path, name) } ?: message))
        }.apply {
            onStopped = {
                _state.update { it?.copy(stopped = true) }
                // Its terminal tabs are dead now. Left open they keep their notification, and the
                // Terminal page would show them again after the next start
                _state.value?.let { runCatching { TerminalSessionService.stopContainerSessions(app, it.containerName) } }
            }
            onDistro = { distro -> _state.update { it?.copy(distro = distro) } }
        }

        /** The reason a script gave, or for one that was cut off a plain one, after what it left behind is cleaned up. */
        private suspend fun reason(app: Context, output: ScriptOutput?): String {
            output?.reason?.let { return it }
            try {
                _state.value?.let { ContainerScripts.run(app, it.containerName, "tidy_container.sh", listOf(it.containerName), output(app)) }
            } catch (e: IOException) {
                Log.w(TAG, "Nothing was cleaned up", e)
            }
            return app.getString(R.string.operation_cut_off)
        }
    }

    /** One operation, from what the app knows to the arguments its script wants. */
    private class Job(private val app: Context, private val operation: LongOperation) {
        // The app makes every file in here, also the ones root writes: a file root made would be out
        // of the app's reach under some SELinux policies
        private val folder = folder(app).apply { deleteRecursively(); mkdirs() }
        private val log = File(folder, LOG)

        suspend fun run(): String? = when (operation) {
            is LongOperation.Install -> install(operation)
            is LongOperation.Convert -> convert(operation)
            is LongOperation.Export -> {
                // Also when the script never began and this throws: the save dialog's file is there by then
                var failed = true
                try {
                    export(operation).also { failed = it != null }
                } finally {
                    if (failed) dropIfEmpty(operation.output)
                }
            }
            is LongOperation.Migrate -> script("sparsemgr.sh", "migrate", operation.containerName, "${operation.sizeGB}")
            is LongOperation.Resize -> script("sparsemgr.sh", "resize", operation.containerName, "${operation.sizeGB}")
        }

        private suspend fun script(name: String, vararg args: String, staged: Boolean = false, output: ScriptOutput = output(app)): String? {
            log.writeText("[JOB] ${operation.kind.name}\t${operation.containerName}\t${state.value?.distro.orEmpty()}\t${if (staged) "staged" else ""}\t${archive?.first.orEmpty()}\t${archive?.second.orEmpty()}\n")
            ContainerScripts.run(app, operation.containerName, name, args.toList(), output, log)
            return if (output.succeeded) null else reason(app, output)
        }

        /** Its name, for the first line of the log too, which is split at tabs. */
        private suspend fun nameOf(document: Uri) = FilePickerUtils.getFileName(app, document).orEmpty().replace(Regex("\\s"), " ")

        private fun write(name: String, text: String) = File(folder, name).apply { writeText(text) }.absolutePath

        private suspend fun install(operation: LongOperation.Install): String? {
            val config = operation.config
            ValidationUtils.validateConfigValues(config).errorMessage?.let { return it }

            val fileName = nameOf(operation.archive)
            val distro = IconUtils.distroInFileName(fileName)
            _state.update { it?.copy(distro = distro) }

            // Read where it lies. Only a provider that hands out a pipe costs a copy, or one whose own
            // file has another ending, because the script picks the decompressor by that.
            val document = FilePickerUtils.openInPlace(app, operation.archive)
            val xz = fileName.endsWith(".xz", ignoreCase = true)
            val path = document?.path?.takeIf { it.endsWith(".xz", ignoreCase = true) == xz } ?: run {
                logs.add(Log.INFO to "Copying the archive from the app that has it...")
                val copy = File(folder, if (xz) "archive.tar.xz" else "archive.tar.gz")
                try {
                    app.contentResolver.openInputStream(operation.archive)!!.use { from -> copy.outputStream().use { from.copyTo(it) } }
                } catch (e: Exception) {
                    Log.e(TAG, "Could not copy the archive", e)
                    document?.close()
                    return app.getString(R.string.operation_archive_unreadable)
                }
                copy.absolutePath
            }
            if (FilePickerUtils.isPrivate(path)) archive = path to fileName.ifEmpty { "the archive" }

            val output = output(app)
            // The repository's own name for an image is better than what is in it: a Raspberry Pi OS calls itself Debian
            if (distro != null && RootfsAsset.isFileName(fileName)) output.onDistro = {}
            val env = config.envFileContent?.takeIf { it.isNotBlank() }
            try {
                return script(
                    "install_container.sh", config.name, path, write("container.config", config.toConfigContent()),
                    *listOfNotNull(env?.let { write("env", it + "\n") }).toTypedArray(), output = output
                )
            } finally {
                document?.close()
            }
        }

        private suspend fun convert(operation: LongOperation.Convert): String? {
            val name = operation.containerName
            if (!operation.toUnprivileged) return script("convert_rootfs.sh", "down", name)
            // Read here, not handed in: the config on disk is what gets converted
            val container = ContainerManager.readConfig(name) ?: return app.getString(R.string.operation_config_unreadable)
            // With what an unprivileged container cannot have turned off, in the same write
            val config = container.withConfig(HostCapabilities.coerce(HostCapabilities.state.value, container.toConfigState().copy(unprivileged = true)))
            ValidationUtils.validateConfigValues(config).errorMessage?.let { return it }
            return script("convert_rootfs.sh", "up", name, write("container.config", config.toConfigContent()))
        }

        private suspend fun export(operation: LongOperation.Export): String? {
            // Straight into the document when its provider has a file for it. A pipe gets the
            // finished archive from us.
            val document = FilePickerUtils.openInPlace(app, operation.output, "w")
            val name = nameOf(operation.output).ifEmpty { "the archive" }
            val options = if (operation.withEnv) arrayOf("--with-env") else emptyArray()
            if (document != null) {
                if (document.isLent) archive = document.path to name
                var reason: String? = "The export was cut off"
                try {
                    reason = script("export_container.sh", operation.containerName, document.path, *options, staged = document.isLent)
                } finally {
                    document.close(reason)
                }
                if (reason == null && document.isLent) handedOver()
                return reason
            }

            // The way to the document ends with the page that picked it, which may be swiped away
            // long before the archive is ready
            val access = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { app.contentResolver.takePersistableUriPermission(operation.output, access) }
            try {
                val staged = File(folder, "archive.tar.gz").apply { createNewFile() }
                archive = staged.absolutePath to name
                script("export_container.sh", operation.containerName, staged.absolutePath, *options, staged = true)?.let { return it }
                return handOver(staged, operation.output)
            } finally {
                runCatching { app.contentResolver.releasePersistableUriPermission(operation.output, access) }
            }
        }

        /**
         * Removes the file the save dialog made when the export never wrote to it: it would look
         * like a backup. One that was picked to be written over still holds the old archive, and
         * stays. A failure later on has removed its own half archive already.
         */
        private fun dropIfEmpty(document: Uri) {
            runCatching {
                val size = app.contentResolver.query(document, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
                if (size == 0L) DocumentsContract.deleteDocument(app.contentResolver, document)
            }.onFailure { Log.w(TAG, "The empty archive stays at $document", it) }
        }

        private fun handedOver() = logs.add(Log.INFO to "Handed over. The app you picked may still be uploading it.")

        private fun handOver(archive: File, document: Uri): String? {
            logs.add(Log.INFO to "Handing the archive over...")
            return try {
                app.contentResolver.openOutputStream(document)!!.use { to -> archive.inputStream().use { it.copyTo(to) } }
                handedOver()
                null
            } catch (e: Exception) {
                Log.e(TAG, "Could not hand the archive over", e)
                app.getString(R.string.operation_handover_failed)
            }
        }
    }
}
