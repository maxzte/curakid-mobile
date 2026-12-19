package com.misterio.core.data.repository

import com.misterio.core.data.util.SyncManager
import com.misterio.core.database.dao.AssessmentDao
import com.misterio.core.database.dao.ChildDao
import com.misterio.core.database.dao.LifePeriodDao
import com.misterio.core.database.entity.ChildEntity
import com.misterio.core.database.entity.ChildSkillAssessmentEntity
import com.misterio.core.database.entity.LifePeriodEntity
import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.AssessmentAnswer
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.Question
import com.misterio.core.domain.sync.SyncResult
import com.misterio.core.network.api.AssessmentApi
import com.misterio.core.network.dto.AssessmentResponse
import com.misterio.core.network.dto.CompletePeriodAssessmentResponse
import com.misterio.core.network.dto.DomainReadinessResponse
import com.misterio.core.network.dto.PeriodReadinessResponse
import com.misterio.core.network.dto.SaveAnswersResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Instant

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

    @Test
    fun `syncPending returns Success when no unsynced assessments exist`() = runTest {
        coEvery { dao.getUnsyncedAssessments() } returns emptyList()

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify(exactly = 0) { api.saveAssessmentAnswers(any(), any(), any()) }
    }

    @Test
    fun `syncPending maps valid answers and skips answers missing question or option`() = runTest {
        val questionId = UUID.randomUUID()
        val optionId = UUID.randomUUID()
        val question = Question(
            id = questionId,
            text = "Walks independently?",
            domain = "MOTOR",
            weight = 1.0,
            options = listOf(Option(id = optionId, text = "Yes", value = 1.0, displayOrder = 0))
        )
        val validAnswer = AssessmentAnswer(
            id = UUID.randomUUID(),
            question = question,
            selectedOption = question.options.first(),
            answeredAt = Instant.parse("2026-12-01T10:00:00Z")
        )
        val incompleteAnswer = AssessmentAnswer(
            id = UUID.randomUUID(),
            question = null,
            selectedOption = question.options.first(),
            answeredAt = Instant.parse("2026-12-01T10:05:00Z")
        )
        val assessment = unsyncedAssessment.copy(answers = listOf(validAnswer, incompleteAnswer))
        coEvery { dao.getUnsyncedAssessments() } returns listOf(assessment)
        coEvery { childDao.getChildById(childId) } returns syncedChild
        coEvery { api.saveAssessmentAnswers(childId, assessment.id, any()) } returns
            Response.success(
                SaveAnswersResponse(
                    assessments = listOf(
                        AssessmentResponse(
                            id = assessment.id,
                            childId = childId,
                            answers = emptyList(),
                            assessmentDate = "2026-12-01"
                        )
                    )
                )
            )

        val result = repository.syncPending()

        assertEquals(SyncResult.Success, result)
        coVerify {
            api.saveAssessmentAnswers(
                childId,
                assessment.id,
                match { it.answers.size == 1 && it.answers.first().questionId == questionId }
            )
        }
        coVerify(exactly = 0) { dao.deleteChildAssessment(any()) }
        coVerify { dao.insertChildAssessment(match { it.id == assessment.id && it.isSynced }) }
    }

    @Test
    fun `getChildAssessments emits mapped domain assessments`() = runTest {
        every { dao.getChildAssessments(childId) } returns flowOf(listOf(unsyncedAssessment))

        val result = repository.getChildAssessments(childId).first()

        assertEquals(1, result.size)
        assertEquals(unsyncedAssessment.id, result.first().id)
        assertEquals(childId, result.first().childId)
    }

    @Test
    fun `syncChildAssessments skips unsynced local ids and inserts server assessments`() = runTest {
        val syncedServerId = UUID.randomUUID()
        val remoteAssessments = listOf(
            AssessmentResponse(
                id = unsyncedAssessment.id,
                childId = childId,
                answers = emptyList(),
                assessmentDate = "2026-12-01"
            ),
            AssessmentResponse(
                id = syncedServerId,
                childId = childId,
                answers = emptyList(),
                assessmentDate = "2026-12-02"
            )
        )
        coEvery { api.getAssessments(childId) } returns Response.success(remoteAssessments)
        coEvery { dao.getUnsyncedAssessments() } returns listOf(unsyncedAssessment)

        val result = repository.syncChildAssessments(childId)

        assertTrue(result.isSuccess)
        coVerify {
            dao.insertChildAssessments(match { list ->
                list.size == 1 && list.first().id == syncedServerId && list.first().isSynced
            })
        }
    }

    @Test
    fun `syncChildAssessments does not insert when body is empty`() = runTest {
        coEvery { api.getAssessments(childId) } returns Response.success(emptyList())

        val result = repository.syncChildAssessments(childId)

        assertTrue(result.isSuccess)
        coVerify(exactly = 0) { dao.insertChildAssessments(any()) }
    }

    @Test
    fun `getPeriodReadiness returns mapped readiness on success`() = runTest {
        coEvery { api.getReadiness(childId, "M12") } returns Response.success(
            PeriodReadinessResponse(
                isReady = true,
                completionPercent = 90,
                requiredPercent = 80,
                domainStatus = listOf(
                    DomainReadinessResponse(
                        domain = "MOTOR",
                        completionPercent = 90,
                        isReady = true,
                        requiredPercent = 80
                    )
                ),
                reasons = emptyList(),
                canTransitionEarly = false
            )
        )

        val result = repository.getPeriodReadiness(childId, "M12")

        assertTrue(result.isSuccess)
        assertEquals(true, result.getOrThrow().isReady)
        assertEquals(90, result.getOrThrow().completionPercent)
    }

    @Test
    fun `saveAnswerForChild optimistically saves and replaces id when server returns new id`() = runTest {
        val periodId = UUID.randomUUID()
        val serverId = UUID.randomUUID()
        val questionId = UUID.randomUUID()
        val optionId = UUID.randomUUID()
        val period = LifePeriodEntity(
            id = periodId,
            code = "M12",
            label = "12 months",
            about = null,
            minMonths = 12,
            maxMonths = 18,
            questions = listOf(
                Question(
                    id = questionId,
                    text = "Says mama?",
                    domain = "LANGUAGE",
                    weight = 1.0,
                    options = listOf(Option(id = optionId, text = "Yes", value = 1.0, displayOrder = 0))
                )
            )
        )
        every { dao.getChildAssessments(childId) } returns flowOf(emptyList())
        every { lifePeriodDao.getLifePeriodById(periodId) } returns flowOf(period)
        coEvery { api.saveAssessmentAnswers(childId, periodId, any()) } returns Response.success(
            SaveAnswersResponse(
                assessments = listOf(
                    AssessmentResponse(
                        id = serverId,
                        childId = childId,
                        answers = emptyList(),
                        assessmentDate = "2026-12-01"
                    )
                )
            )
        )

        val result = repository.saveAnswerForChild(periodId, childId, Answer(questionId, optionId))

        assertTrue(result.isSuccess)
        assertEquals(serverId, result.getOrThrow().id)
        coVerify { dao.insertChildAssessment(match { it.id == periodId && !it.isSynced && it.answers.size == 1 }) }
        coVerify { dao.deleteChildAssessment(periodId) }
        coVerify { dao.insertChildAssessment(match { it.id == serverId && it.isSynced && it.periodId == periodId }) }
    }

    @Test
    fun `saveAnswerForChild schedules sync and returns optimistic assessment on network error`() = runTest {
        val periodId = UUID.randomUUID()
        val questionId = UUID.randomUUID()
        val optionId = UUID.randomUUID()
        every { dao.getChildAssessments(childId) } returns flowOf(emptyList())
        every { lifePeriodDao.getLifePeriodById(periodId) } returns flowOf(null)
        coEvery { api.saveAssessmentAnswers(childId, periodId, any()) } throws IOException("offline")

        val result = repository.saveAnswerForChild(periodId, childId, Answer(questionId, optionId))

        assertTrue(result.isSuccess)
        assertEquals(periodId, result.getOrThrow().id)
        verify { syncManager.scheduleSync() }
    }

    @Test
    fun `saveAnswerForChild returns optimistic assessment when server returns empty list`() = runTest {
        val periodId = UUID.randomUUID()
        every { dao.getChildAssessments(childId) } returns flowOf(emptyList())
        every { lifePeriodDao.getLifePeriodById(periodId) } returns flowOf(null)
        coEvery { api.saveAssessmentAnswers(childId, periodId, any()) } returns
            Response.success(SaveAnswersResponse(assessments = emptyList()))

        val result = repository.saveAnswerForChild(periodId, childId, Answer(UUID.randomUUID(), UUID.randomUUID()))

        assertTrue(result.isSuccess)
        assertEquals(periodId, result.getOrThrow().id)
    }

    @Test
    fun `updateAnswerForChild optimistically updates and saves server response`() = runTest {
        val assessmentId = UUID.randomUUID()
        val periodId = UUID.randomUUID()
        val questionId = UUID.randomUUID()
        val optionId = UUID.randomUUID()
        val original = unsyncedAssessment.copy(id = assessmentId, periodId = periodId, isSynced = true)
        val period = LifePeriodEntity(
            id = periodId,
            code = "M12",
            label = "12 months",
            about = null,
            minMonths = 12,
            maxMonths = 18,
            questions = listOf(
                Question(
                    id = questionId,
                    text = "Waves bye?",
                    domain = "SOCIAL",
                    weight = 1.0,
                    options = listOf(Option(id = optionId, text = "Yes", value = 1.0, displayOrder = 0))
                )
            )
        )
        coEvery { dao.getChildAssessmentById(assessmentId) } returns original
        every { lifePeriodDao.getLifePeriods() } returns flowOf(listOf(period))
        coEvery { api.updateAssessmentAnswers(childId, assessmentId, any()) } returns Response.success(
            AssessmentResponse(
                id = assessmentId,
                childId = childId,
                answers = emptyList(),
                assessmentDate = "2026-12-03"
            )
        )

        val result = repository.updateAnswerForChild(childId, assessmentId, Answer(questionId, optionId))

        assertTrue(result.isSuccess)
        assertEquals(assessmentId, result.getOrThrow().id)
        coVerify { dao.insertChildAssessment(match { it.id == assessmentId && !it.isSynced && it.answers.size == 1 }) }
        coVerify { dao.insertChildAssessment(match { it.id == assessmentId && it.isSynced && it.periodId == periodId }) }
    }

    @Test
    fun `updateAnswerForChild schedules sync and returns optimistic entity on failure`() = runTest {
        val assessmentId = UUID.randomUUID()
        val periodId = UUID.randomUUID()
        val questionId = UUID.randomUUID()
        val optionId = UUID.randomUUID()
        val original = unsyncedAssessment.copy(id = assessmentId, periodId = periodId, isSynced = true)
        val period = LifePeriodEntity(
            id = periodId,
            code = "M12",
            label = "12 months",
            about = null,
            minMonths = 12,
            maxMonths = 18,
            questions = listOf(
                Question(
                    id = questionId,
                    text = "Claps hands?",
                    domain = "MOTOR",
                    weight = 1.0,
                    options = listOf(Option(id = optionId, text = "Yes", value = 1.0, displayOrder = 0))
                )
            )
        )
        coEvery { dao.getChildAssessmentById(assessmentId) } returns original
        every { lifePeriodDao.getLifePeriods() } returns flowOf(listOf(period))
        coEvery { api.updateAssessmentAnswers(childId, assessmentId, any()) } throws IOException("offline")

        val result = repository.updateAnswerForChild(childId, assessmentId, Answer(questionId, optionId))

        assertTrue(result.isSuccess)
        assertEquals(assessmentId, result.getOrThrow().id)
        verify { syncManager.scheduleSync() }
    }

    @Test
    fun `updateAnswerForChild fails and schedules sync when no local entity exists`() = runTest {
        val assessmentId = UUID.randomUUID()
        coEvery { dao.getChildAssessmentById(assessmentId) } returns null
        coEvery { api.updateAssessmentAnswers(childId, assessmentId, any()) } throws IOException("offline")

        val result = repository.updateAnswerForChild(childId, assessmentId, Answer(UUID.randomUUID(), UUID.randomUUID()))

        assertTrue(result.isFailure)
        verify { syncManager.scheduleSync() }
    }

    @Test
    fun `completePeriod inserts returned assessments and returns result with completedAt`() = runTest {
        val periodId = UUID.randomUUID()
        val reportId = UUID.randomUUID()
        val period = LifePeriodEntity(
            id = periodId,
            code = "M12",
            label = "12 months",
            about = null,
            minMonths = 12,
            maxMonths = 18,
            questions = emptyList()
        )
        every { lifePeriodDao.getLifePeriods() } returns flowOf(listOf(period))
        coEvery { api.completeAssessment(childId, any()) } returns Response.success(
            CompletePeriodAssessmentResponse(
                periodCode = "M12",
                completionPercent = 100,
                requiredPercent = 80,
                completedAt = "2026-12-10T12:00:00Z",
                assessments = listOf(
                    AssessmentResponse(
                        id = UUID.randomUUID(),
                        childId = childId,
                        answers = emptyList(),
                        assessmentDate = "2026-12-10"
                    )
                ),
                reportId = reportId
            )
        )

        val result = repository.completePeriod(childId, "M12", allowEarlyTransition = false)

        assertTrue(result.isSuccess)
        val completed = result.getOrThrow()
        assertEquals("M12", completed.periodCode)
        assertEquals(100, completed.completionPercent)
        assertEquals(reportId, completed.reportId)
        assertEquals("2026-12-10T12:00:00Z", completed.assessments.first().completedAt)
        coVerify { dao.insertChildAssessments(match { it.size == 1 && it.first().periodId == periodId }) }
    }

    @Test
    fun `completePeriod returns failure when api throws`() = runTest {
        coEvery { api.completeAssessment(childId, any()) } throws IOException("network error")

        val result = repository.completePeriod(childId, "M12", allowEarlyTransition = true)

        assertTrue(result.isFailure)
    }
}
