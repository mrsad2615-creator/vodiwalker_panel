package com.hadaf.app.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Versioned authenticated format: magic/version, salt, nonce, ciphertext and 128-bit tag. */
object BackupCrypto {
    private val magic = byteArrayOf(0x48, 0x44, 0x46, 0x01)
    private const val iterations = 210_000
    private const val saltSize = 16
    private const val nonceSize = 12
    const val maxBytes = 5 * 1024 * 1024
    private fun key(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
    fun encrypt(plaintext: ByteArray, password: CharArray): ByteArray {
        require(password.size >= 12 && plaintext.size <= maxBytes - 64)
        val random = SecureRandom()
        val salt = ByteArray(saltSize).also { random.nextBytes(it) }
        val nonce = ByteArray(nonceSize).also { random.nextBytes(it) }
        val header = magic + salt + nonce
        val bytes = key(password, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(bytes, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            header + cipher.doFinal(plaintext)
        } finally { bytes.fill(0) }
    }
    fun decrypt(encoded: ByteArray, password: CharArray): ByteArray {
        val headerSize = magic.size + saltSize + nonceSize
        require(encoded.size in (headerSize + 16)..maxBytes && encoded.copyOfRange(0, magic.size).contentEquals(magic))
        val header = encoded.copyOfRange(0, headerSize)
        val salt = header.copyOfRange(magic.size, magic.size + saltSize)
        val nonce = header.copyOfRange(magic.size + saltSize, headerSize)
        val bytes = key(password, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(encoded, headerSize, encoded.size - headerSize)
        } finally { bytes.fill(0) }
    }
}
