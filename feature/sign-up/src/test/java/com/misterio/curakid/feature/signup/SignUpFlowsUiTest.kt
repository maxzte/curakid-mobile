package com.misterio.curakid.feature.signup

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.UiState
import com.misterio.core.domain.model.ConsentType
import com.misterio.core.domain.model.LegalDocument
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignUpFlowsUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `SignUpContent validates fields and consent checkbox before enabling submit`() {
        var submitted: List<Any>? = null
        val docs = listOf(
            LegalDocument(
                type = ConsentType.TERMS,
                version = "1.0",
                url = "https://example.com/terms",
                publishedAt = "2026-01-01"
            ),
            LegalDocument(
                type = ConsentType.PRIVACY_POLICY,
                version = "1.0",
                url = "https://example.com/privacy",
                publishedAt = "2026-01-01"
            )
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                SignUpContent(
                    uiState = UiState.Initial,
                    legalDocs = UiState.Success(docs),
                    onSignUp = { email, password, name, accepted ->
                        submitted = listOf(email, password, name, accepted)
                    },
                    onOAuthLogin = {},
                    onNavigateToLogIn = {},
                    onShowDocument = { _, _ -> }
                )
            }
        }

        val submitButton = composeTestRule.onNode(
            hasText(app.getString(R.string.signup_button)) and hasClickAction()
        )
        submitButton.performScrollTo().assertIsNotEnabled()

        composeTestRule.onNodeWithText(app.getString(R.string.signup_name_label))
            .performScrollTo()
            .performTextInput("Olena")
        composeTestRule.onNodeWithText(app.getString(R.string.email_label))
            .performScrollTo()
            .performTextInput("olena@example.com")
        composeTestRule.onNodeWithText(app.getString(R.string.password_label))
            .performScrollTo()
            .performTextInput("StrongPass123")
        composeTestRule.waitForIdle()

        // Still disabled without consent checkbox
        submitButton.performScrollTo().assertIsNotEnabled()

        composeTestRule.onNode(isToggleable()).performScrollTo().performClick()
        composeTestRule.waitForIdle()

        submitButton.performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf("olena@example.com", "StrongPass123", "Olena", true), submitted)
    }

    @Test
    fun `SignUpContent renders field errors and invokes login navigation`() {
        var loginClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                SignUpContent(
                    uiState = UiState.Initial,
                    legalDocs = UiState.Initial,
                    onSignUp = { _, _, _, _ -> },
                    onOAuthLogin = {},
                    onNavigateToLogIn = { loginClicked = true },
                    onShowDocument = { _, _ -> },
                    nameError = "Name required",
                    emailError = "Invalid email",
                    passwordError = "Weak password"
                )
            }
        }

        composeTestRule.onNodeWithText("Name required").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Invalid email").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Weak password").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.signup_login_action), substring = true)
            .performScrollTo()
            .performClick()

        assertTrue(loginClicked)
    }

    @Test
    fun `ForgotPasswordContent RequestEmail step sends email and navigates back`() {
        var requestedEmail: String? = null
        var backClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ForgotPasswordContent(
                    step = ForgotPasswordStep.RequestEmail,
                    uiState = UiState.Initial,
                    onRequestReset = { requestedEmail = it },
                    onResetPassword = { _, _, _ -> },
                    onBack = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.email_label))
            .performScrollTo()
            .performTextInput("parent@example.com")
        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_send_button))
            .performScrollTo()
            .performClick()

        assertEquals("parent@example.com", requestedEmail)

        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_login_action), substring = true)
            .performScrollTo()
            .performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `ForgotPasswordContent ResetPassword step submits code and new password`() {
        var resetArgs: Triple<String, String, String>? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ForgotPasswordContent(
                    step = ForgotPasswordStep.ResetPassword,
                    uiState = UiState.Initial,
                    onRequestReset = {},
                    onResetPassword = { email, code, pass -> resetArgs = Triple(email, code, pass) },
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_code_label))
            .performScrollTo()
            .performTextInput("123456")
        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_new_password_label))
            .performScrollTo()
            .performTextInput("NewPass123")
        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_change_button))
            .performScrollTo()
            .performClick()

        assertEquals(Triple("", "123456", "NewPass123"), resetArgs)
    }

    @Test
    fun `ForgotPasswordContent Success step invokes onBack`() {
        var backClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ForgotPasswordContent(
                    step = ForgotPasswordStep.Success,
                    uiState = UiState.Initial,
                    onRequestReset = {},
                    onResetPassword = { _, _, _ -> },
                    onBack = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.forgot_password_to_login_button))
            .performScrollTo()
            .performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `VerifyEmailContent displays email subtitle and submits code`() {
        var verifiedCode: String? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                VerifyEmailContent(
                    email = "parent@example.com",
                    uiState = UiState.Initial,
                    onVerify = { verifiedCode = it }
                )
            }
        }

        composeTestRule.onNodeWithText(
            app.getString(R.string.verify_email_subtitle, "parent@example.com")
        ).performScrollTo().assertIsDisplayed()

        composeTestRule.onNode(
            hasText(app.getString(R.string.verify_email_button)) and hasClickAction() and !hasSetTextAction()
        ).performScrollTo().performClick()

        assertEquals("", verifiedCode)
    }
}
