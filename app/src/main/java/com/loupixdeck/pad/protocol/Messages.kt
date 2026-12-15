package com.loupixdeck.pad.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// The wire format is specified in docs/protocol.md.

const val PROTOCOL_MAJOR = 1
const val PROTOCOL_MINOR = 0

object MessageType {
    const val PAIR = "pair"
    const val HELLO = "hello"
    const val WELCOME = "welcome"
    const val REJECTED = "rejected"
    const val PING = "ping"
    const val PONG = "pong"
}

@Serializable
data class ProtocolVersion(val major: Int, val minor: Int)

@Serializable
data class ClientInfo(val name: String, val kind: String, val version: String)

@Serializable
data class HostInfo(val id: String, val name: String, val version: String? = null)

@Serializable
data class DeviceCredentials(val id: String, val token: String? = null)

/** Every control message; the fields a type does not use are null and not written. */
@Serializable
data class Message(
    val type: String,
    val protocol: ProtocolVersion? = null,
    val capabilities: List<String>? = null,
    val code: String? = null,
    val id: String? = null,
    val token: String? = null,
    val client: ClientInfo? = null,
    val host: HostInfo? = null,
    val device: DeviceCredentials? = null,
    val reason: String? = null,
    val n: Long? = null,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        /** Null when [text] is not a message. Unknown types and fields are accepted. */
        fun decode(text: String): Message? = try {
            json.decodeFromString(serializer(), text)
        } catch (_: SerializationException) {
            null
        }

        fun pair(code: String, client: ClientInfo) = greeting(MessageType.PAIR, client).copy(code = code)

        fun hello(id: String, token: String, client: ClientInfo) =
            greeting(MessageType.HELLO, client).copy(id = id, token = token)

        private fun greeting(type: String, client: ClientInfo) = Message(
            type = type,
            protocol = ProtocolVersion(PROTOCOL_MAJOR, PROTOCOL_MINOR),
            capabilities = emptyList(),
            client = client,
        )
    }
}
