package com.misterio.curakid.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.curakid.OfflineIndicator
import com.misterio.curakid.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OfflineIndicatorUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `shows offline banner with highest priority even when syncing and failure are true`() {
        var retryClicks = 0

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(
                    isConnected = false,
                    isSyncing = true,
                    hasSyncFailure = true,
                    onRetrySync = { retryClicks++ },
                )
            }
        }

        val offlineText = app.getString(R.string.offline_mode)
        composeTestRule.onNodeWithText(offlineText).assertIsDisplayed()
        composeTestRule.onNodeWithText(offlineText).performClick()
        assertEquals(0, retryClicks)
    }

    @Test
    fun `shows syncing banner when connected and syncing`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(
                    isConnected = true,
                    isSyncing = true,
                    hasSyncFailure = true,
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.syncing_with_server)).assertIsDisplayed()
    }

    @Test
    fun `shows tap-to-retry banner on permanent sync failure and triggers callback on click`() {
        var retryClicks = 0

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(
                    isConnected = true,
                    isSyncing = false,
                    hasSyncFailure = true,
                    onRetrySync = { retryClicks++ },
                )
            }
        }

        val retryText = app.getString(R.string.sync_failed_tap_to_retry)
        composeTestRule.onNodeWithText(retryText).assertIsDisplayed()
        composeTestRule.onNodeWithText(retryText).performClick()
        assertEquals(1, retryClicks)
    }

    @Test
    fun `hides banner when connected, idle, and no sync failure`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(
                    isConnected = true,
                    isSyncing = false,
                    hasSyncFailure = false,
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.offline_mode)).assertDoesNotExist()
        composeTestRule.onNodeWithText(app.getString(R.string.syncing_with_server)).assertDoesNotExist()
        composeTestRule.onNodeWithText(app.getString(R.string.sync_failed_tap_to_retry)).assertDoesNotExist()
    }
}
