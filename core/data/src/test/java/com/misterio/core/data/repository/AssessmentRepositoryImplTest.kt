package com.misterio.core.data.repository

import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.dao.AssessmentDao
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.LifePeriodDao
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.ChildSkillAssessmentEntity
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.network.api.AssessmentApi
import com.misterio.core.network.dto.AssessmentResponse
import com.misterio.core.network.dto.SaveAnswersResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.util.UUID

class AssessmentRepositoryImplTest {

    private val api: AssessmentApi = mockk(relaxed = true)
    private val dao: AssessmentDao = mockk(relaxed = true)
    private val childDao: ChildDao = mockk(relaxed = true)
    private val lifePeriodDao: LifePeriodDao = mockk(relaxed = true)
    private val syncManager: SyncManager = mockk(relaxed = true)

    private lateinit var repository: AssessmentRepositoryImpl

    private val childId = UUID.randomUUID()
    private val syncedChild = ChildEntity(
        id = childId,
        name = "Alex",
        birthDate = LocalDate.of(2024, 1, 1),
        gender = "MALE",
        isPremature = false,
        isSynced = true
    )
    private val unsyncedAssessment = ChildSkillAssessmentEntity(
        id = UUID.randomUUID(),
        childId = childId,
        periodId = UUID.randomUUID(),
        answers = emptyList(),
        assessmentDate = "2026-12-01",
        isSynced = false
    )

    @Before
    fun setUp() {
        repository = AssessmentRepositoryImpl(
            api = api,
            dao = dao,
            childDao = childDao,
            lifePeriodDao = lifePeriodDao,
            syncManager = syncManager
        )
    }

    @Test
    fun `syncPending skips assessments whose child is unsynced`() = runTest {
        coEvery { dao.getUnsyncedAssessments() } returns listOf(unsyncedAssessment)
        coEvery { childDao.getChildById(childId) } returns syncedChild.copy(isSynced = false)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify(exactly = 0) { api.saveAssessmentAnswers(any(), any(), any()) }
    }

    @Test
    fun `syncPending replaces local assessment when server returns different id`() = runTest {
        val serverId = UUID.randomUUID()
        coEvery { dao.getUnsyncedAssessments() } returns listOf(unsyncedAssessment)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        val response = SaveAnswersResponse(
            assessments = listOf(
                AssessmentResponse(
                    id = serverId,
                    childId = childId,
                    answers = emptyList(),
                    assessmentDate = "2026-12-01"
                )
            )
        )
        coEvery { api.saveAssessmentAnswers(childId, unsyncedAssessment.id, any()) } returns
            Response.success(response)

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { dao.deleteChildAssessment(unsyncedAssessment.id) }
        coVerify { dao.insertChildAssessment(match { it.id == serverId && it.isSynced }) }
    }

    @Test
    fun `syncPending marks assessment synced when server returns empty assessments`() = runTest {
        coEvery { dao.getUnsyncedAssessments() } returns listOf(unsyncedAssessment)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        coEvery { api.saveAssessmentAnswers(childId, unsyncedAssessment.id, any()) } returns
            Response.success(SaveAnswersResponse(assessments = emptyList()))

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify { dao.markAsSynced(unsyncedAssessment.id) }
    }

    @Test
    fun `syncPending returns TransientFailure on SocketTimeoutException`() = runTest {
        coEvery { dao.getUnsyncedAssessments() } returns listOf(unsyncedAssessment)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        coEvery { api.saveAssessmentAnswers(childId, unsyncedAssessment.id, any()) } throws
            SocketTimeoutException("timeout")

        val result = repository.syncPending()

        assertTrue(result is SyncResult.TransientFailure)
    }
}
