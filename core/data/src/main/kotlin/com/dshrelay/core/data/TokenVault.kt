package com.dshrelay.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Secure-at-rest storage for the device token. Never stores plaintext tokens in preferences. */
internal interface TokenVault {
    suspend fun store(token: String)
    suspend fun read(): String?
    suspend fun clear()
}

/** In-memory vault used by JVM tests and as an abstraction seam. */
internal class InMemoryTokenVault(initial: String? = null) : TokenVault {
    private var token: String? = initial
    override suspend fun store(token: String) {
        this.token = token
    }

    override suspend fun read(): String? = token
    override suspend fun clear() {
        token = null
    }
}

/**
 * Android Keystore backed token vault.
 *
 * The token is encrypted with AES-256-GCM using a non-exportable key in AndroidKeyStore (alias
 * [KEY_ALIAS]). Only the Base64 IV and ciphertext are written to app-private SharedPreferences.
 * The plaintext token never touches disk, logs or URLs.
 */
internal class KeystoreTokenVault(
    context: Context,
    private val prefsName: String = "dsh_relay_secure",
) : TokenVault {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override suspend fun store(token: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ok = prefs.edit()
            .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .commit()
        if (!ok) {
            clearBlocking()
            throw IllegalStateException("Unable to persist encrypted token")
        }
    }

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        val ivB64 = prefs.getString(KEY_IV, null) ?: return@withContext null
        val ctB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return@withContext null
        try {
            val key = existingKey() ?: run {
                clearBlocking()
                return@withContext null
            }
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val ct = Base64.decode(ctB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            // Key invalidated / data corrupted: forget the unreadable ciphertext and report absent.
            clearBlocking()
            null
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        clearBlocking()
    }

    private fun clearBlocking() {
        prefs.edit().remove(KEY_IV).remove(KEY_CIPHERTEXT).commit()
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        } catch (_: Exception) {
            // Keystore unavailable: the ciphertext is already gone, which is what matters.
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? {
        val ks = keyStore()
        return (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun getOrCreateKey(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val KEY_ALIAS = "dsh_relay_token_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_IV = "token_iv_v1"
        private const val KEY_CIPHERTEXT = "token_ct_v1"
    }
}
