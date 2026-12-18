package com.misterio.curakid.feature.calendar

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventCreationSheetUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `create mode shows Create button, hides Delete button, and invokes onSave`() {
        var saved = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                EventCreationSheet(
                    state = EventFormState(
                        id = null,
                        title = "Візит до педіатра",
                        type = EventType.DOCTOR,
                        date = LocalDateTime.of(2026, 6, 15, 10, 0),
                        status = EventStatus.PLANNED,
                    ),
                    onStateChange = {},
                    onSave = { saved = true },
                    onDelete = {},
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.location))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.delete)).assertDoesNotExist()
        composeTestRule.onNodeWithText(app.getString(R.string.create))
            .performScrollTo()
            .performClick()

        assertTrue(saved)
    }

    @Test
    fun `edit mode shows Save and Delete buttons and invokes onDelete`() {
        var deleted = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                EventCreationSheet(
                    state = EventFormState(
                        id = UUID.randomUUID(),
                        title = "Прогулянка",
                        type = EventType.USER,
                        date = LocalDateTime.of(2026, 6, 15, 14, 0),
                        status = EventStatus.PLANNED,
                    ),
                    onStateChange = {},
                    onSave = {},
                    onDelete = { deleted = true },
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.location)).assertDoesNotExist()
        composeTestRule.onNodeWithText(app.getString(R.string.save))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.delete))
            .performScrollTo()
            .performClick()

        assertTrue(deleted)
    }
}
