package ir.hadaf.data.backup

import ir.hadaf.data.crypto.BackupCrypto
import ir.hadaf.data.crypto.DerivedKey
import ir.hadaf.data.crypto.EncryptedBlob
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * The public part of a backup file. Everything here is readable without the passphrase.
 *
 * The header contains counts and dates, not content: no session, no text, no result. A user who
 * shares a backup file reveals that HADAF was used and how often, and nothing else. That trade-off
 * is what makes a restore preview possible before the passphrase is typed.
 */
data class BackupHeader(
    val formatVersion: Int,
    val schemaVersion: Int,
    val appVersion: String,
    val createdAt: Long,
    val salt: ByteArray,
    val iterations: Int,
    val nonce: ByteArray,
    val sessionCount: Int,
    val trialCount: Int,
    val payloadChecksum: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupHeader) return false
        return formatVersion == other.formatVersion &&
            schemaVersion == other.schemaVersion &&
            appVersion == other.appVersion &&
            createdAt == other.createdAt &&
            salt.contentEquals(other.salt) &&
            iterations == other.iterations &&
            nonce.contentEquals(other.nonce) &&
            sessionCount == other.sessionCount &&
            trialCount == other.trialCount &&
            payloadChecksum == other.payloadChecksum
    }

    override fun hashCode(): Int {
        var result = formatVersion
        result = 31 * result + schemaVersion
        result = 31 * result + appVersion.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + iterations
        result = 31 * result + nonce.contentHashCode()
        result = 31 * result + sessionCount
        result = 31 * result + trialCount
        result = 31 * result + payloadChecksum.hashCode()
        return result
    }
}

/** A parsed file: the readable header plus the encrypted body. */
data class BackupFile(val header: BackupHeader, val ciphertext: ByteArray)

/** Result of reading a file. A damaged file is reported, never guessed at. */
sealed interface BackupParseResult {
    data class Success(val file: BackupFile) : BackupParseResult

    data class Failure(val reason: FailureReason, val detail: String) : BackupParseResult
}

enum class FailureReason {
    TOO_SHORT,
    BAD_MAGIC,
    UNSUPPORTED_FORMAT,
    SCHEMA_FROM_FUTURE,
    WEAK_KDF,
    TRUNCATED,
    CHECKSUM_MISMATCH,
}

/**
 * The on-disk container of a HADAF backup.
 *
 * Layout, all integers big-endian:
 *
 * ```
 *   0..3    magic "HDBK"
 *   4       format version
 *   5..8    schema version
 *   9..10   app version length (unsigned)
 *   11..    app version (UTF-8)
 *   8       payload checksum (SHA-256 of the plaintext payload)
 *   8       createdAt (epoch millis)
 *   4       session count
 *   4       trial count
 *   1       salt length, then the salt
 *   4       iteration count
 *   1       nonce length, then the nonce
 *   4       ciphertext length, then the ciphertext
 * ```
 *
 * Every length is bounded before allocation, so a corrupt or hostile file cannot make the parser
 * allocate an arbitrary buffer.
 */
object BackupFormat {

    val MAGIC = byteArrayOf('H'.code.toByte(), 'D'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    const val CURRENT_FORMAT: Int = 1
    const val MAX_APP_VERSION_BYTES: Int = 64
    const val MAX_CIPHERTEXT_BYTES: Int = 96 * 1024 * 1024

    fun write(
        header: BackupHeader,
        ciphertext: ByteArray,
    ): ByteArray {
        val appVersionBytes = header.appVersion.toByteArray(StandardCharsets.UTF_8)
        require(appVersionBytes.size <= MAX_APP_VERSION_BYTES) { "the app version string is too long" }
        // The checksum is always recomputed from the bytes being written. A caller cannot write a
        // file whose header disagrees with its payload, not even by accident.
        val checksum = MessageDigest.getInstance("SHA-256").digest(ciphertext)
        val capacity = 4 + 1 + 4 + 2 + appVersionBytes.size + 32 + 8 + 4 + 4 +
            1 + header.salt.size + 4 + 1 + header.nonce.size + 4 + ciphertext.size
        val buffer = ByteBuffer.allocate(capacity)
        buffer.put(MAGIC)
        buffer.put(header.formatVersion.toByte())
        buffer.putInt(header.schemaVersion)
        buffer.putShort(appVersionBytes.size.toShort())
        buffer.put(appVersionBytes)
        buffer.put(checksum)
        buffer.putLong(header.createdAt)
        buffer.putInt(header.sessionCount)
        buffer.putInt(header.trialCount)
        buffer.put(header.salt.size.toByte())
        buffer.put(header.salt)
        buffer.putInt(header.iterations)
        buffer.put(header.nonce.size.toByte())
        buffer.put(header.nonce)
        buffer.putInt(ciphertext.size)
        buffer.put(ciphertext)
        return buffer.array()
    }

    fun parse(
        bytes: ByteArray,
        currentSchemaVersion: Int,
    ): BackupParseResult {
        if (bytes.size < 40) {
            return BackupParseResult.Failure(FailureReason.TOO_SHORT, "file has ${bytes.size} bytes")
        }
        val buffer = ByteBuffer.wrap(bytes)
        val magic = ByteArray(4).also { buffer.get(it) }
        if (!magic.contentEquals(MAGIC)) {
            return BackupParseResult.Failure(FailureReason.BAD_MAGIC, "magic bytes do not match")
        }
        val formatVersion = buffer.get().toInt() and 0xFF
        if (formatVersion > CURRENT_FORMAT) {
            return BackupParseResult.Failure(
                FailureReason.UNSUPPORTED_FORMAT,
                "format $formatVersion is newer than $CURRENT_FORMAT",
            )
        }
        val schemaVersion = buffer.getInt()
        if (schemaVersion > currentSchemaVersion) {
            return BackupParseResult.Failure(
                FailureReason.SCHEMA_FROM_FUTURE,
                "backup schema $schemaVersion is newer than $currentSchemaVersion",
            )
        }

        val versionLength = buffer.getShort().toInt() and 0xFFFF
        if (versionLength > MAX_APP_VERSION_BYTES || buffer.remaining() < versionLength) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "bad app version length")
        }
        val appVersionBytes = ByteArray(versionLength).also { buffer.get(it) }
        val appVersion = String(appVersionBytes, StandardCharsets.UTF_8)

