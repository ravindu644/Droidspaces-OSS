package com.droidspaces.app.util

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException

enum class ContainerStatus {
    RUNNING,
    STOPPED
}

data class BindMount(
    val src: String,
    val dest: String,
    val ro: Boolean = false,
    /**
     * Unprivileged only: the folder's owner on the phone is this uid inside (0, its root), in
     * an idmapped mount where every other owner shows as nobody. Null maps nothing.
     */
    val owner: Int? = null
) {
    /** The backend's spec, SRC:DEST[:ro][:owner[=UID]] */
    fun spec(): String = buildString {
        append(src).append(':').append(dest)
        if (ro) append(":ro")
        when (owner) {
            null -> Unit
            0 -> append(":owner")
            else -> append(":owner=").append(owner)
        }
    }
}

data class PortForward(
    val hostPort: String,
    val containerPort: String? = null,
    val proto: String = "tcp"
)

data class ContainerInfo(
    val name: String,
    val hostname: String,
    val rootfsPath: String,
    val netMode: String = Constants.DEFAULT_NET_MODE,
    val disableIPv6: Boolean = false,
    val enableAndroidStorage: Boolean = false,
    val enableHwAccess: Boolean = false,
    val enableGpuMode: Boolean = false,
    val enableTermuxX11: Boolean = false,
    val tx11ExtraFlags: String = "",
    val enableVirgl: Boolean = false,
    val virglExtraFlags: String = "",
    val enablePulseaudio: Boolean = false,
    val selinuxPermissive: Boolean = false,
    val allowSandboxing: Boolean = false,
    val volatileMode: Boolean = false,
    /**
     * Runs in a user namespace, on a rootfs whose owners are shifted into its id range.
     * Not a switch: it says what is on disk, and only a conversion of the rootfs changes it.
     */
    val unprivileged: Boolean = false,
    val bindMounts: List<BindMount> = emptyList(),
    val dnsServers: String = "",
    val runAtBoot: Boolean = false,
    val runAtBootPriority: Int = 0,
    val enableAnland: Boolean = false,
    val status: ContainerStatus = ContainerStatus.STOPPED,
    val pid: Int? = null,
    val useSparseImage: Boolean = false,
    val sparseImageSizeGB: Int? = null,
    val envFileContent: String? = null,
    val upstreamInterfaces: List<String> = emptyList(),
    val portForwards: List<PortForward> = emptyList(),
    val forceCgroupv1: Boolean = false,
    val staticNatIp: String = "",
    val gatewayContainer: String = "",
    val gatewayNet: String = "",
    val gatewayIface: String = "",
    val gatewayBridge: String = "",
    val macvlanParent: String = "",
    val macvlanMode: String = "",
    val privileged: String = "",
    val customInit: String = "",
    /** Bytes, cpu_quota microseconds per [ResourceLimits.CPU_PERIOD_US], process count. 0 is unlimited. */
    val memoryLimit: Long = 0,
    val cpuQuota: Long = 0,
    val pidsLimit: Long = 0,
    /** cpuset_cpus, the cores it may run on ("0,1,2,3" or the CLI's "0-3"). Empty is any core. */
    val cpusetCpus: String = "",
    /** Only matters with a memory limit: without one the container shares the host's swap anyway. */
    val allowSwap: Boolean = false,
    val uuid: String = ""
) {
    val isRunning: Boolean
        get() = status == ContainerStatus.RUNNING

    fun toConfigContent(): String = buildString {
        appendLine("# Droidspaces Container Configuration")
        appendLine("# Generated automatically")
        appendLine()
        appendLine("name=$name")
        appendLine("hostname=$hostname")
        appendLine("rootfs_path=$rootfsPath")
        appendLine("net_mode=$netMode")
        appendLine("disable_ipv6=${if (disableIPv6) "1" else "0"}")
        appendLine("enable_android_storage=${if (enableAndroidStorage) "1" else "0"}")
        appendLine("enable_hw_access=${if (enableHwAccess) "1" else "0"}")
        appendLine("enable_gpu_mode=${if (enableGpuMode) "1" else "0"}")
        appendLine("enable_x11=${if (enableTermuxX11) "1" else "0"}")
        if (tx11ExtraFlags.isNotBlank()) appendLine("tx11_extra_flags=$tx11ExtraFlags")
        appendLine("enable_virgl=${if (enableVirgl) "1" else "0"}")
        if (virglExtraFlags.isNotBlank()) appendLine("virgl_extra_flags=$virglExtraFlags")
        appendLine("enable_pulseaudio=${if (enablePulseaudio) "1" else "0"}")
        appendLine("selinux_permissive=${if (selinuxPermissive) "1" else "0"}")
        appendLine("allow_sandboxing=${if (allowSandboxing) "1" else "0"}")
        appendLine("volatile_mode=${if (volatileMode) "1" else "0"}")
        appendLine("unprivileged=${if (unprivileged) "1" else "0"}")
        if (bindMounts.isNotEmpty()) {
            appendLine("bind_mounts=${bindMounts.joinToString(",") { it.spec() }}")
        }
        if (netMode == "nat" && upstreamInterfaces.isNotEmpty()) {
            appendLine("upstream_interfaces=${upstreamInterfaces.joinToString(",")}")
        }
        if (netMode == "nat" && portForwards.isNotEmpty()) {
            appendLine("port_forwards=${portForwards.joinToString(",") {
                val mapping = if (it.containerPort != null) "${it.hostPort}:${it.containerPort}" else it.hostPort
                "$mapping/${it.proto}"
            }}")
        }
        if (dnsServers.isNotEmpty()) {
            appendLine("dns_servers=$dnsServers")
        }
        appendLine("run_at_boot=${if (runAtBoot) "1" else "0"}")
        if (runAtBoot && runAtBootPriority > 0) {
            appendLine("run_at_boot_priority=$runAtBootPriority")
        }
        appendLine("enable_anland=${if (enableAnland) "1" else "0"}")
        appendLine("force_cgroupv1=${if (forceCgroupv1) "1" else "0"}")
        if (netMode == "nat" && staticNatIp.isNotEmpty()) {
            appendLine("static_nat_ip=$staticNatIp")
        }
        // Gateway-mode keys (the C runtime parses gateway_lan_ifname, not gateway_iface).
        // gateway_container is required in gateway mode; the rest are optional overrides.
        if (netMode == "gateway") {
            if (gatewayContainer.isNotBlank()) appendLine("gateway_container=$gatewayContainer")
            if (gatewayNet.isNotBlank()) appendLine("gateway_net=$gatewayNet")
            if (gatewayIface.isNotBlank()) appendLine("gateway_lan_ifname=$gatewayIface")
            if (gatewayBridge.isNotBlank()) appendLine("gateway_bridge=$gatewayBridge")
        }
        // Bridge is the runtime's default, so only the other modes are written.
        if (netMode == "macvlan") {
            if (macvlanParent.isNotBlank()) appendLine("macvlan_parent=$macvlanParent")
            if (macvlanMode.isNotBlank() && macvlanMode != "bridge") appendLine("macvlan_mode=$macvlanMode")
        }
        appendLine("use_sparse_image=${if (useSparseImage) "1" else "0"}")
        if (sparseImageSizeGB != null) {
            appendLine("sparse_image_size_gb=$sparseImageSizeGB")
        }
        if (envFileContent != null) {
            appendLine("env_file=${Constants.CONTAINERS_BASE_PATH}/${ContainerManager.sanitizeContainerName(name)}/.env")
        }
        if (privileged.isNotEmpty()) {
            appendLine("privileged=$privileged")
        }
        if (memoryLimit > 0) appendLine("memory_limit=$memoryLimit")
        appendLine("allow_swap=${if (allowSwap) "1" else "0"}")
        if (cpuQuota > 0) {
            appendLine("cpu_quota=$cpuQuota")
            appendLine("cpu_period=${ResourceLimits.CPU_PERIOD_US}")
        }
        if (pidsLimit > 0) appendLine("pids_limit=$pidsLimit")
        if (cpusetCpus.isNotEmpty()) appendLine("cpuset_cpus=$cpusetCpus")
        if (customInit.isNotEmpty()) {
            appendLine("custom_init=$customInit")
        }
        if (uuid.isNotEmpty()) {
            appendLine("uuid=$uuid")
        }
    }
}

