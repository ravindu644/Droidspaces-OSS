package com.droidspaces.app.util

/**
 * OpenWrt's procd: chkprocd.sh for the list, /etc/init.d/<service> for the actions.
 * /etc/init.d alone is no proof, OpenRC and SysV have it too: /etc/openwrt_release
 * names the distro and the procd, ubusd, ubus or service binaries confirm the stack.
 */
object ContainerProcdManager : ContainerInitManager(
    "chkprocd.sh",
    "[ -f /etc/openwrt_release ] && { [ -x /sbin/procd ] || [ -x /sbin/ubusd ] || command -v ubus >/dev/null 2>&1 || command -v service >/dev/null 2>&1; }",
) {
    private val safeActions = setOf("start", "stop", "restart", "reload", "enable", "disable", "status")

    /** An init script whose state cannot be read is UNKNOWN rather than guessed. */
    suspend fun getAllServices(containerName: String): List<ServiceInfo> =
        serviceLines(containerName).filter { isSafeServiceName(it[0]) }.map { (name, enabled, running, description) ->
            val info = service(name, description, enabled == "enabled", running == "running")
            if (running == "unknown") info.copy(status = ServiceStatus.UNKNOWN) else info
        }

    private suspend fun initd(containerName: String, serviceName: String, act: String): CommandResult {
        if (act !in safeActions) return CommandResult(2, emptyList(), listOf("Unsupported OpenWrt service action: $act"))
        return action(containerName, serviceName) { "/etc/init.d/$it $act" }
    }

    suspend fun startService(containerName: String, serviceName: String) = initd(containerName, serviceName, "start")
    suspend fun stopService(containerName: String, serviceName: String) = initd(containerName, serviceName, "stop")
    suspend fun restartService(containerName: String, serviceName: String) = initd(containerName, serviceName, "restart")
    suspend fun reloadService(containerName: String, serviceName: String) = initd(containerName, serviceName, "reload")
    suspend fun enableService(containerName: String, serviceName: String) = initd(containerName, serviceName, "enable")
    suspend fun disableService(containerName: String, serviceName: String) = initd(containerName, serviceName, "disable")
}
