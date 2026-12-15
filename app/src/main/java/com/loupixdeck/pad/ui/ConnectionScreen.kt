package com.loupixdeck.pad.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.connection.Failure
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

/** The state of the connection. The deck takes this place once the host has sent its layout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(
    hostName: String,
    status: ConnectionStatus,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onPair: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(hostName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (status) {
                is ConnectionStatus.Connecting, is ConnectionStatus.Connected -> {
                    val problem = (status as? ConnectionStatus.Connecting)?.problem
                    if (problem != null) {
                        Text(
                            text = stringResource(problem.text()),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                    CircularProgressIndicator()
                    Text(
                        stringResource(if (problem == null) R.string.connection_connecting else R.string.connection_trying_again),
                    )
                    if (problem?.needsPairing() == true) {
                        Button(onClick = onPair) { Text(stringResource(R.string.connection_pair_again)) }
                    }
                }
                is ConnectionStatus.Failed -> {
                    Text(
                        text = stringResource(status.problem.text()),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    if (status.problem.needsPairing() || !canRetry && status.problem != Problem.NoPermission) {
                        Button(onClick = onPair) { Text(stringResource(R.string.connection_pair_again)) }
                    } else if (canRetry) {
                        Button(onClick = onRetry) { Text(stringResource(R.string.connection_retry)) }
                    } else {
                        Button(onClick = onPair) { Text(stringResource(R.string.hosts_scan)) }
                    }
                    if (status.problem == Problem.NoPermission) {
                        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings)) }
                    }
                }
            }
        }
    }
}

private fun Problem.needsPairing() = when (this) {
    Problem.Storage -> true
    Problem.NoPermission -> false
    is Problem.Connection -> failure in setOf(
        Failure.WRONG_CERTIFICATE, Failure.CODE_INVALID, Failure.TOKEN_INVALID, Failure.REMOVED,
    )
}

private fun Problem.text(): Int = when (this) {
    Problem.NoPermission -> R.string.problem_permission
    Problem.Storage -> R.string.problem_storage
    is Problem.Connection -> when (failure) {
        Failure.UNREACHABLE -> R.string.problem_unreachable
        Failure.WRONG_CERTIFICATE -> R.string.problem_certificate
        Failure.UPDATE_HOST -> R.string.problem_update_host
        Failure.UPDATE_APP -> R.string.problem_update_app
        Failure.CODE_INVALID -> R.string.problem_code
        Failure.TOKEN_INVALID, Failure.REMOVED -> R.string.problem_removed
        Failure.RATE_LIMITED -> R.string.problem_rate_limited
        Failure.REPLACED -> R.string.problem_replaced
        Failure.HOST_ERROR -> R.string.problem_host
        Failure.LOST -> R.string.problem_lost
    }
}

@Preview
@Composable
private fun ConnectionScreenPreview() {
    LoupixPadTheme {
        ConnectionScreen(
            hostName = "DESKTOP",
            status = ConnectionStatus.Failed(Problem.Connection(Failure.UNREACHABLE)),
            canRetry = true,
            onRetry = {}, onPair = {}, onOpenSettings = {}, onBack = {},
        )
    }
}
