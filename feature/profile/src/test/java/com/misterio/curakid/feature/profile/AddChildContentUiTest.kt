package com.misterio.curakid.feature.profile

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.Gender
import com.misterio.core.ui.LocalScaffoldController
import com.misterio.core.ui.ScaffoldController
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddChildContentUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `submit button is disabled when form is invalid`() {
        var submitted = false

        composeTestRule.setContent {
            CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                CurakidTheme(dynamicColor = false) {
                    AddChildContent(
                        formState = AddChildFormState(name = "", birthDateMillis = 0L),
                        isLoading = false,
                        onNameChange = {},
                        onBirthDateChange = {},
                        onGenderChange = {},
                        onPrematureChange = {},
                        onGestationalWeeksChange = {},
                        onCategoryItemsChange = { _, _ -> },
                        onSubmit = { submitted = true },
                        onBack = {},
                    )
                }
            }
        }

        val saveText = app.getString(R.string.save)
        composeTestRule.onNodeWithText(saveText)
            .performScrollTo()
            .assertIsNotEnabled()
        assertEquals(false, submitted)
    }

    @Test
    fun `submit button is enabled when form is valid and invokes onSubmit`() {
        var submitted = false
        val birthMillis = LocalDate.of(2024, 5, 1)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                CurakidTheme(dynamicColor = false) {
                    AddChildContent(
                        formState = AddChildFormState(
                            name = "Марія",
                            birthDateMillis = birthMillis,
                            gender = Gender.FEMALE,
                        ),
                        isLoading = false,
                        onNameChange = {},
                        onBirthDateChange = {},
                        onGenderChange = {},
                        onPrematureChange = {},
                        onGestationalWeeksChange = {},
                        onCategoryItemsChange = { _, _ -> },
                        onSubmit = { submitted = true },
                        onBack = {},
                    )
                }
            }
        }

        val saveText = app.getString(R.string.save)
        composeTestRule.onNodeWithText(saveText)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        assertTrue(submitted)
    }

    @Test
    fun `clicking premature row invokes onPrematureChange and premature state displays weeks field`() {
        var prematureToggled: Boolean? = null

        composeTestRule.setContent {
            CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                CurakidTheme(dynamicColor = false) {
                    AddChildContent(
                        formState = AddChildFormState(isPremature = true, gestationalWeeks = 15),
                        isLoading = false,
                        onNameChange = {},
                        onBirthDateChange = {},
                        onGenderChange = {},
                        onPrematureChange = { prematureToggled = it },
                        onGestationalWeeksChange = {},
                        onCategoryItemsChange = { _, _ -> },
                        onSubmit = {},
                        onBack = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.add_child_birth_week))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.add_child_gestational_weeks_error))
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText(app.getString(R.string.add_child_preterm))
            .performScrollTo()
            .performClick()
        assertEquals(false, prematureToggled)
    }
}
