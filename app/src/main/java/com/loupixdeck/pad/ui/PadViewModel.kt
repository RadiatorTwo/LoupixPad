package com.loupixdeck.pad.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.loupixdeck.pad.BuildConfig
import com.loupixdeck.pad.connection.ConnectResult
import com.loupixdeck.pad.connection.Endpoint
import com.loupixdeck.pad.connection.Failure
import com.loupixdeck.pad.connection.HostConnector
import com.loupixdeck.pad.deck.Deck
import com.loupixdeck.pad.protocol.ClientInfo
import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.PairingLink
import com.loupixdeck.pad.storage.HostStore
import com.loupixdeck.pad.storage.PairedHost
import com.loupixdeck.pad.storage.TokenCipher
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Hosts : Screen

    data object Pair : Screen

    /** [hostId] is the host to connect to again. While pairing it may not be stored yet. */
    data class Connection(val hostId: String, val hostName: String, val status: ConnectionStatus) : Screen
}

sealed interface ConnectionStatus {
    data object Connecting : ConnectionStatus

    data class Connected(val deck: Deck<ImageBitmap>) : ConnectionStatus

    data class Failed(val problem: Problem) : ConnectionStatus
}

/** What went wrong, from the user's point of view. */
sealed interface Problem {
    data class Connection(val failure: Failure) : Problem

    /** The local network permission is missing. */
    data object NoPermission : Problem

    /** The token is unreadable or could not be stored. */
    data object Storage : Problem
}

class PadViewModel(application: Application) : AndroidViewModel(application) {
    private val store = HostStore(File(application.noBackupFilesDir, "hosts.json"))
    private val cipher = TokenCipher()
    private val connector = HostConnector()
    private val mutableScreen = MutableStateFlow<Screen>(Screen.Hosts)
    private var connection: Job? = null
    private var visible = false
    private var reconnectWhenVisible = false

    val hosts: StateFlow<List<PairedHost>> = store.hosts
    val screen: StateFlow<Screen> = mutableScreen.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                store.load()
            } catch (e: IOException) {
                Log.w(TAG, "The hosts could not be read", e)
            }
        }
    }

    fun showHosts() {
        disconnect()
        mutableScreen.value = Screen.Hosts
    }

    fun showPairing() {
        disconnect()
        mutableScreen.value = Screen.Pair
    }

    fun pair(link: PairingLink) = start(link.hostId, link.hostName) {
        val endpoint = Endpoint(link.addresses, link.port, link.fingerprint)
        open(connector.connect(endpoint, Message.pair(link.code, clientInfo()))) { result ->
            val device = result.welcome.device
            val token = device?.token ?: throw IOException("The host sent no token")
            // The host cannot send the token again, so it is stored before anything else happens.
            PairedHost(
                id = link.hostId,
                name = result.welcome.host?.name ?: link.hostName,
                addresses = link.addresses,
                port = link.port,
                fingerprint = link.fingerprint,
                deviceId = device.id,
                encryptedToken = cipher.encrypt(token),
            )
        }
    }

    fun connect(host: PairedHost) = start(host.id, host.name) {
        val token = withContext(Dispatchers.IO) { cipher.decrypt(host.encryptedToken) }
        if (token == null) {
            setStatus(ConnectionStatus.Failed(Problem.Storage))
        } else {
            val greeting = Message.hello(host.deviceId, token, clientInfo())
            open(connector.connect(host.endpoint(null), greeting)) { host.copy(name = it.welcome.host?.name ?: host.name) }
        }
    }

    /** Tries the host of the connection screen again. */
    fun retry() {
        val current = mutableScreen.value as? Screen.Connection ?: return
        hosts.value.find { it.id == current.hostId }?.let(::connect) ?: showPairing()
    }

    /** The user refused the permission that connecting to [hostName] needs. */
    fun permissionDenied(hostId: String, hostName: String) {
        disconnect()
        mutableScreen.value = Screen.Connection(hostId, hostName, ConnectionStatus.Failed(Problem.NoPermission))
    }

    fun remove(host: PairedHost) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                store.remove(host.id)
            } catch (e: IOException) {
                Log.w(TAG, "The host could not be removed", e)
            }
        }
    }

    /** The app is in front again. */
    fun onVisible() {
        visible = true
        if (reconnectWhenVisible) retry()
        reconnectWhenVisible = false
    }

    /** The app is in the background, where it must not keep a connection. An attempt may finish, so
     * that a pairing is not lost. */
    fun onHidden() {
        visible = false
        val current = mutableScreen.value as? Screen.Connection
        if (current?.status is ConnectionStatus.Connected) {
            disconnect()
            reconnectWhenVisible = true
        }
    }

    private fun start(hostId: String, hostName: String, block: suspend () -> Unit) {
        disconnect()
        mutableScreen.value = Screen.Connection(hostId, hostName, ConnectionStatus.Connecting)
        connection = viewModelScope.launch { block() }
    }

    private suspend fun open(result: ConnectResult, host: (ConnectResult.Connected) -> PairedHost) {
        when (result) {
            is ConnectResult.Failed -> fail(result.failure)
            is ConnectResult.Connected -> {
                try {
                    // Not cancellable: the host already counts this device as paired.
                    withContext(NonCancellable + Dispatchers.IO) {
                        val paired = host(result).preferring(result.address)
                        try {
                            store.save(paired)
                        } catch (e: IOException) {
                            // A stored host only misses its new name or address order.
                            if (hosts.value.none { it.encryptedToken == paired.encryptedToken }) throw e
                            Log.w(TAG, "The host could not be updated", e)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                } catch (e: CancellationException) {
                    result.session.close()
                    throw e
                } catch (e: IOException) {
                    return abandon(result, e)
                } catch (e: GeneralSecurityException) {
                    return abandon(result, e)
                }
                if (visible) {
                    val deck = Deck(::decodeImage, result.session::send)
                    setStatus(ConnectionStatus.Connected(deck))
                    // Not on the main thread, which would stutter while images are decoded.
                    fail(withContext(Dispatchers.Default) { result.session.run(deck::receive, deck::receive) })
                } else {
                    reconnectWhenVisible = true
                    result.session.close()
                }
            }
        }
    }

    private fun abandon(result: ConnectResult.Connected, cause: Exception) {
        Log.w(TAG, "The pairing could not be stored", cause)
        result.session.close()
        setStatus(ConnectionStatus.Failed(Problem.Storage))
    }

    private fun fail(failure: Failure) = setStatus(ConnectionStatus.Failed(Problem.Connection(failure)))

    private fun setStatus(status: ConnectionStatus) {
        val current = mutableScreen.value as? Screen.Connection ?: return
        mutableScreen.value = current.copy(status = status)
    }

    private fun disconnect() {
        reconnectWhenVisible = false
        connection?.cancel()
        connection = null
    }

    private fun clientInfo(): ClientInfo {
        val resolver = getApplication<Application>().contentResolver
        val name = Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
        return ClientInfo(name, "android", BuildConfig.VERSION_NAME)
    }

    private fun decodeImage(data: ByteArray): ImageBitmap? =
        BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()

    private companion object {
        const val TAG = "PadViewModel"
    }
}
