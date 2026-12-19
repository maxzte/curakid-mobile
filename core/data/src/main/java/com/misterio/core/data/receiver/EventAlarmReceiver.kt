package com.misterio.core.data.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.misterio.core.data.R
import com.misterio.curakid.core.common.SettingsManager
import com.misterio.curakid.core.common.di.IoDispatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class EventAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var settingsManager: SettingsManager

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(ioDispatcher).launch {
            try {
                processEventAlarm(context, intent, settingsManager)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "event_reminders_channel"
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_EVENT_TITLE = "extra_event_title"
        const val EXTRA_EVENT_DESCRIPTION = "extra_event_description"
    }
}

internal suspend fun processEventAlarm(
    context: Context,
    intent: Intent,
    settingsManager: SettingsManager
) {
    val title = intent.getStringExtra(EventAlarmReceiver.EXTRA_EVENT_TITLE)
        ?: context.getString(R.string.event_default_title)
    val description = intent.getStringExtra(EventAlarmReceiver.EXTRA_EVENT_DESCRIPTION).orEmpty()
    val eventId = intent.getStringExtra(EventAlarmReceiver.EXTRA_EVENT_ID)

    val isEnabled = settingsManager.isNotificationsEnabled.first()
    if (isEnabled) {
        showEventAlarmNotification(context, title, description, eventId)
    }
}

private fun showEventAlarmNotification(
    context: Context,
    title: String,
    message: String,
    eventId: String?
) {
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val channel = NotificationChannel(
        EventAlarmReceiver.CHANNEL_ID,
        context.getString(R.string.event_reminder_channel_name),
        NotificationManager.IMPORTANCE_HIGH
    ).apply {
        description = context.getString(R.string.event_reminder_channel_description)
        enableVibration(true)
        enableLights(true)
    }
    notificationManager.createNotificationChannel(channel)

    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
        putExtra(EventAlarmReceiver.EXTRA_EVENT_ID, eventId)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    val pendingIntent = PendingIntent.getActivity(
        context,
        eventId.hashCode(),
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val smallIcon = context.applicationInfo.icon.takeIf { it != 0 }
        ?: android.R.drawable.ic_dialog_info

    val notification = NotificationCompat.Builder(context, EventAlarmReceiver.CHANNEL_ID)
        .setContentTitle(title)
        .setContentText(message)
        .setSmallIcon(smallIcon)
        .setColor(0xFF90CAF9.toInt())
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    try {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationManager.notify(eventId?.hashCode() ?: System.currentTimeMillis().toInt(), notification)
        }
    } catch (_: SecurityException) {
    }
}
