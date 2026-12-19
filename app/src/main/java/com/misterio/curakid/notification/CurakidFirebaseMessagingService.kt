package com.misterio.curakid.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.WorkManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.misterio.core.data.worker.EventNotificationWorker
import com.misterio.core.domain.repository.NotificationRepository
import com.misterio.core.domain.sync.SyncController
import com.misterio.core.domain.util.suspendRunCatching
import com.misterio.curakid.MainActivity
import com.misterio.curakid.R
import com.misterio.curakid.core.common.AppDataStore
import com.misterio.curakid.core.common.SettingsManager
import com.misterio.curakid.core.common.di.IoDispatcher
import com.misterio.curakid.core.common.log.AppLogger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class CurakidFirebaseMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var notificationRepository: NotificationRepository

    @Inject
    lateinit var appDataStore: AppDataStore

    @Inject
    lateinit var settingsManager: SettingsManager

    @Inject
    lateinit var syncController: SyncController

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    private val serviceScopeLazy = lazy { CoroutineScope(SupervisorJob() + ioDispatcher) }
    private val serviceScope: CoroutineScope
        get() = serviceScopeLazy.value

    override fun onRegistered(installationId: String) {
        super.onRegistered(installationId)
        serviceScope.launch {
            handleFcmTokenRegistered(installationId, notificationRepository, appDataStore)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        serviceScope.launch {
            handleIncomingFcmMessage(
                context = applicationContext,
                remoteMessage = remoteMessage,
                settingsManager = settingsManager,
                syncController = syncController
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (serviceScopeLazy.isInitialized()) {
            serviceScopeLazy.value.cancel()
        }
    }

    companion object {
        const val FCM_CHANNEL_ID = "curakid_fcm_channel"
        internal const val TAG = "CurakidFcmService"
    }
}

internal suspend fun handleFcmTokenRegistered(
    installationId: String,
    notificationRepository: NotificationRepository,
    appDataStore: AppDataStore
) {
    suspendRunCatching {
        notificationRepository.registerDeviceToken(installationId)
        appDataStore.saveFcmToken(installationId)
    }
}

internal suspend fun handleIncomingFcmMessage(
    context: Context,
    remoteMessage: RemoteMessage,
    settingsManager: SettingsManager,
    syncController: SyncController,
    cancelLocalReminder: (String) -> Unit = { eventId ->
        WorkManager.getInstance(context).cancelUniqueWork("event_notification_$eventId")
    }
) {
    // Check for silent push sync
    val type = remoteMessage.data["type"]
    if (type == "DATA_SYNC") {
        syncController.triggerSync()
        return
    }

    val isEnabled = settingsManager.isNotificationsEnabled.first()
    if (!isEnabled) {
        return
    }

    val title = remoteMessage.notification?.title
        ?: remoteMessage.data["title"]
        ?: "CuraKid"
    val body = remoteMessage.notification?.body
        ?: remoteMessage.data["body"].orEmpty()

    val eventId = remoteMessage.data[EventNotificationWorker.EXTRA_EVENT_ID]
        ?: remoteMessage.data["eventId"]
        ?: remoteMessage.data["event_id"]

    // Sync with local WorkManager: cancel redundant local reminder if server already delivered push
    if (!eventId.isNullOrBlank()) {
        try {
            cancelLocalReminder(eventId)
        } catch (e: IllegalStateException) {
            AppLogger.w(CurakidFirebaseMessagingService.TAG, "Failed to cancel local reminder for $eventId", e)
        }
    }

    showFcmNotification(context, title, body, remoteMessage.data, eventId)
}

private fun showFcmNotification(
    context: Context,
    title: String,
    body: String,
    data: Map<String, String>,
    eventId: String?
) {
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            CurakidFirebaseMessagingService.FCM_CHANNEL_ID,
            context.getString(R.string.fcm_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.fcm_channel_description)
        }
        notificationManager.createNotificationChannel(channel)
    }

    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        data.forEach { (key, value) ->
            putExtra(key, value)
        }
    }

    val notificationId = eventId?.hashCode() ?: System.currentTimeMillis().toInt()

    val pendingIntent = PendingIntent.getActivity(
        context,
        notificationId,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val smallIcon = context.applicationInfo.icon.takeIf { it != 0 }
        ?: android.R.drawable.ic_dialog_info

    val notification = NotificationCompat.Builder(context, CurakidFirebaseMessagingService.FCM_CHANNEL_ID)
        .setContentTitle(title)
        .setContentText(body)
        .setSmallIcon(smallIcon)
        .setColor(0xFF90CAF9.toInt())
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    notificationManager.notify(notificationId, notification)
}

