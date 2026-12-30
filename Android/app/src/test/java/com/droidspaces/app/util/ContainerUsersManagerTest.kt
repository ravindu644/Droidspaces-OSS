package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ContainerUsersManagerTest {
    @Test
    fun onlyNamesSafeInARootCommandAreUsers() {
        val real = listOf("ravindu", "John.Doe", "build-user", "_apt", "1000user", "me@corp.example", "c++")
        val hostile = listOf("", "a;reboot", "x' ; id ; '", "\$(id)", "`id`", "a b", "a\nb", "-nOther", "--reset")
        assertEquals(real, (real + hostile).filter(ContainerUsersManager.SAFE_USER::matches))
    }
}
