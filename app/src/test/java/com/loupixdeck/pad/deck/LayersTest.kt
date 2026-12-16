package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.storage.WallpaperStore
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LayersTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Default)
    private val sent = CopyOnWriteArrayList<String>()
    private val store by lazy { WallpaperStore(folder.root) }

    @After
    fun stop() = scope.cancel()

    /** Decodes an image to its text, or fails for "broken". */
    private fun layers(last: Wallpaper<String>? = null) = Layers(
        files = store.of("host"),
        decode = { data -> data.decodeToString().takeIf { it != "broken" } },
        send = { sent += it.encode() },
        last = last,
    ).also { scope.launch { it.run() } }

    private fun id(id: Int) = "91000000000000%02x".format(id)

    private fun Layers<String>.announce(portrait: Int?, landscape: Int?) =
        receive(Message("wallpaper", portrait = portrait?.let(::id), landscape = landscape?.let(::id)))

    private fun Layers<String>.piece(id: Int, size: Int, offset: Int, content: String) = receive(
        ByteBuffer.allocate(17 + content.length).put(2).put(0x91.toByte()).put(ByteArray(6)).put(id.toByte())
            .putInt(size).putInt(offset).put(content.toByteArray()).array(),
    )

    private fun Layers<String>.frame(layer: Int, number: Long, content: String) = receive(
        ByteBuffer.allocate(10 + content.length).put(3).put(layer.toByte()).putLong(number).put(content.toByteArray()).array(),
    )

    private fun need(vararg ids: Int) = """{"type":"need","images":[${ids.joinToString(",") { "\"${id(it)}\"" }}]}"""

    private fun eventually(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("Nothing happened; sent: $sent", System.nanoTime() < end)
            Thread.sleep(5)
        }
    }

    private fun settle() = Thread.sleep(150)

    @Test
    fun missingWallpapersAreFetchedOnceAndShownForTheOrientation() {
        val layers = layers()
        layers.setDisplay(2400, 1080)
        assertEquals("""{"type":"screen","width":2400,"height":1080}""", sent.single())
        layers.announce(1, 2)
        // The one for the current orientation comes first.
        assertEquals(need(2, 1), sent.last())
        assertTrue(layers.state.value.hasBackground)

        layers.piece(2, 4, 0, "la")
        layers.piece(2, 4, 2, "nd")
        eventually { layers.state.value.wallpaper == Wallpaper(id(2), "land") }
        layers.piece(1, 4, 0, "port")
        settle()
        assertEquals("land", layers.state.value.wallpaper?.image)
        layers.setDisplay(1080, 2400)
        eventually { layers.state.value.wallpaper?.image == "port" }

        // Another connection has them already.
        val next = layers(last = layers.state.value.wallpaper)
        assertEquals("port", next.state.value.wallpaper?.image)
        next.announce(1, 2)
        assertEquals(need(), sent.last())
        next.announce(null, null)
        eventually { next.state.value == LayerState<String>() }
    }

    @Test
    fun oddPiecesAreIgnored() {
        val layers = layers()
        layers.announce(1, 1)
        assertEquals(need(1), sent.last())
        layers.piece(9, 1, 0, "x")
        layers.piece(1, 4, 2, "xx")
        layers.piece(1, 4, 0, "xxxxx")
        layers.piece(1, -1, 0, "x")
        layers.piece(1, Int.MAX_VALUE, 0, "x")
        layers.piece(1, 4, 0, "ab")
        layers.piece(1, 4, 1, "xx")
        layers.piece(1, 4, 2, "xx")
        layers.receive(byteArrayOf(2))
        layers.receive(byteArrayOf())
        settle()
        assertNull(layers.state.value.wallpaper)
        // From the start again.
        layers.piece(1, 2, 0, "a")
        layers.piece(1, 2, 0, "a")
        layers.piece(1, 2, 1, "b")
        eventually { layers.state.value.wallpaper?.image == "ab" }
    }

    @Test
    fun damagedWallpaperIsAskedForOnceMore() {
        store.of("host").write(id(1), "broken".toByteArray())
        val layers = layers()
        layers.announce(1, null)
        eventually { sent.toList() == listOf(need(), need(1)) }
        layers.piece(1, 6, 0, "broken")
        settle()
        assertEquals(2, sent.size)
        assertNull(layers.state.value.wallpaper)
    }

    @Test
    fun deletedWallpaperIsFetchedAgain() {
        val files = store.of("host")
        files.write(id(1), "port".toByteArray())
        files.write(id(2), "land".toByteArray())
        val layers = layers()
        layers.setDisplay(1080, 2400)
        layers.announce(1, 2)
        eventually { layers.state.value.wallpaper?.image == "port" }
        files.delete(id(2))
        layers.setDisplay(2400, 1080)
        eventually { sent.last() == need(2) }
        layers.setDisplay(2400, 1080)
        settle()
        assertEquals(1, sent.count { it == need(2) })
        layers.piece(2, 4, 0, "land")
        eventually { layers.state.value.wallpaper?.image == "land" }
    }

    @Test
    fun everyFrameIsAnswered() {
        fun answer(n: Int) = """{"type":"frame","n":$n}"""
        val layers = layers()
        layers.frame(0, 1, "a")
        eventually { layers.state.value.background == LayerFrame(1, "a") }
        assertTrue(layers.state.value.hasBackground)
        assertEquals(0, sent.size)
        layers.shown(1)
        layers.shown(1)
        assertEquals(listOf(answer(1)), sent)

        // What cannot be shown is answered as well.
        layers.frame(1, 2, "broken")
        eventually { sent.lastOrNull() == answer(2) }
        layers.frame(7, 3, "a")
        eventually { sent.lastOrNull() == answer(3) }
        assertNull(layers.state.value.cover)

        // Gone before the screen has shown it.
        layers.frame(1, 4, "b")
        layers.receive(Message("clear", layer = "background"))
        layers.receive(Message("clear", layer = "other"))
        eventually { layers.state.value == LayerState(cover = LayerFrame(4, "b")) }
        assertEquals(answer(3), sent.last())
        layers.receive(Message("clear", layer = "cover"))
        eventually { sent.last() == answer(4) }
        assertEquals(LayerState<String>(), layers.state.value)
        layers.shown(4)
        assertEquals(4, sent.size)
        layers.wake()
        assertEquals("""{"type":"wake"}""", sent.last())
    }
}
