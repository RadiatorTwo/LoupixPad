package com.loupixdeck.pad.protocol

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The content of the pairing QR code. */
data class PairingLink(
    val hostId: String,
    val hostName: String,
    val addresses: List<String>,
    val port: Int,
    val fingerprint: String,
    val code: String,
) {
    // The code must not end up in a log.
    override fun toString() = "PairingLink($hostName, $addresses, $port)"

    sealed interface ParseResult {
        data class Valid(val link: PairingLink) : ParseResult

        /** A LoupixDeck code of a protocol version this app does not know. */
        data object OtherVersion : ParseResult

        data object Invalid : ParseResult
    }

    companion object {
        fun parse(text: String): ParseResult {
            val uri = try {
                URI(text.trim())
            } catch (_: URISyntaxException) {
                return ParseResult.Invalid
            }
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.path != "/pair" || uri.rawFragment == null) {
                return ParseResult.Invalid
            }

            val values = uri.rawFragment.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val version = values["v"]?.toIntOrNull() ?: return ParseResult.Invalid
            if (version != PROTOCOL_MAJOR) return ParseResult.OtherVersion

            val link = PairingLink(
                hostId = values.decoded("h"),
                hostName = values.decoded("n"),
                addresses = values["a"].orEmpty().split(',').map(::decode).filter(::isAddress),
                port = uri.port,
                fingerprint = values.decoded("f"),
                code = values.decoded("c"),
            )
            val complete = link.hostId.isNotEmpty() && link.addresses.isNotEmpty() && link.port in 1..65535 &&
                link.fingerprint.length == 43 && link.code.isNotEmpty()
            return if (complete) ParseResult.Valid(link) else ParseResult.Invalid
        }

        private fun Map<String, String>.decoded(key: String) = decode(this[key].orEmpty())

        private fun decode(value: String): String = try {
            // A plus sign is a plus sign here, not a space as in forms.
            URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            ""
        }

        // The second check refuses what looks right but cannot be connected to, such as "a..b".
        private fun isAddress(value: String) = value.isNotEmpty() && value.all { it.isLetterOrDigit() || it in ".-" } &&
            "https://$value/".toHttpUrlOrNull() != null
    }
}
