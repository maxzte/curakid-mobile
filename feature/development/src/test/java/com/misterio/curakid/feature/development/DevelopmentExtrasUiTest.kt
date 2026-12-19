package com.misterio.curakid.feature.development

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.LifePeriod
import com.misterio.core.domain.model.LifePeriodDescription
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.model.Milestones
import com.misterio.core.domain.model.PeriodReadiness
import com.misterio.core.ui.theme.CurakidTheme
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerVisibilityListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class DevelopmentExtrasUiTest {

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
        isSynced = true
    )

    @Test
    fun `NormStatus handles null, within norm, and out of range`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                NormStatus(value = 10f, normRange = null)
                NormStatus(value = 10f, normRange = 8f..12f)
                NormStatus(value = 15f, normRange = 8f..12f)
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.norm_within)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.norm_out_of_range)).assertIsDisplayed()
    }

    @Test
    fun `MeasurementInputSection displays formatted value and norm badge`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MeasurementInputSection(
                    title = "Weight",
                    unit = "kg",
                    wholeValue = 10.0,
                    onWholeChange = {},
                    decimalValue = 0.5,
                    onDecimalChange = {},
                    range = 0f..30f,
                    normRange = 8f..12f
                )
            }
        }

        composeTestRule.onNodeWithText("Weight").assertIsDisplayed()
        composeTestRule.onNodeWithText("10.5 kg").assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.norm_within)).assertIsDisplayed()
    }

    @Test
    fun `AddMeasurementBottomSheet saves directly when within norm`() {
        var savedWeight: Double? = -1.0
        var savedHeight: Double? = -1.0

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AddMeasurementBottomSheet(
                    child = sampleChild,
                    initialWeight = 10.4,
                    initialHeight = 78.2,
                    weightNorm = 8f..12f,
                    heightNorm = 70f..85f,
                    onDismiss = {},
                    onDoneClick = { w, h ->
                        savedWeight = w
                        savedHeight = h
                    }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.done))
            .performScrollTo()
            .performClick()

        assertEquals(10.4, savedWeight ?: -1.0, 0.01)
        assertEquals(78.2, savedHeight ?: -1.0, 0.01)
    }

    @Test
    fun `AddMeasurementBottomSheet shows confirmation dialog when out of norm`() {
        var savedWeight: Double? = null
        var savedHeight: Double? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AddMeasurementBottomSheet(
                    child = sampleChild,
                    initialWeight = 20.0,
                    initialHeight = 78.0,
                    weightNorm = 8f..12f,
                    heightNorm = 70f..85f,
                    onDismiss = {},
                    onDoneClick = { w, h ->
                        savedWeight = w
                        savedHeight = h
                    }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.done))
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithText(app.getString(R.string.measurements_out_of_norm_title))
            .assertIsDisplayed()
        assertNull(savedWeight)

        composeTestRule.onNodeWithText(app.getString(com.misterio.core.ui.R.string.action_confirm))
            .performClick()

        assertEquals(20.0, savedWeight ?: -1.0, 0.01)
        assertEquals(78.0, savedHeight ?: -1.0, 0.01)
    }

    @Test
    fun `AddHeadCircBottomSheet saves directly when within norm and warns when out`() {
        var saved: Double? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AddHeadCircBottomSheet(
                    childName = sampleChild.name,
                    prevHeadCirc = 45.5,
                    normRange = 42f..48f,
                    onDismiss = {},
                    onDoneClick = { saved = it }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.done))
            .performClick()
        assertEquals(45.5, saved ?: -1.0, 0.01)
    }

    @Test
    fun `AddHeadCircBottomSheet shows confirmation dialog when out of norm`() {
        var saved: Double? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                AddHeadCircBottomSheet(
                    childName = sampleChild.name,
                    prevHeadCirc = 55.0,
                    normRange = 42f..48f,
                    onDismiss = {},
                    onDoneClick = { saved = it }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.done)).performClick()
        composeTestRule.onNodeWithText(app.getString(R.string.head_circ_out_of_norm_title))
            .assertIsDisplayed()
        assertNull(saved)

        composeTestRule.onNodeWithText(app.getString(com.misterio.core.ui.R.string.action_confirm))
            .performClick()
        assertEquals(55.0, saved ?: -1.0, 0.01)
    }

    @Test
    fun `PeriodTimeline displays periods and handles selection`() {
        val p1 = LifePeriod(UUID.randomUUID(), "0-3m", "0-3 m", null, 0, 3, emptyList())
        val p2 = LifePeriod(UUID.randomUUID(), "4-6m", "4-6 m", null, 4, 6, emptyList())
        var selected: LifePeriod? = null

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PeriodTimeline(
                    periods = listOf(p1, p2),
                    selectedId = p1.id,
                    onSelect = { selected = it }
                )
            }
        }

        composeTestRule.onNodeWithText("0-3 m").assertIsDisplayed()
        composeTestRule.onNodeWithText("4-6 m").performClick()
        assertEquals(p2.id, selected?.id)
    }

    @Test
    fun `PeriodProgressRow renders both readiness and summary fallback`() {
        val summary = MilestoneSummary(totalQuestions = 10, answeredYes = 5, answeredPartial = 2, answeredNo = 1)
        val readiness = PeriodReadiness(
            isReady = true,
            completionPercent = 80,
            requiredPercent = 70,
            domainStatus = emptyList(),
            reasons = emptyList(),
            canTransitionEarly = false
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PeriodProgressRow(periodLabel = "Period A", summary = summary, readiness = readiness)
                PeriodProgressRow(periodLabel = "Period B", summary = summary, readiness = null)
            }
        }

        composeTestRule.onNodeWithText("Period A").assertIsDisplayed()
        composeTestRule.onNodeWithText("80%").assertIsDisplayed()
        composeTestRule.onNodeWithText("Period B").assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.timeline_completed_count, 8, 10))
            .assertIsDisplayed()
    }

    @Test
    fun `PeriodDescriptionCard renders milestones and tips`() {
        val description = LifePeriodDescription(
            title = "Growth Spurt",
            subtitle = "Active exploration phase",
            milestones = Milestones(
                movement = "Sits independently",
                speech = "Babbles syllables",
                cognition = "Tracks moving objects"
            ),
            tips = listOf("Read aloud daily", "Offer safe grasping toys")
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                PeriodDescriptionCard(description = null)
                PeriodDescriptionCard(
                    description = LifePeriodDescription("", "", Milestones("", "", ""), emptyList())
                )
                PeriodDescriptionCard(description = description)
            }
        }

        composeTestRule.onNodeWithText("Growth Spurt").assertIsDisplayed()
        composeTestRule.onNodeWithText("Active exploration phase").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sits independently").assertIsDisplayed()
        composeTestRule.onNodeWithText("Babbles syllables").assertIsDisplayed()
        composeTestRule.onNodeWithText("Tracks moving objects").assertIsDisplayed()
        composeTestRule.onNodeWithText("Read aloud daily").assertIsDisplayed()
        composeTestRule.onNodeWithText("Offer safe grasping toys").assertIsDisplayed()
    }

    @Test
    fun `EmptyMeasurementsState and GrowthChartCard empty and loading states render`() {
        val producer = CartesianChartModelProducer()
        val listener = object : CartesianMarkerVisibilityListener {}

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                EmptyMeasurementsState()
                GrowthChartCard(
                    chartData = emptyList(),
                    selectedChartType = GrowthChartType.WeightForAge,
                    chartReady = false,
                    chartRangeY = null,
                    hasNormsDrawn = false,
                    modelProducer = producer,
                    markerVisibilityListener = listener
                )
                GrowthChartCard(
                    chartData = listOf(sampleMeasurement),
                    selectedChartType = GrowthChartType.HeightForAge,
                    chartReady = false,
                    chartRangeY = null,
                    hasNormsDrawn = false,
                    modelProducer = producer,
                    markerVisibilityListener = listener
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.empty_measurements_history)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.no_data_yet)).assertIsDisplayed()
    }
}
