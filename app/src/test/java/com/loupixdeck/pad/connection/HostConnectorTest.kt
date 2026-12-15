package com.loupixdeck.pad.connection

import com.loupixdeck.pad.protocol.ClientInfo
import com.loupixdeck.pad.protocol.Message
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HostConnectorTest {
    private val certificate = HeldCertificate.Builder().commonName("LoupixDeck").build()
    private val server = MockWebServer()
    private val received = LinkedBlockingQueue<String>()
    private val sockets = LinkedBlockingQueue<WebSocket>()
    private val connector = HostConnector(connectTimeout = 1.seconds, silenceTimeout = 2.seconds)
    private val greeting = Message.pair("code", ClientInfo("Phone", "android", "1"))

    private val welcome = """{"type":"welcome","protocol":{"major":1,"minor":0},"capabilities":[],""" +
        """"host":{"id":"h","name":"PC","version":"1"},"device":{"id":"d","token":"t"}}"""

    @Before
    fun start() {
        val certificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        server.useHttps(certificates.sslSocketFactory())
        server.start()
    }

    @After
    fun stop() = server.close()

    private fun answerWith(answer: String?) = server.enqueue(
        MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sockets.add(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (received.isEmpty() && sockets.size == 1 && answer != null) webSocket.send(answer)
                received.add(text)
            }

            // Otherwise the server waits for the socket when it stops.
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }
        }).build(),
    )

    private fun endpoint(
        addresses: List<String> = listOf("127.0.0.1"),
        fingerprint: String = fingerprintOf(certificate.certificate),
    ) = Endpoint(addresses, server.port, fingerprint)

    private fun connect(endpoint: Endpoint = endpoint()) = runBlocking {
        withTimeout(20.seconds) { connector.connect(endpoint, greeting) }
    }

    @Test
    fun rightKeyConnectsAndPingIsAnswered() = runBlocking {
        answerWith(welcome)
        val result = connect() as ConnectResult.Connected
        assertEquals("t", result.welcome.device?.token)
        assertEquals(greeting.encode(), received.poll(5, TimeUnit.SECONDS))

        val messages = mutableListOf<Message>()
        val binary = mutableListOf<ByteArray>()
        val end = async { result.session.run(messages::add, binary::add) }
        val socket = sockets.take()
        socket.send("""{"type":"from-the-future"}""")
        socket.send("not json")
        socket.send("""{"type":"ping","n":17}""")
        // Yields to the session, which shares this thread.
        withTimeout(5.seconds) { while (received.isEmpty()) kotlinx.coroutines.delay(20.milliseconds) }
        assertEquals("""{"type":"pong","n":17}""", received.poll())

        socket.send(byteArrayOf(1, 2).toByteString())
        result.session.send(Message("key", index = 1, down = true))
        withTimeout(5.seconds) { while (received.isEmpty() || binary.isEmpty()) kotlinx.coroutines.delay(20.milliseconds) }
        assertEquals("""{"type":"key","index":1,"down":true}""", received.poll())
        assertArrayEquals(byteArrayOf(1, 2), binary.single())
        assertEquals(listOf(Message("from-the-future")), messages)

        socket.send("""{"type":"rejected","reason":"removed"}""")
        assertEquals(Failure.REMOVED, withTimeout(5.seconds) { end.await() })
    }

    @Test
    fun foreignKeyIsRefused() {
        answerWith(welcome)
        val foreign = fingerprintOf(HeldCertificate.Builder().build().certificate)
        assertEquals(ConnectResult.Failed(Failure.WRONG_CERTIFICATE), connect(endpoint(fingerprint = foreign)))
        assertTrue(received.isEmpty())
    }

    @Test
    fun unreachableAddressFallsThrough() {
        answerWith(welcome)
        // TEST-NET-1 is never reachable.
        val result = connect(endpoint(listOf("192.0.2.1", "127.0.0.1"))) as ConnectResult.Connected
        assertEquals("127.0.0.1", result.address)
        result.session.close()
    }

    @Test
    fun nothingReachable() {
        assertEquals(ConnectResult.Failed(Failure.UNREACHABLE), connect(endpoint(listOf("192.0.2.1"))))
    }

    @Test
    fun rejectionsAreExplained() {
        val expected = mapOf(
            """{"type":"rejected","protocol":{"major":0,"minor":1},"reason":"protocol-version"}""" to Failure.UPDATE_HOST,
            """{"type":"rejected","protocol":{"major":2,"minor":0},"reason":"protocol-version"}""" to Failure.UPDATE_APP,
            """{"type":"rejected","reason":"code-invalid"}""" to Failure.CODE_INVALID,
            """{"type":"rejected","reason":"token-invalid"}""" to Failure.TOKEN_INVALID,
            """{"type":"rejected","reason":"rate-limited"}""" to Failure.RATE_LIMITED,
            """{"type":"rejected","reason":"something new"}""" to Failure.HOST_ERROR,
            """{"type":"welcome"}""" to Failure.HOST_ERROR,
        )
        for ((answer, failure) in expected) {
            received.clear()
            sockets.clear()
            answerWith(answer)
            assertEquals(answer, ConnectResult.Failed(failure), connect())
        }
    }

    @Test
    fun silentHostIsGivenUp() = runBlocking {
        answerWith(welcome)
        val result = connect() as ConnectResult.Connected
        assertEquals(Failure.LOST, withTimeout(10.seconds) { result.session.run({}, {}) })
    }
}
