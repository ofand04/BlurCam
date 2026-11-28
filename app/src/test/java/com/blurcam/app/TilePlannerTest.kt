package com.blurcam.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilePlannerTest {
    @Test
    fun smallImageUsesOneTile() {
        assertEquals(listOf(0), TilePlanner.starts(900, 1280, 320))
    }

    @Test
    fun finalTileAlwaysReachesFarEdge() {
        val starts = TilePlanner.starts(3072, 1280, 320)
        assertEquals(1792, starts.last())
        assertEquals(3072, starts.last() + 1280)
    }

    @Test
    fun adjacentTilesOverlapAndNeverLeaveGaps() {
        val starts = TilePlanner.starts(4200, 1280, 320)
        for (index in 0 until starts.lastIndex) {
            assertTrue(starts[index + 1] - starts[index] <= 1280 - 320)
        }
    }

    @Test
    fun zoomTilesCoverTheFarEdgeAndOverlap() {
        val starts = TilePlanner.starts(3072, 640, 192)
        assertEquals(2432, starts.last())
        assertEquals(3072, starts.last() + 640)
        for (index in 0 until starts.lastIndex) {
            assertTrue(starts[index + 1] - starts[index] <= 640 - 192)
        }
    }
}
