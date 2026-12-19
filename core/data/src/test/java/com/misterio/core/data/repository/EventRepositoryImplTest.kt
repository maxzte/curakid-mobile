package com.misterio.core.data.repository

import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.EventDao
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.EventEntity
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.domain.util.EventNotificationScheduler
import com.misterio.core.network.api.EventApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class EventRepositoryImplTest {

    private val eventDao: EventDao = mockk(relaxed = true)
    private val childDao: ChildDao = mockk(relaxed = true)
    private val eventApi: EventApi = mockk(relaxed = true)
    private val notificationScheduler: EventNotificationScheduler = mockk(relaxed = true)
    private val syncManager: SyncManager = mockk(relaxed = true)

    private lateinit var repository: EventRepositoryImpl

    private val childId = UUID.randomUUID()
    private val syncedChild = ChildEntity(
        id = childId,
        name = "Alex",
        birthDate = LocalDate.of(2024, 1, 1),
        gender = "MALE",
        isPremature = false,
        isSynced = true
    )

    private fun sampleEvent(
        id: UUID = UUID.randomUUID(),
        isSynced: Boolean = false,
        isDeleted: Boolean = false
    ) = EventEntity(
        id = id,
        childId = childId,
        title = "Checkup",
        type = EventType.DOCTOR.name,
        date = LocalDateTime.of(2026, 12, 20, 10, 0),
        description = null,
        status = EventStatus.PLANNED.name,
        isSynced = isSynced,
        isDeleted = isDeleted
    )

    @Before
    fun setUp() {
        repository = EventRepositoryImpl(
            eventDao = eventDao,
            childDao = childDao,
            eventApi = eventApi,
            notificationScheduler = notificationScheduler,
            syncManager = syncManager
        )
    }

    @Test
    fun `syncPending hard-deletes pending delete when server returns 404 NotFound`() = runTest {
        val pendingDelete = sampleEvent(isSynced = true, isDeleted = true)
        coEvery { eventDao.getAllUnsyncedEvents() } returns emptyList()
        coEvery { eventDao.getPendingDeleteEvents() } returns listOf(pendingDelete)
        val errBody = """{"message":"not found"}""".toResponseBody("application/json".toMediaType())
        coEvery { eventApi.deleteEvent(childId, pendingDelete.id) } returns Response.error(404, errBody)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { eventDao.hardDeleteEvent(pendingDelete.id) }
    }

    @Test
    fun `syncPending falls back to updateEvent when createEvents returns 400 BadRequest`() = runTest {
        val unsynced = sampleEvent(isSynced = false)
        coEvery { eventDao.getAllUnsyncedEvents() } returns listOf(unsynced)
        coEvery { eventDao.getPendingDeleteEvents() } returns emptyList()
        coEvery { childDao.getChildById(childId) } returns syncedChild

        val errBody = """{"message":"already exists"}""".toResponseBody("application/json".toMediaType())
        coEvery { eventApi.createEvents(childId, any()) } returns Response.error(400, errBody)
        coEvery { eventApi.updateEvent(childId, unsynced.id, any()) } returns Response.success(mockk(relaxed = true))

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { eventApi.updateEvent(childId, unsynced.id, any()) }
        coVerify { eventDao.markAsSynced(unsynced.id) }
    }

    @Test
    fun `syncPending returns TransientFailure when delete fails with UnknownHostException`() = runTest {
        val pendingDelete = sampleEvent(isSynced = true, isDeleted = true)
        coEvery { eventDao.getAllUnsyncedEvents() } returns emptyList()
        coEvery { eventDao.getPendingDeleteEvents() } returns listOf(pendingDelete)
        coEvery { eventApi.deleteEvent(childId, pendingDelete.id) } throws UnknownHostException("offline")

        val result = repository.syncPending()

        assertTrue(result is SyncResult.TransientFailure)
        coVerify(exactly = 0) { eventDao.hardDeleteEvent(any()) }
    }

    @Test
    fun `syncPending hard-deletes pending delete on 204 success`() = runTest {
        val pendingDelete = sampleEvent(isSynced = true, isDeleted = true)
        coEvery { eventDao.getAllUnsyncedEvents() } returns emptyList()
        coEvery { eventDao.getPendingDeleteEvents() } returns listOf(pendingDelete)
        coEvery { eventApi.deleteEvent(childId, pendingDelete.id) } returns Response.success(204, null as Unit?)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { eventDao.hardDeleteEvent(pendingDelete.id) }
    }

    @Test
    fun `syncPending skips events whose child is unsynced`() = runTest {
        val unsynced = sampleEvent(isSynced = false)
        coEvery { eventDao.getAllUnsyncedEvents() } returns listOf(unsynced)
        coEvery { eventDao.getPendingDeleteEvents() } returns emptyList()
        coEvery { childDao.getChildById(childId) } returns syncedChild.copy(isSynced = false)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify(exactly = 0) { eventApi.createEvents(any(), any()) }
        coVerify(exactly = 0) { eventApi.updateEvent(any(), any(), any()) }
    }

    @Test
    fun `syncPending routes VACCINE events directly to updateEvent`() = runTest {
        val vaccineEvent = sampleEvent(isSynced = false).copy(type = EventType.VACCINE.name)
        coEvery { eventDao.getAllUnsyncedEvents() } returns listOf(vaccineEvent)
        coEvery { eventDao.getPendingDeleteEvents() } returns emptyList()
        coEvery { childDao.getChildById(childId) } returns syncedChild
        coEvery { eventApi.updateEvent(childId, vaccineEvent.id, any()) } returns Response.success(mockk(relaxed = true))

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify(exactly = 0) { eventApi.createEvents(any(), any()) }
        coVerify { eventApi.updateEvent(childId, vaccineEvent.id, any()) }
        coVerify { eventDao.markAsSynced(vaccineEvent.id) }
    }

    @Test
    fun `addEvent saves unsynced locally, schedules sync and notification`() = runTest {
        val domainEvent = com.misterio.core.domain.model.Event.General(
            id = UUID.randomUUID(),
            title = "Pediatrician",
            type = EventType.DOCTOR,
            date = LocalDateTime.of(2026, 12, 22, 11, 0),
            description = "Annual check",
            status = EventStatus.PLANNED,
            isSynced = true
        )

        val result = repository.addEvent(childId, domainEvent)

        assertTrue(result.isSuccess)
        coVerify { eventDao.insertEvent(match { it.id == domainEvent.id && !it.isSynced }) }
        coVerify { syncManager.scheduleSync() }
        coVerify { notificationScheduler.schedule(listOf(domainEvent)) }
    }

    @Test
    fun `addEvents inserts batch and schedules sync and notifications`() = runTest {
        val e1 = com.misterio.core.domain.model.Event.General(
            id = UUID.randomUUID(),
            title = "E1",
            type = EventType.DOCTOR,
            date = LocalDateTime.of(2026, 12, 22, 9, 0),
            description = null,
            status = EventStatus.PLANNED,
            isSynced = true
        )

        val result = repository.addEvents(childId, listOf(e1))

        assertTrue(result.isSuccess)
        coVerify { eventDao.insertEvents(match { it.size == 1 && !it[0].isSynced }) }
        coVerify { syncManager.scheduleSync() }
        coVerify { notificationScheduler.schedule(listOf(e1)) }
    }

    @Test
    fun `updateEvent saves unsynced and reschedules notification`() = runTest {
        val domainEvent = com.misterio.core.domain.model.Event.General(
            id = UUID.randomUUID(),
            title = "Updated",
            type = EventType.DOCTOR,
            date = LocalDateTime.of(2026, 12, 23, 14, 0),
            description = null,
            status = EventStatus.PLANNED,
            isSynced = true
        )

        val result = repository.updateEvent(childId, domainEvent)

        assertTrue(result.isSuccess)
        coVerify { eventDao.insertEvent(match { it.id == domainEvent.id && !it.isSynced }) }
        coVerify { syncManager.scheduleSync() }
        coVerify { notificationScheduler.cancel(domainEvent.id) }
        coVerify { notificationScheduler.schedule(listOf(domainEvent)) }
    }

    @Test
    fun `deleteEvent returns success when event is missing locally`() = runTest {
        val eventId = UUID.randomUUID()
        coEvery { eventDao.getEventById(eventId) } returns kotlinx.coroutines.flow.flowOf(null)

        val result = repository.deleteEvent(eventId)

        assertTrue(result.isSuccess)
        coVerify(exactly = 0) { notificationScheduler.cancel(any()) }
    }

    @Test
    fun `deleteEvent hard deletes unsynced event without calling API`() = runTest {
        val unsynced = sampleEvent(isSynced = false)
        coEvery { eventDao.getEventById(unsynced.id) } returns kotlinx.coroutines.flow.flowOf(unsynced)

        val result = repository.deleteEvent(unsynced.id)

        assertTrue(result.isSuccess)
        coVerify { notificationScheduler.cancel(unsynced.id) }
        coVerify { eventDao.hardDeleteEvent(unsynced.id) }
        coVerify(exactly = 0) { eventApi.deleteEvent(any(), any()) }
    }

    @Test
    fun `deleteEvent soft deletes synced event and hard deletes on API success`() = runTest {
        val synced = sampleEvent(isSynced = true)
        coEvery { eventDao.getEventById(synced.id) } returns kotlinx.coroutines.flow.flowOf(synced)
        coEvery { eventApi.deleteEvent(childId, synced.id) } returns Response.success(204, null as Unit?)

        val result = repository.deleteEvent(synced.id)

        assertTrue(result.isSuccess)
        coVerify { eventDao.softDeleteEvent(synced.id) }
        coVerify { syncManager.scheduleSync() }
        coVerify { eventDao.hardDeleteEvent(synced.id) }
    }

    @Test
    fun `deleteEvent returns success on network error after soft deleting synced event`() = runTest {
        val synced = sampleEvent(isSynced = true)
        coEvery { eventDao.getEventById(synced.id) } returns kotlinx.coroutines.flow.flowOf(synced)
        coEvery { eventApi.deleteEvent(childId, synced.id) } throws UnknownHostException("offline")

        val result = repository.deleteEvent(synced.id)

        assertTrue(result.isSuccess)
        coVerify { eventDao.softDeleteEvent(synced.id) }
        coVerify(exactly = 0) { eventDao.hardDeleteEvent(any()) }
    }

    @Test
    fun `syncEvents merges remote events, cancels deleted notifications, and schedules unsynced sync`() = runTest {
        val remoteId = UUID.randomUUID()
        val deletedId = UUID.randomUUID()
        val page = com.misterio.core.network.dto.PagedResponse(
            content = listOf(
                com.misterio.core.network.dto.EventResponse(
                    id = remoteId,
                    childId = childId,
                    type = EventType.DOCTOR,
                    date = "2026-12-25T10:00:00",
                    status = EventStatus.PLANNED,
                    title = "Visit",
                    location = null,
                    description = null
                )
            ),
            pageNumber = 0,
            pageSize = 20,
            totalElements = 1L,
            totalPages = 1,
            last = true
        )
        coEvery { eventApi.getEvents(childId) } returns Response.success(page)
        coEvery { eventApi.getVaccineEventsFor(childId) } returns Response.success(emptyList())
        coEvery { eventDao.getDeletedEventIds(childId, listOf(remoteId)) } returns listOf(deletedId)
        coEvery { eventDao.getUnsyncedEvents(childId) } returns listOf(sampleEvent(isSynced = false))

        val result = repository.syncEvents(childId)

        assertTrue(result.isSuccess)
        coVerify { notificationScheduler.cancel(deletedId) }
        coVerify { eventDao.syncWithServer(childId, match { it.size == 1 && it[0].id == remoteId }) }
        coVerify {
            notificationScheduler.schedule(match<List<com.misterio.core.domain.model.Event>> { it.size == 1 && it[0].id == remoteId })
        }
        coVerify { syncManager.scheduleSync() }
    }

    @Test
    fun `syncEvents fails when either endpoint fails`() = runTest {
        coEvery { eventApi.getEvents(childId) } throws UnknownHostException("offline")
        coEvery { eventApi.getVaccineEventsFor(childId) } returns Response.success(emptyList())

        val result = repository.syncEvents(childId)

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { eventDao.syncWithServer(any(), any()) }
    }
}
