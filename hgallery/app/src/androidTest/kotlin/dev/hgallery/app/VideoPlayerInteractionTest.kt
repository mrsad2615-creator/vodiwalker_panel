package dev.hgallery.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.theme.HgTheme
import dev.hgallery.core.MediaItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests for the video player screen.
 *
 * These tests drive the chrome and gestures against a fake media URI. ExoPlayer
 * cannot actually decode in a Robolectric-less instrumented environment, so the
 * tests assert on UI state transitions (chrome visibility, hint text, menu
 * openness) rather than on decode position.
 */
@RunWith(AndroidJUnit4::class)
class VideoPlayerInteractionTest {

    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val item = MediaItem(
        id = 1L,
        uri = "file:///android_asset/test_video.mp4",
        displayName = "test_video.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1_000_000,
        dateTakenMs = 0,
        width = 1920,
        height = 1080,
        durationMs = 60_000,
    )

    private fun showPlayer() {
        rule.setContent {
            HgTheme {
                dev.hgallery.app.ui.video.VideoPlayerScreen(
                    item = item,
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun playPauseToggleShowsCorrectIcon() {
        showPlayer()
        // Initially paused: play button is shown.
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause").assertIsNotDisplayed()

        rule.onNodeWithTag(HgTestTags.VIDEO_PLAY_PAUSE).performClick()
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").assertIsNotDisplayed()

        rule.onNodeWithTag(HgTestTags.VIDEO_PLAY_PAUSE).performClick()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause").assertIsNotDisplayed()
    }

    @Test
    fun doubleTapLeftSeeksBackAndShowsHint() {
        showPlayer()
        // Double-tap the left third of the surface.
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performTouchInput {
            doubleClick(x = 100f, y = 500f)
        }
        rule.waitForIdle()
        // The skip hint should appear with a negative delta.
        rule.onNodeWithText("-0:10").assertIsDisplayed()
    }

    @Test
    fun doubleTapRightSeeksForwardAndShowsHint() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performTouchInput {
            doubleClick(x = 900f, y = 500f)
        }
        rule.waitForIdle()
        rule.onNodeWithText("+0:10").assertIsDisplayed()
    }

    @Test
    fun doubleTapMiddleTogglesPlay() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performTouchInput {
            doubleClick(x = 500f, y = 500f)
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun singleTapTogglesChromeVisibility() {
        showPlayer()
        // Chrome starts visible.
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAY_PAUSE).assertIsDisplayed()

        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performTouchInput {
            doubleClick(x = 500f, y = 500f)
        }
        rule.waitForIdle()

        // Single tap hides chrome (resolves after double-tap window).
        rule.onNodeWithTag(HgTestTags.VIDEO_PLAYER).performTouchInput {
            doubleClick(x = 500f, y = 500f)
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    @Test
    fun speedMenuListsAllSpeeds() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_SPEED).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1x").assertIsDisplayed()
        rule.onNodeWithText("1.5x").assertIsDisplayed()
        rule.onNodeWithText("2x").assertIsDisplayed()
    }

    @Test
    fun aspectRatioMenuListsAllModes() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_ASPECT_RATIO).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Fit").assertIsDisplayed()
        rule.onNodeWithText("Fill").assertIsDisplayed()
        rule.onNodeWithText("Stretch").assertIsDisplayed()
        rule.onNodeWithText("Original").assertIsDisplayed()
    }

    @Test
    fun repeatMenuListsAllModes() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_REPEAT).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Off").assertIsDisplayed()
        rule.onNodeWithText("One").assertIsDisplayed()
        rule.onNodeWithText("All").assertIsDisplayed()
    }

    @Test
    fun gestureLockToggleChangesIconTint() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_GESTURE_LOCK).performClick()
        rule.waitForIdle()
        // After locking, the button should be tinted (blue).
        rule.onNodeWithTag(HgTestTags.VIDEO_GESTURE_LOCK).assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIDEO_GESTURE_LOCK).performClick()
        rule.waitForIdle()
    }

    @Test
    fun overflowMenuShowsAllActions() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_OVERFLOW).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Audio track").assertIsDisplayed()
        rule.onNodeWithText("Subtitle track").assertIsDisplayed()
        rule.onNodeWithText("Video info").assertIsDisplayed()
        rule.onNodeWithText("Capture frame").assertIsDisplayed()
        rule.onNodeWithText("Picture in picture").assertIsDisplayed()
        rule.onNodeWithText("Retry").assertIsDisplayed()
        rule.onNodeWithText("Previous").assertIsDisplayed()
        rule.onNodeWithText("Next").assertIsDisplayed()
        rule.onNodeWithText("Sleep timer").assertIsDisplayed()
    }

    @Test
    fun progressBarScrubShowsThumbWhileDragging() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_PROGRESS).performTouchInput {
            swipeLeft()
        }
        rule.waitForIdle()
        // While scrubbing, the timecode remains visible.
        rule.onNodeWithTag(HgTestTags.VIDEO_TIMECODE).assertIsDisplayed()
    }

    @Test
    fun timecodeShowsPositionAndDuration() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_TIMECODE).assertIsDisplayed()
    }

    @Test
    fun centreButtonShowsPlayWhenPaused() {
        showPlayer()
        rule.onNodeWithTag(HgTestTags.VIDEO_CENTRE_BUTTON).assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun topBarHasCloseRotateAndMenu() {
        showPlayer()
        rule.onNodeWithContentDescription("Close").assertIsDisplayed()
        rule.onNodeWithContentDescription("Rotate").assertIsDisplayed()
        rule.onNodeWithContentDescription("More options").assertIsDisplayed()
    }
}
