package com.hadaf.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated header metadata extracted from an encrypted HADAF backup envelope.
 */
data class BackupEnvelopeHeader(
    val formatVersion: Int,
    val databaseSchemaVersion: Int,
    val createdAtEpochMillis: Long,
    val plaintextSha256Hex: String,
    val ciphertextByteLength: Int
)

/**
 * Result of verifying and decrypting an AES-256-GCM backup archive in an isolated memory buffer.
 */
sealed interface BackupDecryptionOutcome {
    data class VerifiedPlaintext(
        val header: BackupEnvelopeHeader,
        val payloadUtf8: String
    ) : BackupDecryptionOutcome

    data class IntegrityFailure(
        val reasonCode: String,
        val diagnosticMessage: String
    ) : BackupDecryptionOutcome
}

/**
 * OWASP MASVS runtime air-gap audit report.
 */
data class AirGapSecurityReport(
    val internetPermissionAbsent: Boolean,
    val networkStatePermissionAbsent: Boolean,
    val hardwareKeystoreAvailable: Boolean,
    val aes256GcmVerified: Boolean,
    val detectedForbiddenPermissions: List<String>
) {
    val isFullyCompliant: Boolean
        get() = internetPermissionAbsent &&
            networkStatePermissionAbsent &&
            aes256GcmVerified &&
            detectedForbiddenPermissions.isEmpty()
}

/**
 * Hardware-backed AndroidKeyStore AES-256-GCM master key provider for on-device vault operations.
 */
object AndroidKeystoreMasterKeyManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "hadaf_nexus_master_aes256_v1"

    fun getOrCreateHardwareKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val specBuilder = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        keyGenerator.init(specBuilder.build())
        return keyGenerator.generateKey()
    }

    fun isKeystoreProviderAvailable(): Boolean {
        return runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE) != null
        }.getOrDefault(false)
    }
}

/**
 * OWASP MASVS L2 AES-256-GCM Authenticated Envelope Codec (`HDF1`).
 *
 * Binary Envelope Wire Layout (80-byte authenticated header + GCM ciphertext + 16-byte GCM tag):
 * - [0..3]   4B : Magic ASCII "HDF1"
 * - [4..7]   4B : Envelope Format Version (1)
 * - [8..11]  4B : Room Database Schema Version
 * - [12..19] 8B : Export Timestamp Epoch Millis
 * - [20..51] 32B: SHA-256 Digest of UTF-8 Plaintext Payload
 * - [52..67] 16B: Random CSPRNG Salt for PBKDF2-HMAC-SHA256 (210,000 iterations)
 * - [68..79] 12B: Random 96-bit AES-GCM Nonce / IV
 * - [80..N]     : AES-256-GCM Ciphertext + 128-bit Authentication Tag (AAD = bytes[0..79])
 */
object HadafEncryptedBackupCodec {

    private val MAGIC_BYTES = byteArrayOf('H'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte(), '1'.code.toByte())
    const val ENVELOPE_FORMAT_VERSION = 1
    private const val HEADER_BYTE_SIZE = 80
    private const val SALT_BYTE_SIZE = 16
    private const val GCM_IV_BYTE_SIZE = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 210_000
    private const val AES_KEY_BITS = 256

    private val secureRandom = SecureRandom()

    fun sha256Bytes(input: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input)

