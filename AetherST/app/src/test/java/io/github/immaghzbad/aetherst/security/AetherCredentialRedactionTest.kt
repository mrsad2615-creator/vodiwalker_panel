package io.github.immaghzbad.aetherst.security

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherCredentialRedactionTest {
    @Test
    fun credentialLabelsAreRedactedBeforeLogsAreStored() {
        val sanitizer = LogRepository::class.java.getDeclaredMethod("sanitize", String::class.java).apply {
            isAccessible = true
        }
        val line = sanitizer.invoke(
            LogRepository,
            "access_id=service-id access_secret=service-secret access_token=session-token " +
                "upstream_proxy=socks5://user:password@proxy.example:1080 " +
                "AETHER_UPSTREAM=http://user:password@proxy.example:8080",
        ) as String

        listOf("service-id", "service-secret", "session-token", "user:password").forEach { secret ->
            assertFalse("log line leaked $secret", line.contains(secret))
        }
        assertTrue(line.contains("[REDACTED]"))
    }

    @Test
    fun actualZeroTrustEnvironmentLabelsAndUnlabelledProxyUrlCredentialsAreRedacted() {
        val sanitizer = LogRepository::class.java.getDeclaredMethod("sanitize", String::class.java).apply {
            isAccessible = true
        }
        val line = sanitizer.invoke(
            LogRepository,
            "AETHER_ACCESS_CLIENT_ID=service-client-id " +
                "AETHER_ACCESS_CLIENT_SECRET=service-client-secret " +
                "AETHER_ACCESS_EMAIL=operator@example.com " +
                "Connecting via socks5://proxy-user:encoded%40secret@proxy.example:1080",
        ) as String

        listOf(
            "service-client-id",
            "service-client-secret",
            "operator@example.com",
            "proxy-user",
            "encoded%40secret",
        ).forEach { secret -> assertFalse("log line leaked $secret", line.contains(secret, ignoreCase = true)) }
        assertTrue(line.contains("socks5://[REDACTED_URL]"))
    }

    @Test
    fun authorizationSchemesAndGenericCredentialLabelsAreRedactedCompletely() {
        val sanitizer = LogRepository::class.java.getDeclaredMethod("sanitize", String::class.java).apply {
            isAccessible = true
        }
        val secrets = listOf("bearer.jwt.token", "basic-encoded-secret", "quoted-bearer-token", "api-key-secret", "plain-password")
        val line = sanitizer.invoke(
            LogRepository,
            "Authorization: Bearer ${secrets[0]} Proxy-Authorization=Basic ${secrets[1]} " +
                "Authorization: \"Bearer ${secrets[2]}\" api_key=${secrets[3]} password=${secrets[4]}",
        ) as String

        secrets.forEach { secret -> assertFalse("log line leaked $secret", line.contains(secret, ignoreCase = true)) }
        assertTrue(line.contains("Authorization: [REDACTED]"))
        assertTrue(line.contains("Proxy-Authorization: [REDACTED]"))
    }

    @Test
    fun endpointHostnamesAddressesAndUrlsAreRedactedBeforeLogStorage() {
        val sanitizer = LogRepository::class.java.getDeclaredMethod("sanitize", String::class.java).apply {
            isAccessible = true
        }
        val raw = "peer=private.example.net:443 dns_upstream=192.0.2.77:53 " +
            "route host api.private.example.org ip=2001:db8::1 standalone=198.51.100.30 " +
            "url=https://user:password@private.example.com/connect"

        val line = sanitizer.invoke(LogRepository, raw) as String

        listOf(
            "private.example.net",
            "192.0.2.77",
            "api.private.example.org",
            "2001:db8::1",
            "private.example.com",
            "user:password",
        ).forEach { secret -> assertFalse("log line leaked $secret", line.contains(secret, ignoreCase = true)) }
        assertTrue(line.contains("[REDACTED_ENDPOINT]"))
        assertTrue(line.contains("[REDACTED_IP]"))
        assertTrue(line.contains("https://[REDACTED_URL]"))
    }

    @Test
    fun legacyProxyUserInfoWithoutASchemeIsRedacted() {
        val sanitizer = LogRepository::class.java.getDeclaredMethod("sanitize", String::class.java).apply {
            isAccessible = true
        }
        val line = sanitizer.invoke(
            LogRepository,
            "proxy credentials user:uri-password@example.test and endpoint user:legacy-password@127.0.0.1:1080",
        ) as String

        listOf("user:uri-password", "user:legacy-password").forEach { secret ->
            assertFalse("log line leaked $secret", line.contains(secret))
        }
    }
}