        if (buffer.remaining() < 32 + 8 + 4 + 4) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "header ends early")
        }
        val checksum = ByteArray(32).also { buffer.get(it) }
        val createdAt = buffer.getLong()
        val sessionCount = buffer.getInt()
        val trialCount = buffer.getInt()
        if (sessionCount < 0 || trialCount < 0) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "negative counts")
        }

        val saltLength = buffer.get().toInt() and 0xFF
        if (saltLength < 8 || buffer.remaining() < saltLength) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "bad salt length")
        }
        val salt = ByteArray(saltLength).also { buffer.get(it) }

        if (buffer.remaining() < 4) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "no iteration count")
        }
        val iterations = buffer.getInt()
        if (iterations < BackupCrypto.MIN_ACCEPTED_ITERATIONS) {
            return BackupParseResult.Failure(
                FailureReason.WEAK_KDF,
                "iteration count $iterations is below the accepted minimum",
            )
        }

        if (buffer.remaining() < 1) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "no nonce length")
        }
        val nonceLength = buffer.get().toInt() and 0xFF
        if (nonceLength < 12 || buffer.remaining() < nonceLength) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "bad nonce length")
        }
        val nonce = ByteArray(nonceLength).also { buffer.get(it) }

        if (buffer.remaining() < 4) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "no ciphertext length")
        }
        val bodyLength = buffer.getInt()
        if (bodyLength < 16 || bodyLength > MAX_CIPHERTEXT_BYTES || buffer.remaining() < bodyLength) {
            return BackupParseResult.Failure(FailureReason.TRUNCATED, "bad ciphertext length")
        }
        val ciphertext = ByteArray(bodyLength).also { buffer.get(it) }

        return BackupParseResult.Success(
            BackupFile(
                header = BackupHeader(
                    formatVersion = formatVersion,
                    schemaVersion = schemaVersion,
                    appVersion = appVersion,
                    createdAt = createdAt,
                    salt = salt,
                    iterations = iterations,
                    nonce = nonce,
                    sessionCount = sessionCount,
                    trialCount = trialCount,
                    payloadChecksum = bytesToHex(checksum),
                ),
                ciphertext = ciphertext,
            ),
        )
    }

    /**
     * Decrypts and verifies a file. The checksum is checked after decryption, so a file with a valid
     * authentication tag but a truncated payload is still rejected.
     */
    fun open(
        file: BackupFile,
        passphrase: CharArray,
    ): BackupPayloadResult {
        val derived = BackupCrypto.deriveKey(passphrase, file.header.salt, file.header.iterations)
        val plaintext = BackupCrypto.decrypt(
            EncryptedBlob(nonce = file.header.nonce, ciphertext = file.ciphertext),
            derived,
        ) ?: return BackupPayloadResult.Failure(FailureReason.TRUNCATED, "authentication failed")

        val checksum = bytesToHex(MessageDigest.getInstance("SHA-256").digest(plaintext))
        if (checksum != file.header.payloadChecksum) {
            return BackupPayloadResult.Failure(
                FailureReason.CHECKSUM_MISMATCH,
                "the checksum in the header does not match the decrypted payload",
            )
        }
        return BackupPayloadResult.Success(plaintext)
    }

    fun sha256(bytes: ByteArray): String =
        bytesToHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun bytesToHex(bytes: ByteArray): String {
        val builder = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            builder.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return builder.toString()
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length == 64) { "a SHA-256 checksum has 64 hexadecimal characters" }
        val out = ByteArray(32)
        for (index in 0 until 32) {
            val high = HEX.indexOf(hex[index * 2])
            val low = HEX.indexOf(hex[index * 2 + 1])
            require(high >= 0 && low >= 0) { "invalid hexadecimal character" }
            out[index] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private const val HEX = "0123456789abcdef"
}

/** The decrypted payload, or the reason it could not be read. */
sealed interface BackupPayloadResult {
    data class Success(val plaintext: ByteArray) : BackupPayloadResult

    data class Failure(val reason: FailureReason, val detail: String) : BackupPayloadResult
}

/** Builds the derived key that a restore needs, from a parsed header. */
fun DerivedKeyFactory(header: BackupHeader, passphrase: CharArray): DerivedKey =
    BackupCrypto.deriveKey(passphrase, header.salt, header.iterations)
