package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ContainerConfigStateTest {
    private val envFile = "/data/local/Droidspaces/Containers/web/.env"

    // The way the cached list is read: the config, without the variables.
    private val unread = ContainerManager.parseConfig("name=web\nenv_file=$envFile\n", "web", loadEnvironment = false)!!

    private fun ContainerInfo.savedEnvFile() = ContainerManager.parseConfigValues(toConfigContent())["env_file"]

    @Test
    fun `variables that were not read stay through a save`() {
        val saved = unread.withConfig(unread.toConfigState())
        assertEquals(null, saved.envFileContent)
        assertEquals(envFile, saved.savedEnvFile())
    }

    @Test
    fun `emptying the list is not the same as not reading it`() {
        val read = unread.copy(envFileContent = "A=1")
        assertEquals(envFile, read.savedEnvFile())
        val emptied = read.withConfig(read.toConfigState().copy(envFileContent = ""))
        assertEquals("", emptied.envFileContent)
        assertEquals(null, emptied.savedEnvFile())
    }
}
