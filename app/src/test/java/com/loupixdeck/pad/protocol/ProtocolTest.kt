package com.loupixdeck.pad.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    private val fingerprint = "9qxZGsMIvL-_cGDWbIsdgNS_3e3nHEhyoXl2fLa4hBc"

    // Written the way the desktop test PairingLinkEscapesItsValues expects LoupixDeck to write it.
    private val link = "https://192.168.1.5:47815/pair#v=1&h=host1&n=B%C3%BCro%20%26%20Co%20%231" +
        "&a=192.168.1.5,10.0.0.2&f=$fingerprint&c=code-1"

    @Test
    fun linkIsParsed() {
        val expected = PairingLink(
            hostId = "host1",
            hostName = "Büro & Co #1",
            addresses = listOf("192.168.1.5", "10.0.0.2"),
            port = 47815,
            fingerprint = fingerprint,
            code = "code-1",
        )
        assertEquals(PairingLink.ParseResult.Valid(expected), PairingLink.parse("  $link\n"))
        for (address in listOf("a..b", "..", "a".repeat(64))) {
            assertEquals(
                PairingLink.ParseResult.Invalid,
                PairingLink.parse(link.replace(Regex("a=[^&]*"), "a=$address")),
            )
        }
        // Keyboards like to capitalise the first word.
        assertEquals(PairingLink.ParseResult.Valid(expected), PairingLink.parse(link.replaceFirst("https", "Https")))
    }

    @Test
    fun otherVersionIsRecognised() {
        assertEquals(PairingLink.ParseResult.OtherVersion, PairingLink.parse(link.replace("v=1", "v=2")))
    }

    @Test
    fun otherCodesAreInvalid() {
        val invalid = listOf(
            "",
            "hello world",
            "https://example.com",
            link.replace("https", "http"),
            link.substringBefore('#'),
            link.replace(":47815", ""),
            link.replace("&c=code-1", ""),
            link.replace("&f=$fingerprint", "&f=short"),
            link.replace("a=192.168.1.5,10.0.0.2", "a=evil.example/x?,"),
            link.replace("n=B", "n=%ZZ").replace("h=host1", "h="),
        )
        for (text in invalid) assertEquals(text, PairingLink.ParseResult.Invalid, PairingLink.parse(text))
    }

    @Test
    fun messageRoundTrip() {
        val client = ClientInfo("Phone", "android", "0.1.0")
        assertEquals(
            """{"type":"pair","protocol":{"major":1,"minor":4},"capabilities":["layers"],"imageCache":128,"code":"abc",""" +
                """"client":{"name":"Phone","kind":"android","version":"0.1.0"}}""",
            Message.pair("abc", client).encode(),
        )
        assertEquals(Message("ping", n = 17), Message.decode("""{"type":"ping","n":17,"later":{"a":1}}"""))
        for (text in listOf("", "[]", "{}", """{"type":""", """{"type":"ping","n":"x"}""")) assertNull(Message.decode(text))
    }

    @Test
    fun dialMessagesFollowTheSpecification() {
        assertEquals(
            Message("dials", values = listOf(DialValue(0, "Volume", 0.42, "42%"), DialValue(1))),
            Message.decode(
                """{"type":"dials","values":[{"index":0,"label":"Volume","value":0.42,"text":"42%"},{"index":1}]}""",
            ),
        )
        assertEquals(2, Message.decode("""{"type":"layout","columns":4,"rows":3,"dials":2,"keySize":180}""")?.dials)
        assertEquals("""{"type":"dial","index":0,"turn":-3}""", Message(MessageType.DIAL, index = 0, turn = -3).encode())
        assertEquals("""{"type":"dial","index":0,"down":true}""", Message(MessageType.DIAL, index = 0, down = true).encode())
    }

    @Test
    fun layerMessagesFollowTheSpecification() {
        assertEquals(
            Message("wallpaper", portrait = "91b2c3d4e5f60718"),
            Message.decode("""{"type":"wallpaper","portrait":"91b2c3d4e5f60718"}"""),
        )
        assertEquals(Message("clear", layer = "cover"), Message.decode("""{"type":"clear","layer":"cover"}"""))
        assertEquals(Message("pages", count = 4, current = 1), Message.decode("""{"type":"pages","count":4,"current":1}"""))
        assertEquals(
            """{"type":"screen","width":1080,"height":2400}""",
            Message(MessageType.SCREEN, width = 1080, height = 2400).encode(),
        )
        assertEquals("""{"type":"need","images":[]}""", Message(MessageType.NEED, images = emptyList()).encode())
    }

    @Test
    fun brightnessAndVibrationAreParsed() {
        assertEquals(Message("brightness", level = 0.8), Message.decode("""{"type":"brightness","level":0.8}"""))
        assertEquals(
            Message("vibrate", steps = listOf(VibrationStep(20, 1.0), VibrationStep(80, 0.0))),
            Message.decode("""{"type":"vibrate","steps":[{"ms":20,"strength":1.0},{"ms":80,"strength":0}]}"""),
        )
        assertEquals(Message("vibrate", steps = emptyList()), Message.decode("""{"type":"vibrate","steps":[]}"""))
    }
}
