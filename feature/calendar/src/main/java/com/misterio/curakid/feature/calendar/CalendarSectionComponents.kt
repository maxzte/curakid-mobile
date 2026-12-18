package com.misterio.curakid.feature.calendar

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kizitonwose.calendar.compose.CalendarState
import com.kizitonwose.calendar.compose.HorizontalCalendar
import com.kizitonwose.calendar.core.CalendarDay
import com.kizitonwose.calendar.core.DayPosition
import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventType
import com.misterio.core.ui.theme.CurakidTheme
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun CalendarMonthCard(
    calendarState: CalendarState,
    selectedMonth: LocalDate,
    selectedDate: LocalDate,
    eventTypesByDate: Map<LocalDate, List<EventType>>,
    daysOfWeek: List<DayOfWeek>,
    locale: Locale,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val view = LocalView.current

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = CurakidTheme.Radius.xl,
        border = BorderStroke(0.5.dp, CurakidTheme.colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = CurakidTheme.colors.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            CalendarHeader(
                currentMonth = selectedMonth,
                onPreviousMonth = {
                    coroutineScope.launch {
                        calendarState.animateScrollToMonth(
                            calendarState.firstVisibleMonth.yearMonth.minusMonths(1)
                        )
                    }
                },
                onNextMonth = {
                    coroutineScope.launch {
                        calendarState.animateScrollToMonth(
                            calendarState.firstVisibleMonth.yearMonth.plusMonths(1)
                        )
                    }
                },
                onTodayClick = {
                    coroutineScope.launch {
                        onDateSelected(LocalDate.now())
                        calendarState.animateScrollToMonth(YearMonth.now())
                    }
                }
            )

            HorizontalCalendar(
                state = calendarState,
                dayContent = { day ->
                    Day(
                        day = day,
                        isSelected = selectedDate == day.date,
                        eventTypes = eventTypesByDate[day.date] ?: emptyList(),
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onDateSelected(it.date)
                        }
                    )
                },
                monthHeader = {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (dayOfWeek in daysOfWeek) {
                            Text(
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                text = dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                                style = CurakidTheme.typography.labelMedium,
                                color = CurakidTheme.colors.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }
    }
}

@Composable
internal fun CalendarEventsSection(
    filteredEvents: List<Event>,
    isEventsExpanded: Boolean,
    onEventClick: (Event) -> Unit,
    onEditEvent: (Event) -> Unit,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = filteredEvents,
        modifier = modifier,
        transitionSpec = {
            fadeIn(
                animationSpec = tween(300)
            ) togetherWith fadeOut(
                animationSpec = tween(300)
            )
        },
        label = "eventList"
    ) { events ->
        Column(verticalArrangement = Arrangement.spacedBy(CurakidTheme.paddings.medium)) {
            if (events.isEmpty()) {
                EmptyEventState()
            } else {
                val visibleEvents = if (isEventsExpanded) events else events.take(2)

                visibleEvents.forEach { event ->
                    key(event.id) {
                        EventCard(
                            event = event,
                            onClick = { onEventClick(event) },
                            onEditClick = { onEditEvent(event) }
                        )
                    }
                }

                if (!isEventsExpanded && events.size > 2) {
                    TextButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.more_events, events.size - 2))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProgressSection(completed: Int, total: Int, modifier: Modifier = Modifier) {
    val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(800),
        label = "progress"
    )

    Column(modifier = modifier.padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.vaccination_progress),
                style = CurakidTheme.typography.bodySmall
            )
            Text(
                text = "$completed / $total",
                style = CurakidTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = CurakidTheme.colors.primary,
            trackColor = CurakidTheme.colors.outlineVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun Day(
    day: CalendarDay,
    isSelected: Boolean,
    eventTypes: List<EventType>,
    onClick: (CalendarDay) -> Unit
) {
    DayCell(
        date = day.date,
        isSelected = isSelected,
        isCurrentMonth = day.position == DayPosition.MonthDate,
        eventTypes = eventTypes,
        onDateSelected = { onClick(day) }
    )
}