object ContainerManager {
    private const val CONTAINERS_BASE_PATH = Constants.CONTAINERS_BASE_PATH

    /**
     * Sanitize container name for use in directory paths.
     * Replaces spaces with dashes, but allows dots and other valid characters.
     * This ensures directory names are safe while preserving readable names.
     */
    fun sanitizeContainerName(name: String): String {
        return name.replace(" ", "-")
    }

    /**
     * Get the container directory path (parent directory).
     * Uses sanitized name to handle spaces.
     */
    fun getContainerDirectory(name: String): String {
        val sanitizedName = sanitizeContainerName(name)
        return "$CONTAINERS_BASE_PATH/$sanitizedName"
    }

    /**
     * Copy [src] over [dst] as root so a hard reboot leaves the old file or the new one, never
     * an empty one. A plain cp truncates in place, and on f2fs nobarrier mounts the data can sit
     * in page cache for seconds, so a crash dropped container.config (#364).
     *
     * The bulk deadline, small as the file is: sync flushes the whole device, and right
     * after an extraction that is the rootfs just written.
     */
    suspend fun installFileDurably(src: String, dst: String, mode: String = "644"): RootResult {
        val q = ContainerCommandBuilder::quote
        val tmp = "$dst.new"
        return Root.change(
            "{ cp ${q(src)} ${q(tmp)} && chmod $mode ${q(tmp)} && sync && mv -f ${q(tmp)} ${q(dst)} && sync; } 2>&1" +
                " || { rm -f ${q(tmp)}; false; }",
            BULK_TIMEOUT_MS
        )
    }

