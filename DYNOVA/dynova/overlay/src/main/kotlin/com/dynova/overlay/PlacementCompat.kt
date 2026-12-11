package com.dynova.overlay

/**
 * Keeps the placement types reachable from the `overlay` package for call sites that do
 * `import com.dynova.overlay.*` — several of the existing tests do exactly that, and the
 * product code names them without an explicit import.
 *
 * The definitions moved to `com.dynova.domain.engine` so the maths could be tested without
 * an Android SDK. These are type aliases, not copies: there is still exactly one
 * `DisplayOverlayMetrics` in the program.
 */
typealias DisplayOverlayMetrics = com.dynova.domain.engine.DisplayOverlayMetrics
typealias OverlayWindowSpec = com.dynova.domain.engine.OverlayWindowSpec

/** See [com.dynova.domain.engine.contentBoundExpandedWindowHeight]. */
fun contentBoundExpandedWindowHeight(
    safeHeightPx: Int,
    contentHeightPx: Int,
    compactHeightPx: Int,
    paddingPx: Int
): Int = com.dynova.domain.engine.contentBoundExpandedWindowHeight(
    safeHeightPx, contentHeightPx, compactHeightPx, paddingPx
)
