package dev.hgallery.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.shell.HgBottomBar
import dev.hgallery.app.ui.shell.HgTab
import dev.hgallery.app.ui.theme.HgTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomNavigationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectionRemainsAccessibleAfterSwitchingTabs() {
        rule.setContent {
            var selected by remember { mutableStateOf(HgTab.Photos) }
            HgTheme { HgBottomBar(selected = selected, onSelect = { selected = it }) }
        }
        val photos = rule.onNodeWithTag(HgTestTags.tab("Photos"))
        val albums = rule.onNodeWithTag(HgTestTags.tab("Albums"))
        photos.assertIsDisplayed().assertIsSelected()
        albums.assertIsDisplayed().assertIsNotSelected().performClick()
        albums.assertIsSelected()
        photos.assertIsNotSelected()
    }
}
