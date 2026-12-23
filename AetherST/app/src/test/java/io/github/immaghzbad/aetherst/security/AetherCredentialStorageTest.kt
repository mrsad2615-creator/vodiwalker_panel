package io.github.immaghzbad.aetherst.security

import io.github.immaghzbad.aetherst.platform.SecureStringResult
import io.github.immaghzbad.aetherst.platform.Settings
import io.github.immaghzbad.aetherst.shared.data.AetherCredentialStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherCredentialStorageTest {
    @Test
    fun migratesBaseManualAndProtocolCredentialKeysWithoutTouchingOrdinarySettings() {
        val settings = MemorySettings(
            mapOf(
                "access_secret" to "base-secret",
                "manual_access_id" to "manual-id",
                "manual_access_token" to "manual-token",
                "protocol_ZERO_TRUST_upstream_proxy" to "socks5://user:pass@proxy.example:1080",
                "team_name" to "Do not migrate this setting",
            ),
        )

        val result = AetherCredentialStorage(settings).migrateLegacyCredentials()

        assertEquals(AetherCredentialStorage.MigrationSummary(migrated = 4, pending = 0), result)
        assertEquals("base-secret", settings.secure["access_secret"])
        assertEquals("manual-id", settings.secure["manual_access_id"])
        assertEquals("manual-token", settings.secure["manual_access_token"])
        assertEquals(
            "socks5://user:pass@proxy.example:1080",
            settings.secure["protocol_ZERO_TRUST_upstream_proxy"],
        )
        assertFalse(settings.ordinary.containsKey("access_secret"))
        assertFalse(settings.ordinary.containsKey("manual_access_id"))
        assertFalse(settings.ordinary.containsKey("manual_access_token"))
        assertFalse(settings.ordinary.containsKey("protocol_ZERO_TRUST_upstream_proxy"))
        assertEquals("Do not migrate this setting", settings.ordinary["team_name"])
    }

    @Test
    fun migrationRetainsLegacyValueUntilSecureWriteReadbackAndRemovalAllSucceed() {
        val settings = MemorySettings(mapOf("access_secret" to "recoverable-secret"))
        val storage = AetherCredentialStorage(settings)

        settings.rejectSecureWrites = true
        assertEquals(AetherCredentialStorage.MigrationSummary(0, 1), storage.migrateLegacyCredentials())
        assertEquals("recoverable-secret", settings.ordinary["access_secret"])
        assertTrue(settings.secure.isEmpty())

        settings.rejectSecureWrites = false
        settings.hideSecureReadback = true
        assertEquals(AetherCredentialStorage.MigrationSummary(0, 1), storage.migrateLegacyCredentials())
        assertEquals("recoverable-secret", settings.ordinary["access_secret"])
        assertEquals("recoverable-secret", settings.secure["access_secret"])

        settings.hideSecureReadback = false
        settings.rejectLegacyRemoval = true
        assertEquals(AetherCredentialStorage.MigrationSummary(0, 1), storage.migrateLegacyCredentials())
        assertEquals("recoverable-secret", settings.ordinary["access_secret"])

        settings.rejectLegacyRemoval = false
        assertEquals(AetherCredentialStorage.MigrationSummary(1, 0), storage.migrateLegacyCredentials())
        assertFalse(settings.ordinary.containsKey("access_secret"))
        assertEquals("recoverable-secret", storage.read("", "access_secret"))
    }

    @Test
    fun conflictingSecureAndLegacyValuesKeepLegacyAndReportPending() {
        val settings = MemorySettings(
            mapOf(
                "access_secret" to "recoverable-legacy-secret",
                "manual_access_token" to "matching-token",
            ),
        )
        settings.secure["access_secret"] = "different-secure-secret"
        settings.secure["manual_access_token"] = "matching-token"

        val result = AetherCredentialStorage(settings).migrateLegacyCredentials()

        assertEquals(AetherCredentialStorage.MigrationSummary(migrated = 1, pending = 1), result)
        assertEquals("recoverable-legacy-secret", settings.ordinary["access_secret"])
        assertEquals("different-secure-secret", settings.secure["access_secret"])
        assertFalse(settings.ordinary.containsKey("manual_access_token"))
        assertEquals("matching-token", settings.secure["manual_access_token"])
    }

    @Test
    fun batchCleanupOnlyCountsValuesActuallyRemovedAndRetriesTheRest() {
        val settings = MemorySettings(
            mapOf(
                "access_secret" to "base-secret",
                "manual_access_token" to "manual-token",
            ),
        )
        val storage = AetherCredentialStorage(settings)
        settings.rejectLegacyKeys = setOf("manual_access_token")

        assertEquals(AetherCredentialStorage.MigrationSummary(1, 1), storage.migrateLegacyCredentials())
        assertFalse(settings.ordinary.containsKey("access_secret"))
        assertEquals("manual-token", settings.ordinary["manual_access_token"])
        assertEquals("manual-token", settings.secure["manual_access_token"])

        settings.rejectLegacyKeys = emptySet()
        assertEquals(AetherCredentialStorage.MigrationSummary(1, 0), storage.migrateLegacyCredentials())
        assertFalse(settings.ordinary.containsKey("manual_access_token"))
    }

    @Test
    fun newAndClearedCredentialsNeverWritePlaintextSettings() {
        val settings = MemorySettings(mapOf("manual_access_secret" to "old-secret"))
        val storage = AetherCredentialStorage(settings)

        assertTrue(storage.write("manual_", "access_secret", "replacement-secret"))
        assertEquals("replacement-secret", settings.secure["manual_access_secret"])
        assertFalse(settings.ordinary.containsKey("manual_access_secret"))
        assertEquals("replacement-secret", storage.read("manual_", "access_secret"))

        assertTrue(storage.write("manual_", "access_secret", ""))
        assertFalse(settings.secure.containsKey("manual_access_secret"))
        assertFalse(settings.ordinary.containsKey("manual_access_secret"))
    }

    private class MemorySettings(initial: Map<String, String>) : Settings {
        val ordinary = initial.toMutableMap()
        val secure = mutableMapOf<String, String>()
        var rejectSecureWrites = false
        var hideSecureReadback = false
        var rejectLegacyRemoval = false
        var rejectLegacyKeys = emptySet<String>()

        override fun getString(key: String, defaultValue: String): String = ordinary[key] ?: defaultValue
        override fun putString(key: String, value: String) { ordinary[key] = value }
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            ordinary[key]?.toBooleanStrictOrNull() ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) { ordinary[key] = value.toString() }
        override fun getInt(key: String, defaultValue: Int): Int = ordinary[key]?.toIntOrNull() ?: defaultValue
        override fun putInt(key: String, value: Int) { ordinary[key] = value.toString() }
        override fun getStringSet(key: String, defaultValue: Set<String>): Set<String> = defaultValue
        override fun putStringSet(key: String, value: Set<String>) { ordinary[key] = value.joinToString(",") }
        override fun getStringKeys(): Set<String> = ordinary.keys.toSet()
        override fun remove(key: String): Boolean {
            if (rejectLegacyRemoval || key in rejectLegacyKeys) return false
            ordinary.remove(key)
            return true
        }
        override fun removeAll(keys: Set<String>): Boolean {
            var allRemoved = true
            keys.forEach { if (!remove(it)) allRemoved = false }
            return allRemoved
        }
        override fun getSecureString(key: String): SecureStringResult {
            if (hideSecureReadback && secure.containsKey(key)) return SecureStringResult.Unavailable
            return secure[key]?.let { SecureStringResult.Value(it) } ?: SecureStringResult.Missing
        }
        override fun putSecureString(key: String, value: String): Boolean {
            if (rejectSecureWrites) return false
            if (value.isEmpty()) secure.remove(key) else secure[key] = value
            return true
        }
        override fun removeSecureString(key: String): Boolean {
            secure.remove(key)
            return true
        }
    }
}
