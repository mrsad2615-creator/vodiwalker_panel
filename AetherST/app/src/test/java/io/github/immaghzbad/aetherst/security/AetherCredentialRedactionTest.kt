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
}
