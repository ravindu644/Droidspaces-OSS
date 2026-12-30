package com.droidspaces.app.util

import com.droidspaces.app.ui.component.menuCut
import org.junit.Assert.assertEquals
import org.junit.Test

/** Heights in pixels at 1.75 per dp: 84 is an item at the normal font size, 103 one at 1.5. */
class MenuCutTest {
    private fun items(count: Int, height: Int) = IntArray(count) { height }

    @Test
    fun aLongMenuOfValuesStopsInTheMiddleOfItsSeventhItem() {
        assertEquals(546, menuCut(items(7, 84), 1400, most = 7)) // 312dp
        assertEquals(6 * 103 + 51, menuCut(items(7, 103), 1400, most = 7))
        assertEquals(6 * 103 + 51, menuCut(items(20, 103), 1400, most = 7))
    }

    @Test
    fun aMenuOfActionsShowsAllThereIsRoomFor() {
        assertEquals(1400, menuCut(items(7, 84), 1400))
        assertEquals(1400, menuCut(items(12, 103), 1400))
        // Thirteen do not fit: cut in the middle of the last one that gets that far
        assertEquals(12 * 103 + 51, menuCut(items(13, 103), 1300))
    }

    @Test
    fun aWrappedLabelMovesTheCutOnlyWhenItStandsAboveIt() {
        assertEquals(5 * 84 + 126 + 42, menuCut(intArrayOf(126, 84, 84, 84, 84, 84, 84), 1400, most = 7))
        assertEquals(546, menuCut(items(7, 84) + 126, 1400, most = 7))
    }

    @Test
    fun aShortWindowCutsAnEarlierItemInTheMiddle() {
        assertEquals(5 * 103 + 51, menuCut(items(7, 103), 630, most = 7))
        assertEquals(5 * 103 + 51, menuCut(items(7, 103), 630))
        assertEquals(3 * 103 + 51, menuCut(items(5, 103), 400))
    }

    @Test
    fun aMenuThatFitsIsNotCut() = assertEquals(1400, menuCut(items(6, 103), 1400, most = 7))
}
