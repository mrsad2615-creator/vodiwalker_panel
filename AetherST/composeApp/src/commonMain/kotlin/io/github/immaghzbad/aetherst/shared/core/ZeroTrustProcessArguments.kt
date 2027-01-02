package io.github.immaghzbad.aetherst.shared.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol

/**
 * Returns only non-secret command-line options for Zero Trust.
 *
 * Access IDs, access secrets, bearer tokens, and email addresses deliberately never belong in argv:
 * process command lines are visible to OS diagnostics and process inspection. The bundled Core
 * v2.0 currently has no private credential-pipe contract, so secret delivery through its environment
 * remains an explicitly tracked security limitation until
 * the Core is upgraded; callers must not add the credentials back to this argument list.
 */
object ZeroTrustProcessArguments {
    fun publicArguments(config: AetherConfig): List<String> {
        if (config.protocol != AetherProtocol.ZERO_TRUST) return emptyList()

        return buildList {
            config.teamName.takeIf { it.isNotEmpty() }?.let { team ->
                add("--team")
                add(team)
            }
            if (config.useGateway) add("--gateway")
        }
    }
}
