package io.github.immaghzbad.aetherst.security

import io.github.immaghzbad.aetherst.shared.data.preserveMissingCredentialsFrom
import io.github.immaghzbad.aetherst.shared.data.sanitizedForPortableBackup
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AetherConfigBackupTest {
    @Test
    fun portableBackupOmitsSecretsAndImportKeepsThisInstallCredentials() {
        val current = AetherConfig(
            accessId = "service-id",
            accessSecret = "service-secret",
            accessToken = "session-token",
            upstreamProxy = "socks5://user:password@proxy.example:1080",
            upstreamProxyEnabled = true,
        )

        val json = Json.encodeToString(current.sanitizedForPortableBackup())
        assertFalse(json.contains("service-id"))
        assertFalse(json.contains("service-secret"))
        assertFalse(json.contains("session-token"))
        assertFalse(json.contains("user:password"))
        assertFalse(json.contains("\"upstreamProxyEnabled\":true"))

        val imported = Json.decodeFromString<AetherConfig>(json)
        assertFalse(imported.upstreamProxyEnabled)
        val restored = imported.preserveMissingCredentialsFrom(current)
        assertEquals("service-id", restored.accessId)
        assertEquals("service-secret", restored.accessSecret)
        assertEquals("session-token", restored.accessToken)
        assertEquals("socks5://user:password@proxy.example:1080", restored.upstreamProxy)
    }

    @Test
    fun credentialsExplicitlyPresentInAnOlderBackupCanStillBeRestored() {
        val imported = AetherConfig(accessSecret = "backup-secret")
        val restored = imported.preserveMissingCredentialsFrom(AetherConfig(accessSecret = "local-secret"))
        assertEquals("backup-secret", restored.accessSecret)
    }
}