    /**
     * Get the rootfs path for a container (LXC-style: /rootfs subdirectory).
     *
     * [baseDir] relocates the bulk data to a chosen volume. The container's own directory
     * under CONTAINERS_BASE_PATH still holds the config, .env and pidfile, so a container
     * stays discoverable when its storage is unplugged. The <baseDir>/<name>/ level is kept
     * so two containers can share one destination without colliding.
     */
    fun getRootfsPath(name: String, baseDir: String? = null): String {
        return "${storageBase(baseDir, name)}/rootfs"
    }

    /**
     * Get the sparse image path for a container. See [getRootfsPath] for [baseDir].
     */
    fun getSparseImagePath(name: String, baseDir: String? = null): String {
        return "${storageBase(baseDir, name)}/rootfs.img"
    }

    private fun storageBase(baseDir: String?, name: String): String {
        val trimmed = baseDir?.trim()?.trimEnd('/')
        return if (trimmed.isNullOrEmpty()) getContainerDirectory(name)
        else "$trimmed/${sanitizeContainerName(name)}"
    }

    /**
     * List all installed containers by scanning the containers directory.
     * Returns a list of ContainerInfo objects.
     */
    suspend fun listContainers(): List<ContainerInfo> = withContext(Dispatchers.IO) {
        // ls fails on a missing or empty directory, which is the "no containers" answer.
        val listResult = Shell.cmd("ls -d \"$CONTAINERS_BASE_PATH\"/*/ 2>/dev/null").exec()
        if (!listResult.isSuccess) return@withContext emptyList()
        listResult.out.mapNotNull { line ->
            // /data/local/Droidspaces/Containers/<sanitized name>/
            val trimmed = line.trim()
            if (!trimmed.startsWith(CONTAINERS_BASE_PATH)) return@mapNotNull null
            val sanitizedName = trimmed.removeSuffix("/").substringAfterLast("/")
            if (sanitizedName.isEmpty()) null else getContainerInfo(sanitizedName)
        }
    }

    /** Every non-blank line of a command's output to the logger, stdout as info, stderr as error. */
    private suspend fun logResult(result: RootResult, logger: ViewModelLogger) {
        result.out.forEach { line -> line.trim().takeIf { it.isNotEmpty() }?.let { logger.i(it) } }
        result.err.forEach { line -> line.trim().takeIf { it.isNotEmpty() }?.let { logger.e(it) } }
    }

