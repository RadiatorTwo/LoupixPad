package com.loupixdeck.pad.storage

import com.loupixdeck.pad.connection.DiscoveredHost
import com.loupixdeck.pad.connection.Endpoint
import org.junit.Assert.assertEquals
import org.junit.Test

class HostStoreTest {
    private val host = PairedHost("h", "PC", listOf("10.0.0.1", "10.0.0.2", "10.0.0.3"), 47815, "key", "d", "t")

    private fun found(vararg addresses: String) = DiscoveredHost("h", "PC", addresses.toList(), 50000)

    @Test
    fun listOfAnEarlierVersionIsRead() {
        val text = """[{"id":"h","name":"PC","addresses":["10.0.0.1","10.0.0.2","10.0.0.3"],"port":47815,""" +
            """"fingerprint":"key","deviceId":"d","encryptedToken":"t"}]"""
        assertEquals(listOf(host), decodeHosts(text))
        val used = listOf(host.copy(lastUsed = 5))
        assertEquals(used, decodeHosts(encodeHosts(used)))
    }

    @Test
    fun announcedAddressesComeBeforeOldOnes() {
        assertEquals(Endpoint(host.addresses, 47815, "key"), host.endpoint(null))
        assertEquals(
            Endpoint(listOf("10.0.0.2", "10.0.0.9", "10.0.0.1", "10.0.0.3"), 50000, "key"),
            host.endpoint(found("10.0.0.9", "10.0.0.2")),
        )
    }

    @Test
    fun connectionIsRemembered() {
        val endpoint = host.endpoint(found("10.0.0.9", "10.0.0.8", "10.0.0.7", "10.0.0.6"))
        val connected = host.connectedTo("10.0.0.8", endpoint, now = 42)
        assertEquals(listOf("10.0.0.8", "10.0.0.9", "10.0.0.7", "10.0.0.6", "10.0.0.1", "10.0.0.2"), connected.addresses)
        assertEquals(50000, connected.port)
        assertEquals(42, connected.lastUsed)
        assertEquals("key", connected.fingerprint)
    }
}
