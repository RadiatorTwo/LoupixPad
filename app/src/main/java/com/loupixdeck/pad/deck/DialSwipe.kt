package com.loupixdeck.pad.deck

import kotlin.math.abs
import kotlin.math.sign

/**
 * Turns the vertical movement of one finger into the steps of a dial. Only movement counts, not where
 * the finger is, so a value never jumps to it.
 */
class DialSwipe(private val stepPx: Float, private val slopPx: Float) {
    private var distance = 0f
    private var rest = 0f

    /** True as long as the finger has stayed where it went down and has turned nothing. */
    var isTap = true
        private set

    /** Handles a movement by [dy], which is negative upwards. Returns the steps; up is positive. */
    fun move(dy: Float): Int {
        distance += dy
        if (abs(distance) >= slopPx) isTap = false

        // Turning back starts over, so that a trembling finger at the edge of a step does not flicker.
        if (dy.sign != rest.sign && dy != 0f) rest = 0f
        rest += dy
        val steps = (rest / stepPx).toInt()
        rest -= steps * stepPx
        if (steps != 0) isTap = false
        return -steps
    }
}
