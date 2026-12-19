package com.misterio.curakid.feature.signup

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.UiState
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoginContentUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `submit button tracks form validity and invokes onLogin with credentials`() {
        var submittedCredentials: Pair<String, String>? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LoginContent(
                    uiState = UiState.Initial,
                    onLogin = { email, password -> submittedCredentials = email to password },
                    onOAuthLogin = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                )
            }
        }

        val emailNode = composeTestRule.onNodeWithText(app.getString(R.string.email_label))
        val passwordNode = composeTestRule.onNodeWithText(app.getString(R.string.password_label))
        val submitNode = composeTestRule.onNodeWithText(app.getString(R.string.login_button))

        submitNode.performScrollTo().assertIsNotEnabled()

        emailNode.performScrollTo().performTextInput("invalid-email")
        passwordNode.performScrollTo().performTextInput("secret123")
        composeTestRule.waitForIdle()
        submitNode.performScrollTo().assertIsNotEnabled()
        assertNull(submittedCredentials)

        emailNode.performScrollTo().performTextClearance()
        emailNode.performScrollTo().performTextInput("parent@example.com")
        composeTestRule.waitForIdle()

        submitNode.performScrollTo()
            .assertIsEnabled()
            .performClick()

        assertEquals("parent@example.com" to "secret123", submittedCredentials)
    }

    @Test
    fun `emailError and passwordError are rendered when passed`() {
        val emailError = "Invalid email format"
        val passwordError = "Password is too short"

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LoginContent(
                    uiState = UiState.Initial,
                    onLogin = { _, _ -> },
                    onOAuthLogin = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                    emailError = emailError,
                    passwordError = passwordError,
                )
            }
        }

        composeTestRule.onNodeWithText(emailError).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(passwordError).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `clicking forgot password and sign up links invokes navigation callbacks`() {
        var forgotPasswordClicked = false
        var signUpClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LoginContent(
                    uiState = UiState.Initial,
                    onLogin = { _, _ -> },
                    onOAuthLogin = {},
                    onNavigateToSignUp = { signUpClicked = true },
                    onNavigateToForgotPassword = { forgotPasswordClicked = true },
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.login_forgot_password))
            .performScrollTo()
            .performClick()
        assertTrue(forgotPasswordClicked)

        val signUpText = app.getString(R.string.login_no_account) +
            app.getString(R.string.login_register_action)
        composeTestRule.onNodeWithText(signUpText)
            .performScrollTo()
            .performClick()
        assertTrue(signUpClicked)
    }

    @Test
    fun `loading state disables submit button and suppresses onLogin`() {
        var loginCalled = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LoginContent(
                    uiState = UiState.Loading,
                    onLogin = { _, _ -> loginCalled = true },
                    onOAuthLogin = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {},
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.email_label))
            .performScrollTo()
            .performTextInput("parent@example.com")
        composeTestRule.onNodeWithText(app.getString(R.string.password_label))
            .performScrollTo()
            .performTextInput("secret123")
        composeTestRule.waitForIdle()

        // While loading, CuraKidButton replaces its label with a spinner, disables clicks,
        // and IME Done must also be suppressed.
        composeTestRule.onNodeWithText(app.getString(R.string.login_button)).assertDoesNotExist()
        composeTestRule.onNode(hasClickAction() and isNotEnabled()).assertExists()
        composeTestRule.onNodeWithText(app.getString(R.string.password_label))
            .performScrollTo()
            .performImeAction()
        composeTestRule.waitForIdle()
        assertFalse(loginCalled)
    }
}
