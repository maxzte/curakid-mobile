package com.misterio.curakid.notification

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.messaging.RemoteMessage
import com.misterio.core.domain.repository.NotificationRepository
import com.misterio.core.domain.sync.SyncController
import com.misterio.curakid.core.common.AppDataStore
import com.misterio.curakid.core.common.SettingsManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
@Config(sdk = [34], application = Application::class)
class CurakidFirebaseMessagingServiceTest {

    private lateinit var application: Application
    private lateinit var notificationManager: NotificationManager
    private lateinit var notificationRepository: NotificationRepository
    private lateinit var appDataStore: AppDataStore
    private lateinit var settingsManager: SettingsManager
    private lateinit var syncController: SyncController

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        notificationManager =
            application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationRepository = mockk(relaxed = true)
        appDataStore = mockk(relaxed = true)
        settingsManager = mockk(relaxed = true)
        syncController = mockk(relaxed = true)
    }

    @Test
    fun handleFcmTokenRegistered_registersTokenAndPersistsToDataStore() = runTest {
        coEvery { notificationRepository.registerDeviceToken("fcm-token-1") } returns Result.success(Unit)

        handleFcmTokenRegistered("fcm-token-1", notificationRepository, appDataStore)

        coVerify(exactly = 1) { notificationRepository.registerDeviceToken("fcm-token-1") }
        coVerify(exactly = 1) { appDataStore.saveFcmToken("fcm-token-1") }
    }

    @Test
    fun handleIncomingFcmMessage_dataSyncPush_triggersSyncAndPostsNoNotification() = runTest {
        val message = RemoteMessage.Builder("sender@curakid")
            .addData("type", "DATA_SYNC")
            .build()

        handleIncomingFcmMessage(application, message, settingsManager, syncController)

        verify(exactly = 1) { syncController.triggerSync() }
        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun handleIncomingFcmMessage_notificationsDisabled_doesNotPostNotification() = runTest {
        every { settingsManager.isNotificationsEnabled } returns flowOf(false)
        val message = RemoteMessage.Builder("sender@curakid")
            .addData("title", "Alert")
            .addData("body", "Details")
            .build()

        handleIncomingFcmMessage(application, message, settingsManager, syncController)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun handleIncomingFcmMessage_withEventId_cancelsUniqueWorkAndPostsNotification() = runTest {
        every { settingsManager.isNotificationsEnabled } returns flowOf(true)
        var cancelledId: String? = null
        val message = RemoteMessage.Builder("sender@curakid")
            .addData("title", "Vaccine Due")
            .addData("body", "Scheduled tomorrow")
            .addData("eventId", "evt-42")
            .build()

        handleIncomingFcmMessage(
            context = application,
            remoteMessage = message,
            settingsManager = settingsManager,
            syncController = syncController,
            cancelLocalReminder = { cancelledId = it }
        )

        assertEquals("evt-42", cancelledId)
        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        val posted = notifications.first()
        assertEquals(CurakidFirebaseMessagingService.FCM_CHANNEL_ID, posted.channelId)
        assertEquals("Vaccine Due", posted.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Scheduled tomorrow", posted.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun handleIncomingFcmMessage_workManagerThrowsIllegalStateException_stillPostsNotification() = runTest {
        every { settingsManager.isNotificationsEnabled } returns flowOf(true)
        val message = RemoteMessage.Builder("sender@curakid")
            .addData("title", "Still Shown")
            .addData("body", "Even without WorkManager")
            .addData("event_id", "evt-99")
            .build()

        handleIncomingFcmMessage(
            context = application,
            remoteMessage = message,
            settingsManager = settingsManager,
            syncController = syncController,
            cancelLocalReminder = { throw IllegalStateException("WorkManager not initialized") }
        )

        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        assertEquals("Still Shown", notifications.first().extras.getString(Notification.EXTRA_TITLE))
    }
}
