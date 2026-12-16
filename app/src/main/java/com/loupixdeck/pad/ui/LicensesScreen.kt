package com.loupixdeck.pad.ui

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.BuildConfig
import com.loupixdeck.pad.R
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

/** A license and the parts of the app it covers. Names are not translated. */
private enum class License(val title: String, @param:RawRes val text: Int, val parts: List<String>) {
    LOUPIXPAD("MIT License", R.raw.license_loupixpad, listOf("LoupixPad ${BuildConfig.VERSION_NAME}")),
    APACHE(
        "Apache License 2.0",
        R.raw.license_apache,
        listOf(
            "AndroidX, Jetpack Compose, CameraX",
            "Dagger",
            "Guava",
            "Jakarta Dependency Injection, javax.inject",
            "Kotlin, kotlinx.coroutines, kotlinx.serialization, AtomicFU",
            "OkHttp, Okio",
            "ZXing",
        ),
    ),
    // Part of CameraX.
    LIBYUV("BSD 3-Clause License", R.raw.license_libyuv, listOf("libyuv")),
    // Part of OkHttp.
    PUBLIC_SUFFIX_LIST("Mozilla Public License 2.0", R.raw.license_public_suffix_list, listOf("Public Suffix List")),
}

/** What the app is made of, followed by the texts of the licenses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val texts = remember(resources) {
        License.entries.associateWith { license ->
            licenseParagraphs(resources.openRawResource(license.text).bufferedReader().use { it.readText() })
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licenses_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = innerPadding) {
            License.entries.forEach { license ->
                items(license.parts) { part ->
                    ListItem(supportingContent = { Text(license.title) }) { Text(part) }
                }
            }
            texts.forEach { (license, paragraphs) ->
                item {
                    Text(
                        text = if (license.parts.size == 1) "${license.title} (${license.parts.single()})" else license.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 32.dp, end = 16.dp, bottom = 4.dp),
                    )
                }
                items(paragraphs) { paragraph ->
                    Text(
                        text = paragraph,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** Splits a text at its empty lines and undoes the fixed line width, which is too wide for a phone. */
internal fun licenseParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n").split(Regex("""\n\s*\n"""))
        .map { paragraph -> paragraph.trim().split(Regex("""\s+""")).joinToString(" ") }
        .filter { it.isNotEmpty() }

@Preview
@Composable
private fun LicensesScreenPreview() {
    LoupixPadTheme { LicensesScreen(onBack = {}) }
}
