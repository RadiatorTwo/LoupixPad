package com.loupixdeck.pad.deck

import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.VibrationStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckTest {
    private val sent = mutableListOf<String>()
    private val vibrations = mutableListOf<List<VibrationStep>>()

    /** Decodes an image to its text, or fails for "broken". */
    private val deck = Deck(
        decode = { data -> data.decodeToString().takeIf { it != "broken" } },
        send = { sent += it.encode() },
        vibrate = { vibrations += it },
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
    fun brightnessFollowsTheHost() {
        receive(layout)
        assertNull(deck.state.value?.brightness)
        receive("""{"type":"brightness","level":0.4}""")
        assertEquals(0.4, deck.state.value?.brightness)
        image(1, "a")
        keys(1, 0 to 1)
        receive(layout)
        assertEquals(0.4, deck.state.value?.brightness)

        for ((sent, expected) in listOf("7" to 1.0, "-1" to 0.0)) {
            receive("""{"type":"brightness","level":$sent}""")
            assertEquals(expected, deck.state.value?.brightness)
        }
        receive("""{"type":"brightness"}""")
        assertEquals(0.0, deck.state.value?.brightness)
    }

    @Test
    fun onlySaneVibrationsArePlayed() {
        fun vibrate(vararg steps: String) = receive("""{"type":"vibrate","steps":[${steps.joinToString(",")}]}""")
        fun step(ms: Int) = """{"ms":$ms,"strength":1}"""

        vibrate(step(20), """{"ms":80,"strength":0}""")
        vibrate()
        vibrate(step(15_000))
        val played = listOf(
            listOf(VibrationStep(20, 1.0), VibrationStep(80, 0.0)),
            emptyList(),
            listOf(VibrationStep(15_000, 1.0)),
        )
        assertEquals(played, vibrations)

        vibrate(step(15_000), step(1))
        vibrate(step(Int.MAX_VALUE), step(Int.MAX_VALUE))
        vibrate(step(-1))
        vibrate(*Array(33) { step(1) })
        receive("""{"type":"vibrate"}""")
        assertEquals(played, vibrations)
    }

    @Test
    fun layoutSetsTheNumberOfDials() {
        fun dials(field: String) = receive("""{"type":"layout","columns":1,"rows":1$field}""")
            .let { deck.state.value?.dials }

        assertEquals(listOf(DialState(), DialState()), dials(""","dials":2"""))
        assertEquals(emptyList<DialState>(), dials(""))
        assertEquals(emptyList<DialState>(), dials(""","dials":-1"""))
        assertEquals(6, dials(""","dials":9""")?.size)
    }

    @Test
    fun dialsChangeWithoutABatch() {
        receive("""{"type":"dials","values":[{"index":0,"label":"early"}]}""")
        assertNull(deck.state.value)

        receive("""{"type":"layout","columns":1,"rows":1,"dials":2}""")
        receive("""{"type":"dials","values":[{"index":0,"label":"Volume","value":0.5,"text":"50%"},{"index":1,"value":7},""" +
            """{"index":2,"label":"?"},{"index":-1,"label":"?"}]}""")
        assertEquals(listOf(DialState("Volume", 0.5, "50%"), DialState(value = 1.0)), deck.state.value?.dials)

        receive("""{"type":"dials","values":[{"index":0,"label":"Light"}]}""")
        assertEquals(listOf(DialState("Light"), DialState(value = 1.0)), deck.state.value?.dials)
        assertEquals(0L, deck.state.value?.batch)
        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun pageChangeKeepsTheOldKeysForTheSlide() {
        receive(layout)
        image(1, "a")
        image(2, "b")
        keys(1, 0 to 1)
        assertNull(deck.state.value?.slide)
        receive("""{"type":"keys","n":2,"slide":1,"keys":[{"index":0,"image":"${id(2)}"}]}""")
        val slide = PageSlide(2, 1, listOf("a", null, null, null))
        assertEquals(DeckState(2, 2, listOf("b", null, null, null), 2, slide = slide), deck.state.value)

        // Other changes do not start another one, and both pages can look the same.
        keys(3, 1 to 1)
        assertEquals(slide, deck.state.value?.slide)
        receive("""{"type":"keys","n":4,"slide":-1,"keys":[]}""")
        assertEquals(PageSlide(4, -1, listOf("b", "a", null, null)), deck.state.value?.slide)
        receive("""{"type":"keys","n":5,"slide":7,"keys":[]}""")
        assertEquals(4L, deck.state.value?.slide?.batch)
    }

    @Test
    fun pagesAreShownAndTurned() {
        receive("""{"type":"pages","count":3,"current":1}""")
        assertNull(deck.state.value)
        receive(layout)
        for ((fields, expected) in listOf(
            ""","count":3,"current":1""" to Pages(3, 1),
            ""","count":3,"current":9""" to Pages(3, 2),
            ""","count":1,"current":0""" to null,
            ""","count":-1""" to null,
            "" to null,
        )) {
            receive("""{"type":"pages"$fields}""")
            assertEquals(fields, expected, deck.state.value?.pages)
        }
        deck.turnPage(-1)
        assertEquals(listOf("""{"type":"page","turn":-1}"""), sent)
    }

    @Test
    fun dialInputIsReported() {
        deck.turn(1, -3)
        deck.pressDial(0)
        assertEquals(
            listOf(
                """{"type":"dial","index":1,"turn":-3}""",
                """{"type":"dial","index":0,"down":true}""",
                """{"type":"dial","index":0,"down":false}""",
            ),
            sent,
        )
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
