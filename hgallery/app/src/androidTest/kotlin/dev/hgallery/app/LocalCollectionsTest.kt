package dev.hgallery.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.ui.collections.DiscoverScreen
import dev.hgallery.app.ui.collections.HighlightsScreen
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.theme.HgTheme
import dev.hgallery.core.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalCollectionsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val image = MediaItem(
        id = 1, uri = "content://invalid/1", displayName = "image.jpg", mimeType = "image/jpeg",
        sizeBytes = 50, dateTakenMs = 1704067200000, width = 100, height = 100, isFavorite = true,
    )
    private val video = MediaItem(
        id = 2, uri = "content://invalid/2", displayName = "video.mp4", mimeType = "video/mp4",
        sizeBytes = 16L * 1024L * 1024L, dateTakenMs = 1704067200000, width = 100, height = 100,
    )

    @Test
    fun discoverFiltersRealItems() {
        rule.setContent { HgTheme { DiscoverScreen(AppContainer(rule.activity), listOf(image, video)) {} } }
        rule.onNodeWithTag(HgTestTags.thumbnail(image.id)).assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.thumbnail(video.id)).assertIsDisplayed()
        rule.onNodeWithText("Videos").performClick()
        rule.onNodeWithTag(HgTestTags.thumbnail(video.id)).assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.thumbnail(image.id)).assertDoesNotExist()
        rule.onNodeWithText("Favourites").performClick()
        rule.onNodeWithTag(HgTestTags.thumbnail(image.id)).assertIsDisplayed()
        rule.onNodeWithTag(HgTestTags.thumbnail(video.id)).assertDoesNotExist()
    }

    @Test
    fun highlightsUsesLocalItemsAndOpensTheSelectedOne() {
        var opened: Long? = null
        rule.setContent {
            HgTheme { HighlightsScreen(AppContainer(rule.activity), listOf(image)) { opened = it } }
        }
        rule.onNodeWithTag(HgTestTags.thumbnail(image.id)).performClick()
        rule.runOnIdle { assertEquals(image.id, opened) }
    }
}
