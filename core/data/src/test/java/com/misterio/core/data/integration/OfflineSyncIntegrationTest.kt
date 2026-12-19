package com.misterio.core.data.integration

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.data.repository.ChildRepositoryImpl
import com.misterio.core.data.repository.EventRepositoryImpl
import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.EventDao
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.EventEntity
import com.misterio.core.domain.model.EventStatus
import com.misterio.core.domain.model.EventType
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.domain.util.EventNotificationScheduler
import com.misterio.core.network.api.ChildApi
import com.misterio.core.network.api.EventApi
import com.misterio.core.network.serialization.NetworkJson
import com.misterio.curakid.core.common.AppDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineSyncIntegrationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var childDao: ChildDao
    private lateinit var eventDao: EventDao
    private lateinit var childRepository: ChildRepositoryImpl
    private lateinit var eventRepository: EventRepositoryImpl

    private val appDataStore: AppDataStore = mockk(relaxed = true)
    private val syncManager: SyncManager = mockk(relaxed = true)
    private val notificationScheduler: EventNotificationScheduler = mockk(relaxed = true)

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        childDao = db.childDao()
        eventDao = db.eventDao()

        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()

        val childApi = retrofit.create(ChildApi::class.java)
        val eventApi = retrofit.create(EventApi::class.java)

        every { appDataStore.lastChildrenSync } returns flowOf(0L)
        every { appDataStore.selectedChildId } returns flowOf(null)

        childRepository = ChildRepositoryImpl(
            childApi = childApi,
            childDao = childDao,
            appDataStore = appDataStore,
            syncManager = syncManager,
        )
        eventRepository = EventRepositoryImpl(
            eventDao = eventDao,
            childDao = childDao,
            eventApi = eventApi,
            notificationScheduler = notificationScheduler,
            syncManager = syncManager,
        )
    }

    @After
    fun tearDown() {
        db.close()
        mockWebServer.shutdown()
    }

    @Test
    fun `child offline create survives server sync pull and pushes to synced state`() = runTest {
        val birthDate = LocalDate.of(2024, 5, 10)
        val birthDateMillis = birthDate
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val remoteChildId = UUID.randomUUID()

        // 1. Offline create (with server returning 503 on attempted push)
        mockWebServer.enqueue(MockResponse().setResponseCode(503).setBody("""{"message":"Service Unavailable"}"""))

        val localChildId = childRepository.addChild(
            name = "Максим",
            birthDate = birthDateMillis,
            gender = Gender.MALE,
            isPremature = false,
            gestationalWeeks = null,
            allergies = emptyList(),
            chronicDiseases = emptyList(),
            pastDiseases = emptyList(),
            specialFeatures = emptyList(),
        ).getOrThrow()

        val offlinePushResult = childRepository.syncPending()
        assertTrue(offlinePushResult is SyncResult.TransientFailure)
        val putFailureRequest = mockWebServer.takeRequest()
        assertEquals("PUT", putFailureRequest.method)
        assertEquals("/api/v1/children/$localChildId", putFailureRequest.path)

        val persistedOffline = childDao.getChildById(localChildId)
        assertNotNull(persistedOffline)
        assertFalse(persistedOffline!!.isSynced)
        assertEquals("Максим", persistedOffline.name)

        // 2. Pull sync containing a different remote child must keep both rows
        val remoteChildJson = childJson(
            id = remoteChildId,
            name = "Оленка",
            birthDate = "2023-03-15",
            gender = "FEMALE",
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("[$remoteChildJson]")
        )

        val pullResult = childRepository.syncChildren(force = true)
        assertTrue(pullResult.isSuccess)
        val pullRequest = mockWebServer.takeRequest()
        assertEquals("GET", pullRequest.method)
        assertEquals("/api/v1/children", pullRequest.path)

        val afterPull = childDao.getAllChildren().first().associateBy { it.id }
        assertEquals(2, afterPull.size)
        assertEquals(true, afterPull[remoteChildId]?.isSynced)
        assertEquals("Оленка", afterPull[remoteChildId]?.name)
        assertEquals(false, afterPull[localChildId]?.isSynced)
        assertEquals("Максим", afterPull[localChildId]?.name)

        // 3. Push sync: PUT returns 404 so repository falls back to POST /api/v1/children -> 200
        val createdChildJson = childJson(
            id = localChildId,
            name = "Максим",
            birthDate = birthDate.toString(),
            gender = "MALE",
        )
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(createdChildJson)
        )

        val pushResult = childRepository.syncPending()
        assertEquals(SyncResult.Success, pushResult)

        val retryPutRequest = mockWebServer.takeRequest()
        assertEquals("PUT", retryPutRequest.method)
        assertEquals("/api/v1/children/$localChildId", retryPutRequest.path)

        val postCreateRequest = mockWebServer.takeRequest()
        assertEquals("POST", postCreateRequest.method)
        assertEquals("/api/v1/children", postCreateRequest.path)
        assertTrue(postCreateRequest.body.readUtf8().contains(localChildId.toString()))

        val syncedLocal = childDao.getChildById(localChildId)
        assertNotNull(syncedLocal)
        assertTrue(syncedLocal!!.isSynced)
        assertTrue(childDao.getUnsyncedChildren().isEmpty())
    }

    @Test
    fun `event offline soft-delete is protected from server pull and permanently deleted on push`() = runTest {
        val childId = UUID.randomUUID()
        val eventId = UUID.randomUUID()
        val eventDate = LocalDateTime.of(2026, 6, 1, 10, 0)

        childDao.insertChild(
            ChildEntity(
                id = childId,
                name = "Софія",
                birthDate = LocalDate.of(2024, 1, 10),
                gender = "FEMALE",
                isSynced = true,
            )
        )
        eventDao.insertEvent(
            EventEntity(
                id = eventId,
                childId = childId,
                title = "Checkup",
                type = EventType.DOCTOR.name,
                date = eventDate,
                description = null,
                status = EventStatus.PLANNED.name,
                isSynced = true,
                isDeleted = false,
            )
        )

        // 1. Delete while server returns 503 -> soft-deleted locally, hidden from getEvents()
        val recordedPaths = CopyOnWriteArrayList<String>()
        val deleteResponseCode = AtomicInteger(503)
        mockWebServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                recordedPaths += "${request.method} $path"
                return when {
                    request.method == "DELETE" && path == "/api/v1/children/$childId/events/$eventId" -> {
                        val code = deleteResponseCode.get()
                        MockResponse()
                            .setResponseCode(code)
                            .setBody(if (code == 503) """{"message":"Service Unavailable"}""" else "")
                    }
                    request.method == "GET" && path == "/api/v1/children/$childId/events?page=0&size=100" -> {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                    "content": [
                                        {
                                            "id": "$eventId",
                                            "childId": "$childId",
                                            "type": "DOCTOR",
                                            "date": "2026-06-01T10:00:00",
                                            "status": "PLANNED",
                                            "title": "Checkup",
                                            "location": null,
                                            "description": null
                                        }
                                    ],
                                    "pageNumber": 0,
                                    "pageSize": 100,
                                    "totalElements": 1,
                                    "totalPages": 1,
                                    "last": true
                                }
                                """.trimIndent()
                            )
                    }
                    request.method == "GET" && path == "/api/v1/children/$childId/events/vaccines" -> {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("[]")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val deleteResult = eventRepository.deleteEvent(eventId)
        assertTrue(deleteResult.isSuccess)
        assertTrue(eventRepository.getEvents(childId).first().isEmpty())
        assertEquals(listOf(eventId), eventDao.getPendingDeleteEvents().map { it.id })

        // 2. Pull sync still containing the deleted event must not resurrect it
        val syncPullResult = eventRepository.syncEvents(childId)
        assertTrue(syncPullResult.isSuccess)
        assertTrue(eventRepository.getEvents(childId).first().isEmpty())
        assertEquals(listOf(eventId), eventDao.getPendingDeleteEvents().map { it.id })

        // 3. Push sync with server returning 200 permanently deletes the event from Room
        deleteResponseCode.set(200)
        val pushResult = eventRepository.syncPending()
        assertEquals(SyncResult.Success, pushResult)
        assertTrue(eventDao.getPendingDeleteEvents().isEmpty())
        assertTrue(eventRepository.getEvents(childId).first().isEmpty())
        assertNull(eventDao.getEventById(eventId).first())
        assertEquals(
            "Expected DELETE requests for offline delete (503) and push sync (200), got: $recordedPaths",
            2,
            recordedPaths.count { it == "DELETE /api/v1/children/$childId/events/$eventId" },
        )
    }

    @Test
    fun `child server pull does not overwrite unsynced local edit with same id`() = runTest {
        val localId = UUID.randomUUID()
        val birthDate = LocalDate.of(2024, 5, 10)
        childDao.insertChild(
            ChildEntity(
                id = localId,
                name = "Offline Edit",
                birthDate = birthDate,
                gender = Gender.FEMALE.name,
                isPremature = false,
                gestationalWeeks = null,
                allergies = emptyList(),
                chronicDiseases = emptyList(),
                pastDiseases = emptyList(),
                specialFeatures = emptyList(),
                isSynced = false,
            )
        )

        val staleServerJson = childJson(
            id = localId,
            name = "Stale Server Name",
            birthDate = birthDate.toString(),
            gender = "FEMALE",
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("[$staleServerJson]")
        )

        val pullResult = childRepository.syncChildren(force = true)
        assertTrue(pullResult.isSuccess)

        val stored = childDao.getChildById(localId)
        assertNotNull(stored)
        assertEquals("Offline Edit", stored?.name)
        assertEquals(false, stored?.isSynced)
    }

    private fun childJson(
        id: UUID,
        name: String,
        birthDate: String,
        gender: String,
    ): String = """
        {
            "id": "$id",
            "name": "$name",
            "birthDate": "$birthDate",
            "gender": "$gender",
            "isPremature": false,
            "gestationalWeeks": null,
            "allergies": [],
            "chronicDiseases": [],
            "pastDiseases": [],
            "specialFeatures": []
        }
    """.trimIndent()
}
