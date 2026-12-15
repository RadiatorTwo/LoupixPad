package com.loupixdeck.pad.connection

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectTest {
    @Test
    fun onlyTemporaryFailuresAreTriedAgain() {
        assertEquals(
            setOf(
                Failure.UNREACHABLE, Failure.LOST, Failure.HOST_ERROR, Failure.RATE_LIMITED,
                // Another computer can have the address while the host is away.
                Failure.WRONG_CERTIFICATE,
            ),
            Failure.entries.filter { it.isTemporary() }.toSet(),
        )
    }

    @Test
    fun pausesGrowUntilAConnectionLasts() {
        val pauses = RetryPauses()
        val expected = listOf(500.milliseconds, 1.seconds, 2.seconds, 4.seconds, 8.seconds, 10.seconds, 10.seconds)
        assertEquals(expected, List(7) { pauses.next() })

        // A host that accepts the connection and drops it at once.
        pauses.connectionEnded(lasted = 9.seconds)
        assertEquals(10.seconds, pauses.next())
        pauses.connectionEnded(lasted = 10.seconds)
        assertEquals(expected, List(7) { pauses.next() })
    }
}
