package ir.hadaf.data

import com.google.common.truth.Truth.assertThat
import ir.hadaf.data.backup.BackupFormat
import ir.hadaf.data.backup.BackupHeader
import ir.hadaf.data.backup.BackupParseResult
import ir.hadaf.data.backup.FailureReason
import ir.hadaf.data.crypto.BackupCrypto
import org.junit.Test

/**
 * Tests for the backup container and its cryptography.
 *
 * These run on the host JVM because every class involved is plain JVM code. That is deliberate: the
 * encryption path is the one place where a mistake loses a user's history, so it must be testable
 * without a device.
 */
class BackupCryptoTest {

    private val passphrase = "a-long-enough-passphrase".toCharArray()

    @Test
    fun `encrypt then decrypt returns the plaintext`() {
        val plaintext = "HADAF backup payload".toByteArray()
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(passphrase, salt, 100_000)
        val blob = BackupCrypto.encrypt(plaintext, key)
        val decrypted = BackupCrypto.decrypt(blob, key)
        assertThat(decrypted).isNotNull()
        assertThat(decrypted!!.toString(Charsets.UTF_8)).isEqualTo("HADAF backup payload")
    }

    @Test
    fun `a wrong passphrase fails authentication`() {
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(passphrase, salt, 100_000)
        val blob = BackupCrypto.encrypt("secret".toByteArray(), key)
        val wrong = BackupCrypto.deriveKey("another-wrong-passphrase".toCharArray(), salt, 100_000)
        assertThat(BackupCrypto.decrypt(blob, wrong)).isNull()
    }

    @Test
    fun `a modified ciphertext fails authentication`() {
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(passphrase, salt, 100_000)
        val blob = BackupCrypto.encrypt("secret".toByteArray(), key)
        val tampered = blob.ciphertext.copyOf()
        tampered[0] = (tampered[0].toInt() xor 0x01).toByte()
        assertThat(
            BackupCrypto.decrypt(ir.hadaf.data.crypto.EncryptedBlob(blob.nonce, tampered), key),
        ).isNull()
    }

    @Test
    fun `two encryptions of the same payload use different nonces`() {
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(passphrase, salt, 100_000)
        val first = BackupCrypto.encrypt("x".toByteArray(), key)
        val second = BackupCrypto.encrypt("x".toByteArray(), key)
        assertThat(first.nonce).isNotEqualTo(second.nonce)
        assertThat(first.ciphertext).isNotEqualTo(second.ciphertext)
    }

    @Test
    fun `the derived key is 256 bits`() {
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(passphrase, salt, 100_000)
        assertThat(key.key.size).isEqualTo(32)
    }

    @Test
    fun `a short passphrase is reported before any work is done`() {
        assertThat(BackupCrypto.passphraseProblem("short", "en")).isNotNull()
        assertThat(BackupCrypto.passphraseProblem("a-long-enough-passphrase", "en")).isNull()
    }

    @Test
    fun `a weak iteration count is rejected`() {
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        var failed = false
        try {
            BackupCrypto.deriveKey(passphrase, salt, 1_000)
        } catch (error: IllegalArgumentException) {
            failed = true
        }
        assertThat(failed).isTrue()
    }

    private fun header(ciphertext: ByteArray) = BackupHeader(
        formatVersion = BackupFormat.CURRENT_FORMAT,
        schemaVersion = 1,
        appVersion = "1.0.0",
        createdAt = 1_700_000_000_000L,
        salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES),
        iterations = BackupCrypto.DEFAULT_ITERATIONS,
        nonce = BackupCrypto.randomBytes(BackupCrypto.NONCE_BYTES),
        sessionCount = 3,
        trialCount = 120,
        payloadChecksum = "0".repeat(63) + "1",
    )

    @Test
    fun `a written header parses back to the same values`() {
        val original = header(ByteArray(32) { it.toByte() })
        val bytes = BackupFormat.write(original, ByteArray(32) { it.toByte() })
        val parsed = BackupFormat.parse(bytes, currentSchemaVersion = 1)
        assertThat(parsed).isInstanceOf(BackupParseResult.Success::class.java)
        val success = parsed as BackupParseResult.Success
        assertThat(success.file.header.sessionCount).isEqualTo(3)
        assertThat(success.file.header.trialCount).isEqualTo(120)
        assertThat(success.file.header.appVersion).isEqualTo("1.0.0")
        assertThat(success.file.header.iterations).isEqualTo(BackupCrypto.DEFAULT_ITERATIONS)
        assertThat(success.file.ciphertext.size).isEqualTo(32)
    }

    @Test
    fun `a file with a bad magic is rejected`() {
        val bytes = BackupFormat.write(header(ByteArray(32)), ByteArray(32))
        bytes[0] = 'X'.code.toByte()
        val parsed = BackupFormat.parse(bytes, 1) as BackupParseResult.Failure
        assertThat(parsed.reason).isEqualTo(FailureReason.BAD_MAGIC)
    }

    @Test
    fun `a truncated file is rejected and not guessed at`() {
        val bytes = BackupFormat.write(header(ByteArray(32)), ByteArray(32))
        val truncated = bytes.copyOf(40)
        val parsed = BackupFormat.parse(truncated, 1)
        assertThat(parsed).isInstanceOf(BackupParseResult.Failure::class.java)
    }

    @Test
    fun `a backup from a newer schema is rejected before decryption`() {
        val bytes = BackupFormat.write(header(ByteArray(32)), ByteArray(32))
        val parsed = BackupFormat.parse(bytes, currentSchemaVersion = 0) as BackupParseResult.Failure
        assertThat(parsed.reason).isEqualTo(FailureReason.SCHEMA_FROM_FUTURE)
    }

    @Test
    fun `a weak iteration count in a file is rejected`() {
        val weak = header(ByteArray(32)).copy(iterations = 1_000)
        val bytes = BackupFormat.write(weak, ByteArray(32))
        val parsed = BackupFormat.parse(bytes, 1) as BackupParseResult.Failure
        assertThat(parsed.reason).isEqualTo(FailureReason.WEAK_KDF)
    }
}
