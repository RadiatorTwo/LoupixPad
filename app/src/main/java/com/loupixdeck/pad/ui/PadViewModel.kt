package com.loupixdeck.pad.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.loupixdeck.pad.BuildConfig
import com.loupixdeck.pad.connection.ConnectResult
import com.loupixdeck.pad.connection.DiscoveredHost
import com.loupixdeck.pad.connection.Endpoint
import com.loupixdeck.pad.connection.Failure
import com.loupixdeck.pad.connection.HostConnector
import com.loupixdeck.pad.connection.HostDiscovery
import com.loupixdeck.pad.connection.HostSession
import com.loupixdeck.pad.connection.RetryPauses
import com.loupixdeck.pad.connection.isTemporary
import com.loupixdeck.pad.connection.mayUseLocalNetwork
import com.loupixdeck.pad.deck.Deck
import com.loupixdeck.pad.deck.DeckState
import com.loupixdeck.pad.deck.DeckVibrator
import com.loupixdeck.pad.deck.LAYERS_CAPABILITY
import com.loupixdeck.pad.deck.LayerState
import com.loupixdeck.pad.deck.Layers
import com.loupixdeck.pad.protocol.ClientInfo
import com.loupixdeck.pad.protocol.Message
import com.loupixdeck.pad.protocol.PairingLink
import com.loupixdeck.pad.storage.HostStore
import com.loupixdeck.pad.storage.PairedHost
import com.loupixdeck.pad.storage.TokenCipher
import com.loupixdeck.pad.storage.WallpaperStore
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Screen {
    data object Hosts : Screen

    data object Pair : Screen

    data object Licenses : Screen

    /** [hostId] is the host to connect to again. While pairing it may not be stored yet. */
    data class Connection(val hostId: String, val hostName: String, val status: ConnectionStatus) : Screen
}

sealed interface ConnectionStatus {
    /** [problem] is why the attempt before this one failed, [picture] what the deck showed last. */
    data class Connecting(
        val problem: Problem? = null,
        val picture: DeckPicture? = null,
    ) : ConnectionStatus

    /** [picture] is what an earlier connection showed, until the host has sent its keys. */
    data class Connected(
        val deck: Deck<ImageBitmap>,
        val layers: Layers<ImageBitmap>,
        val picture: DeckPicture? = null,
    ) : ConnectionStatus

    data class Failed(val problem: Problem) : ConnectionStatus
}

/** What a connection showed: the keys and dials, and what is behind them. */
data class DeckPicture(val deck: DeckState<ImageBitmap>, val layers: LayerState<ImageBitmap>)

/** What the deck shows or showed last, or null when it never got its keys. */
fun ConnectionStatus.picture(): DeckPicture? = when (this) {
    is ConnectionStatus.Connecting -> picture
    is ConnectionStatus.Connected -> deck.state.value?.takeIf { it.batch > 0 }
        ?.let { DeckPicture(it, layers.state.value.copy(cover = null)) } ?: picture
    is ConnectionStatus.Failed -> null
}

