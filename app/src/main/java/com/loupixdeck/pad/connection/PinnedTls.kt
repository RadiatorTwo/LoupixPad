package com.loupixdeck.pad.connection

import android.annotation.SuppressLint
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient

/** The host showed another key than the one from the pairing link. */
class WrongFingerprintException : CertificateException("The host's certificate does not match the pairing")

/** SHA-256 over the SubjectPublicKeyInfo, base64url without padding. */
fun fingerprintOf(certificate: X509Certificate): String = Base64.getUrlEncoder().withoutPadding()
    .encodeToString(MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded))

/**
 * Accepts exactly one public key instead of the certificate authorities. That is stricter than the
 * usual check: name, issuer and validity say nothing here, because the host creates its certificate
 * itself and the user got the fingerprint from the host's screen.
 */
@SuppressLint("CustomX509TrustManager")
private class PinnedTrustManager(private val fingerprint: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        if (chain.isEmpty() || fingerprintOf(chain[0]) != fingerprint) throw WrongFingerprintException()
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
        throw CertificateException("Not a server")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

fun OkHttpClient.Builder.pinTo(fingerprint: String): OkHttpClient.Builder {
    val trustManager = PinnedTrustManager(fingerprint)
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }
    return sslSocketFactory(context.socketFactory, trustManager)
        // The key is checked above. The host's address changes and is not in the certificate.
        .hostnameVerifier { _, _ -> true }
}
