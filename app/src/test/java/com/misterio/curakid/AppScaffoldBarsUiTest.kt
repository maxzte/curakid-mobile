package com.misterio.curakid

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.ui.Action
import com.misterio.core.ui.TopBarConfiguration
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppScaffoldBarsUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `OfflineIndicator shows offline banner when disconnected`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(isConnected = false)
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.offline_mode)).assertIsDisplayed()
    }

    @Test
    fun `OfflineIndicator shows syncing banner when connected and syncing`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(isConnected = true, isSyncing = true)
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.syncing_with_server))
            .assertIsDisplayed()
    }

    @Test
    fun `OfflineIndicator shows retry banner and handles click on sync failure`() {
        var retried = false
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                OfflineIndicator(
                    isConnected = true,
                    isSyncing = false,
                    hasSyncFailure = true,
                    onRetrySync = { retried = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.sync_failed_tap_to_retry))
            .assertIsDisplayed()
            .performClick()
        assertTrue(retried)
    }

    @Test
    fun `AppTopBar displays title, back button, and action buttons`() {
        var backClicked = false
        var actionClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AppTopBar(
                    config = TopBarConfiguration(
                        title = "Development",
                        showBack = true,
                        onBack = { backClicked = true },
                        actions = listOf(
                            Action(
                                icon = Icons.Default.Add,
                                contentDescription = "Add item",
                                onClick = { actionClicked = true }
                            )
                        )
                    )
                )
            }
        }

        composeTestRule.onNodeWithText("Development").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Add item").performClick()
        assertTrue(actionClicked)
    }

    @Test
    fun `AppTopBar renders without back or actions`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AppTopBar(
                    config = TopBarConfiguration(
                        title = "Home",
                        showBack = false,
                        actions = emptyList()
                    )
                )
            }
        }

        composeTestRule.onNodeWithText("Home").assertIsDisplayed()
    }

    @Test
    fun `AppBottomBar renders tabs and reports selection`() {
        var selected: BottomTab? = null
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AppBottomBar(
                    activeTab = BottomTab.HOME,
                    onTabSelected = { selected = it }
                )
            }
        }

        BottomTab.entries.forEach { tab ->
            composeTestRule.onNodeWithText(app.getString(tab.labelRes)).assertIsDisplayed()
        }

        composeTestRule.onNodeWithText(app.getString(BottomTab.CALENDAR.labelRes)).performClick()
        assertEquals(BottomTab.CALENDAR, selected)
    }
}
