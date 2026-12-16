package com.dynova.testing

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaToggle
import com.dynova.designsystem.DynovaSlider
import com.dynova.designsystem.DynovaSegmentedControl
import com.dynova.designsystem.GlassChip
import androidx.compose.ui.semantics.SemanticsActions
import org.junit.Assert.assertEquals
import com.dynova.designsystem.DynovaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class SwitchAccessibilityTests {
    @get:Rule val rule = createComposeRule()
    @Test fun toggleHasStateAnd48DpTargetAndCanBeActivated() {
        var enabled by mutableStateOf(false)
        rule.setContent { DynovaTheme(com.dynova.domain.model.DynovaSettings()) { DynovaToggle(enabled, { enabled = it }) } }
        val switch = rule.onNode(hasClickAction() and isToggleable())
        switch.assertIsOff().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        switch.assertIsOn()
    }
    @Test fun sliderExposesLabelProgressActionAnd48DpTouch() {
        var value by mutableStateOf(0f)
        rule.setContent { DynovaTheme(com.dynova.domain.model.DynovaSettings()) {
            DynovaSlider(title = "Brightness", valueText = value.toString(), value = value,
                onValueChange = { value = it }, valueRange = 0f..10f)
        } }
        val slider = rule.onNodeWithContentDescription("Brightness")
        slider.assertHeightIsAtLeast(48.dp).performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        rule.runOnIdle { assertEquals(7f, value, 0.001f) }
    }

    @Test fun segmentedControlExposesSelectedState() {
        var selected by mutableStateOf(0)
        rule.setContent { DynovaTheme(com.dynova.domain.model.DynovaSettings()) {
            DynovaSegmentedControl(listOf("One", "Two"), selected, { selected = it })
        } }
        rule.onNodeWithText("One").assertIsSelected()
        rule.onNodeWithText("Two").assertIsNotSelected().performClick()
        rule.onNodeWithText("Two").assertIsSelected()
    }

    @Test fun chipShowsSelectedStateAndHasLargeTouchTarget() {
        var selected by mutableStateOf(false)
        rule.setContent { DynovaTheme(com.dynova.domain.model.DynovaSettings()) {
            GlassChip("Monday", selected, { selected = !selected })
        } }
        rule.onNodeWithText("Monday").assertIsNotSelected().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Monday").assertIsSelected()
    }

}
