package com.misterio.core.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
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
class CoreUiComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun curaKidButton_enabledTriggersClick_disabledAndLoadingBlockClick() {
        var clicks = 0
        var enabled by mutableStateOf(true)
        var loading by mutableStateOf(false)

        composeRule.setContent {
            CurakidTheme {
                CuraKidButton(
                    text = "Save",
                    onClick = { clicks++ },
                    enabled = enabled,
                    loading = loading
                )
            }
        }

        composeRule.onNodeWithText("Save").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(1, clicks)

        enabled = false
        composeRule.onNodeWithText("Save").assertIsNotEnabled().performClick()
        assertEquals(1, clicks)

        enabled = true
        loading = true
        composeRule.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun curaKidTextField_displaysLabelErrorAndPropagatesInput() {
        var text by mutableStateOf("")

        composeRule.setContent {
            CurakidTheme {
                CuraKidTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Child Name",
                    error = "Required field"
                )
            }
        }

        composeRule.onNodeWithText("Child Name").assertIsDisplayed().performTextInput("Mila")
        composeRule.onNodeWithText("Required field").assertIsDisplayed()
        assertEquals("Mila", text)
    }

    @Test
    fun curaKidAlertDialog_confirmAndDismissInvokeCallbacks() {
        var confirmed = false
        var dismissed = false

        composeRule.setContent {
            CurakidTheme {
                CuraKidAlertDialog(
                    onDismissRequest = { dismissed = true },
                    onConfirm = { confirmed = true },
                    title = "Delete Event",
                    text = "Are you sure?",
                    confirmButtonText = "Delete",
                    dismissButtonText = "Cancel"
                )
            }
        }

        composeRule.onNodeWithText("Delete Event").assertIsDisplayed()
        composeRule.onNodeWithText("Are you sure?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        assertTrue(confirmed)
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun eventCard_displaysTitleAndInvokesClick() {
        var clicked = false
        val event = Event.General(
            id = UUID.randomUUID(),
            title = "Pediatrician Visit",
            type = EventType.DOCTOR,
            date = LocalDateTime.of(2026, 11, 15, 10, 30),
            description = "Annual checkup",
            status = EventStatus.PLANNED
        )

        composeRule.setContent {
            CurakidTheme {
                CuraKidEventCard(
                    event = event,
                    onClick = { clicked = true }
                )
            }
        }

        composeRule.onNodeWithText("Pediatrician Visit").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun milestoneItem_displaysTitleAndTogglesCompletion() {
        var toggled = false

        composeRule.setContent {
            CurakidTheme {
                MilestoneItem(
                    text = "Smiles socially",
                    isAchieved = false,
                    onToggle = { toggled = true }
                )
            }
        }

        composeRule.onNodeWithText("Smiles socially").assertIsDisplayed()
        composeRule.onNode(isToggleable()).performClick()
        assertTrue(toggled)
    }

    @Test
    fun aiReportCard_displaysTitleAndContent() {
        composeRule.setContent {
            CurakidTheme {
                AiReportCard(
                    title = "Monthly Summary",
                    reportText = "Growth is on track.",
                    recommendations = "Continue balanced nutrition.",
                    isLoading = false
                )
            }
        }

        composeRule.onNodeWithText("Monthly Summary").assertIsDisplayed()
        composeRule.onNodeWithText("Growth is on track.").assertIsDisplayed()
    }

    @Test
    fun screenHeader_displaysTitleAndInvokesChatAndChildCallbacks() {
        var chatClicked = false
        var childClicked = false

        composeRule.setContent {
            CurakidTheme {
                ScreenHeader(
                    title = "Home",
                    childName = "Mila",
                    onChatClick = { chatClicked = true },
                    onChildClick = { childClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Chat").performClick()
        assertTrue(chatClicked)
        composeRule.onNodeWithText("M").performClick()
        assertTrue(childClicked)
    }
}
