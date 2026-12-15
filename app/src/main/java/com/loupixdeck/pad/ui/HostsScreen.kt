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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.storage.PairedHost
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

/** The paired hosts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsScreen(
    hosts: List<PairedHost>,
    onConnect: (PairedHost) -> Unit,
    onRemove: (PairedHost) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var removing by remember { mutableStateOf<PairedHost?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (hosts.isNotEmpty()) TextButton(onClick = onAdd) { Text(stringResource(R.string.hosts_add)) }
                },
            )
        },
    ) { innerPadding ->
        if (hosts.isEmpty()) {
            NoHosts(onAdd, Modifier.padding(innerPadding))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
                items(hosts, key = { it.id }) { host ->
                    ListItem(
                        modifier = Modifier.clickable { onConnect(host) },
                        supportingContent = { Text(host.addresses.first()) },
                        trailingContent = {
                            TextButton(onClick = { removing = host }) { Text(stringResource(R.string.hosts_remove)) }
                        },
                    ) { Text(host.name) }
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
            onConnect = {}, onRemove = {}, onAdd = {},
        )
    }
}

@Preview
@Composable
private fun NoHostsPreview() {
    LoupixPadTheme { HostsScreen(hosts = emptyList(), onConnect = {}, onRemove = {}, onAdd = {}) }
}
