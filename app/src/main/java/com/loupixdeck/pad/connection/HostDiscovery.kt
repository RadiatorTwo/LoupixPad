package com.loupixdeck.pad.connection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.loupixdeck.pad.protocol.PROTOCOL_MAJOR
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** A host that announces itself in the network. Anyone can do that, so this is only a hint. */
data class DiscoveredHost(val id: String, val name: String, val addresses: List<String>, val port: Int)

/** Without the permission, which exists since Android 17, nothing in the local network can be reached. */
fun Context.mayUseLocalNetwork() = Build.VERSION.SDK_INT < 37 ||
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/** Finds hosts by mDNS. */
class HostDiscovery(private val context: Context) {
    private val manager = context.getSystemService(NsdManager::class.java)

    /**
     * The hosts in the network right now. Searches only while it is collected, and stays empty when the
     * app may not use the local network.
     */
    val hosts: Flow<List<DiscoveredHost>> = callbackFlow {
        send(emptyList())
        if (manager == null || !context.mayUseLocalNetwork()) {
            awaitClose()
            return@callbackFlow
        }

        val changes = Channel<Change>(Channel.UNLIMITED)
        val listener = Listener(changes)
        launch {
            // One after the other: older systems refuse to resolve two services at a time.
            val services = LinkedHashMap<String, NsdServiceInfo>()
            val found = LinkedHashMap<String, DiscoveredHost>()
            while (true) {
                val change = withTimeoutOrNull(REFRESH_INTERVAL) { changes.receive() }
                val outdated = if (change == null) {
                    // The system does not report a new address or port of a service that it still knows, as
                    // after a crash of the host. So all of them are looked up again from time to time.
                    services.values.toList()
                } else if (change.isThere) {
                    services[change.service.serviceName] = change.service
                    listOf(change.service)
                } else {
                    services.remove(change.service.serviceName)
                    found.remove(change.service.serviceName)
                    emptyList()
                }
                for (service in outdated) resolve(service)?.toHost()?.let { found[service.serviceName] = it }
                send(found.values.toList())
            }
        }
        manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose {
            try {
                manager.stopServiceDiscovery(listener)
            } catch (e: IllegalArgumentException) {
                Log.d(TAG, "The search was not running", e)
            }
        }
    }

    private suspend fun resolve(service: NsdServiceInfo): NsdServiceInfo? {
        repeat(RESOLVE_ATTEMPTS) {
            withTimeoutOrNull(RESOLVE_TIMEOUT) { resolveOnce(service) }?.let { return it }
            delay(RESOLVE_PAUSE)
        }
        return null
    }

    // The replacement needs Android 14.
    @Suppress("DEPRECATION")
    private suspend fun resolveOnce(service: NsdServiceInfo) = suspendCancellableCoroutine { continuation ->
        manager.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(serviceInfo)
                }

                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.d(TAG, "Resolving ${serviceInfo.serviceName} failed: $errorCode")
                    if (continuation.isActive) continuation.resume(null)
                }
            },
        )
    }

    private fun NsdServiceInfo.toHost(): DiscoveredHost? {
        val id = attributes["h"]?.decodeToString()
        val version = attributes["v"]?.decodeToString()
        val ipv4 = allAddresses().filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        if (id.isNullOrEmpty() || version != PROTOCOL_MAJOR.toString() || ipv4.isEmpty()) return null
        return DiscoveredHost(id, serviceName, ipv4, port)
    }

    @Suppress("DEPRECATION")
    private fun NsdServiceInfo.allAddresses(): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)

    private data class Change(val service: NsdServiceInfo, val isThere: Boolean)

    private class Listener(private val changes: Channel<Change>) : NsdManager.DiscoveryListener {
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            changes.trySend(Change(serviceInfo, true))
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            changes.trySend(Change(serviceInfo, false))
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "The search for hosts could not start: $errorCode")
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "The search for hosts could not stop: $errorCode")
        }

        override fun onDiscoveryStarted(serviceType: String) = Unit

        override fun onDiscoveryStopped(serviceType: String) = Unit
    }

    private companion object {
        const val TAG = "HostDiscovery"
        const val SERVICE_TYPE = "_loupixdeck._tcp"
        const val RESOLVE_ATTEMPTS = 3
        val REFRESH_INTERVAL = 5.seconds
        val RESOLVE_TIMEOUT = 5.seconds
        val RESOLVE_PAUSE = 500.milliseconds
    }
}
