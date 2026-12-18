package com.misterio.curakid

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.Scene
import com.misterio.core.domain.util.UUIDSerializer
import com.misterio.curakid.core.common.PasscodeMode
import kotlinx.serialization.Serializable
import java.util.UUID


@Serializable
sealed interface Route : NavKey {
    // Auth
    @Serializable
    data object Login : Route

    @Serializable
    data object ForgotPassword : Route

    @Serializable
    data object SignUp : Route

    @Serializable
    data class VerifyEmail(val email: String) : Route

    @Serializable
    data object RegisterChild : Route

    // Tabs (Roots)
    @Serializable
    data object HomeRoot : Route

    @Serializable
    data class CalendarRoot(
        @Serializable(UUIDSerializer::class) val eventId: UUID? = null
    ) : Route {
        companion object {
            val DEFAULT = CalendarRoot()
        }
    }

    @Serializable
    data class EventDetails(
        @Serializable(UUIDSerializer::class) val eventId: UUID
    ) : Route

    @Serializable
    data object GrowthRoot : Route

    @Serializable
    data object ProfileRoot : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data class VaccinationDetail(@Serializable(UUIDSerializer::class) val id: UUID) : Route

    @Serializable
    data object UpcomingEvents : Route

    // Details (Growth Stack)
    @Serializable
    data object AddChild : Route

    @Serializable
    data class ChildDetails(val lifePeriods: List<String>) : Route

    @Serializable
    data class AiReport(@Serializable(UUIDSerializer::class) val reportId: UUID) : Route

    @Serializable
    data object Chat : Route

    @Serializable
    data class LegalDocument(val url: String, val title: String) : Route

    @Serializable
    data class Passcode(val mode: PasscodeMode) : Route
}

internal fun NavKey?.toBottomTabOrNull(): BottomTab? = when (this) {
    Route.HomeRoot -> BottomTab.HOME
    is Route.CalendarRoot -> BottomTab.CALENDAR
    Route.GrowthRoot -> BottomTab.GROWTH
    Route.ProfileRoot -> BottomTab.PROFILE
    else -> null
}

private object BottomTabKey : NavMetadataKey<BottomTab>

internal fun BottomTab.asMetadata(): Map<String, Any> = metadata {
    put(BottomTabKey, this@asMetadata)
}

internal fun Scene<NavKey>.bottomTabOrNull(): BottomTab? =
    entries.lastOrNull()?.metadata?.get(BottomTabKey)

enum class BottomTab(
    val icon: ImageVector,
    @param:StringRes val labelRes: Int,
    val root: Route,
) {
    HOME(Icons.Default.Home, labelRes = R.string.nav_home, Route.HomeRoot),
    CALENDAR(Icons.Default.CalendarMonth, labelRes = R.string.nav_calendar, Route.CalendarRoot.DEFAULT),
    GROWTH(Icons.Default.Timeline, labelRes = R.string.nav_growth, Route.GrowthRoot),
    PROFILE(Icons.Default.AccountCircle, labelRes = R.string.nav_profile, Route.ProfileRoot)
}
