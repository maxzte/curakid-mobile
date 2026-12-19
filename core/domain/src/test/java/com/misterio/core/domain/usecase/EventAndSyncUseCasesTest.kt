package com.misterio.core.domain.usecase

import com.misterio.core.domain.model.Event
import com.misterio.core.domain.model.EventQuickPreview
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.domain.repository.ChildRepository
import com.misterio.core.domain.repository.DevelopmentRepository
import com.misterio.core.domain.repository.EventRepository
import com.misterio.core.domain.repository.MeasurementRepository
import com.misterio.core.domain.repository.VaccineRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class EventAndSyncUseCasesTest {

    private val eventRepository: EventRepository = mockk()
    private val vaccineRepository: VaccineRepository = mockk()
    private val childRepository: ChildRepository = mockk()
    private val measurementRepository: MeasurementRepository = mockk()
    private val developmentRepository: DevelopmentRepository = mockk()

    private fun generalEvent(
        id: UUID = UUID.randomUUID(),
        title: String = "Pediatrician visit",
        type: EventType = EventType.DOCTOR
    ): Event.General = Event.General(
        id = id,
        title = title,
        type = type,
        date = LocalDateTime.of(2026, 12, 20, 10, 30),
        status = EventStatus.PLANNED
    )

    private fun vaccineEvent(
        id: UUID = UUID.randomUUID(),
        title: String = "MMR Dose 1"
    ): Event.Vaccine = Event.Vaccine(
        id = id,
        title = title,
        date = LocalDateTime.of(2026, 12, 22, 9, 0),
        status = EventStatus.PLANNED,
        disease = "Measles",
        doseNumber = 1,
        totalDoses = 2
    )

    // region Event CRUD & read use cases

    @Test
    fun addEvent_delegatesGeneralAndVaccineEventsAndPropagatesFailure() = runTest {
        val useCase = AddEventUseCase(eventRepository)
        val childId = UUID.randomUUID()
        val general = generalEvent()
        val vaccine = vaccineEvent()
        val error = RuntimeException("Insert failed")
        coEvery { eventRepository.addEvent(childId, general) } returns Result.success(Unit)
        coEvery { eventRepository.addEvent(childId, vaccine) } returns Result.failure(error)

        assertTrue(useCase(childId, general).isSuccess)
        assertSame(error, useCase(childId, vaccine).exceptionOrNull())
        coVerify(exactly = 1) { eventRepository.addEvent(childId, general) }
        coVerify(exactly = 1) { eventRepository.addEvent(childId, vaccine) }
    }

    @Test
    fun updateEvent_delegatesAndPropagatesSuccessAndFailure() = runTest {
        val useCase = UpdateEventUseCase(eventRepository)
        val childId = UUID.randomUUID()
        val event = generalEvent()
        val error = RuntimeException("Update failed")
        coEvery { eventRepository.updateEvent(childId, event) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(childId, event).isSuccess)
        assertSame(error, useCase(childId, event).exceptionOrNull())
        coVerify(exactly = 2) { eventRepository.updateEvent(childId, event) }
    }

    @Test
    fun deleteEvent_delegatesEventIdAndPropagatesSuccessAndFailure() = runTest {
        val useCase = DeleteEventUseCase(eventRepository)
        val eventId = UUID.randomUUID()
        val error = RuntimeException("Delete failed")
        coEvery { eventRepository.deleteEvent(eventId) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(eventId).isSuccess)
        assertSame(error, useCase(eventId).exceptionOrNull())
        coVerify(exactly = 2) { eventRepository.deleteEvent(eventId) }
    }

    @Test
    fun getEvents_delegatesChildIdAndEmitsRepositoryFlows() = runTest {
        val childId = UUID.randomUUID()
        val events = listOf(generalEvent(), vaccineEvent())
        every { eventRepository.getEvents(childId) } returns flowOf(emptyList(), events)
        val useCase = GetEventsUseCase(eventRepository)

        val emitted = useCase(childId).toList()

        assertEquals(listOf(emptyList(), events), emitted)
        verify(exactly = 1) { eventRepository.getEvents(childId) }
    }

    // endregion

    // region GetEventQuickPreviewUseCase

    @Test
    fun getEventQuickPreview_emptyList_returnsNull() {
        val useCase = GetEventQuickPreviewUseCase()

        assertNull(useCase(LocalDate.of(2026, 12, 20), emptyList()))
    }

    @Test
    fun getEventQuickPreview_singleEvent_returnsCountOneAndTitle() {
        val useCase = GetEventQuickPreviewUseCase()
        val date = LocalDate.of(2026, 12, 20)
        val event = generalEvent(title = "Dentist")

        val preview = useCase(date, listOf(event))

        assertEquals(
            EventQuickPreview(date = date, totalEventsCount = 1, firstEventTitle = "Dentist"),
            preview
        )
    }

    @Test
    fun getEventQuickPreview_multipleEvents_preservesFirstEventTitleAndTotalCount() {
        val useCase = GetEventQuickPreviewUseCase()
        val date = LocalDate.of(2026, 12, 20)
        val events = listOf(
            generalEvent(title = "First"),
            vaccineEvent(title = "Second"),
            generalEvent(title = "Third")
        )

        val preview = useCase(date, events)

        assertEquals(
            EventQuickPreview(date = date, totalEventsCount = 3, firstEventTitle = "First"),
            preview
        )
    }

    // endregion

    // region Schedule & single-repository sync use cases

    @Test
    fun scheduleVaccineEvents_delegatesToVaccineRepositorySyncAndPropagatesError() = runTest {
        val useCase = ScheduleVaccineEventsUseCase(vaccineRepository)
        val childId = UUID.randomUUID()
        val birthDate = LocalDate.of(2025, 1, 10)
        val error = RuntimeException("Vaccine sync failed")
        coEvery { vaccineRepository.syncVaccines(childId) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(childId, birthDate).isSuccess)
        assertSame(error, useCase(childId, birthDate).exceptionOrNull())
        coVerify(exactly = 2) { vaccineRepository.syncVaccines(childId) }
    }

    @Test
    fun scheduleDoctorVisits_delegatesToEventRepositorySyncAndPropagatesError() = runTest {
        val useCase = ScheduleDoctorVisitsUseCase(eventRepository)
        val childId = UUID.randomUUID()
        val error = RuntimeException("Doctor sync failed")
        coEvery { eventRepository.syncEvents(childId) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(childId).isSuccess)
        assertSame(error, useCase(childId).exceptionOrNull())
        coVerify(exactly = 2) { eventRepository.syncEvents(childId) }
    }

    @Test
    fun syncChildren_forwardsForceFlagAndPropagatesError() = runTest {
        val useCase = SyncChildrenUseCase(childRepository)
        val error = RuntimeException("Sync children failed")
        coEvery { childRepository.syncChildren(false) } returns Result.success(Unit)
        coEvery { childRepository.syncChildren(true) } returns Result.failure(error)

        assertTrue(useCase(force = false).isSuccess)
        assertSame(error, useCase(force = true).exceptionOrNull())
        coVerify(exactly = 1) { childRepository.syncChildren(false) }
        coVerify(exactly = 1) { childRepository.syncChildren(true) }
    }

    @Test
    fun syncEvents_delegatesChildIdAndPropagatesError() = runTest {
        val useCase = SyncEventsUseCase(eventRepository)
        val childId = UUID.randomUUID()
        val error = RuntimeException("Sync events failed")
        coEvery { eventRepository.syncEvents(childId) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(childId).isSuccess)
        assertSame(error, useCase(childId).exceptionOrNull())
        coVerify(exactly = 2) { eventRepository.syncEvents(childId) }
    }

    @Test
    fun syncMeasurements_delegatesChildIdAndPropagatesError() = runTest {
        val useCase = SyncMeasurementsUseCase(measurementRepository)
        val childId = UUID.randomUUID()
        val error = RuntimeException("Sync measurements failed")
        coEvery { measurementRepository.syncMeasurementsForChild(childId) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(childId).isSuccess)
        assertSame(error, useCase(childId).exceptionOrNull())
        coVerify(exactly = 2) { measurementRepository.syncMeasurementsForChild(childId) }
    }

    @Test
    fun syncLifePeriods_defaultsForceFalseAndForwardsTrue() = runTest {
        val useCase = SyncLifePeriodsUseCase(developmentRepository)
        val error = RuntimeException("Sync life periods failed")
        coEvery { developmentRepository.syncLifePeriods(force = false) } returns Result.success(Unit)
        coEvery { developmentRepository.syncLifePeriods(force = true) } returns Result.failure(error)

        assertTrue(useCase().isSuccess)
        assertSame(error, useCase(force = true).exceptionOrNull())
        coVerify(exactly = 1) { developmentRepository.syncLifePeriods(force = false) }
        coVerify(exactly = 1) { developmentRepository.syncLifePeriods(force = true) }
    }

    // endregion

    // region SyncHomeDataUseCase

    @Test
    fun syncHomeData_nullChildId_syncsChildrenOnlyWithDefaultForceFalse() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        coEvery { syncChildren(false) } returns Result.success(Unit)

        val result = useCase(childId = null)

        assertTrue(result.isSuccess)
        coVerify(exactly = 1) { syncChildren(false) }
        coVerify(exactly = 0) { syncEvents(any()) }
        coVerify(exactly = 0) { syncReports(any()) }
    }

    @Test
    fun syncHomeData_nullChildId_propagatesChildrenFailureWithForceTrue() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        val error = RuntimeException("Children failed")
        coEvery { syncChildren(true) } returns Result.failure(error)

        val result = useCase(childId = null, force = true)

        assertSame(error, result.exceptionOrNull())
        coVerify(exactly = 1) { syncChildren(true) }
        coVerify(exactly = 0) { syncEvents(any()) }
        coVerify(exactly = 0) { syncReports(any()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun syncHomeData_withChildId_syncsEventsAndReportsConcurrentlyAndReturnsSuccess() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        val childId = UUID.randomUUID()
        coEvery { syncChildren(true) } returns Result.success(Unit)
        coEvery { syncEvents(childId) } coAnswers {
            delay(1_000)
            Result.success(Unit)
        }
        coEvery { syncReports(childId) } coAnswers {
            delay(1_000)
            Result.success(Unit)
        }

        val startTime = currentTime
        val result = useCase(childId = childId, force = true)
        val elapsed = currentTime - startTime

        assertTrue(result.isSuccess)
        assertEquals(1_000L, elapsed)
        coVerify(exactly = 1) { syncChildren(true) }
        coVerify(exactly = 1) { syncEvents(childId) }
        coVerify(exactly = 1) { syncReports(childId) }
    }

    @Test
    fun syncHomeData_childrenFailsWithChildId_stillRunsChildSyncsAndReturnsChildrenError() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        val childId = UUID.randomUUID()
        val childrenError = RuntimeException("Children failed")
        val eventsError = RuntimeException("Events failed")
        val reportsError = RuntimeException("Reports failed")
        coEvery { syncChildren(false) } returns Result.failure(childrenError)
        coEvery { syncEvents(childId) } returns Result.failure(eventsError)
        coEvery { syncReports(childId) } returns Result.failure(reportsError)

        val result = useCase(childId = childId)

        assertSame(childrenError, result.exceptionOrNull())
        coVerify(exactly = 1) { syncChildren(false) }
        coVerify(exactly = 1) { syncEvents(childId) }
        coVerify(exactly = 1) { syncReports(childId) }
    }

    @Test
    fun syncHomeData_eventsFails_takesPrecedenceOverReportsFailure() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        val childId = UUID.randomUUID()
        val eventsError = RuntimeException("Events failed")
        val reportsError = RuntimeException("Reports failed")
        coEvery { syncChildren(false) } returns Result.success(Unit)
        coEvery { syncEvents(childId) } returns Result.failure(eventsError)
        coEvery { syncReports(childId) } returns Result.failure(reportsError)

        val result = useCase(childId = childId)

        assertSame(eventsError, result.exceptionOrNull())
        coVerify(exactly = 1) { syncEvents(childId) }
        coVerify(exactly = 1) { syncReports(childId) }
    }

    @Test
    fun syncHomeData_onlyReportsFails_returnsReportsError() = runTest {
        val syncChildren: SyncChildrenUseCase = mockk()
        val syncEvents: SyncEventsUseCase = mockk()
        val syncReports: SyncChildAiReportsUseCase = mockk()
        val useCase = SyncHomeDataUseCase(syncChildren, syncEvents, syncReports)
        val childId = UUID.randomUUID()
        val reportsError = RuntimeException("Reports failed")
        coEvery { syncChildren(false) } returns Result.success(Unit)
        coEvery { syncEvents(childId) } returns Result.success(Unit)
        coEvery { syncReports(childId) } returns Result.failure(reportsError)

        val result = useCase(childId = childId)

        assertSame(reportsError, result.exceptionOrNull())
        coVerify(exactly = 1) { syncChildren(false) }
        coVerify(exactly = 1) { syncEvents(childId) }
        coVerify(exactly = 1) { syncReports(childId) }
    }

    // endregion
}
