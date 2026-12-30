package com.droidspaces.app.util

/** OpenRC: chkopenrc.sh for the list, rc-service and rc-update for the actions. */
object ContainerOpenRCManager : ContainerInitManager("chkopenrc.sh", "command -v rc-service") {

    suspend fun getAllServices(containerName: String): List<ServiceInfo> =
        serviceLines(containerName).map { (name, enabled, running, description) ->
            service(name, description, enabled == "enabled", running == "running")
        }

    suspend fun startService(containerName: String, serviceName: String) = action(containerName, serviceName) { "rc-service $it start" }
    suspend fun stopService(containerName: String, serviceName: String) = action(containerName, serviceName) { "rc-service $it stop" }
    suspend fun restartService(containerName: String, serviceName: String) = action(containerName, serviceName) { "rc-service $it restart" }
    suspend fun enableService(containerName: String, serviceName: String) = action(containerName, serviceName) { "rc-update add $it default" }
    suspend fun disableService(containerName: String, serviceName: String) = action(containerName, serviceName) { "rc-update del $it" }
}
