package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigErrorsTest {
    private val web = ContainerInfo(name = "web", hostname = "web", rootfsPath = "/x", staticNatIp = "172.28.5.5")
    private fun check(state: ContainerConfigState) = ValidationUtils.validateConfig("me", state, listOf(web))

    @Test
    fun onlyTheChosenNetworkModeCanBeWrong() {
        assertTrue(check(ContainerConfigState()).isValid)
        assertFalse(check(ContainerConfigState(netMode = "gateway")).isValid)
        assertTrue(check(ContainerConfigState(netMode = "gateway", gatewayContainer = "web")).isValid)
        assertFalse(check(ContainerConfigState(netMode = "macvlan")).isValid)
        assertEquals(web, check(ContainerConfigState(staticNatIp = "172.28.5.5")).ipHolder)
        assertTrue(check(ContainerConfigState(netMode = "host", staticNatIp = "172.28.5.5")).isValid)
    }

    // The network page saves its own part while a field on the page behind it is still wrong
    @Test
    fun aWrongFieldElsewhereDoesNotHoldTheNetworkPage() {
        val errors = check(ContainerConfigState(customInit = "sbin/init"))
        assertTrue(errors.networkValid)
        assertFalse(errors.isValid)
        assertFalse(check(ContainerConfigState(pidsLimit = 1)).isValid)
    }
}
