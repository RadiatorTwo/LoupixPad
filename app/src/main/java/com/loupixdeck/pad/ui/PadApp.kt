package com.loupixdeck.pad.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loupixdeck.pad.R
import com.loupixdeck.pad.connection.mayUseLocalNetwork

/** Shows the screen the view model is on. */
@Composable
fun PadApp(viewModel: PadViewModel) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val hosts by viewModel.hosts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val withLocalNetwork = rememberLocalNetworkGate()
    val display = rememberDisplaySize()
    LaunchedEffect(display) { viewModel.setDisplay(display) }

    BackHandler(enabled = screen != Screen.Hosts) { viewModel.showHosts() }

    when (val current = screen) {
        Screen.Hosts -> HostsScreen(
            hosts = hosts,
            // Collected only here, because the app searches as long as somebody collects.
            discovered = viewModel.discovered.collectAsStateWithLifecycle().value,
            onConnect = { host ->
                withLocalNetwork({ viewModel.permissionDenied(host.id, host.name) }) { viewModel.connect(host) }
            },
            onRemove = viewModel::remove,
            onAdd = viewModel::showPairing,
            onShowLicenses = viewModel::showLicenses,
        )
        Screen.Licenses -> LicensesScreen(onBack = viewModel::showHosts)
        Screen.Pair -> PairScreen(
            onLink = { link ->
                withLocalNetwork({ viewModel.permissionDenied(link.hostId, link.hostName) }) { viewModel.pair(link) }
            },
            onBack = viewModel::showHosts,
        )
        is Screen.Connection -> {
            val connected = current.status as? ConnectionStatus.Connected
            val deck = connected?.deck
            val deckState = deck?.state?.collectAsStateWithLifecycle()?.value
            val picture = current.status.picture()
            (deckState ?: picture?.deck)?.let { DeckWindowEffect(it.brightness ?: picture?.deck?.brightness) }
            if (deckState != null && (deckState.batch > 0 || picture == null)) {
                // A new connection starts over, also with its batch numbers.
                key(deck) {
                    DeckScreen(
                        state = deckState,
                        layers = connected.layers.state.collectAsStateWithLifecycle().value,
                        display = display,
                        actions = remember {
                            DeckActions(
                                onKey = deck::press,
                                onShown = deck::shown,
                                onTurn = deck::turn,
                                onDialPress = deck::pressDial,
                                onPage = deck::turnPage,
                                onFrameShown = connected.layers::shown,
                                onWake = connected.layers::wake,
                            )
                        },
                    )
                }
            } else if (picture != null) {
                DeckScreen(
                    state = picture.deck,
                    layers = picture.layers,
                    display = display,
                    statusText = stringResource(
                        if (current.status is ConnectionStatus.Connecting && current.status.problem != null) {
                            R.string.deck_reconnecting
                        } else {
                            R.string.connection_connecting
                        },
                    ),
                )
            } else {
                ConnectionScreen(
                    hostName = current.hostName,
                    status = current.status,
                    canRetry = hosts.any { it.id == current.hostId },
                    onRetry = {
                        withLocalNetwork({ viewModel.permissionDenied(current.hostId, current.hostName) }) {
                            viewModel.retry()
                        }
                    },
                    onPair = viewModel::showPairing,
                    onOpenSettings = { openAppSettings(context) },
                    onBack = viewModel::showHosts,
                )
            }
        }
    }
}

/**
 * Runs an action that needs the local network, after asking for the permission where the system has
 * one. Without it, connections run into a timeout that looks like a host that is switched off.
 */
@Composable
private fun rememberLocalNetworkGate(): (onDenied: () -> Unit, action: () -> Unit) -> Unit {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<Pair<() -> Unit, () -> Unit>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val (onDenied, action) = waiting ?: return@rememberLauncherForActivityResult
        waiting = null
        if (granted) action() else onDenied()
    }
    return { onDenied, action ->
        if (context.mayUseLocalNetwork()) {
            action()
        } else if (waiting == null) {
            waiting = onDenied to action
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
}

internal fun Context.isGranted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

internal fun openAppSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
)
