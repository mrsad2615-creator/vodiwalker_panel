package io.github.immaghzbad.aetherst.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidSettings(context: Context) : Settings {
    private val prefs = context.getSharedPreferences("aether_settings", Context.MODE_PRIVATE)
    private val securePrefs = context.getSharedPreferences("aether_secure_credentials", Context.MODE_PRIVATE)

    override fun getString(key: String, defaultValue: String): String =
        prefs.getString(key, defaultValue) ?: defaultValue

    override fun putString(key: String, value: String) {
        prefs.edit { putString(key, value) }
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit { putBoolean(key, value) }
    }

    override fun getInt(key: String, defaultValue: Int): Int = prefs.getInt(key, defaultValue)
    override fun putInt(key: String, value: Int) {
        prefs.edit { putInt(key, value) }
    }

    override fun getStringSet(key: String, defaultValue: Set<String>): Set<String> =
        prefs.getStringSet(key, defaultValue) ?: defaultValue

    override fun putStringSet(key: String, value: Set<String>) {
        prefs.edit {
            putStringSet(
                key,
                value
            )
        }
    }

    override fun getStringKeys(): Set<String> = prefs.all.keys

    override fun remove(key: String): Boolean = prefs.edit().remove(key).commit()

    override fun removeAll(keys: Set<String>): Boolean {
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
        return editor.commit()
    }

    @Synchronized
    override fun getSecureString(key: String): SecureStringResult {
        val encoded = securePrefs.getString(key, null) ?: return SecureStringResult.Missing
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            if (payload.size <= GCM_IV_BYTES) return SecureStringResult.Unavailable
            val iv = payload.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = payload.copyOfRange(GCM_IV_BYTES, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(key.toByteArray(StandardCharsets.UTF_8))
            SecureStringResult.Value(String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8))
        } catch (_: Exception) {
            SecureStringResult.Unavailable
        }
    }

    @Synchronized
    override fun putSecureString(key: String, value: String): Boolean {
        if (value.isEmpty()) return removeSecureString(key)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(key.toByteArray(StandardCharsets.UTF_8))
            val ciphertext = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
            val iv = cipher.iv
            if (iv.size != GCM_IV_BYTES) return false
            val payload = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, payload, 0, iv.size)
            System.arraycopy(ciphertext, 0, payload, iv.size, ciphertext.size)
            securePrefs.edit().putString(key, Base64.encodeToString(payload, Base64.NO_WRAP)).commit()
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    override fun putSecureStrings(values: Map<String, String>): Boolean {
        return try {
            val keyMaterial = if (values.values.any { it.isNotEmpty() }) getOrCreateKey() else null
            val editor = securePrefs.edit()
            for ((key, value) in values) {
                if (value.isEmpty()) {
                    editor.remove(key)
                } else {
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.ENCRYPT_MODE, keyMaterial ?: return false)
                    cipher.updateAAD(key.toByteArray(StandardCharsets.UTF_8))
                    val ciphertext = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
                    val iv = cipher.iv
                    if (iv.size != GCM_IV_BYTES) return false
                    val payload = ByteArray(iv.size + ciphertext.size)
                    System.arraycopy(iv, 0, payload, 0, iv.size)
                    System.arraycopy(ciphertext, 0, payload, iv.size, ciphertext.size)
                    editor.putString(key, Base64.encodeToString(payload, Base64.NO_WRAP))
                }
            }
            editor.commit()
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    override fun removeSecureString(key: String): Boolean = securePrefs.edit().remove(key).commit()

    private fun getOrCreateKey(): SecretKey = synchronized(KEYSTORE_LOCK) {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) {
            existing
        } else {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generator.generateKey()
        }
    }

    /** A commit() waits for the apply() writes still in flight, so the crash log survives the process. */
    override fun flush() {
        runCatching { prefs.edit().commit() }
    }

    private companion object {
        val KEYSTORE_LOCK = Any()
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "io.github.immaghzbad.aetherst.config-secrets.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}

actual fun getSettings(context: PlatformContext): Settings = AndroidSettings(context.context)
