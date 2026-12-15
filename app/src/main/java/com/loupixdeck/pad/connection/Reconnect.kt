package com.loupixdeck.pad.connection

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** True when the same attempt can succeed later without the user doing anything. */
fun Failure.isTemporary(): Boolean = when (this) {
    Failure.UNREACHABLE, Failure.LOST, Failure.HOST_ERROR, Failure.RATE_LIMITED -> true
    Failure.WRONG_CERTIFICATE, Failure.UPDATE_HOST, Failure.UPDATE_APP, Failure.CODE_INVALID,
    Failure.TOKEN_INVALID, Failure.REMOVED, Failure.REPLACED,
    -> false
}

/** The growing pauses between attempts to connect. */
class RetryPauses {
    private var attempts = 0

    fun next(): Duration = PAUSES[minOf(attempts++, PAUSES.lastIndex)]

    /** Starts over after a connection that lasted. One that the host drops at once changes nothing. */
    fun connectionEnded(lasted: Duration) {
        if (lasted >= STABLE) attempts = 0
    }

    private companion object {
        val PAUSES = listOf(500.milliseconds, 1.seconds, 2.seconds, 4.seconds, 8.seconds, 10.seconds)
        val STABLE = 10.seconds
    }
}
