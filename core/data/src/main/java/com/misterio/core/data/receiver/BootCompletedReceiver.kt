package com.misterio.core.data.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.misterio.core.data.mapper.toDomain
import com.misterio.core.database.dao.EventDao
import com.misterio.core.domain.util.EventNotificationScheduler
import com.misterio.curakid.core.common.di.IoDispatcher
import com.misterio.curakid.core.common.log.AppLogger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

private const val TAG = "BootCompletedReceiver"

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var eventDao: EventDao

    @Inject
    lateinit var notificationScheduler: EventNotificationScheduler

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context, intent: Intent) {
        if (!shouldRescheduleForAction(intent.action)) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(ioDispatcher).launch {
            try {
                rescheduleActiveFutureEvents(eventDao, notificationScheduler)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

internal fun shouldRescheduleForAction(action: String?): Boolean =
    action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED

/**
 * Reschedules reminders for all future active events. Cancellation is propagated;
 * any other failure is logged and swallowed so the receiver never crashes the process.
 */
@Suppress("TooGenericExceptionCaught") // Top-level BroadcastReceiver boundary must not crash the process.
internal suspend fun rescheduleActiveFutureEvents(
    eventDao: EventDao,
    notificationScheduler: EventNotificationScheduler
) {
    try {
        val allEvents = eventDao.getAllActiveEvents().first().map { it.toDomain() }
        val now = LocalDateTime.now()
        val futureEvents = allEvents.filter { it.date.isAfter(now) }
        if (futureEvents.isNotEmpty()) {
            notificationScheduler.schedule(futureEvents)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.e(TAG, "Failed to reschedule events on boot", e)
    }
}
