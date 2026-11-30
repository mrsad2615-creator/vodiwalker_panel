package com.hadaf.app.domain

import com.hadaf.app.data.BackupCrypto
import org.junit.Assert.*
import org.junit.Test

class BackupCryptoTest {
    @Test fun authenticatedRoundTripAndRandomness() {
        val pw = "a sufficiently long password".toCharArray()
        val plaintext = "محلی — local".toByteArray()
        val a = BackupCrypto.encrypt(plaintext, pw)
        val b = BackupCrypto.encrypt(plaintext, pw)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(plaintext, BackupCrypto.decrypt(a, pw))
        assertArrayEquals(plaintext, BackupCrypto.decrypt(b, pw))
    }
    @Test fun wrongPasswordAndTamperingFail() {
        val pw = "a sufficiently long password".toCharArray()
        val data = BackupCrypto.encrypt("private".toByteArray(), pw)
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(data, "another password".toCharArray()) }
        data[data.lastIndex] = (data.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(data, pw) }
    }
    @Test fun rejectWeakAndMalformed() {
        assertThrows(Exception::class.java) { BackupCrypto.encrypt(byteArrayOf(1), "short".toCharArray()) }
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(byteArrayOf(1), "a sufficiently long password".toCharArray()) }
    }
}
