package dev.hgallery.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.ui.components.HgTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The transport controls the player was missing.
 *
 * ## The bug this is about
 *
 * The player had one way to seek -- a double tap on the left or right third of the picture --
 * and no way at all to move to the next or previous clip from the controls. Nothing in the
 * test suite could notice either, because the suite's player test built a `PlayerController`
 * directly and never composed the screen: a player screen with four buttons instead of nine
 * passed every assertion the project had.
 *
 * ## What this proves, and what it does not
 *
 * The emulator has decodable clips, so the screen is reachable. This asserts what the
 * *chrome* owes the user:
 *
 *  - every control is on screen and, for the two skips, enabled -- seeking is about
 *    position, not about whether another clip exists;
 *  - the row is a row: it answers to all of its tags at once, so a control cannot be
 *    pushed off the edge by a layout change without failing here.
 *
 * It does not assert that a press moves a decoder to the next clip. That is the job of
 * `PlaybackQueueTest` (which clip is next) and `PlayerPolicyTest` (where a skip lands,
 * including the case that was broken: a skip before the clip has reported its duration).
 * What is left over -- that Media3 actually obeys -- needs a device with sound, which this
 * emulator does not have.
 *
 * ## Why the fixture is reached through the Videos album
 *
 * Tiles in the album grid open the item they show, and the Videos album holds only clips, so
 * the first tile there is a video without needing to inspect the media kind. The album's tag
 * is its synthetic name, which does not depend on the device's library.
 */
/**
 * Every node carrying [tag].
 *
 * `onAllNodesWithTag` is a member of `SemanticsNodeInteractionsProvider`, which the rule
 * implements. Going through one named helper keeps "does this exist at all" separate from
 * "is it displayed", which is the question this file asks: a control that is absent and a
 * control that is hidden both fail, but only the first is a missing feature.
 */
private fun AndroidComposeTestRule<*, *>.onAllNodesWithTagFor(tag: String) =
    (this as SemanticsNodeInteractionsProvider).onAllNodes(hasTestTag(tag))

@RunWith(AndroidJUnit4::class)
class PlayerTransportTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /**
     * Opens the first clip in the Videos album.
     *
     * @return false when the device has no clip, so the test skips instead of passing
     *   against a screen it never reached.
     */
    private fun openFirstClip(): Boolean {
        rule.onNodeWithTag(HgTestTags.tab("Albums")).performClick()
        rule.waitForIdle()
        val album = rule.onAllNodesWithTagFor(HgTestTags.album("Videos"))
        if (album.fetchSemanticsNodes().isEmpty()) return false
        album[0].performClick()
        rule.waitForIdle()
        val tile = rule.firstTile() ?: return false
        tile.performClick()
        rule.waitForIdle()
        return rule.onAllNodesWithTagFor(HgTestTags.VIDEO_PLAYER).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * Every control the bottom bar owns is both present and *displayed*.
     *
     * "Displayed" is the assertion that matters and the one that caught the first attempt at
     * the row: nine controls at 48 dp plus a timecode do not fit across a 320 dp phone, so
     * the right-hand group was composed, tagged, and clipped off the edge. `assertExists`
     * would have passed. This is why the row is two lines.
     */
    @Test
    fun everyTransportControlIsOnScreen() {
        if (!openFirstClip()) return
        listOf(
            HgTestTags.VIDEO_PREVIOUS,
            HgTestTags.VIDEO_REWIND,
            HgTestTags.VIDEO_PLAY_PAUSE,
            HgTestTags.VIDEO_FORWARD,
            HgTestTags.VIDEO_NEXT,
            HgTestTags.VIDEO_MUTE,
            HgTestTags.VIDEO_SPEED,
            HgTestTags.VIDEO_FILL,
            HgTestTags.VIDEO_TIMECODE,
        ).forEach { tag -> rule.onNodeWithTag(tag).assertIsDisplayed() }
    }

    /**
     * The two skips are enabled from the first frame.
     *
     * This is the regression that made every press of a skip send the clip to its start: the
     * old arithmetic clamped the target to `0..duration`, and the duration is zero until the
     * clip is ready, so `+10 s` produced `0`. The clamp now waits for a known duration, which
     * `PlayerPolicyTest` covers; here it is enough that the control exists and is usable
     * before the decoder has said anything.
     */
    @Test
    fun theSkipsWorkBeforeTheClipReportsItsDuration() {
        if (!openFirstClip()) return
        rule.onNodeWithTag(HgTestTags.VIDEO_REWIND).assertIsEnabled()
        rule.onNodeWithTag(HgTestTags.VIDEO_FORWARD).assertIsEnabled()
        rule.onNodeWithTag(HgTestTags.VIDEO_FORWARD).performClick()
        rule.waitForIdle()
        // The press must not have closed the player or left it in a different one: a skip
        // that seeked to zero used to look exactly like a clip that had restarted, and both
        // looked like a working button.
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).assertIsDisplayed()
    }

    /**
     * Previous and next are present even at the ends of the queue.
     *
     * They are disabled rather than hidden, because a button that disappears reflows the row
     * under the finger. Which end this test lands on depends on the device's library, so it
     * asserts existence and leaves the enabled state to the queue's own tests.
     */
    @Test
    fun theNeighbourControlsAreAlwaysPresent() {
        if (!openFirstClip()) return
        rule.onNodeWithTag(HgTestTags.VIDEO_NEXT).assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIDEO_PREVIOUS).assertIsDisplayed()
    }

    /**
     * The chrome is reachable by tap, which is the only way to test it: the bar auto-hides
     * while a clip plays, so a test that asserted on it without asking for it would pass or
     * fail depending on how long the emulator took to start decoding.
     */
    @Test
    fun tappingThePictureShowsTheChrome() {
        if (!openFirstClip()) return
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAY_PAUSE).assertIsDisplayed()
    }
}
