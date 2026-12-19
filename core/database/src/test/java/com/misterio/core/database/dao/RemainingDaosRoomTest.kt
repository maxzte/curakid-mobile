package com.misterio.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.entity.ChartNormEntity
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.ChildReportEntity
import com.misterio.core.database.entity.LifePeriodEntity
import com.misterio.core.domain.model.LifePeriodDescription
import com.misterio.core.domain.model.Milestones
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.Question
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemainingDaosRoomTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `ChartNormDao inserts filters orders ascending by x and deletes matching group only`() = runTest {
        val dao = db.chartNormDao()
        val weightMale12 = chartNorm(chartType = "WEIGHT_FOR_AGE", gender = "MALE", x = 12.0, p50 = 9.6)
        val weightMale0 = chartNorm(chartType = "WEIGHT_FOR_AGE", gender = "MALE", x = 0.0, p50 = 3.3)
        val weightMale6 = chartNorm(chartType = "WEIGHT_FOR_AGE", gender = "MALE", x = 6.0, p50 = 7.9)
        val weightFemale0 = chartNorm(chartType = "WEIGHT_FOR_AGE", gender = "FEMALE", x = 0.0, p50 = 3.2)
        val heightMale0 = chartNorm(chartType = "HEIGHT_FOR_AGE", gender = "MALE", x = 0.0, p50 = 49.9)

        dao.insertNorms(listOf(weightMale12, weightFemale0, weightMale0, heightMale0, weightMale6))

        val maleWeights = dao.getNorms("WEIGHT_FOR_AGE", "MALE")
        assertEquals(listOf(0.0, 6.0, 12.0), maleWeights.map { it.x })
        assertEquals(listOf(weightMale0, weightMale6, weightMale12), maleWeights)

        dao.deleteNorms("WEIGHT_FOR_AGE", "MALE")

        assertTrue(dao.getNorms("WEIGHT_FOR_AGE", "MALE").isEmpty())
        assertEquals(listOf(weightFemale0), dao.getNorms("WEIGHT_FOR_AGE", "FEMALE"))
        assertEquals(listOf(heightMale0), dao.getNorms("HEIGHT_FOR_AGE", "MALE"))
    }

    @Test
    fun `ChildReportDao inserts queries newest-first and deletes only target child reports`() = runTest {
        val childA = UUID.randomUUID()
        val childB = UUID.randomUUID()
        db.childDao().insertChild(childEntity(childA, "Артем"))
        db.childDao().insertChild(childEntity(childB, "Марія"))

        val dao = db.childReportDao()
        val olderA = reportEntity(
            childId = childA,
            reportText = "Older report",
            createdAt = LocalDateTime.of(2025, 1, 10, 8, 0),
        )
        val newerA = reportEntity(
            childId = childA,
            reportText = "Newer report",
            createdAt = LocalDateTime.of(2025, 3, 15, 12, 30),
        )
        val singleB = reportEntity(
            childId = childB,
            reportText = "Other child report",
            createdAt = LocalDateTime.of(2025, 2, 1, 9, 0),
        )

        dao.insertReport(olderA)
        dao.insertReports(listOf(newerA, singleB))

        assertEquals(newerA, dao.getReportById(newerA.id).first())
        assertNull(dao.getReportById(UUID.randomUUID()).first())
        assertEquals(singleB, dao.getReportBy(childB).first())
        assertEquals(listOf(newerA.id, olderA.id), dao.getReports(childA).first().map { it.id })

        dao.deleteReport(childA)

        assertTrue(dao.getReports(childA).first().isEmpty())
        assertNull(dao.getReportBy(childA).first())
        assertEquals(listOf(singleB.id), dao.getReports(childB).first().map { it.id })
    }

    @Test
    fun `LifePeriodDao orders ascending by minMonths and syncWithServer prunes upserts and clears`() = runTest {
        val dao = db.lifePeriodDao()
        val stale = lifePeriod(code = "P_12_18", label = "12-18m", minMonths = 12, maxMonths = 18)
        val kept = lifePeriod(code = "P_0_3", label = "0-3m", minMonths = 0, maxMonths = 3)
        val middle = lifePeriod(code = "P_6_9", label = "6-9m", minMonths = 6, maxMonths = 9)

        dao.insertLifePeriods(listOf(stale, kept, middle))

        assertEquals(listOf(kept.id, middle.id, stale.id), dao.getLifePeriods().first().map { it.id })
        assertEquals(middle, dao.getLifePeriodById(middle.id).first())
        assertNull(dao.getLifePeriodById(UUID.randomUUID()).first())

        val keptUpdated = kept.copy(label = "0-3m updated")
        val added = lifePeriod(code = "P_3_6", label = "3-6m", minMonths = 3, maxMonths = 6)
        dao.syncWithServer(listOf(added, keptUpdated))

        val afterSync = dao.getLifePeriods().first()
        assertEquals(listOf(keptUpdated.id, added.id), afterSync.map { it.id })
        assertEquals("0-3m updated", dao.getLifePeriodById(kept.id).first()?.label)
        assertNull(dao.getLifePeriodById(stale.id).first())
        assertNull(dao.getLifePeriodById(middle.id).first())

        dao.syncWithServer(emptyList())

        assertTrue(dao.getLifePeriods().first().isEmpty())
    }

    private fun chartNorm(
        chartType: String,
        gender: String,
        x: Double,
        p50: Double,
    ) = ChartNormEntity(
        chartType = chartType,
        gender = gender,
        x = x,
        p01 = p50 - 3.0,
        p1 = p50 - 2.5,
        p3 = p50 - 2.0,
        p5 = p50 - 1.5,
        p10 = p50 - 1.0,
        p15 = p50 - 0.8,
        p25 = p50 - 0.5,
        p50 = p50,
        p75 = p50 + 0.5,
        p85 = p50 + 0.8,
        p90 = p50 + 1.0,
        p95 = p50 + 1.5,
        p97 = p50 + 2.0,
        p99 = p50 + 2.5,
        p999 = p50 + 3.0,
    )

    private fun childEntity(id: UUID, name: String) = ChildEntity(
        id = id,
        name = name,
        birthDate = LocalDate.of(2024, 5, 1),
        gender = "MALE",
        isSynced = true,
    )

    private fun reportEntity(
        childId: UUID,
        reportText: String,
        createdAt: LocalDateTime,
    ) = ChildReportEntity(
        id = UUID.randomUUID(),
        childId = childId,
        lifePeriodId = null,
        triggerMeasurementId = null,
        reportText = reportText,
        recommendations = "Continue monitoring",
        isFallback = false,
        urgencyScore = 0.2,
        createdAt = createdAt,
    )

    private fun lifePeriod(
        code: String,
        label: String,
        minMonths: Int,
        maxMonths: Int,
    ) = LifePeriodEntity(
        id = UUID.randomUUID(),
        code = code,
        label = label,
        about = LifePeriodDescription(
            title = label,
            subtitle = "Stage $code",
            milestones = Milestones(movement = "Moves", speech = "Coos", cognition = "Tracks"),
            tips = listOf("Tummy time"),
        ),
        minMonths = minMonths,
        maxMonths = maxMonths,
        questions = listOf(
            Question(
                id = UUID.randomUUID(),
                text = "Holds head?",
                domain = "MOTOR",
                weight = 1.0,
                options = listOf(
                    Option(id = UUID.randomUUID(), text = "Yes", value = 1.0, displayOrder = 1),
                ),
            )
        ),
    )
}
