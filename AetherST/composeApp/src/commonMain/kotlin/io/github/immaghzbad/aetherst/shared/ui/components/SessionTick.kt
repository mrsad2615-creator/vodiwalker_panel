package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.immaghzbad.aetherst.shared.model.SessionTraffic

/** A frozen session clock + traffic pair, for previews and screenshot tests. */
data class SessionSnapshot(val elapsedSeconds: Long, val traffic: SessionTraffic)

/**
 * When non-null the status card shows these values instead of the live session flows.
 * Production never provides it (the leaves read [io.github.immaghzbad.aetherst.shared.core.ConnectionController]);
 * the screenshot harness does, so frames are deterministic without a running VPN service.
 */
val LocalSessionSnapshot = staticCompositionLocalOf<SessionSnapshot?> { null }
