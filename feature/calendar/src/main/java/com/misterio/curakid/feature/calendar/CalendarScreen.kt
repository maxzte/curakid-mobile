@file:OptIn(ExperimentalMaterial3Api::class)

package com.misterio.curakid.feature.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.daysOfWeek
import com.misterio.core.domain.UiState
import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventType
import com.misterio.core.ui.LocalScaffoldController
import com.misterio.core.ui.TrackFab
import com.misterio.core.ui.components.ErrorView
import com.misterio.core.ui.components.LoadingScreen
import com.misterio.core.ui.components.ScreenHeader
import com.misterio.core.ui.components.SectionHeader
import com.misterio.core.ui.components.rememberListContentPadding
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.core.ui.toDayMonth
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@Composable
fun CalendarScreen(
    eventId: UUID? = null,
    onVaccinationClick: (UUID) -> Unit = {},
    onChatClick: () -> Unit = {},
) {
    val viewModelKey = "$eventId"
    val viewModel: CalendarViewModel = hiltViewModel<CalendarViewModel, CalendarViewModel.Factory>(
        key = viewModelKey
    ) { factory ->
        factory.create(eventId)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scaffoldController = LocalScaffoldController.current
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collectLatest { uiText ->
            scaffoldController.showSnackbar(uiText.asString(context))
        }
    }

    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    when (val state = uiState) {
        is UiState.Loading, UiState.Initial -> LoadingScreen()
        is UiState.Success -> {
            val data = state.data
            CalendarScreenContent(
                childName = data.childName,
                uiState = data,
                onDateSelected = { viewModel.onDateSelected(it) },
                onMonthChanged = { viewModel.onMonthChanged(it) },
                onEventClick = { event ->
                    if (event.type == EventType.VACCINE) {
                        onVaccinationClick(event.id)
                    }
                },
                onEditEvent = { viewModel.onEditEvent(it) },
                onToggleExpand = { viewModel.onToggleExpandEvents() },
                onAddEvent = { viewModel.onOpenEventSheet() },
                onChatClick = onChatClick
            )

            if (data.isEventSheetOpen) {
                ModalBottomSheet(
                    onDismissRequest = { viewModel.onCloseEventSheet() },
                    sheetState = sheetState,
                    containerColor = CurakidTheme.colors.surface,
                    dragHandle = { BottomSheetDefaults.DragHandle() }
                ) {
                    EventCreationSheet(
                        state = data.eventForm,
                        onStateChange = { viewModel.onEventFormChange(it) },
                        onSave = { viewModel.onSaveEvent() },
                        onDelete = { viewModel.onDeleteEvent() }
                    )
                }
            }
        }

        is UiState.Error -> {
            ErrorView(
                error = state.error,
                onRetry = { viewModel.refresh() }
            )
        }
    }
}

@Composable
private fun CalendarScreenContent(
    childName: String,
    uiState: CalendarUiState,
    onDateSelected: (LocalDate) -> Unit,
    onMonthChanged: (LocalDate) -> Unit,
    onEventClick: (Event) -> Unit,
    onEditEvent: (Event) -> Unit,
    onToggleExpand: () -> Unit,
    onAddEvent: () -> Unit,
    modifier: Modifier = Modifier,
    onChatClick: () -> Unit = {}
) {
    val currentMonth = remember(uiState.selectedMonth) { YearMonth.from(uiState.selectedMonth) }
    val startMonth = remember { currentMonth.minusMonths(100) }
    val endMonth = remember { currentMonth.plusMonths(100) }
    val daysOfWeek = remember { daysOfWeek() }
    val locale = LocalConfiguration.current.locales[0]

    val state = rememberCalendarState(
        startMonth = startMonth,
        endMonth = endMonth,
        firstVisibleMonth = currentMonth,
        firstDayOfWeek = daysOfWeek.first()
    )

    TrackFab(
        show = uiState.selectedDate >= LocalDate.now(),
        icon = Icons.Default.Add,
        onClick = onAddEvent
    )

    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleMonth }.collect { month ->
            onMonthChanged(month.yearMonth.atDay(1))
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = CurakidTheme.paddings.medium) + rememberListContentPadding(),
        verticalArrangement = Arrangement.spacedBy(CurakidTheme.paddings.medium),
    ) {
        item {
            ScreenHeader(title = stringResource(R.string.calendar), childName = childName, onChatClick = onChatClick)
        }

        item {
            CalendarMonthCard(
                calendarState = state,
                selectedMonth = uiState.selectedMonth,
                selectedDate = uiState.selectedDate,
                eventTypesByDate = uiState.eventTypesByDate,
                daysOfWeek = daysOfWeek,
                locale = locale,
                onDateSelected = onDateSelected
            )
        }

        item {
            QuickPreview(preview = uiState.quickPreview?.asString())
        }

        if (uiState.vaccinesQuantity > 0) {
            item {
                ProgressSection(
                    completed = uiState.vaccinesDone,
                    total = uiState.vaccinesQuantity,
                )
            }
        }

        item {
            val dateStr = uiState.selectedDate.toDayMonth()
            SectionHeader(
                title = stringResource(R.string.events_on, dateStr).uppercase(),
                actionLabel = "",
                onAction = onAddEvent
            )
        }

        item {
            CalendarEventsSection(
                filteredEvents = uiState.filteredEvents,
                isEventsExpanded = uiState.isEventsExpanded,
                onEventClick = onEventClick,
                onEditEvent = onEditEvent,
                onToggleExpand = onToggleExpand
            )
        }

        item {
            Spacer(Modifier.height(80.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CalendarScreenPreview() {
    CurakidTheme {
        CalendarScreenContent(
            childName = "Богдан",
            uiState = CalendarUiState(
                childName = "Богдан",
                selectedDate = LocalDate.now(),
                selectedMonth = LocalDate.now(),
                filteredEvents = emptyList(),
                allEvents = emptyList()
            ),
            onDateSelected = {},
            onMonthChanged = {},
            onEventClick = {},
            onEditEvent = {},
            onToggleExpand = {},
            onAddEvent = {}
        )
    }
}
