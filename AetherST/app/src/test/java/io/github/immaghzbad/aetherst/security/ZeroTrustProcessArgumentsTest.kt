package io.github.immaghzbad.aetherst.security

import io.github.immaghzbad.aetherst.shared.core.ZeroTrustLogRedactor
import io.github.immaghzbad.aetherst.shared.core.ZeroTrustProcessArguments
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeroTrustProcessArgumentsTest {
    @Test
    fun authenticationValuesNeverEnterTheCoreArgumentVector() {
        val args = ZeroTrustProcessArguments.publicArguments(
            AetherConfig(
                protocol = AetherProtocol.ZERO_TRUST,
                teamName = "acme",
                accessEmail = "operator@example.com",
                accessId = "service-client-id",
                accessSecret = "service-client-secret",
                accessToken = "bearer-session-token",
                useGateway = true,
            ),
        )

        assertEquals(listOf("--team", "acme", "--gateway"), args)
        assertTrue(args.none { value ->
            value.contains("operator@example.com") ||
                value.contains("service-client-id") ||
                value.contains("service-client-secret") ||
                value.contains("bearer-session-token") ||
                value == "--access-email" ||
                value == "--access-id" ||
                value == "--access-secret" ||
                value == "--access-token"
        })
    }

    @Test
    fun coreDiagnosticsRedactConfiguredCredentialsAndAnyEmailAddress() {
        val config = AetherConfig(
            protocol = AetherProtocol.ZERO_TRUST,
            accessEmail = "operator@example.com",
            accessId = "service-client-id",
            accessSecret = "service-client-secret",
            accessToken = "bearer-session-token",
        )
        val rawLine = "[zerotrust] waiting for code email=${config.accessEmail} id=${config.accessId} " +
            "secret=${config.accessSecret} token=${config.accessToken} fallback=other.user@domain.test"

        val safeLine = ZeroTrustLogRedactor.redact(rawLine, config)

        listOf(config.accessEmail, config.accessId, config.accessSecret, config.accessToken, "other.user@domain.test")
            .forEach { assertFalse("diagnostics must not retain $it", safeLine.contains(it, ignoreCase = true)) }
        assertTrue(safeLine.contains("[REDACTED]"))
        assertTrue(safeLine.contains("[REDACTED_EMAIL]"))
    }

    @Test
    fun otherProtocolsReceiveNoZeroTrustArguments() {
        val args = ZeroTrustProcessArguments.publicArguments(
            AetherConfig(
                protocol = AetherProtocol.WG,
                teamName = "acme",
                accessSecret = "must-not-be-forwarded",
                useGateway = true,
            ),
        )

        assertTrue(args.isEmpty())
    }
}
