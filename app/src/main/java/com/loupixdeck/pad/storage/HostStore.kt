package com.loupixdeck.pad.storage

import android.util.AtomicFile
import android.util.Log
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

/** A host this app is paired with. [encryptedToken] comes from [TokenCipher]. */
@Serializable
data class PairedHost(
    val id: String,
    val name: String,
    val addresses: List<String>,
    val port: Int,
    val fingerprint: String,
    val deviceId: String,
    val encryptedToken: String,
) {
    val endpoint get() = Endpoint(addresses, port, fingerprint)

    /** Puts the address that worked last to the front, so the next connection does not wait for the others. */
    fun preferring(address: String) = copy(addresses = listOf(address) + (addresses - address))
}

/**
 * The paired hosts in a JSON file. The file belongs in the directory without backups, because a token
 * is worthless on another phone. Call [load] and the changes away from the main thread.
 */
class HostStore(private val path: File) {
    private val file = AtomicFile(path)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PairedHost.serializer())
    private val mutableHosts = MutableStateFlow<List<PairedHost>>(emptyList())

    val hosts: StateFlow<List<PairedHost>> = mutableHosts.asStateFlow()

    private var loaded = false

    /** Reads the file. A damaged one is kept as `.bad`, because the next change replaces it. */
    @Synchronized
    @Throws(IOException::class)
    fun load() {
        mutableHosts.value = try {
            json.decodeFromString(serializer, file.readFully().decodeToString())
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
            stream.write(json.encodeToString(serializer, hosts).encodeToByteArray())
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
