package com.misterio.curakid.feature.home

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.halilibo.richtext.commonmark.CommonmarkAstNodeParser
import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.domain.model.LifePeriodAiReport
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
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeFeatureUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun homeContent_populatedState_rendersChildNameCardsAndCallbacks() {
        val vaccineId = UUID.randomUUID()
        val doctorId = UUID.randomUUID()
        val reportId = UUID.randomUUID()
        var clickedVaccine: UUID? = null
        var chatClicked = false

        val vaccine = Event.Vaccine(
            id = vaccineId,
            title = "MMR Dose 1",
            date = LocalDateTime.now().plusDays(3),
            status = EventStatus.PLANNED,
            disease = "Measles",
            doseNumber = 1,
            totalDoses = 2
        )
        val doctorVisit = Event.General(
            id = doctorId,
            title = "Pediatric Checkup",
            type = EventType.DOCTOR,
            date = LocalDateTime.now().plusDays(7),
            status = EventStatus.PLANNED
        )
        val report = LifePeriodAiReport(
            id = reportId,
            childId = UUID.randomUUID(),
            lifePeriodId = UUID.randomUUID(),
            triggerMeasurementId = null,
            reportText = "Healthy growth trajectory.",
            recommendations = "Keep current routine.",
            urgencyScore = 0.1,
            isFallback = false
        )

        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    HomeContent(
                        childName = "Mila",
                        nextVaccination = vaccine,
                        nextDoctorVisit = doctorVisit,
                        upcomingList = listOf(doctorVisit),
                        aiReports = listOf(report),
                        onEventClick = {},
                        onVaccinationClick = { clickedVaccine = it },
                        onShowAllUpcoming = {},
                        onChatClick = { chatClicked = true },
                        onAiReportClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("M").assertIsDisplayed()
        composeRule.onNodeWithText("MMR Dose 1").assertIsDisplayed().performClick()
        assertEquals(vaccineId, clickedVaccine)

        composeRule.onNodeWithContentDescription(app.getString(com.misterio.core.ui.R.string.cd_chat))
            .performClick()
        assertTrue(chatClicked)
    }

    @Test
    fun homeContent_emptyState_rendersGracefullyWithoutCrashing() {
        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    HomeContent(
                        childName = "",
                        nextVaccination = null,
                        nextDoctorVisit = null,
                        upcomingList = emptyList(),
                        aiReports = emptyList(),
                        onEventClick = {},
                        onVaccinationClick = {},
                        onShowAllUpcoming = {},
                        onChatClick = {},
                        onAiReportClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.home_app_name)).assertIsDisplayed()
    }

    @Test
    fun aiReportContent_rendersReportAndRecommendationsMarkdown() {
        val parser = CommonmarkAstNodeParser()
        val reportNode = parser.parse("Growth is steady.")
        val recNode = parser.parse("Continue daily walks.")

        composeRule.setContent {
            CurakidTheme {
                AiReportContent(
                    astNodeReport = reportNode,
                    astNodeRec = recNode
                )
            }
        }

        composeRule.onNodeWithText("Growth is steady.").assertIsDisplayed()
        composeRule.onNodeWithText("Continue daily walks.").assertIsDisplayed()
    }

    @Test
    fun upcomingEventsContent_emptyList_showsEmptyPlaceholder() {
        composeRule.setContent {
            CurakidTheme {
                UpcomingEventsContent(
                    events = emptyList(),
                    onEventClick = {}
                )
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.home_no_upcoming_events)).assertIsDisplayed()
    }

    @Test
    fun upcomingEventsContent_populatedList_rendersAndClicksEvent() {
        val eventId = UUID.randomUUID()
        var clickedEvent: UUID? = null
        val event = Event.General(
            id = eventId,
            title = "Dental Screening",
            type = EventType.DOCTOR,
            date = LocalDateTime.now().plusDays(5),
            status = EventStatus.PLANNED
        )

        composeRule.setContent {
            CurakidTheme {
                UpcomingEventsContent(
                    events = listOf(event),
                    onEventClick = { clickedEvent = it }
                )
            }
        }

        composeRule.onNodeWithText("Dental Screening").assertIsDisplayed().performClick()
        assertEquals(eventId, clickedEvent)
    }

    @Test
    fun vaccinationDetailContent_rendersDetailsAndInvokesBack() {
        var backClicked = false
        val vaccine = Event.Vaccine(
            id = UUID.randomUUID(),
            title = "Polio",
            date = LocalDateTime.now().plusDays(10),
            description = "Oral or inactivated dose",
            status = EventStatus.PLANNED,
            disease = "Poliomyelitis",
            doseNumber = 2,
            totalDoses = 4
        )

        composeRule.setContent {
            CurakidTheme {
                CompositionLocalProvider(LocalScaffoldController provides remember { ScaffoldController() }) {
                    VaccinationDetailContent(
                        vaccination = vaccine,
                        onBack = { backClicked = true }
                    )
                }
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.vaccine_details_title, "Polio")).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.back)).performClick()
        assertTrue(backClicked)
    }
}
