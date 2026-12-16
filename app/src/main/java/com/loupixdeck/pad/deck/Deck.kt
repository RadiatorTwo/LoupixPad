package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.MessageType
import com.loupixdeck.pad.protocol.VibrationStep
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How many images the app keeps for one connection. One takes about 130 KB. */
const val IMAGE_CACHE_SIZE = 128

/**
 * What the deck shows. A key without an image is null. [batch] is the number of the last `keys` message
 * in it, 0 before the first one. [brightness] is from 0, which is off, to 1, or null when the host has
 * not set one. [slide] is the last change of the page that has a direction.
 */
data class DeckState<I : Any>(
    val columns: Int,
    val rows: Int,
    val keys: List<I?>,
    val batch: Long = 0,
    val brightness: Double? = null,
    val dials: List<DialState> = emptyList(),
    val pages: Pages? = null,
    val slide: PageSlide<I>? = null,
)

/** Which of the pages is shown, counted from 0. */
data class Pages(val count: Int, val current: Int)

/** The batch with this number replaced the keys [from] by the next page (1) or the previous one (-1). */
data class PageSlide<I : Any>(val batch: Long, val direction: Int, val from: List<I?>)

/** What a dial shows. Without a [value] from 0 to 1 it has no scale, without a [text] no caption. */
data class DialState(val label: String = "", val value: Double? = null, val text: String? = null)

/**
 * The deck of one connection: turns the host's messages into [state] and reports what the user does.
 * [I] is the type of a decoded image; [decode] returns null for one it cannot read.
 * [vibrate] plays the steps in place of what still runs; no steps only stop that.
 */
class Deck<I : Any>(
    private val decode: (ByteArray) -> I?,
    private val send: (Message) -> Unit,
    private val vibrate: (List<VibrationStep>) -> Unit,
) {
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
                mutableState.value = DeckState(
                    columns = columns,
                    rows = rows,
                    keys = List(columns * rows) { null },
                    brightness = mutableState.value?.brightness,
                    dials = List((message.dials ?: 0).coerceIn(0, MAX_DIALS)) { DialState() },
                )
            }
            MessageType.DIALS -> {
                val current = mutableState.value ?: return
                val dials = current.dials.toMutableList()
                for (dial in message.values.orEmpty()) {
                    if (dial.index in dials.indices) {
                        dials[dial.index] = DialState(dial.label, dial.value?.coerceIn(0.0, 1.0), dial.text)
                    }
                }
                mutableState.value = current.copy(dials = dials)
            }
            MessageType.KEYS -> {
                val current = mutableState.value ?: return
                val keys = current.keys.toMutableList()
                for (key in message.keys.orEmpty()) {
                    // A missing image leaves the key as it is; the batch still has to be answered.
                    if (key.index in keys.indices) images[key.image]?.let { keys[key.index] = it }
                }
                val batch = message.n ?: current.batch
                val slide = when (val direction = message.slide) {
                    1, -1 -> PageSlide(batch, direction, current.keys)
                    else -> current.slide
                }
                mutableState.value = current.copy(keys = keys, batch = batch, slide = slide)
            }
            MessageType.PAGES -> {
                val count = message.count ?: 0
                val pages = if (count > 1) Pages(count, (message.current ?: 0).coerceIn(0, count - 1)) else null
                mutableState.value = mutableState.value?.copy(pages = pages)
            }
            MessageType.BRIGHTNESS -> {
                val level = message.level ?: return
                mutableState.value = mutableState.value?.copy(brightness = level.coerceIn(0.0, 1.0))
            }
            MessageType.VIBRATE -> message.steps?.takeIf(::isPlayable)?.let(vibrate)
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

    /** Turns a dial; positive [steps] are clockwise. */
    fun turn(index: Int, steps: Int) = send(Message(MessageType.DIAL, index = index, turn = steps))

    fun pressDial(index: Int) {
        send(Message(MessageType.DIAL, index = index, down = true))
        send(Message(MessageType.DIAL, index = index, down = false))
    }

    /** Goes to the next page (1) or the previous one (-1). */
    fun turnPage(direction: Int) = send(Message(MessageType.PAGE, turn = direction))

    private fun isPlayable(steps: List<VibrationStep>) =
        steps.size <= MAX_STEPS && steps.all { it.ms >= 0 } && steps.sumOf { it.ms.toLong() } <= MAX_VIBRATION_MS

    private companion object {
        const val MAX_STEPS = 32
        const val MAX_VIBRATION_MS = 15_000L
        const val MAX_SIDE = 16
        const val MAX_DIALS = 6
        const val IMAGE_KIND: Byte = 1
        const val IMAGE_HEADER_SIZE = 9
    }
}
