package com.droidspaces.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ResourceLimitsTest {
    @Test
    fun coresNextToEachOtherAreOneRun() {
        assertEquals(listOf(0..1), ResourceLimits.coreRuns("0,1"))
        assertEquals(listOf(0..3), ResourceLimits.coreRuns("0-3"))
        assertEquals(listOf(0..2, 6..6), ResourceLimits.coreRuns("6, 0-1,2"))
        assertEquals(emptyList<IntRange>(), ResourceLimits.coreRuns(""))
        assertEquals("0-1, 4", ResourceLimits.coresShort("0,1,4"))
        assertEquals(null, ResourceLimits.coresShort(""))
    }
}
