package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ContainerOSInfoManagerTest {
    private val manager = ContainerOSInfoManager

    private fun run(pid: Int) = ContainerOSInfoManager.OSInfo(null, null, null, null, null, null, null, pid = pid)

    @Before
    fun clean() {
        manager.live.clear()
        manager.startVisit()
    }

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
        manager.startVisit()
        manager.keep(mapOf("f" to run(10)), began)
        assertNull(manager.live["f"])
    }

    @Test
    fun aNewVisitKeepsAReadingAsOldUntilTheNextOne() {
        manager.keep(mapOf("g" to run(10)), System.nanoTime())
        ContainerUsersManager.services["g"] = ContainerUsersManager.Services(emptyList())
        assertEquals(false, manager.live["g"]?.isOld)
        manager.startVisit()
        assertEquals(run(10).copy(isOld = true), manager.live["g"])
        assertEquals(ContainerUsersManager.Services(emptyList(), isOld = true), ContainerUsersManager.services["g"])
        // The same run says nothing about the values in it
        manager.endRuns(mapOf("g" to 10))
        assertEquals(true, manager.live["g"]?.isOld)
        manager.keep(mapOf("g" to run(10)), System.nanoTime())
        assertEquals(run(10), manager.live["g"])
        // A reading does not count the services
        assertEquals(ContainerUsersManager.Services(emptyList(), isOld = true), ContainerUsersManager.services["g"])
    }

    @Test
    fun whatEndedWhileAwayGoes() {
        for ((name, pid) in listOf("restarted" to 20, "stopped" to null)) {
            manager.keep(mapOf(name to run(10)), System.nanoTime())
            ContainerUsersManager.services[name] = ContainerUsersManager.Services(emptyList())
            manager.startVisit()
            manager.endRuns(mapOf(name to pid))
            assertNull(manager.live[name])
            assertNull(ContainerUsersManager.services[name])
        }
    }

    @Test
    fun anOldReadingGoesWhenNoNewOneCanBeHad() {
        val lastVisit = System.nanoTime()
        manager.keep(mapOf("i" to run(10), "j" to run(11)), lastVisit)
        manager.startVisit()
        // One that Android froze with the app says nothing about this visit
        manager.gaveNoAnswer(lastVisit)
        assertEquals(false, manager.noAnswer)
        assertEquals(true, manager.live["i"]?.isOld)
        manager.keep(mapOf("j" to run(11)), System.nanoTime())
        manager.gaveNoAnswer(System.nanoTime())
        assertEquals(true, manager.noAnswer)
        assertNull(manager.live["i"])
        assertEquals(run(11), manager.live["j"])
    }

    @Test
    fun aReadingOfAnotherRunEndsTheCountOfServices() {
        manager.keep(mapOf("h" to run(10)), System.nanoTime())
        ContainerUsersManager.services["h"] = ContainerUsersManager.Services(emptyList())
        manager.startVisit()
        manager.keep(mapOf("h" to run(20)), System.nanoTime())
        assertEquals(run(20), manager.live["h"])
        assertNull(ContainerUsersManager.services["h"])
    }

    @Test
    fun theCountOfServicesOutlastsALostReadingOfTheSameRun() {
        manager.keep(mapOf("k" to run(10)), System.nanoTime())
        manager.startVisit()
        manager.gaveNoAnswer(System.nanoTime())
        assertNull(manager.live["k"])
        ContainerUsersManager.services["k"] = ContainerUsersManager.Services(emptyList())
        manager.endRuns(mapOf("k" to 10))
        assertEquals(ContainerUsersManager.Services(emptyList()), ContainerUsersManager.services["k"])
        // Without the reading, another run still ends it
        manager.keep(mapOf("k" to run(20)), System.nanoTime())
        assertNull(ContainerUsersManager.services["k"])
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