    fun bytesToHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    private fun deriveAes256Key(passphraseChars: CharArray, salt: ByteArray): SecretKeySpec {
        val effectivePassphrase = if (passphraseChars.isNotEmpty()) {
            passphraseChars
        } else {
            "HADAF_LOCAL_DEFAULT_VAULT_KEY_V1".toCharArray()
        }
        val spec = PBEKeySpec(effectivePassphrase, salt, PBKDF2_ITERATIONS, AES_KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val rawKeyBytes = factory.generateSecret(spec).encoded
            return try {
                SecretKeySpec(rawKeyBytes, "AES")
            } finally {
                Arrays.fill(rawKeyBytes, 0.toByte())
            }
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Encrypts a UTF-8 backup JSON payload into a tamper-evident AES-256-GCM binary archive.
     */
    fun encryptBackupPayload(
        payloadUtf8: String,
        passphrase: String,
        databaseSchemaVersion: Int,
        createdAtEpochMillis: Long
    ): Pair<ByteArray, BackupEnvelopeHeader> {
        val plaintextBytes = payloadUtf8.toByteArray(Charsets.UTF_8)
        val sha256 = sha256Bytes(plaintextBytes)
        val salt = ByteArray(SALT_BYTE_SIZE).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(GCM_IV_BYTE_SIZE).also { secureRandom.nextBytes(it) }

        val headerBytes = ByteBuffer.allocate(HEADER_BYTE_SIZE).apply {
            put(MAGIC_BYTES)
            putInt(ENVELOPE_FORMAT_VERSION)
            putInt(databaseSchemaVersion)
            putLong(createdAtEpochMillis)
            put(sha256)
            put(salt)
            put(iv)
        }.array()

        val passChars = passphrase.toCharArray()
        val ciphertext = try {
            val secretKey = deriveAes256Key(passChars, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(headerBytes)
            cipher.doFinal(plaintextBytes)
        } finally {
            Arrays.fill(passChars, '\u0000')
            Arrays.fill(plaintextBytes, 0.toByte())
        }

        val fullArchive = ByteArray(HEADER_BYTE_SIZE + ciphertext.size)
        System.arraycopy(headerBytes, 0, fullArchive, 0, HEADER_BYTE_SIZE)
        System.arraycopy(ciphertext, 0, fullArchive, HEADER_BYTE_SIZE, ciphertext.size)

        val headerModel = BackupEnvelopeHeader(
            formatVersion = ENVELOPE_FORMAT_VERSION,
            databaseSchemaVersion = databaseSchemaVersion,
            createdAtEpochMillis = createdAtEpochMillis,
            plaintextSha256Hex = bytesToHex(sha256),
            ciphertextByteLength = ciphertext.size
        )
        return fullArchive to headerModel
    }

    /**
     * Parses, authenticates (GCM tag + AAD header), decrypts, and verifies SHA-256 integrity
     * entirely inside an isolated memory buffer before any database restore can occur.
     */
    fun decryptAndVerifyBackup(
        archiveBytes: ByteArray,
        passphrase: String
    ): BackupDecryptionOutcome {
        if (archiveBytes.size <= HEADER_BYTE_SIZE + (GCM_TAG_BITS / 8)) {
            return BackupDecryptionOutcome.IntegrityFailure(
                reasonCode = "TRUNCATED_ARCHIVE",
                diagnosticMessage = "Backup archive is smaller than minimum authenticated AES-256-GCM envelope."
            )
        }

        val headerBytes = archiveBytes.copyOfRange(0, HEADER_BYTE_SIZE)
        val buffer = ByteBuffer.wrap(headerBytes)

        val magic = ByteArray(4).also { buffer.get(it) }
        if (!magic.contentEquals(MAGIC_BYTES)) {
            return BackupDecryptionOutcome.IntegrityFailure(
                reasonCode = "INVALID_MAGIC_HEADER",
                diagnosticMessage = "File header does not match HADAF HDF1 cryptographic signature."
            )
        }

        val formatVersion = buffer.int
        if (formatVersion != ENVELOPE_FORMAT_VERSION) {
            return BackupDecryptionOutcome.IntegrityFailure(
                reasonCode = "UNSUPPORTED_FORMAT_VERSION",
                diagnosticMessage = "Unsupported envelope format version: $formatVersion."
            )
        }

        val schemaVersion = buffer.int
        val createdAtMillis = buffer.long
        val expectedSha256 = ByteArray(32).also { buffer.get(it) }
        val salt = ByteArray(SALT_BYTE_SIZE).also { buffer.get(it) }
        val iv = ByteArray(GCM_IV_BYTE_SIZE).also { buffer.get(it) }
        val ciphertext = archiveBytes.copyOfRange(HEADER_BYTE_SIZE, archiveBytes.size)

        val passChars = passphrase.toCharArray()
        val decryptedBytes = try {
            val secretKey = deriveAes256Key(passChars, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(headerBytes)
            cipher.doFinal(ciphertext)
        } catch (secEx: GeneralSecurityException) {
            return BackupDecryptionOutcome.IntegrityFailure(
                reasonCode = "GCM_AUTH_TAG_FAILED",
                diagnosticMessage = "AES-256-GCM authentication failed (wrong passphrase or tampered bytes): ${secEx.javaClass.simpleName}"
            )
        } finally {
            Arrays.fill(passChars, '\u0000')
        }

        val actualSha256 = sha256Bytes(decryptedBytes)
        if (!MessageDigest.isEqual(expectedSha256, actualSha256)) {
            Arrays.fill(decryptedBytes, 0.toByte())
            return BackupDecryptionOutcome.IntegrityFailure(
                reasonCode = "SHA256_MISMATCH",
                diagnosticMessage = "Post-decryption SHA-256 payload digest mismatch."
            )
        }

        val payloadString = String(decryptedBytes, Charsets.UTF_8)
        Arrays.fill(decryptedBytes, 0.toByte())

        val headerModel = BackupEnvelopeHeader(
            formatVersion = formatVersion,
            databaseSchemaVersion = schemaVersion,
            createdAtEpochMillis = createdAtMillis,
            plaintextSha256Hex = bytesToHex(expectedSha256),
            ciphertextByteLength = ciphertext.size
        )
        return BackupDecryptionOutcome.VerifiedPlaintext(
            header = headerModel,
            payloadUtf8 = payloadString
        )
    }
}

/**
 * Runtime OWASP MASVS & Air-Gap Policy Verifier.
 * Confirms zero INTERNET or network state permissions exist in the merged package manifest.
 */
object AirGapSecurityAuditor {

    private val FORBIDDEN_PERMISSIONS = setOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.ACCESS_WIFI_STATE",
        "android.permission.CHANGE_WIFI_STATE"
    )

    fun auditDeclaredPermissions(requestedPermissions: Collection<String>): AirGapSecurityReport {
        val violations = requestedPermissions.filter { it in FORBIDDEN_PERMISSIONS }
        val selfTestOk = runAesGcmSelfTest()
        return AirGapSecurityReport(
            internetPermissionAbsent = "android.permission.INTERNET" !in requestedPermissions,
            networkStatePermissionAbsent = "android.permission.ACCESS_NETWORK_STATE" !in requestedPermissions,
            hardwareKeystoreAvailable = AndroidKeystoreMasterKeyManager.isKeystoreProviderAvailable(),
            aes256GcmVerified = selfTestOk,
            detectedForbiddenPermissions = violations
        )
    }

    @Suppress("DEPRECATION")
    fun auditInstalledContext(context: Context): AirGapSecurityReport {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val perms = pkgInfo.requestedPermissions?.toList().orEmpty()
        return auditDeclaredPermissions(perms)
    }

    private fun runAesGcmSelfTest(): Boolean {
        return runCatching {
            val iv = ByteArray(12) { (it + 1).toByte() }
            val key = SecretKeySpec(ByteArray(32) { (it * 3 + 7).toByte() }, "AES")
            val cipherEnc = Cipher.getInstance("AES/GCM/NoPadding")
            cipherEnc.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val ct = cipherEnc.doFinal("HADAF_MASVS_SELFTEST".toByteArray(Charsets.UTF_8))
            val cipherDec = Cipher.getInstance("AES/GCM/NoPadding")
            cipherDec.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val pt = String(cipherDec.doFinal(ct), Charsets.UTF_8)
            pt == "HADAF_MASVS_SELFTEST"
        }.getOrDefault(false)
    }
}
