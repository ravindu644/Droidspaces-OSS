package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ContainerOSInfoManagerTest {
    private val manager = ContainerOSInfoManager

    private fun run(pid: Int) = ContainerOSInfoManager.OSInfo(null, null, null, null, null, null, null, pid = pid)

    @Before
    fun clean() = manager.forgetReadings()

    @Test
    fun aRestartEndsTheReadingAndTheOneStillOnItsWay() {
        val began = System.nanoTime()
        manager.keep(mapOf("a" to run(10)), began)
        manager.endRuns(mapOf("a" to 20))
        assertNull(manager.live["a"])
        manager.keep(mapOf("a" to run(10)), began)
        assertNull(manager.live["a"])
        // Before anything was read, too
        manager.endRuns(mapOf("b" to 20))
        manager.keep(mapOf("b" to run(10)), began)
        assertNull(manager.live["b"])
    }

    @Test
    fun aReadingOfTheLastVisitStaysOut() {
        val began = System.nanoTime()
        manager.forgetReadings()
        manager.keep(mapOf("f" to run(10)), began)
        assertNull(manager.live["f"])
    }

    @Test
    fun aReadingOfTheSameRunStays() {
        val began = System.nanoTime()
        manager.endRuns(mapOf("c" to 10, "d" to 10))
        manager.keep(mapOf("c" to run(10)), began)
        manager.endRuns(mapOf("c" to 10))
        assertEquals(10, manager.live["c"]?.pid)
    }

    @Test
    fun aRunThatWasTakenForOverIsReadAgain() {
        // `pid` that failed once says "stopped" too, and the container still has its pid
        manager.keep(mapOf("e" to run(10)), System.nanoTime())
        manager.endRuns(mapOf("e" to null))
        assertNull(manager.live["e"])
        manager.keep(mapOf("e" to run(10)), System.nanoTime())
        assertEquals(10, manager.live["e"]?.pid)
    }
}
