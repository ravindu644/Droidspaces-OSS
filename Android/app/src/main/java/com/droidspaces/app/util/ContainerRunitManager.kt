package com.droidspaces.app.util

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** runit: chkrunit.sh for the lists and for every action, since the script owns the
 * sv and active-directory discovery rather than trusting sv's compiled-in default. */
object ContainerRunitManager : ContainerInitManager("chkrunit.sh", "command -v sv") {

    suspend fun getAllServices(containerName: String): List<ServiceInfo> = coroutineScope {
        val (running, enabled, disabled) = listOf("--running", "--enabled", "--disabled")
            .map { async { runScript(containerName, it).map { line -> line.split("|", limit = 2) } } }.awaitAll()
        val names = running.map { it[0] }.toSet()
        fun rows(lines: List<List<String>>, isEnabled: Boolean) = lines.map { line ->
            service(line[0], "", isEnabled, line[0] in names, runsAtBoot = line.getOrNull(1) != "run-at-boot: disabled")
        }
        // What runs is linked in the active directory, so the enabled ones hold it already
        (rows(enabled, true) + rows(disabled, false)).distinctBy { it.name }
    }

    private suspend fun sv(containerName: String, serviceName: String, flag: String) =
        action(containerName, serviceName) { scriptAction(flag, it) }

    suspend fun startService(containerName: String, serviceName: String) = sv(containerName, serviceName, "--sv up")
    suspend fun stopService(containerName: String, serviceName: String) = sv(containerName, serviceName, "--sv down")
    suspend fun restartService(containerName: String, serviceName: String) = sv(containerName, serviceName, "--sv restart")
    suspend fun enableService(containerName: String, serviceName: String) = sv(containerName, serviceName, "--enable")
    suspend fun disableService(containerName: String, serviceName: String) = sv(containerName, serviceName, "--disable")
    suspend fun toggleDefaultState(containerName: String, serviceName: String) = sv(containerName, serviceName, "--toggle-boot")
}
