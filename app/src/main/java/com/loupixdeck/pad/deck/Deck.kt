package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.MessageType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How many images the app keeps for one connection. One takes about 130 KB. */
const val IMAGE_CACHE_SIZE = 128

/**
 * What the deck shows. A key without an image is null. [batch] is the number of the last `keys` message
 * in it, 0 before the first one.
 */
data class DeckState<I : Any>(val columns: Int, val rows: Int, val keys: List<I?>, val batch: Long = 0)

/**
 * The deck of one connection: turns the host's messages into [state] and reports what the user does.
 * [I] is the type of a decoded image; [decode] returns null for one it cannot read.
 */
class Deck<I : Any>(private val decode: (ByteArray) -> I?, private val send: (Message) -> Unit) {
    private val mutableState = MutableStateFlow<DeckState<I>?>(null)
    private val images = HashMap<String, I>()
    private var answered = 0L

    /** Null until the host has sent the layout. */
    val state: StateFlow<DeckState<I>?> = mutableState.asStateFlow()

    /** Handles a control message. The messages of a connection come one after the other. */
    fun receive(message: Message) {
        when (message.type) {
            MessageType.LAYOUT -> {
                val columns = message.columns ?: return
                val rows = message.rows ?: return
                if (columns !in 1..MAX_SIDE || rows !in 1..MAX_SIDE) return
                mutableState.value = DeckState(columns, rows, List(columns * rows) { null })
            }
            MessageType.KEYS -> {
                val current = mutableState.value ?: return
                val keys = current.keys.toMutableList()
                for (key in message.keys.orEmpty()) {
                    // A missing image leaves the key as it is; the batch still has to be answered.
                    if (key.index in keys.indices) images[key.image]?.let { keys[key.index] = it }
                }
                mutableState.value = current.copy(keys = keys, batch = message.n ?: current.batch)
            }
            MessageType.FORGET -> message.images.orEmpty().forEach(images::remove)
        }
    }

    /** Handles a binary message. */
    fun receive(data: ByteArray) {
        if (data.size <= IMAGE_HEADER_SIZE || data[0] != IMAGE_KIND) return
        val id = data.copyOfRange(1, IMAGE_HEADER_SIZE).toHexString()
        decode(data.copyOfRange(IMAGE_HEADER_SIZE, data.size))?.let { images[id] = it }
    }

    /** The state with [batch] is on the screen. The ones before it may have been skipped. */
    fun shown(batch: Long) {
        while (answered < batch) send(Message(MessageType.SHOWN, n = ++answered))
    }

    fun press(index: Int, down: Boolean) = send(Message(MessageType.KEY, index = index, down = down))

    private companion object {
        const val MAX_SIDE = 16
        const val IMAGE_KIND: Byte = 1
        const val IMAGE_HEADER_SIZE = 9
    }
}
