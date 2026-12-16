package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.MessageType
import com.loupixdeck.pad.storage.WallpaperStore
import java.nio.ByteBuffer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The capability of a host and an app that draw wallpaper, keys and screensaver separately. */
const val LAYERS_CAPABILITY = "layers"

/** A still picture for one orientation, in the pixels of the display. */
data class Wallpaper<I : Any>(val id: String, val image: I)

/** A frame of moving content. [number] is the one to answer. */
data class LayerFrame<I : Any>(val number: Long, val image: I)

/**
 * What is behind and above the keys. [hasWallpaper] is also true while the [wallpaper] is still on its
 * way. The [background] covers the wallpaper, the [cover] covers everything.
 */
data class LayerState<I : Any>(
    val hasWallpaper: Boolean = false,
    val wallpaper: Wallpaper<I>? = null,
    val background: LayerFrame<I>? = null,
    val cover: LayerFrame<I>? = null,
) {
    /** Whether the page has a background, so that keys are transparent where they have no content. */
    val hasBackground: Boolean get() = hasWallpaper || background != null
}

/**
 * The layers of one connection apart from the keys. [receive] only takes the messages; [run] loads and
 * decodes the pictures, so that large ones hold up neither keys nor input.
 * [decode] returns null for an image it cannot read. [last] is the wallpaper an earlier connection
 * showed. It stays until the host says what to show.
 */
