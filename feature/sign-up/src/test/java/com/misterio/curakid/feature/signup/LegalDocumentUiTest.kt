package com.misterio.curakid.feature.signup

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.UiState
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegalDocumentUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `LegalDocumentContent renders markdown success and handles back`() {
        var backClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LegalDocumentContent(
                    title = "Privacy Policy",
                    documentContent = UiState.Success("# Intro\nYour data stays private."),
                    onBack = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Privacy Policy").assertIsDisplayed()
        composeTestRule.onNodeWithText("Intro").assertIsDisplayed()
        composeTestRule.onNodeWithText("Your data stays private.").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.back)).performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `LegalDocumentContent renders error state`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                LegalDocumentContent(
                    title = "Terms",
                    documentContent = UiState.Error(DomainError.NetworkError("No internet")),
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Terms").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            app.getString(R.string.legal_document_error_prefix, ""),
            substring = true
        ).assertIsDisplayed()
    }
}
