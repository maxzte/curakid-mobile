package com.misterio.curakid.feature.calendar

import androidx.lifecycle.SavedStateHandle
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

internal data class RestoredCalendarState(
    val selectedMonth: LocalDate,
    val selectedDate: LocalDate,
    val isEventSheetOpen: Boolean,
    val eventIdHandled: Boolean,
    val eventForm: EventFormState,
)

internal object CalendarSavedState {
    const val KEY_SELECTED_MONTH = "calendar_selected_month"
    const val KEY_SELECTED_DATE = "calendar_selected_date"
    const val KEY_SHEET_OPEN = "calendar_sheet_open"
    const val KEY_EVENT_ID_HANDLED = "calendar_event_id_handled"
    const val KEY_FORM_ID = "calendar_form_id"
    const val KEY_FORM_TITLE = "calendar_form_title"
    const val KEY_FORM_TYPE = "calendar_form_type"
    const val KEY_FORM_DATE = "calendar_form_date"
    const val KEY_FORM_LOCATION = "calendar_form_location"
    const val KEY_FORM_DESCRIPTION = "calendar_form_description"
    const val KEY_FORM_STATUS = "calendar_form_status"

    fun restore(handle: SavedStateHandle): RestoredCalendarState {
        val defaultDate = LocalDate.now()
        val selectedMonth = handle.get<String>(KEY_SELECTED_MONTH)
            ?.let { raw -> runCatching { LocalDate.parse(raw).withDayOfMonth(1) }.getOrNull() }
            ?: defaultDate.withDayOfMonth(1)
        val selectedDate = handle.get<String>(KEY_SELECTED_DATE)
            ?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() }
            ?: defaultDate
        val formId = handle.get<String>(KEY_FORM_ID)
            ?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
        val formType = handle.get<String>(KEY_FORM_TYPE)
            ?.let { raw -> runCatching { EventType.valueOf(raw) }.getOrNull() }
            ?: EventType.USER
        val formDate = handle.get<String>(KEY_FORM_DATE)
            ?.let { raw -> runCatching { LocalDateTime.parse(raw) }.getOrNull() }
            ?: selectedDate.atStartOfDay()
        val formStatus = handle.get<String>(KEY_FORM_STATUS)
            ?.let { raw -> runCatching { EventStatus.valueOf(raw) }.getOrNull() }
            ?: EventStatus.PLANNED

        return RestoredCalendarState(
            selectedMonth = selectedMonth,
            selectedDate = selectedDate,
            isEventSheetOpen = handle.get<Boolean>(KEY_SHEET_OPEN) ?: false,
            eventIdHandled = handle.get<Boolean>(KEY_EVENT_ID_HANDLED) ?: false,
            eventForm = EventFormState(
                id = formId,
                title = handle.get<String>(KEY_FORM_TITLE).orEmpty(),
                type = formType,
                date = formDate,
                location = handle.get<String>(KEY_FORM_LOCATION),
                description = handle.get<String>(KEY_FORM_DESCRIPTION),
                status = formStatus,
            ),
        )
    }

    fun saveSelectedMonth(handle: SavedStateHandle, month: LocalDate) {
        handle[KEY_SELECTED_MONTH] = month.toString()
    }

    fun saveSelectedDate(handle: SavedStateHandle, date: LocalDate) {
        handle[KEY_SELECTED_DATE] = date.toString()
    }

    fun saveSheetOpen(handle: SavedStateHandle, isOpen: Boolean) {
        handle[KEY_SHEET_OPEN] = isOpen
    }

    fun saveEventIdHandled(handle: SavedStateHandle, handled: Boolean) {
        handle[KEY_EVENT_ID_HANDLED] = handled
    }

    fun saveEventForm(handle: SavedStateHandle, form: EventFormState) {
        handle[KEY_FORM_ID] = form.id?.toString()
        handle[KEY_FORM_TITLE] = form.title
        handle[KEY_FORM_TYPE] = form.type.name
        handle[KEY_FORM_DATE] = form.date.toString()
        handle[KEY_FORM_LOCATION] = form.location
        handle[KEY_FORM_DESCRIPTION] = form.description
        handle[KEY_FORM_STATUS] = form.status.name
    }
}
