package dev.hgallery.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag

/**
 * Waiting for a screen, rather than for the frame that was in flight.
 *
 * ## The race this exists for
 *
 * `waitForIdle()` waits until Compose has no pending frame. It does **not** wait for the work
 * a screen starts when it appears: the MediaStore query that fills the grid, the grouping that
 * fills Discover, the day-bucketing that fills Highlights. On a warm emulator that work
 * finishes before the next line runs. On a cold one it does not, and the assertion after it
 * fails with
 *
 * ```
 * Assert failed: The component is not displayed!
 * ```
 *
 * or
 *
 * ```
 * Failed: assertExists.
 * Reason: Expected exactly '1' node but could not find any node that satisfies:
 *   (TestTag = 'photos-grid')
 * ```
 *
 * Seven tests failed that way in run 47477912381, on a run that changed nothing in the app:
 * the same code passed on the previous run. A test that depends on the machine being fast is
 * not a test of the app.
 *
 * ## Why a budget rather than a longer sleep
 *
 * `waitUntil` polls and gives up at the deadline. A screen that takes a little longer passes;
 * a screen that never appears fails with the tag that was missing. A `Thread.sleep` would make
 * both cases pass, which is the wrong fix and the reason this is a polling wait.
 *
 * @param tag the tag the screen is identified by. One of the screen's own stable tags, not a
 *   transient one, so this cannot pass on the wrong screen.
 * @param timeoutMillis how long a cold start is allowed to take. [DEFAULT_TIMEOUT_MS] is
 *   generous for CI and short enough that a hang is reported in a reasonable time.
 */
internal fun ComposeTestRule.waitForTag(
    tag: String,
    timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
) {
    waitUntil(timeoutMillis = timeoutMillis) {
        onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
}

/**
 * Ten seconds: several times the slowest observed time for a screen to fill on the CI
 * emulator, and still short enough that a real hang is reported rather than waited out.
 */
internal const val DEFAULT_TIMEOUT_MS = 10_000L
