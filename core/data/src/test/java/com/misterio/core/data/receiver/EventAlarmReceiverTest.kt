package com.misterio.core.data.receiver

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.data.R
import com.misterio.curakid.core.common.SettingsManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventAlarmReceiverTest {

    private lateinit var application: Application
    private lateinit var notificationManager: NotificationManager
    private lateinit var settingsManager: SettingsManager

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        notificationManager =
            application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        settingsManager = mockk(relaxed = true)
    }

    @Test
    fun processEventAlarm_notificationsEnabledAndPermissionGranted_postsNotificationWithExtras() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        every { settingsManager.isNotificationsEnabled } returns flowOf(true)

        val intent = Intent().apply {
            putExtra(EventAlarmReceiver.EXTRA_EVENT_ID, "evt-123")
            putExtra(EventAlarmReceiver.EXTRA_EVENT_TITLE, "Pediatric Checkup")
            putExtra(EventAlarmReceiver.EXTRA_EVENT_DESCRIPTION, "Tomorrow at 10:00")
        }

        processEventAlarm(application, intent, settingsManager)

        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        val posted = notifications.first()
        assertEquals(EventAlarmReceiver.CHANNEL_ID, posted.channelId)
        assertEquals("Pediatric Checkup", posted.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Tomorrow at 10:00", posted.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun processEventAlarm_missingTitle_usesDefaultTitleResource() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        every { settingsManager.isNotificationsEnabled } returns flowOf(true)

        val intent = Intent().apply {
            putExtra(EventAlarmReceiver.EXTRA_EVENT_ID, "evt-default")
            putExtra(EventAlarmReceiver.EXTRA_EVENT_DESCRIPTION, "Reminder body")
        }

        processEventAlarm(application, intent, settingsManager)

        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        val expectedTitle = application.getString(R.string.event_default_title)
        assertEquals(expectedTitle, notifications.first().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun processEventAlarm_notificationsDisabled_doesNotPostNotification() = runTest {
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        every { settingsManager.isNotificationsEnabled } returns flowOf(false)

        val intent = Intent().apply {
            putExtra(EventAlarmReceiver.EXTRA_EVENT_ID, "evt-disabled")
            putExtra(EventAlarmReceiver.EXTRA_EVENT_TITLE, "Hidden Event")
        }

        processEventAlarm(application, intent, settingsManager)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun processEventAlarm_missingPostNotificationsPermissionOnApi34_doesNotPostAndDoesNotThrow() = runTest {
        shadowOf(application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        every { settingsManager.isNotificationsEnabled } returns flowOf(true)

        val intent = Intent().apply {
            putExtra(EventAlarmReceiver.EXTRA_EVENT_ID, "evt-noperm")
            putExtra(EventAlarmReceiver.EXTRA_EVENT_TITLE, "Blocked Event")
        }

        processEventAlarm(application, intent, settingsManager)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }
}
