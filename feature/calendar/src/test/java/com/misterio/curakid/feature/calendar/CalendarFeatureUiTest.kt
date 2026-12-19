package com.misterio.curakid.feature.calendar

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.daysOfWeek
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarFeatureUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleEvent(
        title: String,
        type: EventType = EventType.DOCTOR
    ): Event.General = Event.General(
        id = UUID.randomUUID(),
        title = title,
        type = type,
        date = LocalDateTime.of(2026, 12, 20, 10, 30),
        description = "Checkup",
        status = EventStatus.PLANNED,
        location = "Clinic A"
    )

    @Test
    fun `CalendarHeader triggers previous next and today callbacks`() {
        var prev = false
        var next = false
        var today = false

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                CalendarHeader(
                    currentMonth = LocalDate.of(2026, 12, 1),
                    onPreviousMonth = { prev = true },
                    onNextMonth = { next = true },
                    onTodayClick = { today = true }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.cd_previous_month)).performClick()
        composeTestRule.onNodeWithContentDescription(app.getString(R.string.cd_next_month)).performClick()
        composeTestRule.onNodeWithText(LocalDate.now().dayOfMonth.toString()).performClick()

        assertTrue(prev)
        assertTrue(next)
        assertTrue(today)
    }

    @Test
    fun `DayCell invokes callback only when in current month`() {
        var clicked: LocalDate? = null
        val target = LocalDate.of(2026, 12, 15)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                DayCell(
                    date = target,
                    isSelected = true,
                    isCurrentMonth = true,
                    eventTypes = listOf(EventType.VACCINE, EventType.DOCTOR),
                    onDateSelected = { clicked = it }
                )
            }
        }

        composeTestRule.onNodeWithText("15").performClick()
        assertEquals(target, clicked)
    }

    @Test
    fun `CalendarEventsSection shows empty state when no events`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                CalendarEventsSection(
                    filteredEvents = emptyList(),
                    isEventsExpanded = false,
                    onEventClick = {},
                    onEditEvent = {},
                    onToggleExpand = {}
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.no_events_on_this_day)).assertIsDisplayed()
    }

    @Test
    fun `CalendarEventsSection collapses beyond two events and expands on click`() {
        var expandedClicked = false
        val events = listOf(
            sampleEvent("Pediatrician"),
            sampleEvent("Dental check"),
            sampleEvent("Blood test")
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                CalendarEventsSection(
                    filteredEvents = events,
                    isEventsExpanded = false,
                    onEventClick = {},
                    onEditEvent = {},
                    onToggleExpand = { expandedClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Pediatrician").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dental check").assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.more_events, 1)).performClick()
        assertTrue(expandedClicked)
    }

    @Test
    fun `ProgressSection renders vaccination progress fraction`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ProgressSection(completed = 4, total = 10)
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.vaccination_progress)).assertIsDisplayed()
        composeTestRule.onNodeWithText("4 / 10").assertIsDisplayed()
    }

    @Test
    fun `QuickPreview displays preview text when non-null`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                QuickPreview(preview = "MMR Vaccine tomorrow")
            }
        }

        composeTestRule.onNodeWithText("MMR Vaccine tomorrow").assertIsDisplayed()
    }

    @Test
    fun `CalendarMonthCard renders calendar grid and weekday headers`() {
        val month = LocalDate.of(2026, 12, 1)

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                val state = rememberCalendarState(
                    startMonth = YearMonth.from(month).minusMonths(1),
                    endMonth = YearMonth.from(month).plusMonths(1),
                    firstVisibleMonth = YearMonth.from(month),
                    firstDayOfWeek = daysOfWeek().first()
                )
                CalendarMonthCard(
                    calendarState = state,
                    selectedMonth = month,
                    selectedDate = month,
                    eventTypesByDate = mapOf(month to listOf(EventType.VACCINE)),
                    daysOfWeek = daysOfWeek(),
                    locale = Locale.US,
                    onDateSelected = {}
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.cd_next_month)).assertIsDisplayed()
    }

    @Test
    fun `EventCreationSheet create mode shows location for DOCTOR and saves`() {
        var updatedState: EventFormState? = null
        var saved = false
        val initial = EventFormState(
            id = null,
            title = "",
            type = EventType.DOCTOR,
            date = LocalDateTime.of(2026, 12, 22, 9, 0),
            status = EventStatus.PLANNED
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                EventCreationSheet(
                    state = initial,
                    onStateChange = { updatedState = it },
                    onSave = { saved = true },
                    onDelete = {}
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.create_event)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.location)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.title)).performTextInput("Visit")
        assertEquals("Visit", updatedState?.title)

        composeTestRule.onNodeWithText(app.getString(R.string.create)).performScrollTo().performClick()
        assertTrue(saved)
    }

    @Test
    fun `EventCreationSheet edit mode toggles done status and triggers delete`() {
        var updatedState: EventFormState? = null
        var deleted = false
        val initial = EventFormState(
            id = UUID.randomUUID(),
            title = "Routine Visit",
            type = EventType.USER,
            date = LocalDateTime.of(2026, 12, 22, 9, 0),
            status = EventStatus.PLANNED
        )

        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                EventCreationSheet(
                    state = initial,
                    onStateChange = { updatedState = it },
                    onSave = {},
                    onDelete = { deleted = true }
                )
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.edit_event)).assertIsDisplayed()
        composeTestRule.onNode(isToggleable()).performClick()
        assertEquals(EventStatus.DONE, updatedState?.status)

        composeTestRule.onNodeWithText(app.getString(R.string.delete)).performScrollTo().performClick()
        assertTrue(deleted)
    }
}
