package dev.hgallery.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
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
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.theme.HgTheme
import dev.hgallery.app.ui.viewer.ViewerScreen
import dev.hgallery.app.ui.viewer.ViewerZoomKey
import dev.hgallery.app.ui.viewer.ViewerPageKey
import dev.hgallery.app.ui.viewer.ViewerChromeKey
import dev.hgallery.core.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViewerInteractionTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val items = listOf("first.jpg", "second.jpg").mapIndexed { index, name ->
        MediaItem(
            id = index.toLong(), uri = "content://invalid/$index", displayName = name,
            mimeType = "image/jpeg", sizeBytes = 0, dateTakenMs = 0, width = 1, height = 1,
        )
    }

    private fun showViewer() {
        rule.setContent {
            HgTheme { ViewerScreen(AppContainer(rule.activity), items.first().id, items, onClose = {}) }
        }
    }

    private fun zoomOf(id: Long): Float =
        rule.onNodeWithTag(HgTestTags.viewerImage(id)).fetchSemanticsNode().config[ViewerZoomKey]

    private fun currentPage(): Int =
        rule.onNodeWithTag(HgTestTags.VIEWER).fetchSemanticsNode().config[ViewerPageKey]

    @Test
    fun horizontalSwipesChangeImagesAndVerticalSwipeDoesNot() {
        showViewer()
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeUp() }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeLeft() }
        rule.onNodeWithText("second.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.viewerImage(1)).performTouchInput { swipeRight() }
        assertEquals("Swiping right should return to the previous photo", 0, currentPage())
        assertTrue(
            "Swiping must not hide viewer controls",
            rule.onNodeWithTag(HgTestTags.VIEWER).fetchSemanticsNode().config[ViewerChromeKey],
        )
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIEWER_NEXT).performClick()
        rule.onNodeWithText("second.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIEWER_PREVIOUS).performClick()
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithContentDescription("Details").performClick()
        rule.onNodeWithText("image/jpeg").assertIsDisplayed()
    }

    @Test
    fun zoomedPanDoesNotPageAndDoubleTapRestoresSwipe() {
        showViewer()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { doubleClick(center) }
        assertTrue(zoomOf(0) > 1f)
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeLeft() }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeRight() }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { doubleClick(center) }
        assertEquals(1f, zoomOf(0), 0.01f)
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeLeft() }
        rule.onNodeWithText("second.jpg").assertIsDisplayed()
    }

    @Test
    fun singleTapStillTogglesTheControls() {
        showViewer()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { click(center) }
        // Single taps resolve after the double-tap window.
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertFalse(rule.onNodeWithTag(HgTestTags.VIEWER).fetchSemanticsNode().config[ViewerChromeKey])
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertTrue(rule.onNodeWithTag(HgTestTags.VIEWER).fetchSemanticsNode().config[ViewerChromeKey])
    }

    @Test
    fun rtlSwipesFollowTheLayoutDirection() {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HgTheme { ViewerScreen(AppContainer(rule.activity), items.first().id, items, onClose = {}) }
            }
        }
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput { swipeRight() }
        assertEquals("RTL swipe should advance", 1, currentPage())
        rule.onNodeWithTag(HgTestTags.viewerImage(1)).performTouchInput { swipeLeft() }
        assertEquals("RTL swipe should go back", 0, currentPage())
    }

    @Test
    fun pinchZoomDoesNotChangePhotos() {
        showViewer()
        rule.onNodeWithTag(HgTestTags.viewerImage(0)).performTouchInput {
            down(0, center + Offset(-30f, 0f))
            down(1, center + Offset(30f, 0f))
            moveTo(0, center + Offset(-90f, 0f))
            moveTo(1, center + Offset(90f, 0f))
            move()
            up(1)
            up(0)
        }
        assertTrue(zoomOf(0) > 1f)
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
    }
}
