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
            enableAnland = true, selinuxPermissive = true,
            allowSandboxing = true, volatileMode = true, runAtBoot = true, forceCgroupv1 = true,
            privileged = "nocaps", allowSwap = true
        )
        val expected = before.copy(
            unprivileged = true, enableHwAccess = false, enableAndroidStorage = false,
            forceCgroupv1 = false, privileged = "", enableGpuMode = true
        )
        assertEquals(expected, host.coerce(before.copy(unprivileged = true)))

        // GPU Access only steps in for Anland.
        assertEquals(
            expected.copy(enableAnland = false, enableGpuMode = false),
            host.coerce(before.copy(enableAnland = false, unprivileged = true))
        )
    }

    // Both on can only come from the command line. Which one was meant is not ours to guess.
    @Test
    fun `a config with Anland and Zygone is left as it is`() {
        val both = ContainerConfigState(enableGpuMode = true, enableAnland = true, enableZygone = true)
        assertEquals(both, host.copy(flags = mapOf("zygone" to true, "zygone_daemon" to true)).coerce(both))
    }

    // What changes within a boot is never written into a saved config.
    @Test
    fun `only the Android version turns Zygone off`() {
        val on = ContainerConfigState(enableZygone = true)
        assertEquals(on, host.copy(flags = mapOf("zygone" to false, "zygone_daemon" to false)).coerce(on))
        assertEquals(on.copy(enableZygone = false), host.copy(flags = mapOf("zygone_os" to false)).coerce(on))
    }
}
