package io.github.immaghzbad.aetherst.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.immaghzbad.aetherst.shared.model.ConnectStrategy
import io.github.immaghzbad.aetherst.shared.ui.components.ConnectStrategySelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectStrategySelectorTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun rendersAllStrategiesAndExposesTheSelectedRadioOption() {
        composeTestRule.setContent {
            MaterialTheme {
                ConnectStrategySelector(
                    selectedStrategy = ConnectStrategy.TURBO,
                    enabled = true,
                    onSelect = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("connect_strategy_normal").assertExists()
        composeTestRule.onNodeWithTag("connect_strategy_turbo").assertIsSelected()
        composeTestRule.onNodeWithTag("connect_strategy_strong").assertExists()
    }

    @Test
    fun selectingAStrategyReportsItOnce() {
        var selected: ConnectStrategy? = null
        composeTestRule.setContent {
            MaterialTheme {
                ConnectStrategySelector(
                    selectedStrategy = ConnectStrategy.NORMAL,
                    enabled = true,
                    onSelect = { selected = it },
                )
            }
        }

        composeTestRule.onNodeWithTag("connect_strategy_strong").performClick()

        composeTestRule.runOnIdle {
            assertEquals(ConnectStrategy.STRONG, selected)
        }
    }

    @Test
    fun strategyChoicesAreDisabledWhileTheSessionIsLive() {
        var selected: ConnectStrategy? = null
        composeTestRule.setContent {
            MaterialTheme {
                ConnectStrategySelector(
                    selectedStrategy = ConnectStrategy.STRONG,
                    enabled = false,
                    onSelect = { selected = it },
                )
            }
        }

        composeTestRule.onNodeWithTag("connect_strategy_normal").assertIsNotEnabled().performClick()

        composeTestRule.runOnIdle {
            assertNull(selected)
        }
    }
}
