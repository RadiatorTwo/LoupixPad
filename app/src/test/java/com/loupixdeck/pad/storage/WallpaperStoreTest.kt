package com.loupixdeck.pad.storage

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WallpaperStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun id(n: Int) = "%016x".format(n)

    @Test
    fun wallpapersSurviveARestartAndBelongToTheirHost() {
        val root = File(folder.root, "wallpapers")
        assertNull(WallpaperStore(root).of("../a").read(id(1)))
        assertTrue(WallpaperStore(root).of("../a").write(id(1), byteArrayOf(1, 2)))
        val store = WallpaperStore(root)
        assertArrayEquals(byteArrayOf(1, 2), store.of("../a").read(id(1)))
        assertFalse(store.of("b").has(id(1)))
        assertEquals(listOf("wallpapers"), folder.root.list()?.toList())

        store.of("b").write(id(1), byteArrayOf(3))
        store.remove("../a")
        assertFalse(store.of("../a").has(id(1)))
        assertTrue(store.of("b").has(id(1)))
        store.of("b").delete(id(1))
        assertFalse(store.of("b").has(id(1)))
    }

    @Test
    fun leastRecentlyUsedOnesGoFirst() {
        val store = WallpaperStore(folder.root, maxBytes = 25)
        val host = store.of("a")
        for (n in 1..2) host.write(id(n), ByteArray(10))
        folder.root.walk().filter { it.isFile }.forEach { it.setLastModified(1_000) }
        // Reading makes the first one the newer one.
        host.read(id(1))
        store.of("b").write(id(3), ByteArray(10))
        assertEquals(listOf(true, false), listOf(host.has(id(1)), host.has(id(2))))
        assertTrue(store.of("b").has(id(3)))

        // What is on the screen stays, however old it is.
        folder.root.walk().filter { it.isFile }.forEach { it.setLastModified(1_000) }
        host.write(id(5), ByteArray(10), keep = setOf(id(1)))
        assertTrue(host.has(id(1)))
        assertFalse(store.of("b").has(id(3)))

        // One that is larger than all the room is still kept while it is the newest.
        assertTrue(host.write(id(4), ByteArray(30)))
        assertTrue(host.has(id(4)))
        assertFalse(host.has(id(1)))
    }
}
