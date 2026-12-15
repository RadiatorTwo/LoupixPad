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
    fun announcementNeverReplacesWhatIsKnown() {
        val known = Endpoint(host.addresses, 47815, "key")
        assertEquals(listOf(known), host.endpoints(null))
        // Another port, which may be forged: the stored one is still tried.
        assertEquals(
            listOf(Endpoint(listOf("10.0.0.2", "10.0.0.9"), 50000, "key"), known),
            host.endpoints(found("10.0.0.9", "10.0.0.2")),
        )
        // The same port: no address twice.
        assertEquals(
            listOf(Endpoint(listOf("10.0.0.2", "10.0.0.9"), 47815, "key"), Endpoint(listOf("10.0.0.1", "10.0.0.3"), 47815, "key")),
            host.endpoints(found("10.0.0.9", "10.0.0.2").copy(port = 47815)),
        )
        assertEquals(
            listOf(known),
            host.endpoints(DiscoveredHost("h", "PC", host.addresses, 47815)),
        )
        val many = found(*Array(50) { "10.1.0.$it" })
        assertEquals(6, host.endpoints(many).first().addresses.size)
    }

    @Test
    fun connectionIsRemembered() {
        val connected = host.connectedTo("10.0.0.8", 50000, now = 42)
        assertEquals(listOf("10.0.0.8", "10.0.0.1", "10.0.0.2", "10.0.0.3"), connected.addresses)
        assertEquals(host.addresses, host.connectedTo("10.0.0.1", 47815, now = 42).addresses)
        assertEquals(50000, connected.port)
        assertEquals(42, connected.lastUsed)
        assertEquals("key", connected.fingerprint)
    }
}
