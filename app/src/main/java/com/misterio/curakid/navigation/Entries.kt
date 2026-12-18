@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.misterio.curakid.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.misterio.curakid.BottomTab
import com.misterio.curakid.BuildConfig
import com.misterio.curakid.Route
import com.misterio.curakid.asMetadata
import com.misterio.curakid.core.common.PasscodeMode
import com.misterio.curakid.feature.calendar.CalendarScreen
import com.misterio.curakid.feature.calendar.EventDetailsSheet
import com.misterio.curakid.feature.chat.ChatScreen
import com.misterio.curakid.feature.development.ChildDetailsScreen
import com.misterio.curakid.feature.development.DevelopmentScreen
import com.misterio.curakid.feature.home.AiReportScreen
import com.misterio.curakid.feature.home.HomeScreen
import com.misterio.curakid.feature.home.UpcomingEventsScreen
import com.misterio.curakid.feature.home.VaccinationDetailScreen
import com.misterio.curakid.feature.profile.AddChildScreen
import com.misterio.curakid.feature.profile.ProfileScreen
import com.misterio.curakid.feature.profile.SettingsScreen
import java.util.UUID

fun EntryProviderScope<NavKey>.homeEntry(
    onEventClick: (UUID) -> Unit,
    onVaccinationClick: (UUID) -> Unit,
    onShowAllUpcoming: () -> Unit,
    onChatClick: () -> Unit,
    onAiReportClick: (UUID) -> Unit,
    onBack: () -> Unit,
) {
    entry<Route.HomeRoot>(metadata = BottomTab.HOME.asMetadata()) {
        HomeScreen(
            onEventClick = onEventClick,
            onVaccinationClick = onVaccinationClick,
            onShowAllUpcoming = onShowAllUpcoming,
            onChatClick = onChatClick,
            onAiReportClick = onAiReportClick
        )
    }
    entry<Route.VaccinationDetail> { key ->
        VaccinationDetailScreen(
            vaccineEventId = key.id,
            onBack = onBack,
        )
    }
    entry<Route.UpcomingEvents> {
        UpcomingEventsScreen(
            onEventClick = onEventClick,
            onBack = onBack,
        )
    }
}

fun EntryProviderScope<NavKey>.calendarEntry(
    onVaccinationClick: (UUID) -> Unit,
    onChatClick: () -> Unit,
) {
    entry<Route.CalendarRoot>(metadata = BottomTab.CALENDAR.asMetadata()) { key ->
        CalendarScreen(
            eventId = key.eventId,
            onVaccinationClick = onVaccinationClick,
            onChatClick = onChatClick
        )
    }
}

fun EntryProviderScope<NavKey>.profileEntry(
    onAddChild: () -> Unit,
    onSettingsOpen: () -> Unit,
    onBack: () -> Unit,
    onNavigateToPasscode: (PasscodeMode) -> Unit,
) {
    entry<Route.ProfileRoot>(metadata = BottomTab.PROFILE.asMetadata()) {
        ProfileScreen(
            onAddChild = onAddChild,
            onSettingsOpen = onSettingsOpen
        )
    }
    entry<Route.Settings> {
        SettingsScreen(
            appVersion = BuildConfig.VERSION_NAME,
            onBack = onBack,
            onNavigateToPasscode = onNavigateToPasscode
        )
    }
    entry<Route.AddChild> {
        AddChildScreen(onBack = onBack)
    }
}

fun EntryProviderScope<NavKey>.growthEntry(
    onAddMeasurements: (List<String>) -> Unit,
    onBack: () -> Unit,
    onChatClick: () -> Unit,
) {
    entry<Route.GrowthRoot>(metadata = BottomTab.GROWTH.asMetadata()) {
        DevelopmentScreen(
            onAddMeasurements = { lifePeriods ->
                onAddMeasurements(lifePeriods)
            },
            onChatClick = onChatClick
        )
    }
    entry<Route.ChildDetails> {
        ChildDetailsScreen(
            lifePeriods = it.lifePeriods
        )
    }
    entry<Route.AiReport> { key ->
        AiReportScreen(
            reportId = key.reportId,
            onBack = onBack
        )
    }
}

fun EntryProviderScope<NavKey>.commonEntries(
    onBack: () -> Unit
) {
    entry<Route.EventDetails>(
        metadata = BottomSheetSceneStrategy.bottomSheet()
    ) { key ->
        EventDetailsSheet(
            eventId = key.eventId,
            onDismiss = onBack
        )
    }
    entry<Route.Chat> {
        ChatScreen(
            onBack = onBack
        )
    }
}
