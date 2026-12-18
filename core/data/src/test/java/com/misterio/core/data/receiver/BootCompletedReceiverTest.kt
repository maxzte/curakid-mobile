package com.misterio.core.data.receiver

import com.misterio.core.database.dao.EventDao
import com.misterio.core.domain.util.EventNotificationScheduler
import com.misterio.curakid.core.common.log.AppLogger
import com.misterio.curakid.core.common.log.LogLevel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootCompletedReceiverTest {

    private val eventDao = mockk<EventDao>()
    private val scheduler = mockk<EventNotificationScheduler>(relaxed = true)

    @After
    fun tearDown() {
        AppLogger.reset()
    }

    @Test(expected = CancellationException::class)
    fun `rescheduleActiveFutureEvents rethrows CancellationException`() = runTest {
        coEvery { eventDao.getAllActiveEvents() } returns flow { throw CancellationException("cancelled") }

        rescheduleActiveFutureEvents(eventDao, scheduler)
    }

    @Test
    fun `rescheduleActiveFutureEvents logs non-cancellation failures and does not throw`() = runTest {
        val logged = mutableListOf<Pair<LogLevel, Throwable?>>()
        AppLogger.install { level, _, _, throwable -> logged.add(level to throwable) }
        coEvery { eventDao.getAllActiveEvents() } returns flow { throw IllegalStateException("db broken") }

        rescheduleActiveFutureEvents(eventDao, scheduler)

        assertEquals(1, logged.size)
        assertEquals(LogLevel.ERROR, logged.first().first)
        assertTrue(logged.first().second is IllegalStateException)
    }
}
