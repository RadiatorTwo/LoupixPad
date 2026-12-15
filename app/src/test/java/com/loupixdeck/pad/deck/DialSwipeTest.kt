package com.loupixdeck.pad.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialSwipeTest {
    private val swipe = DialSwipe(stepPx = 10f, slopPx = 6f)

    private fun moves(vararg dy: Float) = dy.map(swipe::move)

    @Test
    fun movementAddsUpToSteps() = assertEquals(listOf(0, 0, 1, 0, 1), moves(-4f, -4f, -4f, -7f, -1f))

    @Test
    fun longMovementIsSeveralSteps() = assertEquals(listOf(3, 0, 1), moves(-35f, -4f, -1f))

    @Test
    fun downIsNegative() = assertEquals(listOf(0, -1, -2), moves(5f, 5f, 20f))

    @Test
    fun turningBackNeedsAFullStep() = assertEquals(listOf(0, 0, -1), moves(-9f, 9f, 1f))

    @Test
    fun turningIsNeverATap() {
        assertEquals(listOf(0, 1), moves(5f, -10f))
        assertFalse(swipe.isTap)
    }

    @Test
    fun movementEndsATap() {
        assertTrue(swipe.isTap)
        swipe.move(-3f)
        swipe.move(5f)
        assertTrue(swipe.isTap)
        swipe.move(4f)
        assertFalse(swipe.isTap)
        swipe.move(-6f)
        assertFalse(swipe.isTap)
    }
}
