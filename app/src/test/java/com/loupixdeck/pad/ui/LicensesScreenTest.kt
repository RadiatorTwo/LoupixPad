package com.loupixdeck.pad.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LicensesScreenTest {
    @Test
    fun paragraphsLoseTheirFixedLineWidth() {
        val text = "\n   Title\n   Version 2\n\n  First line\r\n  second line\r\n  \r\n\r\nEnd\n"

        assertEquals(listOf("Title Version 2", "First line second line", "End"), licenseParagraphs(text))
    }
}
