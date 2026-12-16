package com.loupixdeck.pad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckArrangementTest {
    @Test
    fun landscapePutsDialsOnTheSides() {
        val sides = (0..6).map { dials ->
            arrangeDeck(780f, 360f, 4, 3, dials).let {
                assertEquals(0, it.below)
                if (dials > 0) assertEquals(360f, it.barHeight)
                it.left to it.right
            }
        }
        assertEquals(listOf(0 to 0, 1 to 0, 1 to 1, 2 to 1, 2 to 2, 3 to 2, 3 to 3), sides)
    }

    @Test
    fun portraitPutsDialsBelow() {
        for (dials in 0..6) {
            val deck = arrangeDeck(360f, 780f, 4, 3, dials)
            assertEquals(Triple(0, 0, dials), Triple(deck.left, deck.right, deck.below))
        }
    }

    @Test
    fun keysLeaveRoomForTheIndicator() {
        assertEquals(90f, arrangeDeck(360f, 780f, 4, 3, 0).keySize)
        assertEquals(104f, arrangeDeck(780f, 360f, 4, 3, 0).keySize)
        // Wide keys leave free room below them, which is enough.
        assertEquals(60f, arrangeDeck(480f, 360f, 8, 3, 0).keySize)
    }

    @Test
    fun everythingFitsOnTheScreen() {
        for ((width, height) in listOf(360f to 780f, 780f to 360f)) {
            for (columns in 1..8) for (rows in 1..8) for (dials in 0..6) {
                val deck = arrangeDeck(width, height, columns, rows, dials)
                val case = "$columns x $rows, $dials dials on $width x $height: $deck"
                val side = deck.left + deck.right
                val below = if (deck.below > 0) deck.barHeight else 0f
                assertTrue(case, deck.keySize >= 20)
                assertTrue(case, deck.keySize * columns + side * deck.barWidth <= width + 0.01f)
                assertTrue(case, deck.keySize * rows + INDICATOR_HEIGHT + below <= height + 0.01f)
                assertTrue(case, deck.below * deck.barWidth <= width + 0.01f)
                // Wide enough for "100%".
                if (dials > 0) assertTrue(case, deck.barWidth >= 56 && deck.barHeight >= 140)
            }
        }
    }
}
