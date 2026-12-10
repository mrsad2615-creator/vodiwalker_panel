package com.hadaf.core.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SecuritySuiteTest {

    @Test
    fun verifyAes256GcmEnvelopeRoundTripAndTamperRejection() {
        val samplePayload = """{"schemaVersion":2,"profile":"هدف","sessions":42,"trials":756}"""
        val passphrase = "Obsidian-Nexus-Vault-Key-2026!"

        val (archive, header) = HadafEncryptedBackupCodec.encryptBackupPayload(
            payloadUtf8 = samplePayload,
            passphrase = passphrase,
            databaseSchemaVersion = 2,
            createdAtEpochMillis = 1_796_163_000_000L
        )
        assertEquals(2, header.databaseSchemaVersion)
        assertEquals(64, header.plaintextSha256Hex.length)

        // 1. Valid decryption round-trip
        val validResult = HadafEncryptedBackupCodec.decryptAndVerifyBackup(archive, passphrase)
        val verified = assertIs<BackupDecryptionOutcome.VerifiedPlaintext>(validResult)
        assertEquals(samplePayload, verified.payloadUtf8)
        assertEquals(2, verified.header.databaseSchemaVersion)

        // 2. Wrong passphrase MUST fail GCM authentication tag
        val wrongKeyResult = HadafEncryptedBackupCodec.decryptAndVerifyBackup(archive, "WrongPassphrase")
        val wrongFailure = assertIs<BackupDecryptionOutcome.IntegrityFailure>(wrongKeyResult)
        assertEquals("GCM_AUTH_TAG_FAILED", wrongFailure.reasonCode)

        // 3. Single-bit flip in AAD header (byte 10 = schemaVersion) MUST fail GCM authentication!
        val tamperedHeaderArchive = archive.copyOf()
        tamperedHeaderArchive[10] = (tamperedHeaderArchive[10].toInt() xor 0x01).toByte()
        val headerTamperResult = HadafEncryptedBackupCodec.decryptAndVerifyBackup(tamperedHeaderArchive, passphrase)
        val headerFailure = assertIs<BackupDecryptionOutcome.IntegrityFailure>(headerTamperResult)
        assertEquals("GCM_AUTH_TAG_FAILED", headerFailure.reasonCode)

        // 4. Single-bit flip in ciphertext body MUST fail GCM authentication!
        val tamperedBodyArchive = archive.copyOf()
        tamperedBodyArchive[tamperedBodyArchive.lastIndex - 3] =
            (tamperedBodyArchive[tamperedBodyArchive.lastIndex - 3].toInt() xor 0x04).toByte()
        val bodyTamperResult = HadafEncryptedBackupCodec.decryptAndVerifyBackup(tamperedBodyArchive, passphrase)
        assertIs<BackupDecryptionOutcome.IntegrityFailure>(bodyTamperResult)

        // 5. Truncated archive MUST fail gracefully
        val truncatedResult = HadafEncryptedBackupCodec.decryptAndVerifyBackup(ByteArray(32), passphrase)
        val truncFailure = assertIs<BackupDecryptionOutcome.IntegrityFailure>(truncatedResult)
        assertEquals("TRUNCATED_ARCHIVE", truncFailure.reasonCode)
    }

    @Test
    fun verifyAirGapPermissionAuditorCatchesForbiddenInternet() {
        val cleanReport = AirGapSecurityAuditor.auditDeclaredPermissions(
            listOf("android.permission.VIBRATE")
        )
        assertTrue(cleanReport.isFullyCompliant)
        assertTrue(cleanReport.internetPermissionAbsent)
        assertTrue(cleanReport.aes256GcmVerified)

        val violatedReport = AirGapSecurityAuditor.auditDeclaredPermissions(
            listOf("android.permission.VIBRATE", "android.permission.INTERNET")
        )
        assertFalse(violatedReport.isFullyCompliant)
        assertFalse(violatedReport.internetPermissionAbsent)
        assertEquals(listOf("android.permission.INTERNET"), violatedReport.detectedForbiddenPermissions)
    }
}
