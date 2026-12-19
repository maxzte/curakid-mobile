package com.misterio.curakid.feature.home

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.halilibo.richtext.commonmark.CommonmarkAstNodeParser
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class HomeExtrasUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `AiReportContent renders parsed markdown report and recommendations`() {
        val parser = CommonmarkAstNodeParser()
        val reportNode = parser.parse("# Growth Report\nAll metrics look normal.")
        val recNode = parser.parse("## Tips\nContinue daily tummy time.")

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AiReportContent(astNodeReport = reportNode, astNodeRec = recNode)
            }
        }

        composeTestRule.onNodeWithText("Growth Report").assertIsDisplayed()
        composeTestRule.onNodeWithText("All metrics look normal.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Tips").assertIsDisplayed()
        composeTestRule.onNodeWithText("Continue daily tummy time.").assertIsDisplayed()
    }

    @Test
    fun `NotificationPermissionDialog triggers enable and later callbacks`() {
        var enabled = false
        var later = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                NotificationPermissionDialog(
                    onEnableClick = { enabled = true },
                    onLaterClick = { later = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.notification_permission_title))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.notification_permission_description))
            .assertIsDisplayed()

        composeTestRule.onNodeWithText(app.getString(R.string.notification_permission_enable))
            .performClick()
        assertTrue(enabled)

        composeTestRule.onNodeWithText(app.getString(R.string.notification_permission_later))
            .performClick()
        assertTrue(later)
    }
}
