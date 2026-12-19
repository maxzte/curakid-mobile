package com.misterio.core.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RulerSliderUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `RulerSlider renders with normRange and updates value on horizontal swipe`() {
        var latestValue = 10.0f
        var changed = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                RulerSlider(
                    value = 10.0f,
                    onValueChange = {
                        latestValue = it
                        changed = true
                    },
                    range = 2.0f..25.0f,
                    step = 0.1f,
                    normRange = 8.0f..12.0f,
                    modifier = Modifier.testTag("ruler_slider")
                )
            }
        }

        val slider = composeTestRule.onNodeWithTag("ruler_slider")
        slider.assertIsDisplayed()
        slider.performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertTrue(changed)
        assertTrue(latestValue in 2.0f..25.0f)
    }
}
