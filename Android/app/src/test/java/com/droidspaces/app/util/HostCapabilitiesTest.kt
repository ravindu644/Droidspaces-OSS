package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class HostCapabilitiesTest {
    private val host = HostCapabilities(mapOf("macvlan" to true), requirementsMet = true, backendVersion = "")

    // Every setting on, then the switch: only what a user namespace cannot have may change.
    @Test
    fun `going unprivileged keeps what both types support`() {
        val before = ContainerConfigState(
            netMode = "macvlan", disableIPv6 = true, enableAndroidStorage = true, enableHwAccess = true,
            enableAnland = true, enableVirgl = true, enablePulseaudio = true, selinuxPermissive = true,
            allowSandboxing = true, volatileMode = true, runAtBoot = true, forceCgroupv1 = true,
            privileged = "nocaps", allowSwap = true
        )
        val expected = before.copy(
            unprivileged = true, enableHwAccess = false, enableAndroidStorage = false,
            forceCgroupv1 = false, privileged = "", enableGpuMode = true
        )
        assertEquals(expected, host.coerce(before.copy(unprivileged = true)))

        val x11 = before.copy(enableAnland = false, enableTermuxX11 = true)
        assertEquals(
            expected.copy(enableAnland = false, enableTermuxX11 = true, enableGpuMode = false),
            host.coerce(x11.copy(unprivileged = true))
        )
    }
}
