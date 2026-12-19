package com.misterio.core.domain.usecase

import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.ChartType
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.ChildAssessment
import com.misterio.core.domain.model.CompletePeriodResult
import com.misterio.core.domain.model.DomainReadiness
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.PeriodReadiness
import com.misterio.core.domain.repository.AiRepository
import com.misterio.core.domain.repository.AssessmentRepository
import com.misterio.core.domain.repository.ChildRepository
import com.misterio.core.domain.repository.MeasurementRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class ChildAndMeasurementUseCasesTest {

    private val childRepository: ChildRepository = mockk()
    private val measurementRepository: MeasurementRepository = mockk()
    private val assessmentRepository: AssessmentRepository = mockk()
    private val aiRepository: AiRepository = mockk()

    private fun sampleChild(id: UUID = UUID.randomUUID(), name: String = "Mia"): Child = Child(
        id = id,
        name = name,
        birthDate = LocalDate.of(2024, 6, 15),
        gender = Gender.FEMALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = listOf("Peanuts"),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    // region AddChildUseCase

    @Test
    fun addChild_blankName_returnsFailureWithoutCallingRepository() = runTest {
        val useCase = AddChildUseCase(childRepository)

        val result = useCase(name = "   ", birthDate = 1_700_000_000_000L, gender = Gender.FEMALE)

        assertTrue(result.isFailure)
        assertEquals("All child details are required", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) {
            childRepository.addChild(any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
        coVerify(exactly = 0) { childRepository.setSelectedChildId(any()) }
    }

    @Test
    fun addChild_nonPositiveBirthDate_returnsFailureWithoutCallingRepository() = runTest {
        val useCase = AddChildUseCase(childRepository)

        val zeroResult = useCase(name = "Mia", birthDate = 0L, gender = Gender.FEMALE)
        val negativeResult = useCase(name = "Mia", birthDate = -10L, gender = Gender.MALE)

        assertTrue(zeroResult.isFailure)
        assertEquals("All child details are required", zeroResult.exceptionOrNull()?.message)
        assertTrue(negativeResult.isFailure)
        assertEquals("All child details are required", negativeResult.exceptionOrNull()?.message)
        coVerify(exactly = 0) {
            childRepository.addChild(any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
        coVerify(exactly = 0) { childRepository.setSelectedChildId(any()) }
    }

    @Test
    fun addChild_success_forwardsAllDetailsAndSelectsCreatedChild() = runTest {
        val useCase = AddChildUseCase(childRepository)
        val childId = UUID.randomUUID()
        coEvery {
            childRepository.addChild(
                name = "Leo",
                birthDate = 1_700_000_000_000L,
                gender = Gender.MALE,
                isPremature = true,
                gestationalWeeks = 34,
                allergies = listOf("Milk"),
                chronicDiseases = listOf("Asthma"),
                pastDiseases = listOf("Flu"),
                specialFeatures = listOf("Left-handed")
            )
        } returns Result.success(childId)
        coEvery { childRepository.setSelectedChildId(childId) } returns Unit

        val result = useCase(
            name = "Leo",
            birthDate = 1_700_000_000_000L,
            gender = Gender.MALE,
            isPremature = true,
            gestationalWeeks = 34,
            allergies = listOf("Milk"),
            chronicDiseases = listOf("Asthma"),
            pastDiseases = listOf("Flu"),
            specialFeatures = listOf("Left-handed")
        )

        assertEquals(Result.success(Unit), result)
        coVerify(exactly = 1) { childRepository.setSelectedChildId(childId) }
    }

    @Test
    fun addChild_defaultOptionalArgs_forwardsDefaults() = runTest {
        val useCase = AddChildUseCase(childRepository)
        val childId = UUID.randomUUID()
        coEvery {
            childRepository.addChild(
                "Mia",
                1_700_000_000_000L,
                Gender.FEMALE,
                false,
                null,
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList()
            )
        } returns Result.success(childId)
        coEvery { childRepository.setSelectedChildId(childId) } returns Unit

        val result = useCase("Mia", 1_700_000_000_000L, Gender.FEMALE)

        assertTrue(result.isSuccess)
        coVerify(exactly = 1) {
            childRepository.addChild(
                "Mia",
                1_700_000_000_000L,
                Gender.FEMALE,
                false,
                null,
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList()
            )
        }
        coVerify(exactly = 1) { childRepository.setSelectedChildId(childId) }
    }

    @Test
    fun addChild_repositoryFailure_doesNotSelectChildAndPropagatesError() = runTest {
        val useCase = AddChildUseCase(childRepository)
        val error = IllegalStateException("Network error")
        coEvery {
            childRepository.addChild(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns Result.failure(error)

        val result = useCase("Mia", 1_700_000_000_000L, Gender.FEMALE)

        assertTrue(result.isFailure)
        assertSame(error, result.exceptionOrNull())
        coVerify(exactly = 0) { childRepository.setSelectedChildId(any()) }
    }

    // endregion

    // region UpdateChildUseCase / GetChildUseCase / GetChildrenUseCase / SelectChildUseCase

    @Test
    fun updateChild_delegatesAndPropagatesSuccessAndFailure() = runTest {
        val useCase = UpdateChildUseCase(childRepository)
        val child = sampleChild()
        val error = RuntimeException("Update failed")
        coEvery { childRepository.updateChild(child) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase(child).isSuccess)
        val failure = useCase(child)
        assertSame(error, failure.exceptionOrNull())
        coVerify(exactly = 2) { childRepository.updateChild(child) }
    }

    @Test
    fun getChild_delegatesAndEmitsSelectedChildAndNull() = runTest {
        val child = sampleChild()
        every { childRepository.getSelectedChild() } returns flowOf(null, child)
        val useCase = GetChildUseCase(childRepository)

        val emitted = useCase().toList()

        assertEquals(listOf(null, child), emitted)
        verify(exactly = 1) { childRepository.getSelectedChild() }
    }

    @Test
    fun getChildren_delegatesAndEmitsLists() = runTest {
        val children = listOf(sampleChild(name = "Mia"), sampleChild(name = "Leo"))
        every { childRepository.getChildren() } returns flowOf(emptyList(), children)
        val useCase = GetChildrenUseCase(childRepository)

        val emitted = useCase().toList()

        assertEquals(listOf(emptyList(), children), emitted)
        verify(exactly = 1) { childRepository.getChildren() }
    }

    @Test
    fun selectChild_delegatesChildIdToRepository() = runTest {
        val childId = UUID.randomUUID()
        coEvery { childRepository.setSelectedChildId(childId) } returns Unit
        val useCase = SelectChildUseCase(childRepository)

        useCase(childId)

        coVerify(exactly = 1) { childRepository.setSelectedChildId(childId) }
    }

    // endregion

    // region AddMeasurementUseCase

    @Test
    fun addMeasurement_allNullOrNonPositive_returnsIllegalArgumentFailure() = runTest {
        val useCase = AddMeasurementUseCase(measurementRepository)
        val childId = UUID.randomUUID()

        val allNull = useCase(childId, weight = null, height = null, headCirc = null)
        val allZero = useCase(childId, weight = 0.0, height = 0.0, headCirc = 0.0)
        val negativesAndNull = useCase(childId, weight = -2.5, height = 0.0, headCirc = null)

        listOf(allNull, allZero, negativesAndNull).forEach { result ->
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertEquals(
                "At least one measurement must be greater than zero",
                result.exceptionOrNull()?.message
            )
        }
        coVerify(exactly = 0) {
            measurementRepository.addMeasurement(any(), any(), any(), any())
        }
    }

    @Test
    fun addMeasurement_singlePositiveMetric_delegatesToRepository() = runTest {
        val useCase = AddMeasurementUseCase(measurementRepository)
        val childId = UUID.randomUUID()
        coEvery { measurementRepository.addMeasurement(childId, 8.4, null, null) } returns Result.success(Unit)
        coEvery { measurementRepository.addMeasurement(childId, null, 72.5, null) } returns Result.success(Unit)
        coEvery { measurementRepository.addMeasurement(childId, null, null, 44.0) } returns Result.success(Unit)

        assertTrue(useCase(childId, weight = 8.4, height = null, headCirc = null).isSuccess)
        assertTrue(useCase(childId, weight = null, height = 72.5, headCirc = null).isSuccess)
        assertTrue(useCase(childId, weight = null, height = null, headCirc = 44.0).isSuccess)

        coVerify(exactly = 1) { measurementRepository.addMeasurement(childId, 8.4, null, null) }
        coVerify(exactly = 1) { measurementRepository.addMeasurement(childId, null, 72.5, null) }
        coVerify(exactly = 1) { measurementRepository.addMeasurement(childId, null, null, 44.0) }
    }

    @Test
    fun addMeasurement_onePositiveWithNonPositiveOrNonFiniteSibling_returnsIllegalArgumentFailure() = runTest {
        val useCase = AddMeasurementUseCase(measurementRepository)
        val childId = UUID.randomUUID()

        val zeroSibling = useCase(childId, weight = 7.5, height = 0.0, headCirc = null)
        val negativeSibling = useCase(childId, weight = 7.5, height = null, headCirc = -2.0)
        val nanSibling = useCase(childId, weight = 7.5, height = Double.NaN, headCirc = null)
        val infSibling = useCase(childId, weight = 7.5, height = null, headCirc = Double.POSITIVE_INFINITY)
        val onlyInf = useCase(childId, weight = Double.POSITIVE_INFINITY, height = null, headCirc = null)

        listOf(zeroSibling, negativeSibling, nanSibling, infSibling, onlyInf).forEach { result ->
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
        coVerify(exactly = 0) {
            measurementRepository.addMeasurement(any(), any(), any(), any())
        }
    }

    // endregion

    // region GetGrowthChartTypeUseCase

    @Test
    fun getGrowthChartType_mapsEveryCategoryAndWeightForHeightAgeBoundary() {
        val useCase = GetGrowthChartTypeUseCase()

        assertEquals(ChartType.WFA, useCase(GrowthChartCategory.WEIGHT_FOR_AGE, 12.0))
        assertEquals(ChartType.HFA, useCase(GrowthChartCategory.HEIGHT_FOR_AGE, 30.0))
        assertEquals(ChartType.WFL, useCase(GrowthChartCategory.WEIGHT_FOR_HEIGHT))
        assertEquals(ChartType.WFL, useCase(GrowthChartCategory.WEIGHT_FOR_HEIGHT, 23.9))
        assertEquals(ChartType.WFH, useCase(GrowthChartCategory.WEIGHT_FOR_HEIGHT, 24.0))
        assertEquals(ChartType.WFH, useCase(GrowthChartCategory.WEIGHT_FOR_HEIGHT, 48.0))
        assertEquals(ChartType.BMI, useCase(GrowthChartCategory.BMI, 24.0))
        assertEquals(ChartType.HCFA, useCase(GrowthChartCategory.HEAD_CIRCUMFERENCE, 6.0))
    }

    // endregion

    // region Assessment use cases

    @Test
    fun getPeriodReadiness_delegatesAndPropagatesSuccessAndFailure() = runTest {
        val useCase = GetPeriodReadinessUseCase(assessmentRepository)
        val childId = UUID.randomUUID()
        val readiness = PeriodReadiness(
            isReady = true,
            completionPercent = 90,
            requiredPercent = 80,
            domainStatus = listOf(DomainReadiness("MOTOR", 90, true, 80)),
            reasons = emptyList(),
            canTransitionEarly = false
        )
        val error = RuntimeException("Readiness error")
        coEvery { assessmentRepository.getPeriodReadiness(childId, "6_9M") } returns Result.success(readiness)
        coEvery { assessmentRepository.getPeriodReadiness(childId, "BAD") } returns Result.failure(error)

        assertEquals(readiness, useCase(childId, "6_9M").getOrNull())
        assertSame(error, useCase(childId, "BAD").exceptionOrNull())
        coVerify(exactly = 1) { assessmentRepository.getPeriodReadiness(childId, "6_9M") }
        coVerify(exactly = 1) { assessmentRepository.getPeriodReadiness(childId, "BAD") }
    }

    @Test
    fun completeLifePeriod_delegatesWithEarlyTransitionFlagAndPropagatesResult() = runTest {
        val useCase = CompleteLifePeriodUseCase(assessmentRepository)
        val childId = UUID.randomUUID()
        val reportId = UUID.randomUUID()
        val expected = CompletePeriodResult(
            periodCode = "6_9M",
            completionPercent = 85,
            requiredPercent = 80,
            completedAt = "2026-12-19T00:00:00Z",
            assessments = emptyList(),
            reportId = reportId
        )
        val error = RuntimeException("Not ready")
        coEvery { assessmentRepository.completePeriod(childId, "6_9M", true) } returns Result.success(expected)
        coEvery { assessmentRepository.completePeriod(childId, "6_9M", false) } returns Result.failure(error)

        assertEquals(expected, useCase(childId, "6_9M", allowEarlyTransition = true).getOrNull())
        assertSame(error, useCase(childId, "6_9M", allowEarlyTransition = false).exceptionOrNull())
        coVerify(exactly = 1) { assessmentRepository.completePeriod(childId, "6_9M", true) }
        coVerify(exactly = 1) { assessmentRepository.completePeriod(childId, "6_9M", false) }
    }

    @Test
    fun saveAssessmentDraft_nullSkillAssessmentId_savesNewAnswerOnly() = runTest {
        val useCase = SaveAssessmentDraftUseCase(assessmentRepository)
        val periodId = UUID.randomUUID()
        val childId = UUID.randomUUID()
        val answer = Answer(questionId = UUID.randomUUID(), selectedOptionId = UUID.randomUUID())
        val saved = ChildAssessment(
            id = UUID.randomUUID(),
            childId = childId,
            answers = emptyList(),
            assessmentDate = "2026-12-19"
        )
        coEvery { assessmentRepository.saveAnswerForChild(periodId, childId, answer) } returns Result.success(saved)

        val result = useCase(periodId, childId, skillAssessmentId = null, answer = answer)

        assertEquals(saved, result.getOrNull())
        coVerify(exactly = 1) { assessmentRepository.saveAnswerForChild(periodId, childId, answer) }
        coVerify(exactly = 0) { assessmentRepository.updateAnswerForChild(any(), any(), any()) }
    }

    @Test
    fun saveAssessmentDraft_existingSkillAssessmentId_updatesAnswerOnlyAndPropagatesFailure() = runTest {
        val useCase = SaveAssessmentDraftUseCase(assessmentRepository)
        val periodId = UUID.randomUUID()
        val childId = UUID.randomUUID()
        val skillAssessmentId = UUID.randomUUID()
        val answer = Answer(questionId = UUID.randomUUID(), selectedOptionId = UUID.randomUUID())
        val error = RuntimeException("Conflict")
        coEvery {
            assessmentRepository.updateAnswerForChild(childId, skillAssessmentId, answer)
        } returns Result.failure(error)

        val result = useCase(periodId, childId, skillAssessmentId = skillAssessmentId, answer = answer)

        assertTrue(result.isFailure)
        assertSame(error, result.exceptionOrNull())
        coVerify(exactly = 1) { assessmentRepository.updateAnswerForChild(childId, skillAssessmentId, answer) }
        coVerify(exactly = 0) { assessmentRepository.saveAnswerForChild(any(), any(), any()) }
    }

    // endregion

    // region PollReportStatusUseCase

    @Test
    fun pollReportStatus_delegatesAndEmitsAllStatusesIncludingFailure() = runTest {
        val reportId = UUID.randomUUID()
        val error = RuntimeException("Timeout")
        every { aiRepository.pollReportStatus(reportId) } returns flowOf(
            Result.success(false),
            Result.success(true),
            Result.failure(error)
        )
        val useCase = PollReportStatusUseCase(aiRepository)

        val results = useCase(reportId).toList()

        assertEquals(3, results.size)
        assertEquals(false, results[0].getOrNull())
        assertEquals(true, results[1].getOrNull())
        assertSame(error, results[2].exceptionOrNull())
        verify(exactly = 1) { aiRepository.pollReportStatus(reportId) }
    }

    @Test
    fun pollReportStatus_emptyFlow_emitsNothing() = runTest {
        val reportId = UUID.randomUUID()
        every { aiRepository.pollReportStatus(reportId) } returns flowOf()
        val useCase = PollReportStatusUseCase(aiRepository)

        val results = useCase(reportId).toList()

        assertTrue(results.isEmpty())
        assertNull(results.firstOrNull())
        verify(exactly = 1) { aiRepository.pollReportStatus(reportId) }
    }

    // endregion
}
