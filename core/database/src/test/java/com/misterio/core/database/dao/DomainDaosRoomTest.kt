package com.misterio.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.misterio.core.database.AppDatabase
import com.misterio.core.database.entity.AssessmentEntity
import com.misterio.core.database.entity.ChatMessageEntity
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.ChildSkillAssessmentEntity
import com.misterio.core.database.entity.MeasurementEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
class DomainDaosRoomTest {

    private lateinit var db: AppDatabase
    private val childId = UUID.randomUUID()

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        db.childDao().insertChild(
            ChildEntity(
                id = childId,
                name = "Артем",
                birthDate = LocalDate.of(2024, 2, 1),
                gender = "MALE",
                isSynced = true,
            )
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `MeasurementDao returns measurements newest-first and tracks sync status`() = runTest {
        val dao = db.measurementDao()
        val older = MeasurementEntity(
            id = UUID.randomUUID(),
            childId = childId,
            measurementDate = LocalDateTime.of(2025, 1, 1, 9, 0),
            aiReportId = null,
            weightKg = 6.2,
            heightCm = 61.0,
            headCircCm = 40.0,
            isSynced = true,
        )
        val newer = MeasurementEntity(
            id = UUID.randomUUID(),
            childId = childId,
            measurementDate = LocalDateTime.of(2025, 3, 1, 9, 0),
            aiReportId = null,
            weightKg = 7.4,
            heightCm = 65.5,
            headCircCm = 42.0,
            isSynced = false,
        )
        dao.insertMeasurements(listOf(older, newer))

        val list = dao.getMeasurementsForChild(childId).first()
        assertEquals(listOf(newer.id, older.id), list.map { it.id })
        assertEquals(listOf(newer.id), dao.getUnsyncedMeasurements().map { it.id })

        dao.markAsSynced(newer.id)
        assertTrue(dao.getUnsyncedMeasurements().isEmpty())
    }

    @Test
    fun `AssessmentDao filters by child and age and tracks ChildSkillAssessment sync`() = runTest {
        val dao = db.assessmentDao()
        val m3 = AssessmentEntity(UUID.randomUUID(), childId, "Holds head", "MOTOR", ageInMonths = 3, achieved = true)
        val m6 = AssessmentEntity(UUID.randomUUID(), childId, "Sits up", "MOTOR", ageInMonths = 6, achieved = false)
        dao.insertAssessments(listOf(m3, m6))

        assertEquals(listOf(m3.id), dao.getAssessmentsForAge(childId, 3).first().map { it.id })

        val skill = ChildSkillAssessmentEntity(
            id = UUID.randomUUID(),
            childId = childId,
            periodId = UUID.randomUUID(),
            answers = emptyList(),
            assessmentDate = "2025-04-01",
            isSynced = false,
        )
        dao.insertChildAssessment(skill)
        assertEquals(listOf(skill.id), dao.getUnsyncedAssessments().map { it.id })

        dao.markAsSynced(skill.id)
        assertTrue(dao.getUnsyncedAssessments().isEmpty())
    }

    @Test
    fun `ChatDao orders messages ascending by createdAt and clears per child`() = runTest {
        val dao = db.chatDao()
        val second = ChatMessageEntity(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "Second",
            aiText = "Reply 2",
            createdAt = "2025-04-01T10:05:00Z",
        )
        val first = ChatMessageEntity(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "First",
            aiText = "Reply 1",
            createdAt = "2025-04-01T10:00:00Z",
        )
        dao.insertMessages(listOf(second, first))

        assertEquals(listOf("First", "Second"), dao.getMessagesForChild(childId).first().map { it.userText })

        dao.clearMessagesForChild(childId)
        assertTrue(dao.getMessagesForChild(childId).first().isEmpty())
    }
}
