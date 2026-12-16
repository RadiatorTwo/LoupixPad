package com.loupixdeck.pad.storage

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Keeps the wallpapers of the hosts below [root], so that they need no transfer after a restart. All of
 * them together take at most [maxBytes]; the ones that were not used for the longest time go first.
 */
class WallpaperStore(private val root: File, private val maxBytes: Long = 64L * 1024 * 1024) {
    private val lock = Any()

    /** The wallpapers of one host. Ids are the 16 hex digits of the protocol. */
    fun of(hostId: String): HostWallpapers = HostWallpapers(directory(hostId))

    /** Deletes everything of a host. */
    fun remove(hostId: String) {
        synchronized(lock) { directory(hostId).deleteRecursively() }
    }

    // The id comes from the host and is no safe file name.
    private fun directory(hostId: String) =
        File(root, MessageDigest.getInstance("SHA-256").digest(hostId.toByteArray()).toHexString().take(32))

    inner class HostWallpapers internal constructor(private val directory: File) {
        /** Asking counts as using it. */
        fun has(id: String): Boolean {
            val file = file(id)
            file.setLastModified(System.currentTimeMillis())
            return file.isFile
        }

        /** Null when it is not there or cannot be read. */
        fun read(id: String): ByteArray? = try {
            file(id).takeIf { it.isFile }?.let { file ->
                file.setLastModified(System.currentTimeMillis())
                file.readBytes()
            }
        } catch (_: IOException) {
            null
        }

        /** False when there is no room for it. Makes room by deleting others, but none of [keep]. */
        fun write(id: String, data: ByteArray, keep: Set<String> = emptySet()): Boolean = synchronized(lock) {
            try {
                directory.mkdirs()
                val temporary = File(directory, "$id.tmp")
                temporary.writeBytes(data)
                val stored = temporary.renameTo(file(id))
                if (!stored) temporary.delete()
                deleteOldest((keep + id).mapTo(HashSet(), ::file))
                stored
            } catch (_: IOException) {
                false
            }
        }

        fun delete(id: String) {
            synchronized(lock) { file(id).delete() }
        }

        private fun file(id: String) = File(directory, "$id.webp")
    }

    private fun deleteOldest(keep: Set<File>) {
        val files = root.walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }.toList()
        var size = files.sumOf { it.length() }
        for (file in files) {
            if (size <= maxBytes) return
            if (file in keep) continue
            size -= file.length()
            file.delete()
        }
    }
}
