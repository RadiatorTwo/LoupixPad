package com.loupixdeck.pad.connection

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.MessageType
import com.loupixdeck.pad.protocol.PROTOCOL_MAJOR
import java.net.Proxy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/** Why there is no connection. */
enum class Failure {
    UNREACHABLE,
    WRONG_CERTIFICATE,
    UPDATE_HOST,
    UPDATE_APP,
    CODE_INVALID,
    TOKEN_INVALID,
    RATE_LIMITED,
    REMOVED,
    REPLACED,
    HOST_ERROR,
    LOST,
}

/** Where a host listens and how to recognise it. */
data class Endpoint(val addresses: List<String>, val port: Int, val fingerprint: String)

sealed interface ConnectResult {
    /** [address] is the one of the endpoint's addresses that worked. */
    data class Connected(val session: HostSession, val welcome: Message, val address: String) : ConnectResult

    data class Failed(val failure: Failure) : ConnectResult
}

/** Opens connections to hosts. */
class HostConnector(
    connectTimeout: Duration = 3.seconds,
    private val silenceTimeout: Duration = 15.seconds,
) {
    private val client = OkHttpClient.Builder()
        // The host is in the local network; a proxy could not reach it.
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(connectTimeout.toJavaDuration())
        .readTimeout(connectTimeout.toJavaDuration())
        .build()

    /**
     * Tries the addresses one after the other and sends [greeting] to the first host that shows the
     * right key. A pairing code works once, so it must never go to two addresses at a time.
     */
    suspend fun connect(endpoint: Endpoint, greeting: Message): ConnectResult {
        val pinned = client.newBuilder().pinTo(endpoint.fingerprint).build()
        var failure = Failure.UNREACHABLE
        for (address in endpoint.addresses) {
            val socket = Socket(pinned, "https://$address:${endpoint.port}/deck")
            var handedOver = false
            try {
                when (val first = socket.events.receive()) {
                    is SocketEvent.Opened -> Unit
                    is SocketEvent.Ended -> {
                        // Another computer can have one of the addresses by now, so go on.
                        if (first.error.isWrongFingerprint()) failure = Failure.WRONG_CERTIFICATE
                        continue
                    }
                    is SocketEvent.Received, is SocketEvent.ReceivedBinary -> continue
                }
                socket.send(greeting)
                val answer = withTimeoutOrNull(silenceTimeout) { socket.events.receive() }
                val message = (answer as? SocketEvent.Received)?.message
                return when (message?.type) {
                    MessageType.WELCOME if message.host != null && message.device != null -> {
                        handedOver = true
                        ConnectResult.Connected(HostSession(socket, silenceTimeout), message, address)
                    }
                    MessageType.REJECTED -> ConnectResult.Failed(failureOf(message))
                    else -> ConnectResult.Failed(Failure.HOST_ERROR)
                }
            } finally {
                // Also when the caller was cancelled in between.
                if (!handedOver) socket.close()
            }
        }
        return ConnectResult.Failed(failure)
    }
}

/** A connection whose greeting is complete. */
class HostSession internal constructor(private val socket: Socket, private val silenceTimeout: Duration) {
    /**
     * Handles what the host sends until the connection ends and returns why it did. Cancelling closes
     * it. Messages about the connection itself do not get to [onMessage].
     */
    suspend fun run(onMessage: (Message) -> Unit, onBinary: (ByteArray) -> Unit): Failure {
        try {
            while (true) {
                val event = withTimeoutOrNull(silenceTimeout) { socket.events.receive() } ?: return Failure.LOST
                val message = when (event) {
                    is SocketEvent.Received -> event.message ?: continue
                    is SocketEvent.ReceivedBinary -> {
                        onBinary(event.data.toByteArray())
                        continue
                    }
                    is SocketEvent.Ended -> return Failure.LOST
                    is SocketEvent.Opened -> continue
                }
                when (message.type) {
                    MessageType.PING -> socket.send(Message(MessageType.PONG, n = message.n))
                    MessageType.REJECTED -> return failureOf(message)
                    else -> onMessage(message)
                }
            }
        } finally {
            socket.close()
        }
    }

    /** Queues a message. It is lost when the connection has ended. */
    fun send(message: Message) = socket.send(message)

    fun close() = socket.close()
}

private fun failureOf(rejected: Message): Failure = when (rejected.reason) {
    "protocol-version" ->
        if ((rejected.protocol?.major ?: 0) < PROTOCOL_MAJOR) Failure.UPDATE_HOST else Failure.UPDATE_APP
    "code-invalid" -> Failure.CODE_INVALID
    "token-invalid" -> Failure.TOKEN_INVALID
    "rate-limited" -> Failure.RATE_LIMITED
    "removed" -> Failure.REMOVED
    "replaced" -> Failure.REPLACED
    else -> Failure.HOST_ERROR
}

private fun Throwable?.isWrongFingerprint() = generateSequence(this) { it.cause }.any { it is WrongFingerprintException }

internal sealed interface SocketEvent {
    data object Opened : SocketEvent

    /** [message] is null when the host sent something that is not a message. */
    data class Received(val message: Message?) : SocketEvent

    data class ReceivedBinary(val data: ByteString) : SocketEvent

    data class Ended(val error: Throwable?) : SocketEvent
}

/** Turns the callbacks of a WebSocket into a channel that always ends with [SocketEvent.Ended]. */
internal class Socket(client: OkHttpClient, url: String) : WebSocketListener() {
    private val channel = Channel<SocketEvent>(Channel.UNLIMITED)
    val events: ReceiveChannel<SocketEvent> = channel
    private val webSocket = client.newWebSocket(Request.Builder().url(url).build(), this)

    fun send(message: Message) {
        webSocket.send(message.encode())
    }

    fun close() {
        // False when it never opened or is closing already.
        if (!webSocket.close(1000, null)) webSocket.cancel()
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        channel.trySend(SocketEvent.Opened)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        channel.trySend(SocketEvent.Received(Message.decode(text)))
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        channel.trySend(SocketEvent.ReceivedBinary(bytes))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(1000, null)
        channel.trySend(SocketEvent.Ended(null))
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        channel.trySend(SocketEvent.Ended(t))
    }
}
