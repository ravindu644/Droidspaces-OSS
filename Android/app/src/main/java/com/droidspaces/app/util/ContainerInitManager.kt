package com.droidspaces.app.util

import android.content.Context
import android.util.Base64
import android.util.Log

/** How a service stands, the union over the four init systems. */
enum class ServiceStatus { ENABLED_RUNNING, ENABLED_STOPPED, DISABLED_STOPPED, ABNORMAL, STATIC, MASKED, UNKNOWN }

data class ServiceInfo(
    val name: String,
    val description: String,
    val status: ServiceStatus,
    val isEnabled: Boolean,
    val isRunning: Boolean,
    val isMasked: Boolean = false,
    val isStatic: Boolean = false,
    /** False for a runit service whose down file keeps it from starting with the container. */
    val runsAtBoot: Boolean = true,
)

// What timeout(1) exits with; a command the deadline ended reports it too
private const val EXIT_TIMED_OUT = 124

// A service action is killed at this deadline, so it must outlast a slow honest one: systemd
// gives a unit 90 s to stop before it kills it itself. Past two minutes the tool is stuck
private const val ACTION_TIMEOUT_MS = 2 * 60_000L

data class CommandResult(val exitCode: Int, val output: List<String>, val error: List<String>) {
    val isSuccess: Boolean get() = exitCode == 0
    val timedOut: Boolean get() = exitCode == EXIT_TIMED_OUT
}

/**
 * What the four init-system managers share: a query script shipped as an asset
 * and streamed into the container base64-encoded, a bounded runner for the
 * management commands, the availability probe, and the reading of the
 * lines the scripts print. Every service name that reaches a
 * command passes [isSafeServiceName] first: it was discovered inside a rootfs
 * that may be hostile and lands inside the single-quoted `run '...'` payload of
 * a host-root shell command, where one quote would break out of the payload.
 */
abstract class ContainerInitManager(
    private val scriptAsset: String,
    private val probeCommand: String,
) {
    private val tag = javaClass.simpleName
    private var scriptBase64: String? = null

    companion object {
        // Letters, digits and the punctuation real unit names use (systemd templates
        // carry '@', some units ':'). No quotes, '$', ';', '|', '&', backticks or
        // whitespace, so a name that passes can be embedded literally.
        private val SAFE_SERVICE_NAME = Regex("^[A-Za-z0-9_.@:+-]+$")

        fun isSafeServiceName(name: String): Boolean = SAFE_SERVICE_NAME.matches(name)
    }

    fun initialize(context: Context) {
        if (scriptBase64 == null) {
            try {
                scriptBase64 = Base64.encodeToString(context.assets.open(scriptAsset).use { it.readBytes() }, Base64.NO_WRAP)
            } catch (e: Exception) {
                Log.e(tag, "Failed to load $scriptAsset from assets", e)
            }
        }
    }

    private fun inContainer(containerName: String, command: String) =
        "${Constants.DROIDSPACES_BINARY_PATH} --name=${ContainerCommandBuilder.quote(containerName)} run '$command'"

    /** A deadline that passed becomes exit code 124 and one line saying so, which every screen can show. */
    private fun RootResult.bounded(command: String, timeoutMs: Long): CommandResult {
        if (!timedOut) return CommandResult(code, out, err)
        // The first token names the tool; the rest may be a base64 blob logcat would truncate.
        Log.e(tag, "Command timed out: ${command.take(120)}")
        return CommandResult(EXIT_TIMED_OUT, listOf("Command timed out after ${timeoutMs / 1000} seconds"), emptyList())
    }

    /**
     * [command] inside the container, as a read: it never waits behind a change. A
     * container that does not answer (a frozen cgroup stops whatever enters it) costs
     * [READ_TIMEOUT_MS], then the command is killed.
     */
    protected suspend fun exec(containerName: String, command: String): CommandResult =
        Root.read(inContainer(containerName, command)).bounded(command, READ_TIMEOUT_MS)

    /**
     * [command] inside the container, one at a time with every other change to it. A hung
     * init tool is killed at [ACTION_TIMEOUT_MS], and so is a stop or a restart it was
     * in the middle of, which is why the deadline is that long.
     */
    protected suspend fun change(containerName: String, command: String): CommandResult =
        Root.change(inContainer(containerName, command), ACTION_TIMEOUT_MS, containerName).bounded(command, ACTION_TIMEOUT_MS)

    /** What the query script prints. An empty list would read as "no services", so no answer throws. */
    protected suspend fun runScript(containerName: String, flag: String = ""): List<String> {
        val b64 = checkNotNull(scriptBase64) { "$scriptAsset not loaded" }
        val result = exec(containerName, "echo $b64 | base64 -d | sh -s -- $flag")
        check(result.isSuccess) { "$scriptAsset $flag: no answer from $containerName" }
        return result.output
    }

    /** The script's NAME|STATE|RUNNING|DESCRIPTION lines, each as its four parts. */
    protected suspend fun serviceLines(containerName: String): List<List<String>> =
        runScript(containerName).map { it.split("|", limit = 4) }.filter { it.size == 4 && it[0].isNotBlank() }

    /** The script's own action on a service, for an init whose script owns the tool paths. */
    protected fun scriptAction(flag: String, name: String): String? =
        scriptBase64?.let { "echo $it | base64 -d | sh -s -- $flag $name" }

    /** A management command, bounded by [ACTION_TIMEOUT_MS] so a hung init tool cannot hang the screen. */
    suspend fun run(containerName: String, command: String): CommandResult = change(containerName, "$command 2>&1")

    /** Every action's gate: a name the allow-list rejects never reaches a command. */
    protected suspend fun action(containerName: String, serviceName: String, command: (String) -> String?): CommandResult {
        if (!isSafeServiceName(serviceName))
            return CommandResult(2, emptyList(), listOf("Invalid service name: $serviceName"))
        val cmd = command(serviceName) ?: return CommandResult(1, emptyList(), listOf("$scriptAsset not loaded"))
        return run(containerName, cmd)
    }

    /** Throws when the container gave no answer in time, which is not "no init system". */
    suspend fun isAvailable(containerName: String): Boolean {
        val result = exec(containerName, probeCommand)
        check(!result.timedOut) { "no answer from $containerName" }
        return result.isSuccess
    }

    /** One service with the status its flags imply, as every list build decided it. */
    protected fun service(
        name: String, description: String, enabled: Boolean, running: Boolean,
        masked: Boolean = false, static: Boolean = false, runsAtBoot: Boolean = true,
    ) = ServiceInfo(
        // systemd names a unit without a description after itself, which says nothing twice
        name, description.takeIf { it != name }.orEmpty(),
        when {
            masked -> ServiceStatus.MASKED
            static -> ServiceStatus.STATIC
            enabled -> if (running) ServiceStatus.ENABLED_RUNNING else ServiceStatus.ENABLED_STOPPED
            running -> ServiceStatus.ABNORMAL
            else -> ServiceStatus.DISABLED_STOPPED
        },
        enabled, running, masked, static, runsAtBoot,
    )
}
