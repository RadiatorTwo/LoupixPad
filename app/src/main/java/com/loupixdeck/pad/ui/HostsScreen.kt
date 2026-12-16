package com.loupixdeck.pad.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.connection.DiscoveredHost
import com.loupixdeck.pad.storage.PairedHost
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

/** The paired hosts, and those in the network that could be paired. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsScreen(
    hosts: List<PairedHost>,
    discovered: List<DiscoveredHost>,
    onConnect: (PairedHost) -> Unit,
    onRemove: (PairedHost) -> Unit,
    onAdd: () -> Unit,
    onShowLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var removing by remember { mutableStateOf<PairedHost?>(null) }
    val unpaired = discovered.filter { found -> hosts.none { it.id == found.id } }.distinctBy { it.id }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (hosts.isNotEmpty() || unpaired.isNotEmpty()) TextButton(onClick = onAdd) { Text(stringResource(R.string.hosts_add)) }
                    IconButton(onClick = onShowLicenses) {
                        Icon(painterResource(R.drawable.ic_info), stringResource(R.string.licenses_title))
                    }
                },
            )
        },
    ) { innerPadding ->
        if (hosts.isEmpty() && unpaired.isEmpty()) {
            NoHosts(onAdd, Modifier.padding(innerPadding))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
                items(hosts, key = { it.id }) { host ->
                    ListItem(
                        modifier = Modifier.clickable { onConnect(host) },
                        supportingContent = {
                            val isThere = discovered.any { it.id == host.id }
                            Text(if (isThere) stringResource(R.string.hosts_available) else host.addresses.first())
                        },
                        trailingContent = {
                            TextButton(onClick = { removing = host }) { Text(stringResource(R.string.hosts_remove)) }
                        },
                    ) { Text(host.name) }
                }
                if (unpaired.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.hosts_in_network),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
                        )
                    }
                    // The prefix keeps the keys apart from the ones above while a host is being paired.
                    items(unpaired, key = { "found " + it.id }) { host ->
                        ListItem(
                            modifier = Modifier.clickable(onClick = onAdd),
                            supportingContent = { Text(stringResource(R.string.hosts_unpaired)) },
                        ) { Text(host.name) }
                    }
                }
            }
        }
    }

    removing?.let { host ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.hosts_remove_title)) },
            text = { Text(stringResource(R.string.hosts_remove_message, host.name)) },
            confirmButton = {
                TextButton(onClick = { onRemove(host); removing = null }) { Text(stringResource(R.string.hosts_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NoHosts(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.hosts_empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(R.string.hosts_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAdd) { Text(stringResource(R.string.hosts_scan)) }
    }
}

@Preview
@Composable
private fun HostsScreenPreview() {
    LoupixPadTheme {
        HostsScreen(
            hosts = listOf(PairedHost("1", "DESKTOP", listOf("192.168.1.5"), 47815, "", "", "")),
            discovered = listOf(DiscoveredHost("2", "LAPTOP", listOf("192.168.1.6"), 47815)),
            onConnect = {}, onRemove = {}, onAdd = {}, onShowLicenses = {},
        )
    }
}

@Preview
@Composable
private fun NoHostsPreview() {
    LoupixPadTheme {
        HostsScreen(
            hosts = emptyList(), discovered = emptyList(),
            onConnect = {}, onRemove = {}, onAdd = {}, onShowLicenses = {},
        )
    }
}
