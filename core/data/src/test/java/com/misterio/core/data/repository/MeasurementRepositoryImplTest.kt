package com.misterio.core.data.repository

import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.dao.ChartNormDao
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.MeasurementDao
import com.misterio.core.database.entity.ChartNormEntity
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.MeasurementEntity
import com.misterio.core.domain.model.ChartType
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.network.api.MeasurementApi
import com.misterio.curakid.core.common.AppDataStore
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

class MeasurementRepositoryImplTest {

    private val measurementApi: MeasurementApi = mockk(relaxed = true)
    private val measurementDao: MeasurementDao = mockk(relaxed = true)
    private val childDao: ChildDao = mockk(relaxed = true)
    private val chartNormDao: ChartNormDao = mockk(relaxed = true)
    private val appDataStore: AppDataStore = mockk(relaxed = true)
    private val syncManager: SyncManager = mockk(relaxed = true)

    private lateinit var repository: MeasurementRepositoryImpl

    private val childId = UUID.randomUUID()
    private val syncedChild = ChildEntity(
        id = childId,
        name = "Alex",
        birthDate = LocalDate.of(2024, 1, 1),
        gender = "MALE",
        isPremature = false,
        isSynced = true
    )
    private val unsyncedMeasurement = MeasurementEntity(
        id = UUID.randomUUID(),
        childId = childId,
        measurementDate = LocalDateTime.of(2026, 6, 1, 10, 0),
        aiReportId = null,
        weightKg = 9.2,
        heightCm = 74.0,
        headCircCm = 45.0,
        isSynced = false
    )

    @Before
    fun setUp() {
        repository = MeasurementRepositoryImpl(
            measurementApi = measurementApi,
            measurementDao = measurementDao,
            childDao = childDao,
            chartNormDao = chartNormDao,
            appDataStore = appDataStore,
            syncManager = syncManager
        )
    }

    @Test
    fun `syncPending skips measurements whose child is unsynced`() = runTest {
        coEvery { measurementDao.getUnsyncedMeasurements() } returns listOf(unsyncedMeasurement)
        coEvery { childDao.getChildById(childId) } returns syncedChild.copy(isSynced = false)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify(exactly = 0) { measurementApi.addMeasurement(any(), any()) }
    }

    @Test
    fun `syncPending marks measurement synced when server returns 400 BadRequest`() = runTest {
        coEvery { measurementDao.getUnsyncedMeasurements() } returns listOf(unsyncedMeasurement)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        val errBody = """{"message":"invalid"}""".toResponseBody("application/json".toMediaType())
        coEvery { measurementApi.addMeasurement(childId, any()) } returns Response.error(400, errBody)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { measurementDao.insertMeasurement(match { it.id == unsyncedMeasurement.id && it.isSynced }) }
    }

    @Test
    fun `syncPending returns TransientFailure on UnknownHostException`() = runTest {
        coEvery { measurementDao.getUnsyncedMeasurements() } returns listOf(unsyncedMeasurement)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        coEvery { measurementApi.addMeasurement(childId, any()) } throws UnknownHostException("offline")

        val result = repository.syncPending()

        assertTrue(result is SyncResult.TransientFailure)
    }

    @Test
    fun `getMeasurementNorms returns cached norms when cache is fresh`() = runTest {
        val cached = listOf(
            ChartNormEntity(
                chartType = ChartType.WFA.name,
                gender = Gender.MALE.name,
                x = 30.0,
                p01 = 2.5,
                p1 = 2.8,
                p3 = 3.0,
                p5 = 3.2,
                p10 = 3.4,
                p15 = 3.5,
                p25 = 3.8,
                p50 = 4.2,
                p75 = 4.6,
                p85 = 4.9,
                p90 = 5.1,
                p95 = 5.3,
                p97 = 5.4,
                p99 = 5.7,
                p999 = 6.0
            )
        )
        coEvery { chartNormDao.getNorms(ChartType.WFA.name, Gender.MALE.name) } returns cached
        coEvery { appDataStore.getLastNormsSyncTime(ChartType.WFA.name, Gender.MALE.name) } returns
            System.currentTimeMillis()

        val result = repository.getMeasurementNorms(ChartType.WFA, Gender.MALE)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.size)
        coVerify(exactly = 0) { measurementApi.getMeasurementNorms(any(), any()) }
    }

    @Test
    fun `getMeasurementNorms falls back to stale cache when network fails`() = runTest {
        val cached = listOf(
            ChartNormEntity(
                chartType = ChartType.WFA.name,
                gender = Gender.MALE.name,
                x = 30.0,
                p01 = 2.5,
                p1 = 2.8,
                p3 = 3.0,
                p5 = 3.2,
                p10 = 3.4,
                p15 = 3.5,
                p25 = 3.8,
                p50 = 4.2,
                p75 = 4.6,
                p85 = 4.9,
                p90 = 5.1,
                p95 = 5.3,
                p97 = 5.4,
                p99 = 5.7,
                p999 = 6.0
            )
        )
        coEvery { chartNormDao.getNorms(ChartType.WFA.name, Gender.MALE.name) } returns cached
        coEvery { appDataStore.getLastNormsSyncTime(ChartType.WFA.name, Gender.MALE.name) } returns 0L
        coEvery { measurementApi.getMeasurementNorms(ChartType.WFA.name, Gender.MALE.name) } throws
            UnknownHostException("offline")

        val result = repository.getMeasurementNorms(ChartType.WFA, Gender.MALE)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.size)
    }

    @Test
    fun `syncPending returns PermanentFailure on 403 Forbidden`() = runTest {
        coEvery { measurementDao.getUnsyncedMeasurements() } returns listOf(unsyncedMeasurement)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        val errBody = """{"message":"forbidden"}""".toResponseBody("application/json".toMediaType())
        coEvery { measurementApi.addMeasurement(childId, any()) } returns Response.error(403, errBody)

        val result = repository.syncPending()

        assertTrue(result is SyncResult.PermanentFailure)
        coVerify(exactly = 0) { measurementDao.insertMeasurement(any()) }
    }
}
