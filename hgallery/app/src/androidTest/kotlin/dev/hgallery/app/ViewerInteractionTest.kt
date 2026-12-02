package dev.hgallery.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.theme.HgTheme
import dev.hgallery.app.ui.viewer.ViewerScreen
import dev.hgallery.core.MediaItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViewerInteractionTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun gesturesDoNotChangePhotosAndButtonsDo() {
        val items = listOf("first.jpg", "second.jpg").mapIndexed { index, name ->
            MediaItem(
                id = index.toLong(), uri = "content://invalid/$index", displayName = name,
                mimeType = "image/jpeg", sizeBytes = 0, dateTakenMs = 0, width = 1, height = 1,
            )
        }
        rule.setContent {
            HgTheme {
                ViewerScreen(AppContainer(rule.activity), items.first().id, items, onClose = {})
            }
        }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithContentDescription("Details").performClick()
        rule.onNodeWithText("image/jpeg").assertIsDisplayed()
        rule.onNodeWithText("Close").performClick()
        rule.onNodeWithTag(HgTestTags.VIEWER).performTouchInput { swipeLeft() }
        rule.onNodeWithTag(HgTestTags.VIEWER).performTouchInput { swipeUp() }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIEWER).performTouchInput { doubleClick(center) }
        rule.onNodeWithTag(HgTestTags.VIEWER).performTouchInput { swipeLeft() }
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIEWER_NEXT).performClick()
        rule.onNodeWithText("second.jpg").assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.VIEWER_PREVIOUS).performClick()
        rule.onNodeWithText("first.jpg").assertIsDisplayed()
    }
}
