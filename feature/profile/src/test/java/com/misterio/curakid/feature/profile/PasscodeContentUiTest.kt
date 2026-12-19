package com.misterio.curakid.feature.profile

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.curakid.core.common.PasscodeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class PasscodeContentUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `clicking digit buttons invokes onDigitClick with matching digits`() {
        val clickedDigits = mutableListOf<String>()

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.UNLOCK,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = false,
                    onDigitClick = { clickedDigits.add(it) },
                    onDeleteClick = {},
                    onBiometricClick = {},
                    onForgotPasscode = {},
                )
            }
        }

        composeTestRule.onNodeWithText("1").performClick()
        composeTestRule.onNodeWithText("5").performClick()

        assertEquals(listOf("1", "5"), clickedDigits)
    }

    @Test
    fun `clicking backspace invokes onDeleteClick`() {
        var deleteClicks = 0

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.UNLOCK,
                    passcodeLength = 2,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = false,
                    onDigitClick = {},
                    onDeleteClick = { deleteClicks++ },
                    onBiometricClick = {},
                    onForgotPasscode = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.content_desc_delete))
            .performClick()

        assertEquals(1, deleteClicks)
    }

    @Test
    fun `non-null errorMessage renders error text`() {
        val errorText = app.getString(R.string.passcode_incorrect)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.UNLOCK,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = errorText,
                    isBiometricAvailable = false,
                    onDigitClick = {},
                    onDeleteClick = {},
                    onBiometricClick = {},
                    onForgotPasscode = {},
                )
            }
        }

        composeTestRule.onNodeWithText(errorText).assertIsDisplayed()
    }

    @Test
    fun `unlock mode with biometrics shows triggers and invokes callbacks after reset confirmation`() {
        var biometricClicked = false
        var forgotConfirmed = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.UNLOCK,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = true,
                    onDigitClick = {},
                    onDeleteClick = {},
                    onBiometricClick = { biometricClicked = true },
                    onForgotPasscode = { forgotConfirmed = true },
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.content_desc_biometric_unlock))
            .assertIsDisplayed()
            .performClick()
        assertTrue(biometricClicked)

        composeTestRule.onNodeWithText(app.getString(R.string.passcode_forgot))
            .assertIsDisplayed()
            .performClick()

        composeTestRule.onNodeWithText(app.getString(R.string.passcode_reset_title))
            .assertIsDisplayed()
        assertFalse(forgotConfirmed)

        composeTestRule.onNodeWithText(app.getString(R.string.passcode_reset_confirm))
            .performClick()
        assertTrue(forgotConfirmed)
    }

    @Test
    fun `setup mode hides forgot passcode and biometric triggers`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.SETUP,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = true,
                    onDigitClick = {},
                    onDeleteClick = {},
                    onBiometricClick = {},
                    onForgotPasscode = {},
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.passcode_forgot))
            .assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.content_desc_biometric_unlock))
            .assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")
    fun `compact viewport allows scrolling to forgot passcode link`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.UNLOCK,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = true,
                    onDigitClick = {},
                    onDeleteClick = {},
                    onBiometricClick = {},
                    onForgotPasscode = {},
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.passcode_forgot))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")
    fun `compact viewport keeps back button visible and clickable after scrolling in setup mode`() {
        var backClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PasscodeContent(
                    mode = PasscodeMode.SETUP,
                    passcodeLength = 0,
                    isConfirming = false,
                    errorMessage = null,
                    isBiometricAvailable = false,
                    onDigitClick = {},
                    onDeleteClick = {},
                    onBiometricClick = {},
                    onForgotPasscode = {},
                    onBack = { backClicked = true },
                )
            }
        }

        composeTestRule.onNodeWithText("0").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.back))
            .assertIsDisplayed()
            .performClick()
        assertTrue(backClicked)
    }
}
