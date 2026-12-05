package dev.hgallery.app

import androidx.compose.ui.semantics.SemanticsProperties.Selected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.core.RepeatMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The repeat mode, driven on a device.
 *
 * ## The gap this closes
 *
 * `RepeatPolicyTest` proves the rule. It cannot prove that the control reaches the rule,
 * that the stored value is written, or that the two places the mode appears agree. Those
 * are the failures that survive a green unit suite: a button wired to nothing, a
 * preference key typo, a screen reading a field nobody writes.
 *
 * ## Why Settings and not the player
 *
 * The player needs a video in MediaStore, and the CI emulator has none. Settings is
 * reachable from the shell with no media at all, so this test can assert the whole
 * write-and-read path without a decoder. The player's control is a second view of the
 * same stored value -- it is drawn from `settings.repeatMode` -- so proving the store is
 * proven there too, and the screenshot `evidence/15-video-player-ended.png` shows the
 * control drawn in the off state.
 *
 * What is still not covered: an actual clip reaching its end and the queue advancing.
 * That needs a real file and a real decoder, and no test here claims it.
 */
@RunWith(AndroidJUnit4::class)
class RepeatModeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /** Opens Settings through the overflow menu, which is the path a user takes. */
    private fun openSettings() {
        rule.onNodeWithTag(HgTestTags.OVERFLOW_BUTTON).performClick()
        rule.onNodeWithTag(HgTestTags.MENU_SETTINGS).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(HgTestTags.SETTINGS_LIST).assertIsDisplayed()
    }

    /**
     * Scrolls [tag] into view by scrolling the list that contains it.
     *
     * `performScrollTo()` on an item that has never been composed cannot work: settings is a
     * `LazyColumn`, and a row below the fold is not in the tree until the list composes it.
     * Asking the item to scroll itself into existence fails with
     *
     * ```
     * Action performScrollTo() failed.
     * Reason: Expected exactly '1' node but could not find any node that satisfies:
     *   (TestTag = 'settings-repeat-ALL')
     * ```
     *
     * which reads as a missing row and is actually a row that has not been drawn yet. The
     * list has to be scrolled first, and only then can the item be found.
     */
    private fun scrollTo(tag: String) {
        rule.onNodeWithTag(HgTestTags.SETTINGS_LIST).performScrollToNode(hasTestTag(tag))
        rule.waitForIdle()
    }

    /** Selects a mode by tapping its row, scrolling it into view first. */
    private fun selectMode(mode: RepeatMode) {
        val tag = HgTestTags.repeatOption(mode.name)
        scrollTo(tag)
        rule.onNodeWithTag(tag, useUnmergedTree = true).performClick()
        rule.waitForIdle()
    }

    /**
     * Asserts which row is selected.
     *
     * `assertIsSelected` reads the `Selected` semantics that `selectable(...)` in
     * `ChoiceRow` sets, which is the same property a screen reader uses. Reading it by
     * hand is what this first tried, and `SemanticsConfiguration.getOrNull` does not
     * exist on this version -- so the assertion is left to the test library rather than
     * reimplemented against an API that is not there.
     */
    private fun assertSelection(mode: RepeatMode, selected: Boolean) {
        // Scroll first, every time. `selectMode` moves the list to the row it taps, so the
        // row asserted next is frequently outside the composed window -- and a row that has
        // not been composed has no semantics to read, which `assertIsSelected` reports as an
        // empty dump rather than as "not on screen". Asserting without scrolling made these
        // assertions depend on which row happened to be tapped last.
        val tag = HgTestTags.repeatOption(mode.name)
        scrollTo(tag)

        // Then wait for the state, rather than sampling it.
        //
        // The write goes to DataStore in an IO coroutine and comes back through a Flow.
        // `waitForIdle()` waits for Compose's own work, which finishes before the Flow emits,
        // so an assertion right after the tap reads the *previous* value. That is why
        // `selectingOffReturnsToTheDefault` failed on the second of two taps while the first
        // was fine: the first had a whole `selectMode` cycle to be observed in.
        //
        // A screen reader has the same delay and does not need this, because the user hears
        // the row they just pressed. A test that samples has to wait.
        rule.waitUntil(timeoutMillis = DEFAULT_TIMEOUT_MS) {
            rule.onAllNodesWithTag(tag, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .any { node -> (node.config[Selected] == true) == selected }
        }
        repeatModeRows(mode).let { node ->
            if (selected) node.assertIsSelected() else node.assertIsNotSelected()
        }
    }

    private fun repeatModeRows(mode: RepeatMode) =
        rule.onNodeWithTag(HgTestTags.repeatOption(mode.name), useUnmergedTree = true)

    @Test
    fun everyModeIsOfferedAsARow() {
        openSettings()
        // Three rows, not a switch: "repeat this clip" has nowhere to live in a boolean,
        // and a missing row would mean the mode is unreachable without the player.
        RepeatMode.entries.forEach { mode ->
            val tag = HgTestTags.repeatOption(mode.name)
            scrollTo(tag)
            rule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun pickingAModeSelectsItAndOnlyIt() {
        openSettings()

        selectMode(RepeatMode.ONE)
        assertSelection(RepeatMode.ONE, selected = true)
        // Mutually exclusive. Two selected rows would mean the mode is stored twice and
        // the player could read either one.
        assertSelection(RepeatMode.ALL, selected = false)
        assertSelection(RepeatMode.OFF, selected = false)

        selectMode(RepeatMode.ALL)
        assertSelection(RepeatMode.ALL, selected = true)
        assertSelection(RepeatMode.ONE, selected = false)
    }

    @Test
    fun theChoiceSurvivesLeavingAndReopeningTheScreen() {
        openSettings()
        selectMode(RepeatMode.ONE)

        // Leave the screen entirely, then come back. A mode held only in composition
        // state would reset here; one written to DataStore does not.
        rule.onNodeWithTag(HgTestTags.SETTINGS_BACK).performClick()
        rule.waitForIdle()
        openSettings()

        // Reopening recreates the list and scrolls it back to the top, so the repeat rows
        // are not composed until something asks for them. `assertSelection` scrolls, which
        // is what makes this test about persistence rather than about scroll position.
        assertSelection(RepeatMode.ONE, selected = true)
    }

    @Test
    fun selectingOffReturnsToTheDefault() {
        openSettings()
        selectMode(RepeatMode.ALL)
        selectMode(RepeatMode.OFF)

        assertSelection(RepeatMode.OFF, selected = true)
        assertSelection(RepeatMode.ALL, selected = false)
    }
}
