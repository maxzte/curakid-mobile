package com.misterio.core.data.receiver

import android.content.Intent
import com.misterio.core.database.dao.EventDao
import com.misterio.core.database.entity.EventEntity
import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.domain.util.EventNotificationScheduler
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BootCompletedReceiverTest {

    private val eventDao: EventDao = mockk(relaxed = true)
    private val notificationScheduler: EventNotificationScheduler = mockk(relaxed = true)

    @Test
    fun shouldRescheduleForAction_handlesBootAndPackageReplacedOnly() {
        assertTrue(shouldRescheduleForAction(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(shouldRescheduleForAction(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(shouldRescheduleForAction(Intent.ACTION_AIRPLANE_MODE_CHANGED))
        assertFalse(shouldRescheduleForAction(null))
    }

    @Test
    fun rescheduleActiveFutureEvents_schedulesOnlyFutureEvents() = runTest {
        val pastEvent = sampleEventEntity(
            title = "Past checkup",
            date = LocalDateTime.now().minusHours(2)
        )
        val futureEvent = sampleEventEntity(
            title = "Future checkup",
            date = LocalDateTime.now().plusHours(2)
        )
        every { eventDao.getAllActiveEvents() } returns flowOf(listOf(pastEvent, futureEvent))

        rescheduleActiveFutureEvents(eventDao, notificationScheduler)

        coVerify(exactly = 1) {
            notificationScheduler.schedule(match<List<Event>> { events ->
                events.size == 1 && events.first().id == futureEvent.id
            })
        }
        coVerify(exactly = 1) { eventDao.getAllActiveEvents() }
    }

    @Test
    fun rescheduleActiveFutureEvents_noFutureEvents_doesNotCallScheduler() = runTest {
        val pastEvent = sampleEventEntity(
            title = "Old vaccine",
            date = LocalDateTime.now().minusDays(1)
        )
        every { eventDao.getAllActiveEvents() } returns flowOf(listOf(pastEvent))

        rescheduleActiveFutureEvents(eventDao, notificationScheduler)

        coVerify(exactly = 0) { notificationScheduler.schedule(any<List<Event>>()) }
    }

    @Test
    fun rescheduleActiveFutureEvents_nonCancellationError_swallowsWithoutThrowing() = runTest {
        every { eventDao.getAllActiveEvents() } returns flow {
            throw IllegalStateException("Room error")
        }

        rescheduleActiveFutureEvents(eventDao, notificationScheduler)

        coVerify(exactly = 0) { notificationScheduler.schedule(any<List<Event>>()) }
    }

    @Test(expected = CancellationException::class)
    fun rescheduleActiveFutureEvents_cancellationException_rethrows() = runTest {
        every { eventDao.getAllActiveEvents() } returns flow {
            throw CancellationException("Cancelled")
        }

        rescheduleActiveFutureEvents(eventDao, notificationScheduler)
    }

    private fun sampleEventEntity(title: String, date: LocalDateTime): EventEntity {
        val id = UUID.randomUUID()
        val childId = UUID.randomUUID()
        val entity = EventEntity(
            id = id,
            childId = childId,
            title = title,
            type = EventType.DOCTOR.name,
            date = date,
            description = "desc",
            status = EventStatus.PLANNED.name,
            isSynced = true
        )
        assertEquals(id, entity.id)
        return entity
    }
}
