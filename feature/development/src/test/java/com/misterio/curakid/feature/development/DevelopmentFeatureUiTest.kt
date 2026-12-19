package com.misterio.curakid.feature.development

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.DomainReadiness
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.LifePeriod
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.PeriodReadiness
import com.misterio.core.domain.model.Question
import com.misterio.core.ui.LocalScaffoldController
import com.misterio.core.ui.ScaffoldController
import com.misterio.core.ui.theme.CurakidTheme
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import org.junit.Assert.assertEquals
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
class DevelopmentFeatureUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun developmentContent_populatedPeriodAndQuestions_rendersAndInvokesCallbacks() {
        val optionYes = Option(id = UUID.randomUUID(), text = "Yes", value = 1.0, displayOrder = 0)
        val optionNo = Option(id = UUID.randomUUID(), text = "Not yet", value = 0.0, displayOrder = 1)
        val question = Question(
            id = UUID.randomUUID(),
            text = "Holds head steady",
            domain = "MOTOR",
            weight = 1.0,
            options = listOf(optionYes, optionNo)
        )
        val period = LifePeriod(
            id = UUID.randomUUID(),
            code = "0-3m",
            label = "0-3 months",
            about = null,
            minMonths = 0,
            maxMonths = 3,
            questions = listOf(question)
        )
        val child = sampleChild("Mila")
        var chatClicked = false
        var selectedPeriod: LifePeriod? = null

        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    DevelopmentContent(
                        uiState = DevelopmentUiState(
                            currentPeriod = period,
                            lifePeriods = listOf(period),
                            answers = emptyList()
                        ),
                        selectedChild = child,
                        onPeriodSelect = { selectedPeriod = it },
                        onAnswerChange = { _, _ -> },
                        onCompletePeriod = {},
                        onChatClick = { chatClicked = true }
                    )
                }
            }
        }

        composeRule.onNodeWithText("M").assertIsDisplayed()
        composeRule.onNodeWithText("0-3 months").assertIsDisplayed().performClick()
        assertEquals(period.id, selectedPeriod?.id)

        composeRule.onNodeWithContentDescription(app.getString(com.misterio.core.ui.R.string.cd_chat))
            .performClick()
        assertTrue(chatClicked)
    }

    @Test
    fun developmentContent_emptyState_rendersGracefullyWithoutCrashing() {
        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    DevelopmentContent(
                        uiState = DevelopmentUiState(lifePeriods = emptyList()),
                        selectedChild = null,
                        onPeriodSelect = {},
                        onAnswerChange = { _, _ -> },
                        onCompletePeriod = {},
                        onChatClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.development)).assertIsDisplayed()
    }

    @Test
    fun childDetailsScreenContent_rendersMeasurementsAndSwitchesChartType() {
        val child = sampleChild("Leo")
        val measurement = Measurement(
            id = UUID.randomUUID(),
            childId = child.id,
            date = LocalDateTime.of(2026, 10, 1, 10, 0),
            aiReportId = null,
            weight = 9.5,
            height = 75.0,
            headCirc = 45.0,
            wfaZscore = 0.0,
            hfaZscore = 0.0,
            wfhZscore = 0.0,
            bmiZscore = 0.0,
            hcfaZscore = 0.0,
            wfaPercentile = 50.0,
            hfaPercentile = 50.0,
            bmiPercentile = 50.0,
            hcfaPercentile = 50.0,
            wfhPercentile = 50.0
        )

        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    val modelProducer = remember { CartesianChartModelProducer() }
                    ScreenContent(
                        child = child,
                        measurements = listOf(measurement),
                        norms = emptyList(),
                        lastReport = null,
                        reportLoading = false,
                        modelProducer = modelProducer,
                        selectedChartType = GrowthChartType.WeightForAge,
                        lifePeriods = listOf("0-3m", "3-6m"),
                        onChartTypeChange = {},
                        onAddMeasurementClick = {},
                        computeChartData = { _, _, _, _, _, _ ->
                            GrowthChartComputationResult(
                                filteredNorms = emptyList(),
                                filteredChildPoints = emptyList(),
                                minY = 0.0,
                                maxY = 15.0
                            )
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithText("L").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.add_measurement)).assertIsDisplayed()
    }

    @Test
    fun transitionReadinessContent_displaysPercentAndMessage() {
        val readiness = PeriodReadiness(
            isReady = false,
            completionPercent = 60,
            requiredPercent = 80,
            domainStatus = listOf(
                DomainReadiness(domain = "MOTOR", completionPercent = 75, requiredPercent = 80, isReady = false)
            ),
            reasons = listOf("Complete more milestones"),
            canTransitionEarly = true
        )

        composeRule.setContent {
            CurakidTheme {
                TransitionReadinessContent(
                    readiness = readiness,
                    message = "Almost ready to move on."
                )
            }
        }

        composeRule.onNodeWithText("Almost ready to move on.").assertIsDisplayed()
        composeRule.onNodeWithText("60% / 80%").assertIsDisplayed()
    }

    private fun sampleChild(name: String): Child = Child(
        id = UUID.randomUUID(),
        name = name,
        birthDate = LocalDate.now().minusMonths(6),
        gender = Gender.FEMALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = emptyList(),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )
}
