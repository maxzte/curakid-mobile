package com.misterio.curakid.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.misterio.core.domain.model.DomainError
import com.misterio.core.ui.components.ErrorView
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.curakid.OfflineIndicator
import com.misterio.curakid.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CoreComponentsUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun errorView_displaysLocalizedErrorAndTriggersRetry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expectedError = context.getString(com.misterio.core.ui.R.string.error_network)
        val expectedRetry = context.getString(com.misterio.core.ui.R.string.action_retry)
        var retried = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ErrorView(
                    error = DomainError.NetworkError(),
                    onRetry = { retried = true }
                )
            }
        }

        composeTestRule.onNodeWithText(expectedError).assertIsDisplayed()
        composeTestRule.onNodeWithText(expectedRetry).performClick()
        assertTrue(retried)
    }

    @Test
    fun offlineIndicator_showsOfflineMessageWhenDisconnected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expectedOffline = context.getString(R.string.offline_mode)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(isConnected = false, isSyncing = false)
            }
        }

        composeTestRule.onNodeWithText(expectedOffline).assertIsDisplayed()
    }
}
