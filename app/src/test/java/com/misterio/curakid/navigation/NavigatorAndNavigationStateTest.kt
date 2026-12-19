package com.misterio.curakid.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.misterio.curakid.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class NavigatorAndNavigationStateTest {

    private fun createNavigationState(
        startRoute: NavKey = Route.HomeRoot,
        topLevelRoutes: Set<NavKey> = setOf(
            Route.HomeRoot,
            Route.CalendarRoot.DEFAULT,
            Route.GrowthRoot,
            Route.ProfileRoot
        )
    ): NavigationState {
        val topLevelState = mutableStateOf(startRoute)
        val backStacks = topLevelRoutes.associateWith { route -> NavBackStack<NavKey>(route) }
        return NavigationState(
            startRoute = startRoute,
            topLevelRoute = topLevelState,
            backStacks = backStacks
        )
    }

    @Test
    fun navigate_toTopLevelRoute_switchesTopLevelWithoutDuplicatingStack() {
        val state = createNavigationState()
        val navigator = Navigator(state)

        navigator.navigate(Route.GrowthRoot)

        assertEquals(Route.GrowthRoot, state.topLevelRoute)
        assertEquals(1, state.backStacks[Route.HomeRoot]?.size)
        assertEquals(1, state.backStacks[Route.GrowthRoot]?.size)
    }

    @Test
    fun navigate_toDetailRoute_appendsToActiveTopLevelStack() {
        val state = createNavigationState()
        val navigator = Navigator(state)
        val detail = Route.UpcomingEvents

        navigator.navigate(Route.GrowthRoot)
        navigator.navigate(detail)

        assertEquals(listOf<NavKey>(Route.GrowthRoot, detail), state.backStacks[Route.GrowthRoot]?.toList())
        assertEquals(listOf<NavKey>(Route.HomeRoot), state.backStacks[Route.HomeRoot]?.toList())
    }

    @Test
    fun goBack_whenDetailRouteOnTop_popsDetailAndKeepsTopLevelTab() {
        val state = createNavigationState()
        val navigator = Navigator(state)
        val reportId = UUID.randomUUID()

        navigator.navigate(Route.GrowthRoot)
        navigator.navigate(Route.AiReport(reportId))
        navigator.goBack()

        assertEquals(Route.GrowthRoot, state.topLevelRoute)
        assertEquals(listOf<NavKey>(Route.GrowthRoot), state.backStacks[Route.GrowthRoot]?.toList())
    }

    @Test
    fun goBack_atRootOfNonStartTab_returnsToStartRoute() {
        val state = createNavigationState()
        val navigator = Navigator(state)

        navigator.navigate(Route.ProfileRoot)
        navigator.goBack()

        assertEquals(Route.HomeRoot, state.topLevelRoute)
    }

    @Test(expected = IllegalStateException::class)
    fun goBack_missingStackForTopLevelRoute_throwsIllegalStateException() {
        val state = NavigationState(
            startRoute = Route.HomeRoot,
            topLevelRoute = mutableStateOf<NavKey>(Route.ProfileRoot),
            backStacks = mapOf(Route.HomeRoot to NavBackStack<NavKey>(Route.HomeRoot))
        )
        val navigator = Navigator(state)

        navigator.goBack()
    }

    @Test
    fun getTopLevelRoutesInUse_returnsStartOnlyWhenOnStart_andStartPlusCurrentOtherwise() {
        val state = createNavigationState()

        assertEquals(listOf<NavKey>(Route.HomeRoot), state.getTopLevelRoutesInUse())

        state.topLevelRoute = Route.CalendarRoot.DEFAULT
        assertEquals(
            listOf<NavKey>(Route.HomeRoot, Route.CalendarRoot.DEFAULT),
            state.getTopLevelRoutesInUse()
        )
    }
}
