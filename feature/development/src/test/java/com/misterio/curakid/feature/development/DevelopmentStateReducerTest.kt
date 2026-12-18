package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.AssessmentAnswer
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.ChildAssessment
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.LifePeriod
import com.misterio.core.domain.model.LifePeriodAiReport
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.Question
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Clock

class DevelopmentStateReducerTest {

    private val qId1 = UUID.randomUUID()
    private val optYes = Option(id = UUID.randomUUID(), text = "Yes", value = 1.0, displayOrder = 1)
    private val optNo = Option(id = UUID.randomUUID(), text = "No", value = 0.0, displayOrder = 2)
    private val question1 = Question(id = qId1, text = "Holds head", domain = "MOTOR", weight = 1.0, options = listOf(optYes, optNo))

    private val period0to3 = LifePeriod(
        id = UUID.randomUUID(),
        code = "P_0_3",
        label = "0-3 months",
        about = null,
        minMonths = 0,
        maxMonths = 3,
        questions = listOf(question1)
    )
    private val period4to6 = LifePeriod(
        id = UUID.randomUUID(),
        code = "P_4_6",
        label = "4-6 months",
        about = null,
        minMonths = 4,
        maxMonths = 6,
        questions = emptyList()
    )

    private fun childAgedMonths(months: Long) = Child(
        id = UUID.randomUUID(),
        name = "Test",
        gender = Gender.FEMALE,
        birthDate = LocalDate.now().minusMonths(months),
        isPremature = false,
        gestationalWeeks = 40,
        allergies = emptyList(),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    @Test
    fun `applySnapshot resolves currentPeriod by child age when unset and preserves selected period`() {
        val child = childAgedMonths(2)
        val snapshot = DevelopmentDataSnapshot(
            periods = listOf(period0to3, period4to6),
            assessments = emptyList(),
            reports = emptyList(),
            measurements = emptyList(),
            child = child
        )

        val initial = DevelopmentStateReducer.applySnapshot(DevelopmentUiState(), snapshot)
        assertEquals(period0to3.id, initial.currentPeriod?.id)

        val withSelected = initial.copy(currentPeriod = period4to6)
        val preserved = DevelopmentStateReducer.applySnapshot(withSelected, snapshot)
        assertEquals(period4to6.id, preserved.currentPeriod?.id)
    }

    @Test
    fun `applySnapshot merges db answers with pending overrides`() {
        val child = childAgedMonths(2)
        val assessment = ChildAssessment(
            id = UUID.randomUUID(),
            childId = child.id,
            answers = listOf(
                AssessmentAnswer(
                    id = UUID.randomUUID(),
                    question = question1,
                    selectedOption = optNo,
                    answeredAt = Clock.System.now()
                )
            ),
            assessmentDate = "2026-01-01"
        )
        val snapshot = DevelopmentDataSnapshot(
            periods = listOf(period0to3),
            assessments = listOf(assessment),
            reports = emptyList(),
            measurements = emptyList(),
            child = child
        )

        val stateWithPending = DevelopmentUiState(
            currentPeriod = period0to3,
            pendingAnswers = mapOf(qId1 to Answer(qId1, optYes.id))
        )
        val updated = DevelopmentStateReducer.applySnapshot(stateWithPending, snapshot)
        assertEquals(1, updated.answers.size)
        assertEquals(optYes.id, updated.answers.first().option?.id)
        assertEquals(optNo.id, updated.answers.first().originalOptionId)
    }

    @Test
    fun `applySnapshot shows age transition prompt only when overdue by at most one month without report`() {
        val overdueChild = childAgedMonths(4)
        val snapshotNoReport = DevelopmentDataSnapshot(
            periods = listOf(period0to3, period4to6),
            assessments = emptyList(),
            reports = emptyList(),
            measurements = emptyList(),
            child = overdueChild
        )
        val promptShown = DevelopmentStateReducer.applySnapshot(
            DevelopmentUiState(currentPeriod = period0to3),
            snapshotNoReport
        )
        assertTrue(promptShown.showAgeTransitionPrompt)

        val report = LifePeriodAiReport(
            id = UUID.randomUUID(),
            childId = overdueChild.id,
            lifePeriodId = period0to3.id,
            triggerMeasurementId = null,
            reportText = "ok",
            recommendations = "",
            urgencyScore = 0.1,
            isFallback = false
        )
        val promptHiddenWithReport = DevelopmentStateReducer.applySnapshot(
            DevelopmentUiState(currentPeriod = period0to3),
            snapshotNoReport.copy(reports = listOf(report))
        )
        assertFalse(promptHiddenWithReport.showAgeTransitionPrompt)
    }

    @Test
    fun `applyAnswerSelection handles noop, revert to original, and new pending answer`() {
        val baseState = DevelopmentUiState(
            currentPeriod = period0to3,
            answers = listOf(
                AnswerUI(
                    assessmentId = UUID.randomUUID(),
                    questionId = qId1,
                    option = optNo,
                    originalOptionId = optNo.id
                )
            )
        )

        // Same option -> no-op
        assertNull(DevelopmentStateReducer.applyAnswerSelection(baseState, qId1, optNo.id))

        // New option -> triggers auto-save and adds to pendingAnswers
        val newResult = checkNotNull(DevelopmentStateReducer.applyAnswerSelection(baseState, qId1, optYes.id))
        assertTrue(newResult.shouldTriggerAutoSave)
        assertEquals(optYes.id, newResult.state.pendingAnswers[qId1]?.selectedOptionId)

        // Revert to originalOptionId -> updates answer without triggering auto-save
        val revertResult = checkNotNull(DevelopmentStateReducer.applyAnswerSelection(newResult.state, qId1, optNo.id))
        assertFalse(revertResult.shouldTriggerAutoSave)
        assertEquals(optNo.id, revertResult.state.answers.first().option?.id)
    }

    @Test
    fun `applyAnswerCleared clears option and hides summary`() {
        val state = DevelopmentUiState(
            currentPeriod = period0to3,
            answers = listOf(
                AnswerUI(assessmentId = UUID.randomUUID(), questionId = qId1, option = optYes, originalOptionId = optYes.id)
            ),
            showSummary = true
        )

        val cleared = DevelopmentStateReducer.applyAnswerCleared(state, qId1)
        assertNull(cleared.answers.first().option)
        assertFalse(cleared.showSummary)
    }
}
