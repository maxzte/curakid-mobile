package com.misterio.curakid

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import com.misterio.curakid.core.common.PasscodeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MainNavigationSecurityAndTabsTest {

    @Test
    fun `isSensitiveDestination returns true when startDestination is null (fail-closed)`() {
        assertTrue(isSensitiveDestination(startDestination = null, currentEntry = Route.HomeRoot))
        assertTrue(isSensitiveDestination(startDestination = null, currentEntry = null))
    }

    @Test
    fun `isSensitiveDestination returns true when startDestination is Passcode`() {
        assertTrue(
            isSensitiveDestination(
                startDestination = Route.Passcode(PasscodeMode.UNLOCK),
                currentEntry = Route.HomeRoot
            )
        )
    }

    @Test
    fun `isSensitiveDestination returns false for Login and RegisterChild`() {
        assertFalse(isSensitiveDestination(startDestination = Route.Login, currentEntry = Route.HomeRoot))
        assertFalse(isSensitiveDestination(startDestination = Route.RegisterChild, currentEntry = Route.HomeRoot))
    }

    @Test
    fun `isSensitiveDestination checks currentEntry when startDestination is HomeRoot`() {
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.Passcode(PasscodeMode.SETUP)))
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.AiReport(UUID.randomUUID())))
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.Chat))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.HomeRoot))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.CalendarRoot.DEFAULT))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.Settings))
    }

    @Test
    fun `isSensitiveDestination keeps FLAG_SECURE enabled on authenticated routes when passcode is enabled`() {
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.HomeRoot, isPasscodeEnabled = true))
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.Settings, isPasscodeEnabled = true))
        assertTrue(isSensitiveDestination(Route.RegisterChild, Route.HomeRoot, isPasscodeEnabled = true))
        assertFalse(isSensitiveDestination(Route.Login, Route.HomeRoot, isPasscodeEnabled = true))
    }

    @Test
    fun `toBottomTabOrNull maps root routes including parameterized CalendarRoot`() {
        assertEquals(BottomTab.HOME, Route.HomeRoot.toBottomTabOrNull())
        assertEquals(BottomTab.CALENDAR, Route.CalendarRoot.DEFAULT.toBottomTabOrNull())
        assertEquals(BottomTab.CALENDAR, Route.CalendarRoot(eventId = UUID.randomUUID()).toBottomTabOrNull())
        assertEquals(BottomTab.GROWTH, Route.GrowthRoot.toBottomTabOrNull())
        assertEquals(BottomTab.PROFILE, Route.ProfileRoot.toBottomTabOrNull())
        assertNull(Route.Settings.toBottomTabOrNull())
        assertNull(Route.Chat.toBottomTabOrNull())
        assertNull((null as NavKey?).toBottomTabOrNull())
    }

    @Test
    fun `bottomTabOrNull resolves tab from Scene entry metadata even when Scene key is String`() {
        val calendarScene = fakeScene(
            key = "CalendarRoot(eventId=123):class com.misterio.curakid.Route\$CalendarRoot",
            entries = listOf(
                NavEntry(
                    key = Route.CalendarRoot(eventId = UUID.randomUUID()),
                    metadata = BottomTab.CALENDAR.asMetadata()
                ) {}
            )
        )
        val detailsScene = fakeScene(
            key = "Settings:class com.misterio.curakid.Route\$Settings",
            entries = listOf(NavEntry(key = Route.Settings) {})
        )

        assertEquals(BottomTab.CALENDAR, calendarScene.bottomTabOrNull())
        assertNull(detailsScene.bottomTabOrNull())
    }

    private fun fakeScene(key: Any, entries: List<NavEntry<NavKey>>): Scene<NavKey> =
        object : Scene<NavKey> {
            override val key: Any = key
            override val entries: List<NavEntry<NavKey>> = entries
            override val previousEntries: List<NavEntry<NavKey>> = emptyList()
            override val content: @Composable () -> Unit = {}
        }
}