    /**
     * Remove a rootfs stored outside the container directory, then the folder we made for
     * it if nothing else is left in there.
     *
     * The path comes out of a config file, so this is an rm -rf whose target is not fully
     * under our control. It therefore only ever deletes an entry named exactly "rootfs" or
     * "rootfs.img", the two names the installer creates. A hand-edited config pointing at
     * someone's existing image is reported and left alone rather than deleted, and a
     * truncated or malicious value like "/" or "/data" cannot match at all.
     *
     * The parent is removed with a plain rmdir, which fails harmlessly when it still holds
     * anything, so a shared destination folder never takes other containers down with it.
     */
    private suspend fun deleteExternalRootfs(rootfsPath: String, logger: ViewModelLogger) {
        val name = rootfsPath.substringAfterLast('/')
        if (name != "rootfs" && name != "rootfs.img") {
            logger.w("Rootfs at $rootfsPath is not named rootfs or rootfs.img, so it was not")
            logger.w("created by Droidspaces. Leaving it in place, remove it by hand if you")
            logger.w("no longer need it.")
            return
        }

        val result = Root.change(ContainerCommandBuilder.buildDeleteCommand(rootfsPath, name == "rootfs.img"), BULK_TIMEOUT_MS)
        logResult(result, logger)
        if (!result.isSuccess) {
            // The volume may simply be unplugged. Say so and carry on: refusing to
            // uninstall would leave the container listed with no way to remove it.
            logger.w("Could not delete $rootfsPath (exit code: ${result.code}).")
            logger.w("If its storage is disconnected, delete it by hand once reattached.")
            return
        }
        logger.i("Rootfs deleted.")

        val parent = rootfsPath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            Root.change("rmdir ${ContainerCommandBuilder.quote(parent)} 2>/dev/null")
        }
    }

    /**
     * Where [ContainerConverter] notes the direction of a conversion while it runs.
     * Beside container.config, on the host's side: nothing in the container can write it.
     */
    fun conversionMarkerPath(name: String) = "${getContainerDirectory(name)}/.converting"

    /**
     * The conversion that began on this container and did not finish: true for the way
     * to unprivileged, false for the way back, null when there is none. Such a container
     * does not start, and only the same conversion run again gets it out of that.
     */
    suspend fun pendingConversion(name: String): Boolean? = withContext(Dispatchers.IO) {
        val marker = Root.read("cat ${ContainerCommandBuilder.quote(conversionMarkerPath(name))} 2>/dev/null")
        when (marker.out.firstOrNull()?.trim()) {
            "up" -> true
            "down" -> false
            else -> null
        }
    }

    /**
     * The rootfs path as recorded in the container's own config, which is the only
     * authoritative copy. A container installed to a custom location cannot be derived
     * from its name, and the backend rewrites this file on every start, so an in-memory
     * ContainerInfo can be stale by the time an operation runs.
     *
     * Returns null when the config is missing or carries no rootfs_path, so callers can
     * refuse rather than guess.
     */
    suspend fun readRootfsPath(name: String): String? = withContext(Dispatchers.IO) {
        val configPath = "${getContainerDirectory(name)}/${Constants.CONTAINER_CONFIG_FILE}"
        loadContainerConfig(configPath, name)?.rootfsPath?.takeIf { it.isNotBlank() }
    }

    /**
     * Load container configuration from config file.
     */
    private fun loadContainerConfig(configPath: String, defaultName: String): ContainerInfo? {
        val readResult = Shell.cmd("cat ${ContainerCommandBuilder.quote(configPath)} 2>/dev/null").exec()
        if (!readResult.isSuccess || readResult.out.isEmpty()) return null
        return parseConfig(readResult.out.joinToString("\n"), defaultName)
    }

    /**
     * Parse container configuration from string content.
     */
    internal fun parseConfigValues(configContent: String): Map<String, String> = buildMap {
        configContent.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val parts = trimmed.split("=", limit = 2)
                if (parts.size == 2) put(parts[0].trim(), parts[1].trim())
            }
        }
    }

    fun parseConfig(
        configContent: String,
        defaultName: String,
        loadEnvironment: Boolean = true
    ): ContainerInfo? {
        try {
            val configMap = parseConfigValues(configContent)

            // Build ContainerInfo from config
            val containerName = configMap["name"] ?: defaultName
            // Drop a container whose on-disk name carries shell metacharacters before
            // it can reach a root command. Over-length-but-safe names still load.
            if (!ValidationUtils.isSafeContainerName(containerName)) {
                android.util.Log.w("ContainerManager", "Skipping container with unsafe name in config")
                return null
            }
            val useSparseImage = configMap["use_sparse_image"] == "1"
            val sparseImageSizeGB = configMap["sparse_image_size_gb"]?.toIntOrNull()

            // Parse bind mounts: src:dest[:ro][:owner[=UID]], comma-separated
            val bindMounts = configMap["bind_mounts"]?.split(",")?.mapNotNull {
                val parts = it.split(":")
                if (parts.size < 2) return@mapNotNull null
                val flags = parts.drop(2).map { f -> f.trim() }
                BindMount(
                    parts[0], parts[1],
                    ro = "ro" in flags,
                    owner = flags.firstNotNullOfOrNull { f ->
                        when {
                            f == "owner" -> 0
                            f.startsWith("owner=") -> f.substringAfter('=').toIntOrNull()
                            else -> null
                        }
                    }
                )
            } ?: emptyList()

            // Parse upstream interfaces
            val upstreamInterfaces = configMap["upstream_interfaces"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

            // Parse port forwards: 8080:80/tcp, 9090:90/udp, 1000-2000/tcp (shorthand)
            val portForwards = configMap["port_forwards"]?.split(",")?.mapNotNull { pfStr ->
                try {
                    val parts = pfStr.trim().split("/")
                    val proto = if (parts.size > 1) parts[1].lowercase() else "tcp"
                    val portParts = parts[0].split(":")
                    if (portParts.size == 2) {
                        PortForward(portParts[0].trim(), portParts[1].trim(), proto)
                    } else if (portParts.size == 1 && portParts[0].isNotBlank()) {
                        PortForward(portParts[0].trim(), null, proto)
                    } else null
                } catch (e: Exception) { null }
            } ?: emptyList()

            return ContainerInfo(
                name = containerName,
                hostname = configMap["hostname"] ?: ValidationUtils.sanitizeHostname(containerName),
                // Use the new rootfs path structure (LXC-style) or sparse image path
                rootfsPath = configMap["rootfs_path"] ?: if (useSparseImage) {
                    getSparseImagePath(containerName)
                } else {
                    getRootfsPath(containerName)
                },
                netMode = configMap["net_mode"] ?: Constants.DEFAULT_NET_MODE,
                disableIPv6 = configMap["disable_ipv6"] == "1",
                enableAndroidStorage = configMap["enable_android_storage"] == "1",
                enableHwAccess = configMap["enable_hw_access"] == "1",
                enableGpuMode = configMap["enable_gpu_mode"] == "1",
                enableTermuxX11 = (configMap["enable_x11"] ?: configMap["enable_termux_x11"]) == "1",
                tx11ExtraFlags = configMap["tx11_extra_flags"] ?: "",
                enableVirgl = configMap["enable_virgl"] == "1",
                virglExtraFlags = configMap["virgl_extra_flags"] ?: "",
                enablePulseaudio = configMap["enable_pulseaudio"] == "1",
                selinuxPermissive = configMap["selinux_permissive"] == "1",
                allowSandboxing = (configMap["allow_sandboxing"] ?: configMap["allow_userns"]) == "1",
                volatileMode = configMap["volatile_mode"] == "1",
                unprivileged = configMap["unprivileged"] == "1",
                bindMounts = bindMounts,
                dnsServers = configMap["dns_servers"] ?: "",
                runAtBoot = configMap["run_at_boot"] == "1",
                runAtBootPriority = configMap["run_at_boot_priority"]?.toIntOrNull() ?: 0,
                enableAnland = configMap["enable_anland"] == "1",
                status = ContainerStatus.STOPPED,
                useSparseImage = useSparseImage,
                sparseImageSizeGB = sparseImageSizeGB,
                envFileContent = if (loadEnvironment) loadEnvFileContent(containerName) else null,
                upstreamInterfaces = upstreamInterfaces,
                portForwards = portForwards,
                forceCgroupv1 = configMap["force_cgroupv1"] == "1",
                staticNatIp = configMap["static_nat_ip"] ?: "",
                gatewayContainer = configMap["gateway_container"] ?: "",
                gatewayNet = configMap["gateway_net"] ?: "",
                gatewayIface = configMap["gateway_lan_ifname"] ?: "",
                gatewayBridge = configMap["gateway_bridge"] ?: "",
                macvlanParent = configMap["macvlan_parent"] ?: "",
                macvlanMode = configMap["macvlan_mode"] ?: "",
                privileged = configMap["privileged"] ?: "",
                customInit = configMap["custom_init"] ?: "",
                memoryLimit = configMap["memory_limit"]?.toLongOrNull() ?: 0,
                // The CLI can set any period, we always write the default one.
                cpuQuota = (configMap["cpu_quota"]?.toLongOrNull() ?: 0) * ResourceLimits.CPU_PERIOD_US /
                    (configMap["cpu_period"]?.toLongOrNull()?.takeIf { it > 0 } ?: ResourceLimits.CPU_PERIOD_US),
                pidsLimit = configMap["pids_limit"]?.toLongOrNull() ?: 0,
                cpusetCpus = configMap["cpuset_cpus"] ?: "",
                allowSwap = configMap["allow_swap"] == "1",
                uuid = configMap["uuid"] ?: ""
            )
        } catch (e: Exception) {
            return null
        }
    }

    /**
     * Load .env file content for a container.
     */
    private fun loadEnvFileContent(containerName: String): String? {
        val envFilePath = "${getContainerDirectory(containerName)}/.env"
        val readResult = Shell.cmd("cat ${ContainerCommandBuilder.quote(envFilePath)} 2>/dev/null").exec()
        return if (readResult.isSuccess && readResult.out.isNotEmpty()) {
            readResult.out.joinToString("\n")
        } else {
            null
        }
    }

    /**
     * Check if a container is running and get its correct init PID.
     * Returns Pair<isRunning, pid>
     *
     * Uses 'droidspaces --name=X pid' which:
     *  - Reads the PID file directly (no pgrep guessing)
     *  - Checks kill(pid, 0) to confirm the process is alive
     *  - Prints just the PID number or "NONE"
     *  - NEVER calls cleanup_container_resources (safe to call post-start)
     *
     * Null when the backend gave no answer in time. That is not "stopped": a caller
     * that deletes, moves or archives a rootfs on "stopped" must not take it for one.
     */
    suspend fun checkContainerStatus(containerName: String): Pair<Boolean, Int?>? = withContext(Dispatchers.IO) {
        val result = Root.read("\"${Constants.DROIDSPACES_BINARY_PATH}\" --name=${ContainerCommandBuilder.quote(containerName)} pid 2>/dev/null")
        if (result.timedOut) return@withContext null
        // "NONE", or no output at all, is the stopped answer.
        val pid = result.out.firstOrNull()?.trim()?.toIntOrNull()
        if (pid != null && pid > 0) Pair(true, pid) else Pair(false, null)
    }

    /**
     * Get container info by name.
     * Note: name should be the sanitized directory name (spaces replaced with dashes).
     *
     * Throws when the config is there but the backend gave no answer about the container:
     * listing it as stopped would be a guess, so the caller keeps what it shows.
     */
    suspend fun getContainerInfo(name: String): ContainerInfo? = withContext(Dispatchers.IO) {
        val sanitizedName = sanitizeContainerName(name)
        val configPath = "$CONTAINERS_BASE_PATH/$sanitizedName/${Constants.CONTAINER_CONFIG_FILE}"
        val config = loadContainerConfig(configPath, sanitizedName) ?: return@withContext null
        // The pidfile is keyed by the real name from the config, not the directory's
        val (running, pid) = checkContainerStatus(config.name)
            ?: throw IOException("No answer from the backend for ${config.name}")
        config.copy(status = if (running) ContainerStatus.RUNNING else ContainerStatus.STOPPED, pid = pid)
    }

    /**
     * List active upstream interfaces by scanning all routing tables.
     *
     * Uses `table all` instead of the default table so that CLAT/Qualcomm
     * devices are correctly detected - on these devices every interface has
     * its own per-interface routing table and nothing appears in the main
     * table, so `ip route show default` returns empty.
     */
    suspend fun listUpstreamInterfaces(): List<String> = withContext(Dispatchers.IO) {
        val busybox = Constants.BUSYBOX_BINARY_PATH
        val cmd = "ip route show table all | $busybox grep '^default' | $busybox awk '{for(i=1;i<=NF;i++) if(\$i==\"dev\") print \$(i+1)}' | $busybox grep -Ev '^(ds-|dummy)' | $busybox sort -u"
        val result = Shell.cmd(cmd).exec()
        if (result.isSuccess) {
            result.out.map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
    }

    /**
     * Host interfaces a macvlan can sit on: Ethernet-type links (type 1), minus
     * our own, dummies and tunnels. Wi-Fi is listed too; whether a given access
     * point carries a second MAC is for the user to find out.
     */
    suspend fun listEthernetInterfaces(): List<String> = withContext(Dispatchers.IO) {
        // One grep over every type file: a cat per interface cost about a second
        // on a phone with 45 of them, most of them rmnet.
        val busybox = Constants.BUSYBOX_BINARY_PATH
        val result = Shell.cmd("$busybox grep -l '^1$' /sys/class/net/*/type; true").exec()
        result.out.mapNotNull { it.trim().removePrefix("/sys/class/net/").removeSuffix("/type").takeIf(String::isNotEmpty) }
            .filterNot { n -> ETHERNET_SKIP.any { n.startsWith(it) } }
    }

    /** Ours, dummies and tunnels: type 1 links a macvlan cannot usefully sit on. */
    private val ETHERNET_SKIP = listOf("ds-", "dummy", "ifb", "gretap", "erspan", "p2p")

    /**
     * Update container configuration.
     * Only updates the configurable options (hostname, flags), not name or rootfsPath.
     *
     * @param context Android context for temporary file creation
     * @param containerName Name of the container to update (will be sanitized)
     * @param newConfig New configuration values (only configurable fields are used)
     * @return Result.success on success, Result.failure on error
     */
    suspend fun updateContainerConfig(
        context: Context,
        containerName: String,
        newConfig: ContainerInfo
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // Reject control chars in single-line config values.
            ValidationUtils.validateConfigValues(newConfig).errorMessage?.let {
                return@withContext Result.failure(Exception(it))
            }
            val sanitizedName = sanitizeContainerName(containerName)
            val configPath = "$CONTAINERS_BASE_PATH/$sanitizedName/${Constants.CONTAINER_CONFIG_FILE}"

            // Build new config content using the shared method
            // Preserve the existing UUID -- never overwrite it with an empty value
            val configToWrite = if (newConfig.uuid.isNotEmpty()) {
                newConfig
            } else {
                val existingContent = Shell.cmd("cat ${ContainerCommandBuilder.quote(configPath)} 2>/dev/null").exec()
                    .out.joinToString("\n")
                val existingUuid = existingContent.lines()
                    .firstOrNull { it.startsWith("uuid=") }
                    ?.removePrefix("uuid=")?.trim() ?: ""
                newConfig.copy(uuid = existingUuid)
            }
            val configContent = configToWrite.toConfigContent()

            // Handle .env file
            val envFilePath = "${getContainerDirectory(containerName)}/.env"
            if (newConfig.envFileContent.isNullOrBlank()) {
                Root.change("rm -f ${ContainerCommandBuilder.quote(envFilePath)}")
            } else {
                val tempEnvFile = File("${context.cacheDir}/.env_${sanitizedName}")
                tempEnvFile.writeText(newConfig.envFileContent + "\n")
                val envResult = installFileDurably(tempEnvFile.absolutePath, envFilePath)
                tempEnvFile.delete()
                if (!envResult.isSuccess) {
                    val errorMsg = (envResult.out + envResult.err).joinToString("\n").trim()
                    return@withContext Result.failure(Exception("Failed to update environment variables: $errorMsg"))
                }
            }

            // Write config to temp file first (app can write to cache dir)
            // Use sanitizedName to avoid issues with spaces in filename
            val tempConfigFile = File("${context.cacheDir}/container_${sanitizedName}.config")
            tempConfigFile.writeText(configContent)

            val copyResult = installFileDurably(tempConfigFile.absolutePath, configPath)
            if (!copyResult.isSuccess) {
                tempConfigFile.delete()
                return@withContext Result.failure(Exception("Failed to update container config: ${copyResult.errorText()}"))
            }

            // Clean up temp config file
            tempConfigFile.delete()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Uninstall a container by stopping it (if running) and deleting its directory.
     * This function logs all operations using the provided logger callback.
     *
     * @param container Container to uninstall
     * @param logger Logger callback for logging operations
     * @return Result.success on success, Result.failure on error
     */
    suspend fun uninstallContainer(
        container: ContainerInfo,
        logger: ViewModelLogger
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            logger.i("Starting uninstallation of container: ${container.name}")
            logger.i("")

            // Step 1: Check if container is running
            logger.i("Step 1: Checking container status...")
            // No answer counts as running: the stop below then decides, and a stop that
            // fails aborts the uninstall instead of deleting a rootfs that may be in use
            val isRunning = checkContainerStatus(container.name)?.first ?: true

            if (isRunning) {
                logger.i("Container is currently running. Stopping it first...")
                logger.i("")

                // Stop the container using droidspaces command
                val stopCommand = ContainerCommandBuilder.buildStopCommand(container)
                logger.i("Executing: $stopCommand")

                val stopResult = Root.change("$stopCommand 2>&1", LIFECYCLE_TIMEOUT_MS)
                logResult(stopResult, logger)

                if (!stopResult.isSuccess) {
                    logger.e("Failed to stop container (exit code: ${stopResult.code})")
                    logger.e("Uninstallation aborted.")
                    return@withContext Result.failure(Exception("Failed to stop container before uninstallation"))
                }

                logger.i("Container stopped successfully.")
                logger.i("")

                // Wait a moment for the container to fully stop
                kotlinx.coroutines.delay(500)
            } else {
                logger.i("Container is not running. Proceeding with deletion...")
                logger.i("")
            }

            // Step 2: Delete the rootfs if it lives outside the container directory.
            val containerPath = getContainerDirectory(container.name)
            val rootfsPath = readRootfsPath(container.name) ?: container.rootfsPath

            if (rootfsPath.isNotBlank() && !rootfsPath.startsWith("$containerPath/")) {
                logger.i("Step 2: Deleting rootfs at custom location...")
                logger.i("Rootfs path: $rootfsPath")
                deleteExternalRootfs(rootfsPath, logger)
                logger.i("")
            }

            // Step 3: Delete the container directory
            logger.i("Step 3: Deleting container directory...")
            // Delete the parent directory (which contains rootfs and config)
            logger.i("Container path: $containerPath")

            val deleteCommand = ContainerCommandBuilder.buildDeleteCommand(containerPath, container.useSparseImage)
            logger.i("Executing: $deleteCommand")

            val deleteResult = Root.change(deleteCommand, BULK_TIMEOUT_MS)
            logResult(deleteResult, logger)

            if (!deleteResult.isSuccess) {
                logger.e("Failed to delete container directory (exit code: ${deleteResult.code})")
                return@withContext Result.failure(Exception("Failed to delete container directory"))
            }

            logger.i("Container directory successfully deleted.")
            logger.i("")
            logger.i("Uninstallation completed successfully!")

            Result.success(Unit)
        } catch (e: Exception) {
            logger.e("Exception during uninstallation: ${e.message}")
            logger.e(e.stackTraceToString())
            Result.failure(e)
        }
    }
}
