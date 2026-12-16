package com.loupixdeck.pad.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageIndicatorTest {
    @Test
    fun tapsAndSwipesTurnThePage() {
        assertEquals(-1, pageTurn(0f, 0f, true, 24f))
        assertEquals(1, pageTurn(5f, -5f, false, 24f))
        // A swipe counts the same wherever it starts.
        for (left in listOf(true, false)) {
            assertEquals(1, pageTurn(-30f, 10f, left, 24f))
            assertEquals(-1, pageTurn(30f, 10f, left, 24f))
            assertNull(pageTurn(30f, 40f, left, 24f))
            assertNull(pageTurn(18f, 0f, left, 24f))
        }
    }

    @Test
    fun wallpaperIsDrawnPixelByPixel() {
        val display = IntSize(1080, 2400)
        assertEquals(IntOffset.Zero to display, coveringRect(display, display, display))
        // Only a part of the display: the centre of the picture, still not scaled.
        assertEquals(IntOffset(0, -600) to display, coveringRect(display, display, IntSize(1080, 1200)))
        assertEquals(IntOffset.Zero to display, coveringRect(IntSize(540, 1200), display, display))
        assertEquals(IntSize(1200, 2400), coveringRect(IntSize(600, 1200), display, display).second)
    }
}
