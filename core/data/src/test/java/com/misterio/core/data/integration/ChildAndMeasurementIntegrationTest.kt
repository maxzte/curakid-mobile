package com.misterio.core.data.integration

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.data.repository.ChildRepositoryImpl
import com.misterio.core.data.repository.MeasurementRepositoryImpl
import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.dao.ChartNormDao
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.MeasurementDao
import com.misterio.core.domain.model.ChartType
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.network.api.ChildApi
import com.misterio.core.network.api.MeasurementApi
import com.misterio.core.network.serialization.NetworkJson
import com.misterio.curakid.core.common.AppDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChildAndMeasurementIntegrationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var childDao: ChildDao
    private lateinit var measurementDao: MeasurementDao
    private lateinit var chartNormDao: ChartNormDao
    private lateinit var childRepository: ChildRepositoryImpl
    private lateinit var measurementRepository: MeasurementRepositoryImpl

    private val appDataStore: AppDataStore = mockk(relaxed = true)
    private val syncManager: SyncManager = mockk(relaxed = true)

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()

        childDao = db.childDao()
        measurementDao = db.measurementDao()
        chartNormDao = db.chartNormDao()

        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .addConverterFactory(NetworkJson.json.asConverterFactory("application/json".toMediaType()))
            .build()

        every { appDataStore.lastChildrenSync } returns flowOf(0L)
        every { appDataStore.selectedChildId } returns flowOf(null)
        coEvery { appDataStore.getLastNormsSyncTime(any(), any()) } returns 0L

        childRepository = ChildRepositoryImpl(
            childApi = retrofit.create(ChildApi::class.java),
            childDao = childDao,
            appDataStore = appDataStore,
            syncManager = syncManager
        )
        measurementRepository = MeasurementRepositoryImpl(
            measurementApi = retrofit.create(MeasurementApi::class.java),
            measurementDao = measurementDao,
            childDao = childDao,
            chartNormDao = chartNormDao,
            appDataStore = appDataStore,
            syncManager = syncManager
        )
    }

    @After
    fun tearDown() {
        db.close()
        mockWebServer.shutdown()
    }

    @Test
    fun syncChildren_persistsServerChildrenIntoRoomAndSelectsFirstIfNoneSelected() = runTest {
        val childId = UUID.randomUUID()
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    [
                      {
                        "id": "$childId",
                        "name": "Mila",
                        "birthDate": "2024-05-10",
                        "gender": "FEMALE",
                        "isPremature": false,
                        "gestationalWeeks": null,
                        "allergies": ["pollen"],
                        "chronicDiseases": [],
                        "pastDiseases": [],
                        "specialFeatures": []
                      }
                    ]
                    """.trimIndent()
                )
        )

        val result = childRepository.syncChildren(force = true)
        assertTrue(result.isSuccess)

        val request = mockWebServer.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/children", request.path)

        val stored = childDao.getAllChildren().first()
        assertEquals(1, stored.size)
        assertEquals("Mila", stored.first().name)
        assertTrue(stored.first().isSynced)

        val selected = childRepository.getSelectedChild().first()
        assertNotNull(selected)
        assertEquals(childId, selected?.id)
    }

    @Test
    fun addChild_thenSyncPending_fallsBackToCreateOn404AndMarksSynced() = runTest {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        mockWebServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return when (request.method) {
                    "PUT" -> MockResponse().setResponseCode(404)
                    "POST" -> {
                        val id = Regex(""""id"\s*:\s*"([^"]+)"""").find(request.body.readUtf8())
                            ?.groupValues?.get(1)
                            ?: UUID.randomUUID().toString()
                        MockResponse().setResponseCode(201).setBody(
                            """
                            {
                              "id": "$id",
                              "name": "Leo",
                              "birthDate": "2023-08-15",
                              "gender": "MALE",
                              "isPremature": false,
                              "gestationalWeeks": null,
                              "allergies": [],
                              "chronicDiseases": [],
                              "pastDiseases": [],
                              "specialFeatures": []
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }

        val birthMillis = LocalDate.of(2023, 8, 15)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        val addResult = childRepository.addChild(
            name = "Leo",
            birthDate = birthMillis,
            gender = Gender.MALE,
            isPremature = false,
            gestationalWeeks = null,
            allergies = emptyList(),
            chronicDiseases = emptyList(),
            pastDiseases = emptyList(),
            specialFeatures = emptyList()
        )
        assertTrue(addResult.isSuccess)
        val childId = addResult.getOrThrow()
        assertEquals(false, childDao.getChildById(childId)?.isSynced)

        val syncResult = childRepository.syncPending()
        assertEquals(SyncResult.Success, syncResult)
        assertTrue(childDao.getChildById(childId)?.isSynced == true)
        assertEquals(listOf("PUT", "POST"), requests.map { it.method })
        assertTrue(requests.first().path?.endsWith("/children/$childId") == true)
    }

    @Test
    fun updateChild_marksUnsyncedAndSyncPendingSendsPut() = runTest {
        val childId = UUID.randomUUID()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "id": "$childId",
                    "name": "Sofia",
                    "birthDate": "2024-01-20",
                    "gender": "FEMALE",
                    "isPremature": false,
                    "gestationalWeeks": null,
                    "allergies": [],
                    "chronicDiseases": [],
                    "pastDiseases": [],
                    "specialFeatures": []
                  }
                ]
                """.trimIndent()
            )
        )
        childRepository.syncChildren(force = true)
        mockWebServer.takeRequest()

        val existing = childRepository.getChild(childId).first()!!
        childRepository.updateChild(existing.copy(name = "Sofia Updated"))
        assertEquals(false, childDao.getChildById(childId)?.isSynced)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "$childId",
                  "name": "Sofia Updated",
                  "birthDate": "2024-01-20",
                  "gender": "FEMALE",
                  "isPremature": false,
                  "gestationalWeeks": null,
                  "allergies": [],
                  "chronicDiseases": [],
                  "pastDiseases": [],
                  "specialFeatures": []
                }
                """.trimIndent()
            )
        )
        val syncResult = childRepository.syncPending()
        assertEquals(SyncResult.Success, syncResult)

        val putReq = mockWebServer.takeRequest()
        assertEquals("PUT", putReq.method)
        assertEquals("/api/v1/children/$childId", putReq.path)
        assertEquals("Sofia Updated", childDao.getChildById(childId)?.name)
        assertTrue(childDao.getChildById(childId)?.isSynced == true)
    }

    @Test
    fun syncMeasurementsForChild_persistsMeasurementsIntoRoom() = runTest {
        val childId = UUID.randomUUID()
        val measurementId = UUID.randomUUID()
        seedSyncedChild(childId)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "content": [
                    {
                      "id": "$measurementId",
                      "childId": "$childId",
                      "measurementDate": "2026-10-01T10:15:00Z",
                      "aiReportId": null,
                      "weightKg": 9.4,
                      "heightCm": 74.0,
                      "headCircCm": 45.2,
                      "wfaZscore": 0.1,
                      "hfaZscore": 0.2,
                      "wfhZscore": 0.0,
                      "bmiZscore": 0.1,
                      "hcfaZscore": 0.3,
                      "wfaPercentile": 54.0,
                      "hfaPercentile": 58.0,
                      "bmiPercentile": 52.0,
                      "hcfaPercentile": 61.0,
                      "wfhPercentile": 50.0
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
        )

        val result = measurementRepository.syncMeasurementsForChild(childId, force = true)
        assertTrue(result.isSuccess)

        val req = mockWebServer.takeRequest()
        assertEquals("GET", req.method)
        assertTrue(req.path?.startsWith("/api/v1/children/$childId/measurements") == true)

        val stored = measurementDao.getMeasurementsForChild(childId).first()
        assertEquals(1, stored.size)
        assertEquals(9.4, stored.first().weightKg)
        assertTrue(stored.first().isSynced)
    }

    @Test
    fun addMeasurement_offlineThenSyncPending_postsAndSyncsInRoom() = runTest {
        val childId = UUID.randomUUID()
        seedSyncedChild(childId)

        val callCount = AtomicInteger(0)
        mockWebServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (callCount.incrementAndGet() == 1) {
                    MockResponse().setResponseCode(503)
                } else {
                    val body = request.body.readUtf8()
                    val id = Regex(""""id"\s*:\s*"([^"]+)"""").find(body)
                        ?.groupValues?.get(1)
                        ?: UUID.randomUUID().toString()
                    MockResponse().setResponseCode(201).setBody(
                        """
                        {
                          "id": "$id",
                          "childId": "$childId",
                          "measurementDate": "2026-10-02T09:00:00Z",
                          "aiReportId": null,
                          "weightKg": 10.1,
                          "heightCm": 76.5,
                          "headCircCm": null,
                          "wfaZscore": null,
                          "hfaZscore": null,
                          "wfhZscore": null,
                          "bmiZscore": null,
                          "hcfaZscore": null,
                          "wfaPercentile": null,
                          "hfaPercentile": null,
                          "bmiPercentile": null,
                          "hcfaPercentile": null,
                          "wfhPercentile": null
                        }
                        """.trimIndent()
                    )
                }
            }
        }

        val addResult = measurementRepository.addMeasurement(childId, weight = 10.1, height = 76.5, headCirc = null)
        assertTrue(addResult.isSuccess)
        verify(atLeast = 1) { syncManager.scheduleSync() }
        assertEquals(false, measurementDao.getMeasurementsForChild(childId).first().first().isSynced)

        val syncResult = measurementRepository.syncPending()
        assertEquals(SyncResult.Success, syncResult)
        assertTrue(measurementDao.getMeasurementsForChild(childId).first().first().isSynced)
    }

    @Test
    fun getMeasurementNorms_cachesNormsInChartNormDaoAndFallsBackOnError() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "x": 0.0,
                    "p01": 2.1, "p1": 2.3, "p3": 2.5, "p5": 2.6, "p10": 2.8,
                    "p15": 2.9, "p25": 3.0, "p50": 3.3, "p75": 3.7, "p85": 3.9,
                    "p90": 4.0, "p95": 4.2, "p97": 4.3, "p99": 4.5, "p999": 4.8
                  }
                ]
                """.trimIndent()
            )
        )

        val first = measurementRepository.getMeasurementNorms(ChartType.WFA, Gender.MALE)
        assertTrue("Expected norms fetch to succeed, got: ${first.exceptionOrNull()}", first.isSuccess)
        assertEquals(1, first.getOrThrow().size)
        assertEquals(3.3, first.getOrThrow().first().p50, 0.001)
        assertEquals(1, chartNormDao.getNorms(ChartType.WFA.name, Gender.MALE.name).size)

        // Force cache expiration and simulate server failure
        coEvery { appDataStore.getLastNormsSyncTime(ChartType.WFA.name, Gender.MALE.name) } returns 0L
        mockWebServer.enqueue(MockResponse().setResponseCode(500))

        val fallback = measurementRepository.getMeasurementNorms(ChartType.WFA, Gender.MALE)
        assertTrue(fallback.isSuccess)
        assertEquals(3.3, fallback.getOrThrow().first().p50, 0.001)
    }

    private suspend fun seedSyncedChild(childId: UUID) {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "id": "$childId",
                    "name": "SeedChild",
                    "birthDate": "2024-03-01",
                    "gender": "MALE",
                    "isPremature": false,
                    "gestationalWeeks": null,
                    "allergies": [],
                    "chronicDiseases": [],
                    "pastDiseases": [],
                    "specialFeatures": []
                  }
                ]
                """.trimIndent()
            )
        )
        childRepository.syncChildren(force = true)
        mockWebServer.takeRequest()
    }
}
