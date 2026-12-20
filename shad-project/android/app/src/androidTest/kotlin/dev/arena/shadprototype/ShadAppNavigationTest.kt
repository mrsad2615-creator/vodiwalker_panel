package dev.arena.shadprototype

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShadAppNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun startsOnTheOldStyleHomeAndShowsAllFourBottomDestinations() {
        compose.onNodeWithTag("home-feed").assertIsDisplayed()
        listOf("settings", "home", "messages", "services").forEach { destination ->
            compose.onNodeWithTag("bottom-destination-$destination").assertExists()
        }
        compose.onNodeWithTag("top-service-home").assertExists()
        compose.onNodeWithTag("top-service-messages").assertExists()
        compose.onNodeWithTag("top-service-watch").assertExists()
        compose.onNodeWithTag("top-service-films").assertExists()
    }

    @Test
    fun settingsAndServiceCardsOpenAndReturn() {
        compose.onNodeWithTag("bottom-destination-settings").performClick()
        compose.onNodeWithText("حساب کاربری").assertIsDisplayed()
        compose.onNodeWithTag("setting-notifications").performClick()

        compose.onNodeWithTag("bottom-destination-services").performClick()
        compose.onNodeWithTag("services-grid").assertIsDisplayed()
        compose.onNodeWithTag("service-card-watch").performClick()
        compose.onNodeWithTag("service-detail-watch").assertIsDisplayed()
        compose.onNodeWithText("بازگشت به همهٔ سرویس‌ها").performClick()
        compose.onNodeWithTag("services-grid").assertIsDisplayed()

        compose.onNodeWithTag("top-service-films").performClick()
        compose.onNodeWithTag("service-detail-films").assertIsDisplayed()
    }

    @Test
    fun messengerFiltersChatsAndSendsOnlyLocalMessage() {
        compose.onNodeWithTag("bottom-destination-messages").performClick()
        compose.onNodeWithTag("message-inbox").assertIsDisplayed()
        compose.onNodeWithText("محسن محمدی").assertExists()
        compose.onNodeWithText("کانال").performClick()
        compose.onNodeWithText("هماهنگی زیبا از ورزش").assertExists()
        compose.onNodeWithText("محسن محمدی").assertDoesNotExist()

        compose.onNodeWithText("همه").performClick()
        compose.onNodeWithText("محسن محمدی").performClick()
        compose.onNodeWithTag("message-chat").assertIsDisplayed()
        compose.onNodeWithTag("message-input").performTextInput("پیام آزمایشی محلی")
        compose.onNodeWithText("ارسال").performClick()
        compose.onNodeWithText("پیام آزمایشی محلی").assertExists()
    }
}
