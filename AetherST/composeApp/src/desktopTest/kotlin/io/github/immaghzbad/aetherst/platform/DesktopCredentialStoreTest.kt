package io.github.immaghzbad.aetherst.platform

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopCredentialStoreTest {
    @Test
    fun windowsDpapiVaultPersistsCiphertextAndSupportsReadbackAndRemoval() {
        if (!System.getProperty("os.name", "").lowercase().contains("win")) return

        val directory = Files.createTempDirectory("aetherst-dpapi-test-").toFile()
        try {
            val vaultFile = directory.resolve("credentials.dpapi")
            val vault = DesktopCredentialStore(vaultFile)
            val credentials = mapOf(
                "access_secret" to "service-secret-for-test",
                "access_token" to "session-token-for-test",
                "protocol_ZERO_TRUST_upstream_proxy" to "socks5://test-user:test-password@proxy.example:1080",
            )

            assertTrue(vault.putAll(credentials))
            assertTrue(vaultFile.isFile)
            val storedText = vaultFile.readText()
            credentials.values.forEach { assertFalse(storedText.contains(it)) }
            credentials.forEach { (key, value) ->
                assertEquals(SecureStringResult.Value(value), vault.get(key))
            }

            val reopened = DesktopCredentialStore(vaultFile)
            credentials.forEach { (key, value) ->
                assertEquals(SecureStringResult.Value(value), reopened.get(key))
            }
            assertTrue(reopened.remove("access_secret"))
            assertEquals(SecureStringResult.Missing, reopened.get("access_secret"))
            assertEquals(
                SecureStringResult.Value("session-token-for-test"),
                DesktopCredentialStore(vaultFile).get("access_token"),
            )
        } finally {
            directory.deleteRecursively()
        }
    }
}
