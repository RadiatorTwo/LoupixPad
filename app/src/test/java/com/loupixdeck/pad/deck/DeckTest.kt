package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckTest {
    private val sent = mutableListOf<String>()

    /** Decodes an image to its text, or fails for "broken". */
    private val deck = Deck(
        decode = { data -> data.decodeToString().takeIf { it != "broken" } },
        send = { sent += it.encode() },
    )

    private val layout = """{"type":"layout","columns":2,"rows":2,"dials":0,"keySize":180}"""

    private fun receive(text: String) = deck.receive(Message.decode(text)!!)

    private fun image(id: Int, content: String, kind: Int = 1) =
        deck.receive(byteArrayOf(kind.toByte(), 0x91.toByte(), 0, 0, 0, 0, 0, 0, id.toByte()) + content.toByteArray())

    private fun id(id: Int) = "91000000000000%02x".format(id)

    private fun keys(n: Long, vararg keys: Pair<Int, Int>) = receive(
        """{"type":"keys","n":$n,"keys":[""" +
            keys.joinToString(",") { (index, id) -> """{"index":$index,"image":"${id(id)}"}""" } + "]}",
    )

    @Test
    fun batchChangesAllItsKeysAtOnce() {
        assertNull(deck.state.value)
        receive(layout)
        assertEquals(DeckState<String>(2, 2, listOf(null, null, null, null)), deck.state.value)

        image(1, "a")
        image(0xF2, "b")
        assertEquals(0L, deck.state.value?.batch)
        keys(1, 0 to 1, 3 to 0xF2)
        assertEquals(DeckState(2, 2, listOf("a", null, null, "b"), 1), deck.state.value)
        keys(2, 1 to 1)
        assertEquals(DeckState(2, 2, listOf("a", "a", null, "b"), 2), deck.state.value)
    }

    @Test
    fun forgottenImageIsGoneButStaysVisible() {
        receive(layout)
        image(1, "a")
        keys(1, 0 to 1)
        receive("""{"type":"forget","images":["${id(1)}","ffffffffffffffff"]}""")
        keys(2, 1 to 1)
        assertEquals(DeckState(2, 2, listOf("a", null, null, null), 2), deck.state.value)
    }

    @Test
    fun brokenInputChangesNothingButTheBatch() {
        keys(1)
        receive("""{"type":"layout","columns":0,"rows":2}""")
        receive("""{"type":"layout","columns":1000000,"rows":1000000}""")
        assertNull(deck.state.value)

        receive(layout)
        image(1, "broken")
        image(2, "other kind", kind = 7)
        deck.receive(byteArrayOf())
        deck.receive(byteArrayOf(1, 2, 3))
        keys(1, 0 to 1, 1 to 2, 9 to 1, -1 to 1)
        assertEquals(DeckState<String>(2, 2, listOf(null, null, null, null), 1), deck.state.value)
    }

    @Test
    fun everyBatchIsAnsweredOnce() {
        deck.shown(0)
        deck.shown(2)
        deck.shown(2)
        deck.shown(3)
        assertEquals((1..3).map { """{"type":"shown","n":$it}""" }, sent)
    }

    @Test
    fun pressesAreReported() {
        deck.press(3, true)
        deck.press(3, false)
        assertEquals(
            listOf("""{"type":"key","index":3,"down":true}""", """{"type":"key","index":3,"down":false}"""),
            sent,
        )
    }
}
