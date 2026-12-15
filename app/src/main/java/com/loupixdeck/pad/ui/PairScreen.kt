package com.loupixdeck.pad.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.loupixdeck.pad.R
import com.loupixdeck.pad.pairing.QrScanner
import com.loupixdeck.pad.protocol.PairingLink

/** Reads the pairing code of a host with the camera or from a pasted link. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairScreen(onLink: (PairingLink) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var message by remember { mutableStateOf<Int?>(null) }
    // The camera reports a code again and again, but it can be used only once.
    var lastText by remember { mutableStateOf<String?>(null) }

    fun read(text: String) {
        when (val result = PairingLink.parse(text)) {
            is PairingLink.ParseResult.Valid -> onLink(result.link)
            PairingLink.ParseResult.OtherVersion -> message = R.string.pair_other_version
            PairingLink.ParseResult.Invalid -> message = R.string.pair_invalid
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pair_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        val camera = @Composable { cameraModifier: Modifier ->
            CameraArea(
                onCode = { text ->
                    if (text != lastText) {
                        lastText = text
                        read(text)
                    }
                },
                modifier = cameraModifier,
            )
        }
        val input = @Composable { LinkInput(message = message, onLink = ::read) }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            if (maxWidth > maxHeight && maxWidth > 560.dp) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    camera(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { input() }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    camera(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1f))
                    input()
                }
            }
        }
    }
}

@Composable
private fun CameraArea(onCode: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.isGranted(Manifest.permission.CAMERA)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        refused = !it
    }

    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }
    // The user may come back from the system settings.
    LifecycleResumeEffect(Unit) {
        granted = context.isGranted(Manifest.permission.CAMERA)
        onPauseOrDispose { }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        when {
            granted && !unavailable ->
                QrScanner(onCode = onCode, onUnavailable = { unavailable = true }, modifier = Modifier.fillMaxSize())
            unavailable -> CameraText(R.string.pair_camera_unavailable)
            refused -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CameraText(R.string.pair_camera_refused)
                TextButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.open_settings)) }
            }
        }
    }
}

@Composable
private fun CameraText(text: Int) = Text(
    text = stringResource(text),
    modifier = Modifier.padding(24.dp),
    style = MaterialTheme.typography.bodyMedium,
    textAlign = TextAlign.Center,
)

@Composable
private fun LinkInput(message: Int?, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    // Not saved with the instance state: the link holds a secret.
    var text by remember { mutableStateOf("") }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pair_instructions), style = MaterialTheme.typography.bodyMedium)
        if (message != null) {
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.pair_link)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            // The keyboard can cover the button.
            keyboardActions = KeyboardActions(onGo = { onLink(text) }),
            singleLine = true,
        )
        Button(onClick = { onLink(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.pair_connect)) }
    }
}
