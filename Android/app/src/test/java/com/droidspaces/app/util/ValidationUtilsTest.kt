package com.droidspaces.app.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationUtilsTest {
    @Test
    fun `a DNS list takes every address the backend takes`() {
        listOf("", "1.1.1.1,8.8.8.8", "2620:fe::fe", "FD00::53,1.1.1.1", "fe80::1%eth0", "1.1.1.1, 8.8.8.8", "1.1.1.1 8.8.8.8")
            .forEach { assertTrue(it, ValidationUtils.isValidDnsServers(it)) }
    }

    @Test
    fun `a DNS list refuses names and what breaks its line`() {
        listOf("dns.google", "1.1.1.1;8.8.8.8", "fe80::1%", "1.1.1.1\nprivileged=full", "1.1.1.1\t8.8.8.8")
            .forEach { assertFalse(it, ValidationUtils.isValidDnsServers(it)) }
    }
}
