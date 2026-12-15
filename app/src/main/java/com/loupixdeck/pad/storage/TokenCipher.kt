package com.loupixdeck.pad.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts tokens with a key that never leaves the Android Keystore. */
class TokenCipher {
    @Throws(GeneralSecurityException::class)
    fun encrypt(token: String): String = try {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.iv + cipher.doFinal(token.toByteArray())
        Base64.getEncoder().encodeToString(encrypted)
    } catch (e: ProviderException) {
        // How the Keystore reports its own failures, as a runtime exception.
        throw GeneralSecurityException(e)
    }

    /** Null when the key is gone or the text was changed; the host has to be paired again then. */
    fun decrypt(encrypted: String): String? = try {
        val bytes = Base64.getDecoder().decode(encrypted)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH))
    } catch (e: GeneralSecurityException) {
        Log.w(TAG, "A token cannot be decrypted", e)
        null
    } catch (e: ProviderException) {
        Log.w(TAG, "The Keystore failed", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "A token is damaged", e)
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val TAG = "TokenCipher"
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "host-tokens"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
