package com.aislebyte.mira.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Versioned AES-GCM fields; database record identity is authenticated as AAD. No plaintext fallback. */
class KeystoreCipher(private val alias: String = "mira_fields_v1") {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
            generateKey()
        }
    }
    internal fun deleteKey() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); if (containsAlias(alias)) deleteEntry(alias) }
    }

    fun encrypt(text: String, recordId: String): String =
        Base64.encodeToString(encrypt(text.toByteArray(Charsets.UTF_8), recordId), Base64.NO_WRAP)

    fun decrypt(encoded: String, recordId: String): String =
        decrypt(Base64.decode(encoded, Base64.NO_WRAP), recordId).toString(Charsets.UTF_8)

    fun encrypt(bytes: ByteArray, recordId: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(recordId.toByteArray(Charsets.UTF_8))
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(bytes)
    }

    fun decrypt(bytes: ByteArray, recordId: String): ByteArray {
        require(bytes.size >= OVERHEAD && bytes[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 1, IV_BYTES))
        cipher.updateAAD(recordId.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(bytes, 1 + IV_BYTES, bytes.size - 1 - IV_BYTES)
    }

    companion object {
        private const val VERSION: Byte = 1
        private const val IV_BYTES = 12
        internal const val OVERHEAD = 1 + IV_BYTES + 16
    }
}