class Layers<I : Any>(
    private val files: WallpaperStore.HostWallpapers,
    private val decode: (ByteArray) -> I?,
    private val send: (Message) -> Unit,
    last: Wallpaper<I>? = null,
) {
    private val mutableState = MutableStateFlow(LayerState(hasWallpaper = last != null, wallpaper = last))
    private val lock = Any()
    private val moving = Channel<Moving>(Channel.UNLIMITED)
    private val changes = Channel<Unit>(Channel.CONFLATED)

    // Guarded by the lock.
    private var announced: Announced? = null
    private var landscape = false
    private var transfer: Transfer? = null
    private val askedAgain = HashSet<String>()

    // Asked for and not complete yet.
    private val awaited = HashSet<String>()
    private val unstored = HashMap<String, ByteArray>()
    private var unanswered: Pending? = null

    val state: StateFlow<LayerState<I>> = mutableState.asStateFlow()

    /** Tells the host the size of the whole display in its current orientation. */
    fun setDisplay(width: Int, height: Int) {
        synchronized(lock) { landscape = width > height }
        send(Message(MessageType.SCREEN, width = width, height = height))
        changes.trySend(Unit)
    }

    /** Handles a control message. The messages of a connection come one after the other. */
    fun receive(message: Message) {
        when (message.type) {
            MessageType.WALLPAPER -> announce(Announced(message.portrait?.asId(), message.landscape?.asId()))
            MessageType.CLEAR -> layerOf(message.layer)?.let { moving.trySend(Moving.Clear(it)) }
        }
    }

    /** Handles a binary message. */
    fun receive(data: ByteArray) {
        when (data.firstOrNull()) {
            PIECE_KIND -> if (data.size > PIECE_HEADER_SIZE) receivePiece(data)
            FRAME_KIND -> if (data.size > FRAME_HEADER_SIZE) {
                val layer = Layer.entries.getOrNull(data[1].toInt())
                moving.trySend(Moving.Frame(layer, ByteBuffer.wrap(data).getLong(2), data))
            }
        }
    }

    /** Loads and decodes until it is cancelled. */
    suspend fun run(): Unit = coroutineScope {
        launch { for (next in moving) show(next) }
        launch { for (change in changes) loadWallpaper() }
    }

    /** The frame with this number is on the screen. */
    fun shown(number: Long) {
        synchronized(lock) {
            if (unanswered?.number != number) return
            unanswered = null
        }
        answer(number)
    }

    fun wake() = send(Message(MessageType.WAKE))

    private fun answer(number: Long) = send(Message(MessageType.FRAME, n = number))

    private fun announce(next: Announced) {
        val missing = synchronized(lock) {
            announced = next
            transfer = null
            unstored.keys.retainAll(setOfNotNull(next.portrait, next.landscape))
            next.urgentFirst(landscape).filter { it !in unstored && !files.has(it) }.also {
                awaited.clear()
                awaited += it
            }
        }
        mutableState.update { it.copy(hasWallpaper = next.portrait != null || next.landscape != null) }
        send(Message(MessageType.NEED, images = missing))
        changes.trySend(Unit)
    }

    private fun receivePiece(data: ByteArray) {
        val id = data.copyOfRange(1, 9).toHexString()
        val header = ByteBuffer.wrap(data)
        val size = header.getInt(9)
        val offset = header.getInt(13)
        val complete = synchronized(lock) {
            if (announced?.let { id == it.portrait || id == it.landscape } != true) return
            if (offset == 0) transfer = if (size in 1..MAX_WALLPAPER_SIZE) Transfer(id, ByteArray(size)) else null
            val current = transfer ?: return
            val length = data.size - PIECE_HEADER_SIZE
            if (current.id != id || current.data.size != size || current.received != offset || length > size - offset) {
                transfer = null
                return
            }
            data.copyInto(current.data, offset, PIECE_HEADER_SIZE)
            current.received += length
            if (current.received < size) return
            transfer = null
            current
        }
        val shown = synchronized(lock) { announced?.urgentFirst(landscape).orEmpty().toSet() }
        val stored = files.write(id, complete.data, keep = shown)
        synchronized(lock) {
            // Without room on the phone it is at least shown now.
            if (!stored) unstored[id] = complete.data
            awaited -= id
        }
        changes.trySend(Unit)
    }

    private fun loadWallpaper() {
        val id = synchronized(lock) {
            val current = announced ?: return
            if (landscape) current.landscape else current.portrait
        }
        if (id == null) {
            mutableState.update { it.copy(wallpaper = null) }
            return
        }
        if (mutableState.value.wallpaper?.id == id) return

        val data = synchronized(lock) { unstored[id] } ?: files.read(id)
        if (data == null) {
            // What is still on its way comes here again when it has arrived. The file can also be gone.
            if (synchronized(lock) { awaited.add(id) }) send(Message(MessageType.NEED, images = listOf(id)))
            return
        }
        val image = decode(data)
        if (image != null) {
            mutableState.update { it.copy(wallpaper = Wallpaper(id, image)) }
            return
        }

        files.delete(id)
        val again = synchronized(lock) {
            unstored.remove(id)
            askedAgain.add(id).also { if (it) awaited += id }
        }
        if (again) send(Message(MessageType.NEED, images = listOf(id)))
    }

    private fun show(next: Moving) {
        when (next) {
            is Moving.Clear -> {
                // It may go away before the screen has shown it, and the host waits for an answer.
                val skipped = synchronized(lock) { unanswered?.takeIf { it.layer == next.layer }?.also { unanswered = null } }
                setFrame(next.layer, null)
                skipped?.let { answer(it.number) }
            }
            is Moving.Frame -> {
                val image = next.layer?.let { decode(next.data.copyOfRange(FRAME_HEADER_SIZE, next.data.size)) }
                if (next.layer == null || image == null) {
                    answer(next.number)
                    return
                }
                val skipped = synchronized(lock) { unanswered.also { unanswered = Pending(next.layer, next.number) } }
                setFrame(next.layer, LayerFrame(next.number, image))
                skipped?.let { answer(it.number) }
            }
        }
    }

    private fun setFrame(layer: Layer, frame: LayerFrame<I>?) = mutableState.update {
        when (layer) {
            Layer.BACKGROUND -> it.copy(background = frame)
            Layer.COVER -> it.copy(cover = frame)
        }
    }

    // The order is the one of the numbers in the binary message.
    private enum class Layer { BACKGROUND, COVER }

    private fun layerOf(name: String?) = when (name) {
        "background" -> Layer.BACKGROUND
        "cover" -> Layer.COVER
        else -> null
    }

    private data class Pending(val layer: Layer, val number: Long)

    private sealed interface Moving {
        class Frame(val layer: Layer?, val number: Long, val data: ByteArray) : Moving

        class Clear(val layer: Layer) : Moving
    }

    private data class Announced(val portrait: String?, val landscape: String?) {
        fun urgentFirst(isLandscape: Boolean): List<String> =
            (if (isLandscape) listOfNotNull(landscape, portrait) else listOfNotNull(portrait, landscape)).distinct()
    }

    private class Transfer(val id: String, val data: ByteArray, var received: Int = 0)

    private companion object {
        const val PIECE_KIND: Byte = 2
        const val PIECE_HEADER_SIZE = 17
        const val FRAME_KIND: Byte = 3
        const val FRAME_HEADER_SIZE = 10
        const val MAX_WALLPAPER_SIZE = 32 * 1024 * 1024
        val ID = Regex("[0-9a-f]{16}")

        fun String.asId(): String? = takeIf(ID::matches)
    }
}