/** How a connection or an attempt ended. [failure] is null before the first one. */
private data class SessionEnd(val failure: Failure?, val lasted: Duration, val picture: DeckPicture?)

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
    private val wallpapers = WallpaperStore(File(application.noBackupFilesDir, "wallpapers"))
    private val display = MutableStateFlow<IntSize?>(null)
    private val cipher = TokenCipher()
    private val connector = HostConnector()
    private val vibrator = DeckVibrator(application)
    private val mutableScreen = MutableStateFlow<Screen>(Screen.Hosts)
    private var connection: Job? = null
    private var visible = false
    private var reconnectWhenVisible = false
    private var pairing = false

    val hosts: StateFlow<List<PairedHost>> = store.hosts
    val screen: StateFlow<Screen> = mutableScreen.asStateFlow()

    /** The hosts that announce themselves. The search goes on for a while after the last look at it, so
     * that it survives the attempts to connect between two looks. */
    val discovered: StateFlow<List<DiscoveredHost>> = HostDiscovery(application).hosts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SEARCH_LINGER_MS, replayExpirationMillis = 0), emptyList())

    init {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.load() }
            } catch (e: IOException) {
                Log.w(TAG, "The hosts could not be read", e)
            }
            connectOnStart()
        }
    }

    /** Sets the size of the whole display in its current orientation. */
    fun setDisplay(size: IntSize) {
        display.value = size
    }

    fun showHosts() {
        disconnect()
        mutableScreen.value = Screen.Hosts
    }

    fun showPairing() {
        disconnect()
        mutableScreen.value = Screen.Pair
    }

    fun showLicenses() {
        disconnect()
        mutableScreen.value = Screen.Licenses
    }

    fun pair(link: PairingLink) = start(link.hostId, link.hostName) {
        pairing = true
        val endpoint = Endpoint(link.addresses, link.port, link.fingerprint)
        // Not repeated after a failure, because the code works only once.
        when (val result = connector.connect(endpoint, Message.pair(link.code, clientInfo()))) {
            is ConnectResult.Failed -> fail(result.failure)
            is ConnectResult.Connected -> {
                val stored = store(result) {
                    val device = result.welcome.device
                    val token = device?.token ?: throw IOException("The host sent no token")
                    PairedHost(
                        id = link.hostId,
                        name = result.welcome.host?.name ?: link.hostName,
                        addresses = link.addresses,
                        port = link.port,
                        fingerprint = link.fingerprint,
                        deviceId = device.id,
                        // The host cannot send the token again, so it is stored before anything else happens.
                        encryptedToken = cipher.encrypt(token),
                    ).connectedTo(result.address, link.port, System.currentTimeMillis())
                }
                pairing = false
                if (!stored) return@start
                if (visible) {
                    val end = run(link.hostId, result, null)
                    keepConnected(link.hostId, end)
                } else {
                    reconnectWhenVisible = true
                    result.session.close()
                }
            }
        }
    }

    fun connect(host: PairedHost) = connect(host, null)

    private fun connect(host: PairedHost, picture: DeckPicture?) = start(host.id, host.name, picture) {
        keepConnected(host.id, SessionEnd(null, Duration.ZERO, picture))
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
            wallpapers.remove(host.id)
        }
    }

    /** The app is in front again. */
    fun onVisible() {
        visible = true
        if (!reconnectWhenVisible) return
        reconnectWhenVisible = false
        val current = mutableScreen.value as? Screen.Connection ?: return
        hosts.value.find { it.id == current.hostId }?.let { connect(it, current.status.picture()) }
    }

    /** The app is in the background, where it must not keep a connection. Pairing may finish, so that it
     * is not lost. */
    fun onHidden() {
        visible = false
        val current = mutableScreen.value as? Screen.Connection ?: return
        if (pairing || current.status is ConnectionStatus.Failed) return
        disconnect()
        setStatus(ConnectionStatus.Connecting(picture = current.status.picture()))
        reconnectWhenVisible = true
    }

    /** Connects to the host used last, if the user has not gone anywhere else yet. */
    private fun connectOnStart() {
        if (screen.value != Screen.Hosts || !getApplication<Application>().mayUseLocalNetwork()) return
        val host = hosts.value.maxByOrNull { it.lastUsed } ?: return
        if (visible) {
            connect(host)
        } else {
            mutableScreen.value = Screen.Connection(host.id, host.name, ConnectionStatus.Connecting())
            reconnectWhenVisible = true
        }
    }

    private fun start(
        hostId: String,
        hostName: String,
        picture: DeckPicture? = null,
        block: suspend () -> Unit,
    ) {
        disconnect()
        mutableScreen.value = Screen.Connection(hostId, hostName, ConnectionStatus.Connecting(picture = picture))
        connection = viewModelScope.launch { block() }
    }

    /** Connects to a paired host again and again until that makes no sense any more. */
    private suspend fun keepConnected(hostId: String, first: SessionEnd) {
        val pauses = RetryPauses()
        var last = first
        var tried: DiscoveredHost? = null
        while (true) {
            last.failure?.let { failure ->
                if (!failure.isTemporary()) return fail(failure)
                pauses.connectionEnded(last.lasted)
                // Over the old picture there is no room to offer pairing again.
                val picture = last.picture.takeIf { failure != Failure.WRONG_CERTIFICATE }
                setStatus(ConnectionStatus.Connecting(Problem.Connection(failure), picture))
                waitForHost(hostId, tried, pauses.next())
            }

            val host = hosts.value.find { it.id == hostId } ?: return showHosts()
            val token = withContext(Dispatchers.IO) { cipher.decrypt(host.encryptedToken) }
                ?: return setStatus(ConnectionStatus.Failed(Problem.Storage))
            tried = announcementOf(hostId)
            val (result, port) = connectToAny(host.endpoints(tried), Message.hello(host.deviceId, token, clientInfo()))
            last = when (result) {
                is ConnectResult.Failed -> SessionEnd(result.failure, Duration.ZERO, last.picture)
                is ConnectResult.Connected -> {
                    val stored = store(result) {
                        host.copy(name = result.welcome.host?.name ?: host.name)
                            .connectedTo(result.address, port, System.currentTimeMillis())
                    }
                    if (!stored) return
                    run(hostId, result, last.picture)
                }
            }
        }
    }

    /** Tries the endpoints one after the other until a host with the right key answers; also returns its port. */
    private suspend fun connectToAny(endpoints: List<Endpoint>, greeting: Message): Pair<ConnectResult, Int> {
        var failed = ConnectResult.Failed(Failure.UNREACHABLE)
        for (endpoint in endpoints) {
            val result = connector.connect(endpoint, greeting)
            if (result !is ConnectResult.Failed) return result to endpoint.port
            when (result.failure) {
                Failure.UNREACHABLE -> Unit
                Failure.WRONG_CERTIFICATE -> failed = result
                else -> return result to endpoint.port
            }
        }
        return failed to endpoints.last().port
    }

    /** Waits for the next attempt, but not longer than until the host announces something not [tried] yet. */
    private suspend fun waitForHost(hostId: String, tried: DiscoveredHost?, pause: Duration) {
        withTimeoutOrNull(pause) {
            discovered.first { announcementOf(hostId).let { it != null && it != tried } }
        }
    }

    private fun announcementOf(hostId: String) = discovered.value.find { it.id == hostId }

    /** Shows the deck until the connection ends. [picture] is what to show until the host has sent its keys. */
    private suspend fun run(hostId: String, result: ConnectResult.Connected, picture: DeckPicture?): SessionEnd {
        val session = result.session
        val isLayered = LAYERS_CAPABILITY in result.welcome.capabilities.orEmpty()
        val began = TimeSource.Monotonic.markNow()
        val deck = Deck(::decodeImage, session::send, vibrator::play)
        val layers = Layers(
            files = wallpapers.of(hostId),
            decode = ::decodeLayer,
            send = session::send,
            last = picture?.layers?.wallpaper.takeIf { isLayered },
        )
        val connected = ConnectionStatus.Connected(deck, layers, picture)
        setStatus(connected)
        // Not on the main thread, which would stutter while images are decoded.
        val failure = try {
            withContext(Dispatchers.Default) {
                if (isLayered) {
                    launch { layers.run() }
                    launch { display.filterNotNull().collect { layers.setDisplay(it.width, it.height) } }
                }
                session.run(
                    onMessage = {
                        deck.receive(it)
                        layers.receive(it)
                    },
                    onBinary = {
                        deck.receive(it)
                        layers.receive(it)
                    },
                ).also { coroutineContext.cancelChildren() }
            }
        } finally {
            // Also when the app goes to the background.
            vibrator.stop()
        }
        return SessionEnd(failure, began.elapsedNow(), connected.picture())
    }

    /** Stores the host of a new connection. False when that failed, which the user then sees. */
    private suspend fun store(result: ConnectResult.Connected, host: () -> PairedHost): Boolean {
        try {
            // Not cancellable: the host already counts this device as paired.
            withContext(NonCancellable + Dispatchers.IO) {
                val paired = host()
                try {
                    store.save(paired)
                } catch (e: IOException) {
                    // A stored host only misses its new name or address order.
                    if (hosts.value.none { it.encryptedToken == paired.encryptedToken }) throw e
                    Log.w(TAG, "The host could not be updated", e)
                }
            }
            currentCoroutineContext().ensureActive()
            return true
        } catch (e: CancellationException) {
            result.session.close()
            throw e
        } catch (e: IOException) {
            abandon(result, e)
        } catch (e: GeneralSecurityException) {
            abandon(result, e)
        }
        return false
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
        pairing = false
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

    /** Large pictures go to the graphics memory here, so that the first drawing does not have to wait for it. */
    private fun decodeLayer(data: ByteArray): ImageBitmap? {
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap() ?: decodeImage(data)
    }

    private companion object {
        const val TAG = "PadViewModel"
        const val SEARCH_LINGER_MS = 15_000L
    }
}
