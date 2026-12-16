package com.loupixdeck.pad.protocol

import com.loupixdeck.pad.deck.IMAGE_CACHE_SIZE
import com.loupixdeck.pad.deck.LAYERS_CAPABILITY
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// The wire format is specified in docs/protocol.md.

const val PROTOCOL_MAJOR = 1
const val PROTOCOL_MINOR = 4

object MessageType {
    const val PAIR = "pair"
    const val HELLO = "hello"
    const val WELCOME = "welcome"
    const val REJECTED = "rejected"
    const val PING = "ping"
    const val PONG = "pong"
    const val LAYOUT = "layout"
    const val KEYS = "keys"
    const val FORGET = "forget"
    const val SHOWN = "shown"
    const val KEY = "key"
    const val BRIGHTNESS = "brightness"
    const val VIBRATE = "vibrate"
    const val DIALS = "dials"
    const val DIAL = "dial"
    const val SCREEN = "screen"
    const val WALLPAPER = "wallpaper"
    const val NEED = "need"
    const val FRAME = "frame"
    const val CLEAR = "clear"
    const val WAKE = "wake"
    const val PAGES = "pages"
    const val PAGE = "page"
}

@Serializable
data class ProtocolVersion(val major: Int, val minor: Int)

@Serializable
data class ClientInfo(val name: String, val kind: String, val version: String)

@Serializable
data class HostInfo(val id: String, val name: String, val version: String? = null)

@Serializable
data class DeviceCredentials(val id: String, val token: String? = null)

/** The image a key shows. */
@Serializable
data class KeyImage(val index: Int, val image: String)

/** A part of a vibration; [strength] is from 0 to 1, and 0 is a pause. */
@Serializable
data class VibrationStep(val ms: Int, val strength: Double)

/** What a dial shows. Without a [value] from 0 to 1 it has no scale, without a [text] no caption. */
@Serializable
data class DialValue(val index: Int, val label: String = "", val value: Double? = null, val text: String? = null)

/** Every control message; the fields a type does not use are null and not written. */
@Serializable
data class Message(
    val type: String,
    val protocol: ProtocolVersion? = null,
    val capabilities: List<String>? = null,
    val imageCache: Int? = null,
    val code: String? = null,
    val id: String? = null,
    val token: String? = null,
    val client: ClientInfo? = null,
    val host: HostInfo? = null,
    val device: DeviceCredentials? = null,
    val reason: String? = null,
    val n: Long? = null,
    val columns: Int? = null,
    val rows: Int? = null,
    val dials: Int? = null,
    val keys: List<KeyImage>? = null,
    val images: List<String>? = null,
    val index: Int? = null,
    val down: Boolean? = null,
    val level: Double? = null,
    val steps: List<VibrationStep>? = null,
    val values: List<DialValue>? = null,
    val turn: Int? = null,
    val slide: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val portrait: String? = null,
    val landscape: String? = null,
    val layer: String? = null,
    val count: Int? = null,
    val current: Int? = null,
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
            capabilities = listOf(LAYERS_CAPABILITY),
            imageCache = IMAGE_CACHE_SIZE,
            client = client,
        )
    }
}
