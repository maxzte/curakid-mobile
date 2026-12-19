package com.misterio.curakid.feature.development

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.Measurement
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DevelopmentMeasurementUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private val sampleChild = Child(
        id = UUID.randomUUID(),
        name = "Taras",
        birthDate = LocalDate.of(2025, 6, 1),
        gender = Gender.MALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = emptyList(),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    private val sampleMeasurement = Measurement(
        id = UUID.randomUUID(),
        childId = sampleChild.id,
        date = LocalDateTime.of(2026, 12, 1, 9, 0),
        aiReportId = null,
        weight = 10.5,
        height = 80.0,
        headCirc = 46.5,
        wfaZscore = 0.2,
        hfaZscore = 0.1,
        wfhZscore = 0.0,
        bmiZscore = 0.3,
        hcfaZscore = -0.1,
        wfaPercentile = 58.0,
        hfaPercentile = 54.0,
        wfhPercentile = 50.0,
        bmiPercentile = 62.0,
        hcfaPercentile = 46.0,
        isSynced = false
    )

    @Test
    fun `MeasurementItem displays values and unsynced icon`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MeasurementItem(measurement = sampleMeasurement)
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.weight)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.height)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.head_circumference)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.not_synced)).assertIsDisplayed()
    }

    @Test
    fun `MeasurementDetailsCard displays weight height bmi and head circ`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MeasurementDetailsCard(
                    measurement = sampleMeasurement,
                    child = sampleChild,
                    selectedChartType = GrowthChartType.WeightForAge
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.measurement_details)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.detail_bmi)).assertIsDisplayed()
        composeTestRule.onNodeWithText("16.41").assertIsDisplayed()
    }

    @Test
    fun `PeriodSummaryCard shows great title when no issues`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PeriodSummaryCard(
                    summary = MilestoneSummary(
                        totalQuestions = 10,
                        answeredYes = 8,
                        answeredPartial = 2,
                        answeredNo = 0
                    )
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.summary_great_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText("8").assertIsDisplayed()
        composeTestRule.onNodeWithText("2").assertIsDisplayed()
        composeTestRule.onNodeWithText("0").assertIsDisplayed()
    }

    @Test
    fun `PeriodSummaryCard shows attention title when answeredNo is positive`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PeriodSummaryCard(
                    summary = MilestoneSummary(
                        totalQuestions = 5,
                        answeredYes = 3,
                        answeredPartial = 1,
                        answeredNo = 1
                    )
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.summary_attention_title)).assertIsDisplayed()
    }

    @Test
    fun `MeasurementActionSelectionSheet invokes weight height and head circ callbacks`() {
        var weightHeightClicked = false
        var headCircClicked = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MeasurementActionSelectionSheet(
                    onDismiss = {},
                    onWeightHeightClick = { weightHeightClicked = true },
                    onHeadCircClick = { headCircClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.measurement_weight_and_height)).performClick()
        composeTestRule.onNodeWithText(app.getString(R.string.measurement_head_circ)).performClick()

        assertTrue(weightHeightClicked)
        assertTrue(headCircClicked)
    }
}
