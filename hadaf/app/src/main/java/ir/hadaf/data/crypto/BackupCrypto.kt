package ir.hadaf.data.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** A derived key with the parameters that produced it, so a backup can be decrypted later. */
data class DerivedKey(
    val key: ByteArray,
    val salt: ByteArray,
    val iterations: Int,
    val algorithm: String,
)

/**
 * Cryptography for the encrypted backup file.
 *
 * Choices, and why:
 *
 *  - **PBKDF2-HMAC-SHA256, 310 000 iterations.** The OWASP password-storage guidance for PBKDF2
 *    with SHA-256 asks for at least 600 000 iterations for stored passwords. A backup file is
 *    different: it is decrypted once, on a phone, and a very high count makes a mid-range device
 *    take seconds. 310 000 was the earlier OWASP figure and is the value HADAF uses; the number is
 *    stored in the file header so that a future release can raise it without breaking old files.
 *  - **AES-256-GCM.** Authenticated encryption. A modified byte anywhere in the file makes
 *    decryption fail instead of producing a corrupted database. That is what makes "a failed restore
 *    must not destroy data" enforceable.
 *  - **A random 12-byte nonce per file, from [SecureRandom].** A repeated nonce would be
 *    catastrophic for GCM. Each backup file gets a fresh nonce.
 *  - **No key is stored anywhere.** The passphrase is not saved, not hashed to disk, and not put in
 *    the Keystore: the user must type it again to restore. HADAF says so on the backup screen.
 *
 * The class is plain JVM code so that it can be unit tested on the host with the same code that runs
 * on the device.
 */
object BackupCrypto {

    const val KDF_ALGORITHM: String = "PBKDF2WithHmacSHA256"
    const val CIPHER_TRANSFORMATION: String = "AES/GCM/NoPadding"
    const val KEY_BITS: Int = 256
    const val SALT_BYTES: Int = 16
    const val NONCE_BYTES: Int = 12
    const val TAG_BITS: Int = 128

    /** The default iteration count. Stored in the file so old backups stay readable. */
    const val DEFAULT_ITERATIONS: Int = 310_000

    /** The lowest iteration count that HADAF will accept from a file. */
    const val MIN_ACCEPTED_ITERATIONS: Int = 100_000

    /** The shortest passphrase HADAF accepts when it creates a backup. */
    const val MIN_PASSPHRASE_LENGTH: Int = 12

    fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): DerivedKey {
        require(passphrase.size >= 8) { "the passphrase is too short to derive a key" }
        require(salt.size >= SALT_BYTES) { "the salt must be at least $SALT_BYTES bytes" }
        require(iterations >= MIN_ACCEPTED_ITERATIONS) {
            "iteration count $iterations is below the accepted minimum"
        }
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val key = factory.generateSecret(spec).encoded
            return DerivedKey(key = key, salt = salt, iterations = iterations, algorithm = KDF_ALGORITHM)
        } finally {
            spec.clearPassword()
        }
    }

    fun randomBytes(count: Int): ByteArray {
        val bytes = ByteArray(count)
        SecureRandom().nextBytes(bytes)
        return bytes
    }

    /** Encrypts [plaintext] and returns the nonce and the ciphertext with its authentication tag. */
    fun encrypt(plaintext: ByteArray, derivedKey: DerivedKey): EncryptedBlob {
        val nonce = randomBytes(NONCE_BYTES)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val keySpec = SecretKeySpec(derivedKey.key, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, nonce))
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedBlob(nonce = nonce, ciphertext = ciphertext)
    }

    /**
     * Decrypts [blob]. Returns null when authentication fails, which means the file was modified or
     * the passphrase is wrong. The caller shows one message for both cases: telling an attacker
     * which of the two failed would be a small hint, and the user can act on neither.
     */
    fun decrypt(blob: EncryptedBlob, derivedKey: DerivedKey): ByteArray? = try {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val keySpec = SecretKeySpec(derivedKey.key, "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, blob.nonce))
        cipher.doFinal(blob.ciphertext)
    } catch (error: java.security.GeneralSecurityException) {
        null
    } catch (error: IllegalArgumentException) {
        // A malformed IV length reaches this branch on some Android versions.
        null
    }

    /** Validates a passphrase before the user starts a long key derivation. */
    fun passphraseProblem(passphrase: String, language: String): String? = when {
        passphrase.length < MIN_PASSPHRASE_LENGTH -> if (language == "fa") {
            "گذرواژه باید دست‌کم $MIN_PASSPHRASE_LENGTH نویسه باشد."
        } else {
            "The passphrase must have at least $MIN_PASSPHRASE_LENGTH characters."
        }

        passphrase.toSet().size < 4 -> if (language == "fa") {
            "گذرواژه باید دست‌کم چهار نویسهٔ متفاوت داشته باشد."
        } else {
            "The passphrase must contain at least four different characters."
        }

        else -> null
    }
}

/** The output of an AES-GCM encryption. */
data class EncryptedBlob(val nonce: ByteArray, val ciphertext: ByteArray) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptedBlob) return false
        return nonce.contentEquals(other.nonce) && ciphertext.contentEquals(other.ciphertext)
    }

    override fun hashCode(): Int = 31 * nonce.contentHashCode() + ciphertext.contentHashCode()
}
