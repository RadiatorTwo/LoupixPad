package com.loupixdeck.pad.storage

import android.util.AtomicFile
import android.util.Log
import com.loupixdeck.pad.connection.DiscoveredHost
import com.loupixdeck.pad.connection.Endpoint
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Every old address that does not answer costs the connect timeout, so only a few are kept. */
private const val MAX_ADDRESSES = 6

/**
 * A host this app is paired with. [encryptedToken] comes from [TokenCipher], [lastUsed] is the time of
 * the last connection in milliseconds since 1970, or 0.
 */
@Serializable
data class PairedHost(
    val id: String,
    val name: String,
    val addresses: List<String>,
    val port: Int,
    val fingerprint: String,
    val deviceId: String,
    val encryptedToken: String,
    val lastUsed: Long = 0,
) {
    /**
     * Where to look for the host, in this order. The addresses in its announcement [found] come first,
     * because the known ones may be outdated; among them those that worked before, because it also
     * announces addresses of networks this device is not in. Anyone can forge an announcement, so it
     * never keeps the known addresses and port from being tried, and never changes the fingerprint.
     */
    fun endpoints(found: DiscoveredHost?): List<Endpoint> {
        val announced = found?.addresses.orEmpty()
        val first = (addresses.filter { it in announced } + announced).distinct().take(MAX_ADDRESSES)
        val rest = if (found?.port == port) addresses - first.toSet() else addresses
        return listOf(Endpoint(first, found?.port ?: port, fingerprint), Endpoint(rest, port, fingerprint))
            .filter { it.addresses.isNotEmpty() }
    }

    /** Remembers that [address] worked, so that the next connection tries it first. */
    fun connectedTo(address: String, port: Int, now: Long) = copy(
        addresses = (listOf(address) + addresses).distinct().take(MAX_ADDRESSES),
        port = port,
        lastUsed = now,
    )
}

private val json = Json { ignoreUnknownKeys = true }
private val serializer = ListSerializer(PairedHost.serializer())

/** Files of earlier versions have to stay readable. */
internal fun decodeHosts(text: String): List<PairedHost> = json.decodeFromString(serializer, text)

internal fun encodeHosts(hosts: List<PairedHost>): String = json.encodeToString(serializer, hosts)

/**
 * The paired hosts in a JSON file. The file belongs in the directory without backups, because a token
 * is worthless on another phone. Call [load] and the changes away from the main thread.
 */
class HostStore(private val path: File) {
    private val file = AtomicFile(path)
    private val mutableHosts = MutableStateFlow<List<PairedHost>>(emptyList())

    val hosts: StateFlow<List<PairedHost>> = mutableHosts.asStateFlow()

    private var loaded = false

    /** Reads the file. A damaged one is kept as `.bad`, because the next change replaces it. */
    @Synchronized
    @Throws(IOException::class)
    fun load() {
        mutableHosts.value = try {
            decodeHosts(file.readFully().decodeToString())
        } catch (_: FileNotFoundException) {
            emptyList()
        } catch (e: SerializationException) {
            Log.w(TAG, "The list of hosts is damaged", e)
            path.copyTo(File(path.path + ".bad"), overwrite = true)
            emptyList()
        }
        loaded = true
    }

    /** Adds [host] or replaces the one with the same id. */
    @Synchronized
    @Throws(IOException::class)
    fun save(host: PairedHost) {
        ensureLoaded()
        val current = mutableHosts.value
        val index = current.indexOfFirst { it.id == host.id }
        write(if (index < 0) current + host else current.toMutableList().apply { set(index, host) })
    }

    @Synchronized
    @Throws(IOException::class)
    fun remove(id: String) {
        ensureLoaded()
        write(mutableHosts.value.filter { it.id != id })
    }

    /** A list that could not be read must not be replaced by a shorter one. */
    private fun ensureLoaded() {
        if (!loaded) load()
    }

    private fun write(hosts: List<PairedHost>) {
        if (hosts == mutableHosts.value) return
        val stream = file.startWrite()
        try {
            stream.write(encodeHosts(hosts).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
        mutableHosts.value = hosts
    }

    private companion object {
        const val TAG = "HostStore"
    }
}
