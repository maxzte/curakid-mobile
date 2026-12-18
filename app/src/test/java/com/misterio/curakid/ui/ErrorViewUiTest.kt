package com.misterio.curakid.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.DomainError
import com.misterio.core.ui.components.ErrorView
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ErrorViewUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `ErrorView displays localized network error and invokes onRetry on button click`() {
        val app: Application = ApplicationProvider.getApplicationContext()
        val expectedError = app.getString(com.misterio.core.ui.R.string.error_network)
        val expectedRetry = app.getString(com.misterio.core.ui.R.string.action_retry)
        var retried = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ErrorView(
                    error = DomainError.NetworkError(),
                    onRetry = { retried = true },
                )
            }
        }

        composeTestRule.onNodeWithText(expectedError).assertIsDisplayed()
        composeTestRule.onNodeWithText(expectedRetry).performClick()
        assertTrue(retried)
    }
}
