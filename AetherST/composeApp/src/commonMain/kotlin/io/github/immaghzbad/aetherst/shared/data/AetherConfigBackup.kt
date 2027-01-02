package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.AetherConfig

/** Portable backup files can be shared; secret-bearing values stay only in platform-protected credential storage. */
fun AetherConfig.sanitizedForPortableBackup(): AetherConfig = copy(
    accessId = "",
    accessSecret = "",
    accessToken = "",
    upstreamProxy = "",
    upstreamProxyEnabled = false,
    excludedPackages = emptySet(),
    blockedPackages = emptySet(),
    tunneledPackages = emptySet(),
    routingRules = emptyList(),
)

/** New backups omit secrets, so importing one should preserve the credentials already held by this installation. */
fun AetherConfig.preserveMissingCredentialsFrom(existing: AetherConfig): AetherConfig = copy(
    accessId = accessId.ifBlank { existing.accessId },
    accessSecret = accessSecret.ifBlank { existing.accessSecret },
    accessToken = accessToken.ifBlank { existing.accessToken },
    upstreamProxy = upstreamProxy.ifBlank { existing.upstreamProxy },
)
