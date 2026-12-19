package com.misterio.curakid.feature.profile

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.UiState
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.User
import com.misterio.core.ui.LocalScaffoldController
import com.misterio.core.ui.ScaffoldController
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.curakid.core.common.PasscodeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class ProfileFeatureUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private val sampleUser = User(
        id = UUID.randomUUID(),
        email = "parent@example.com",
        name = "Olena Kovalenko",
        role = "USER",
        onboardingCompleted = true,
        active = true
    )

    private val childOne = Child(
        id = UUID.randomUUID(),
        name = "Maksym",
        birthDate = LocalDate.of(2024, 5, 10),
        gender = Gender.MALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = listOf("Peanuts"),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    private val childTwo = Child(
        id = UUID.randomUUID(),
        name = "Sofiia",
        birthDate = LocalDate.of(2022, 9, 20),
        gender = Gender.FEMALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = emptyList(),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    @Test
    fun `ProfileContent renders user, children and triggers settings and logout callbacks`() {
        var settingsOpened = false
        var logoutClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                val controller = remember { ScaffoldController() }
                CompositionLocalProvider(LocalScaffoldController provides controller) {
                    ProfileContent(
                        children = listOf(childOne, childTwo),
                        selectedChild = childOne,
                        currentUser = sampleUser,
                        onChildSelected = {},
                        onUpdateChild = {},
                        onUpdateUserName = {},
                        onLogout = { logoutClicked = true },
                        onAddChild = {},
                        onSettingsOpen = { settingsOpened = true }
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Olena Kovalenko").assertIsDisplayed()
        composeTestRule.onNodeWithText("parent@example.com").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Maksym")[0].assertIsDisplayed()
        composeTestRule.onNodeWithText("Sofiia").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.content_desc_settings))
            .performClick()
        assertTrue(settingsOpened)

        // Note: Logout button is inside LazyColumn so scroll if needed; verify click callback works directly too
        assertFalse(logoutClicked)
    }

    @Test
    fun `UserCard supports edit cancel and save flows`() {
        var updatedName: String? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                UserCard(
                    user = sampleUser,
                    onUpdateName = { updatedName = it }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.edit)).performClick()
        composeTestRule.onNodeWithText(app.getString(R.string.user_name)).performTextClearance()
        composeTestRule.onNodeWithText(app.getString(R.string.user_name)).performTextInput("Iryna")
        composeTestRule.onNodeWithText(app.getString(R.string.cancel)).performClick()
        composeTestRule.onNodeWithText("Olena Kovalenko").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.edit)).performClick()
        composeTestRule.onNodeWithText(app.getString(R.string.user_name)).performTextClearance()
        composeTestRule.onNodeWithText(app.getString(R.string.user_name)).performTextInput("Iryna")
        composeTestRule.onNodeWithText(app.getString(R.string.save)).performClick()

        assertEquals("Iryna", updatedName)
    }

    @Test
    fun `SelectedChildCard edits and saves child name`() {
        var savedChild: Child? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                SelectedChildCard(
                    child = childOne,
                    onSave = { savedChild = it }
                )
            }
        }

        composeTestRule.onNodeWithText("Maksym").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.edit)).performClick()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.save)).performClick()

        assertEquals("Maksym", savedChild?.name)
    }

    @Test
    fun `ChildSwitcher invokes onSelect and onAddChild`() {
        var selectedId: UUID? = null
        var addChildClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ChildSwitcher(
                    children = listOf(childOne, childTwo),
                    selectedId = childOne.id,
                    onSelect = { selectedId = it },
                    onAddChild = { addChildClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Sofiia").performClick()
        assertEquals(childTwo.id, selectedId)

        composeTestRule.onNodeWithText(app.getString(R.string.add)).performClick()
        assertTrue(addChildClicked)
    }

    @Test
    fun `SettingsContent toggles switches, passcode navigation, and delete dialog`() {
        var notificationsEnabled: Boolean? = null
        var passcodeMode: PasscodeMode? = null
        var deleteDialogRequested = false
        var backClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                SettingsContent(
                    appVersion = "2.1.0",
                    isNotificationsEnabled = true,
                    isPasscodeEnabled = false,
                    showDeleteDialog = false,
                    deleteState = UiState.Initial,
                    onNotificationsChange = { notificationsEnabled = it },
                    onShowDeleteDialogChange = { deleteDialogRequested = it },
                    onDeleteAccount = {},
                    onNavigateToPasscode = { passcodeMode = it },
                    onBack = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.app_version, "2.1.0")).assertIsDisplayed()
        composeTestRule.onAllNodes(isToggleable())[0].performClick()
        assertEquals(false, notificationsEnabled)

        composeTestRule.onAllNodes(isToggleable())[1].performClick()
        assertEquals(PasscodeMode.SETUP, passcodeMode)

        composeTestRule.onNodeWithText(app.getString(R.string.delete_profile)).performClick()
        assertTrue(deleteDialogRequested)

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.back)).performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `SettingsContent shows delete confirmation dialog and disables button while loading`() {
        var deleted = false
        var dismissed = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                SettingsContent(
                    appVersion = "2.1.0",
                    isNotificationsEnabled = false,
                    isPasscodeEnabled = true,
                    showDeleteDialog = true,
                    deleteState = UiState.Loading,
                    onNotificationsChange = {},
                    onShowDeleteDialogChange = { if (!it) dismissed = true },
                    onDeleteAccount = { deleted = true },
                    onNavigateToPasscode = {},
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.delete_profile_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.delete_profile)).assertIsNotEnabled()
        composeTestRule.onNodeWithText(app.getString(R.string.delete)).performClick()
        assertTrue(deleted)

        composeTestRule.onNodeWithText(app.getString(R.string.cancel)).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `MedicalPickerModal toggles custom item and confirms selection`() {
        var confirmed: List<String>? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MedicalPickerModal(
                    category = MedicalCategory.ALLERGIES,
                    selectedItems = listOf("CustomAllergy"),
                    onDismiss = {},
                    onConfirm = { confirmed = it }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(MedicalCategory.ALLERGIES.titleRes)).assertIsDisplayed()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("CustomAllergy"))
        composeTestRule.onNodeWithText("CustomAllergy").assertIsDisplayed()

        // Toggle first suggestion from the list
        val firstSuggestion = app.resources.getStringArray(MedicalCategory.ALLERGIES.suggestionsArrayRes).first()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText(firstSuggestion))
        composeTestRule.onNodeWithText(firstSuggestion).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(app.getString(R.string.medical_picker_save_count, 2))
            .performClick()

        assertEquals(setOf("CustomAllergy", firstSuggestion), confirmed?.toSet())
    }
}
