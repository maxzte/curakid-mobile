package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.ChildAssessment
import com.misterio.core.domain.model.LifePeriod
import com.misterio.core.domain.model.LifePeriodAiReport
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.util.PeriodReadinessCalculator
import java.util.UUID

internal data class DevelopmentDataSnapshot(
    val periods: List<LifePeriod>,
    val assessments: List<ChildAssessment>,
    val reports: List<LifePeriodAiReport>,
    val measurements: List<Measurement>,
    val child: Child
)

internal data class AnswerSelectionResult(
    val state: DevelopmentUiState,
    val shouldTriggerAutoSave: Boolean
)

internal object DevelopmentStateReducer {

    fun applySnapshot(
        state: DevelopmentUiState,
        snapshot: DevelopmentDataSnapshot
    ): DevelopmentUiState {
        val dbAnswers = mutableListOf<AnswerUI>()
        snapshot.assessments.forEach { assessment ->
            assessment.answers.forEach { ans ->
                val qId = ans.question?.id ?: return@forEach
                val opt = ans.selectedOption ?: return@forEach
                dbAnswers.add(
                    AnswerUI(
                        assessmentId = assessment.id,
                        questionId = qId,
                        option = opt,
                        originalOptionId = opt.id
                    )
                )
            }
        }

        val mergedAnswers = dbAnswers.toMutableList()
        state.pendingAnswers.forEach { (qId, pending) ->
            val existingIndex = mergedAnswers.indexOfFirst { it.questionId == qId }
            val period = state.currentPeriod ?: snapshot.periods.firstOrNull()
            val option = period?.questions
                ?.find { it.id == qId }
                ?.options
                ?.find { it.id == pending.selectedOptionId }

            if (option != null) {
                if (existingIndex != -1) {
                    mergedAnswers[existingIndex] = mergedAnswers[existingIndex].copy(option = option)
                } else {
                    mergedAnswers.add(AnswerUI(assessmentId = null, questionId = qId, option = option))
                }
            }
        }

        val currentPeriod = state.currentPeriod?.let { cur ->
            snapshot.periods.find { it.id == cur.id }
        } ?: run {
            val ageInMonths = snapshot.child.ageInMonths
            snapshot.periods.find { ageInMonths >= it.minMonths && ageInMonths <= it.maxMonths }
                ?: snapshot.periods.firstOrNull()
        }

        val currentAiReport = snapshot.reports.find { it.lifePeriodId == currentPeriod?.id }
        val (remaining, met) = calculateRequirementMet(mergedAnswers, state.pendingAnswers, currentPeriod)

        val ageInMonths = snapshot.child.ageInMonths
        val isCurrentActivePeriod = currentPeriod != null &&
            ageInMonths >= currentPeriod.minMonths && ageInMonths <= currentPeriod.maxMonths + 1

        val shouldShowAgePrompt = currentPeriod != null &&
            isCurrentActivePeriod &&
            ageInMonths > currentPeriod.maxMonths &&
            currentAiReport == null &&
            !state.isCompleted

        val summary = currentPeriod?.questions?.toSummary(mergedAnswers) ?: MilestoneSummary(0, 0, 0, 0)
        val isAllAnswered = summary.completed == summary.totalQuestions && summary.totalQuestions > 0

        return state.copy(
            lifePeriods = snapshot.periods,
            aiReports = snapshot.reports,
            measurements = snapshot.measurements,
            currentPeriod = currentPeriod,
            currentAiReport = currentAiReport,
            answers = mergedAnswers,
            summary = summary,
            showSummary = state.showSummary || isAllAnswered,
            isLoading = false,
            isCompleted = currentAiReport != null,
            remainingQuestions = remaining,
            isMinAnswersRequirementMet = met,
            showAgeTransitionPrompt = shouldShowAgePrompt
        )
    }

    fun applyPeriodSelection(
        state: DevelopmentUiState,
        period: LifePeriod,
        childAgeInMonths: Int
    ): DevelopmentUiState {
        val (remaining, met) = calculateRequirementMet(state.answers, state.pendingAnswers, period)
        val summary = period.questions.toSummary(state.answers)
        val isAllAnswered = summary.completed == summary.totalQuestions && summary.totalQuestions > 0
        val currentAiReport = state.aiReports.find { it.lifePeriodId == period.id }
        val isCurrentActivePeriod =
            childAgeInMonths >= period.minMonths && childAgeInMonths <= period.maxMonths + 1
        val shouldShowAgePrompt =
            isCurrentActivePeriod && childAgeInMonths > period.maxMonths && currentAiReport == null

        return state.copy(
            currentPeriod = period,
            currentAiReport = currentAiReport,
            isCompleted = currentAiReport != null,
            readiness = null,
            showAgeTransitionPrompt = shouldShowAgePrompt,
            summary = summary,
            showSummary = isAllAnswered,
            remainingQuestions = remaining,
            isMinAnswersRequirementMet = met
        )
    }

    fun applyAnswerSelection(
        state: DevelopmentUiState,
        questionId: UUID,
        optionId: UUID
    ): AnswerSelectionResult? {
        val existingAnswer = state.answers.find { it.questionId == questionId }
        if (existingAnswer?.option?.id == optionId) return null

        val period = state.currentPeriod ?: return null
        val question = period.questions.find { it.id == questionId } ?: return null
        val option = question.options.find { it.id == optionId } ?: return null

        if (existingAnswer?.originalOptionId == optionId) {
            val newAnswerUI = existingAnswer.copy(option = option)
            val newAnswers = state.answers.filterNot { it.questionId == questionId } + newAnswerUI
            val (remaining, met) = calculateRequirementMet(newAnswers, state.pendingAnswers, state.currentPeriod)
            val summary = state.currentPeriod.questions.toSummary(newAnswers)
            val isAllAnswered = summary.completed == summary.totalQuestions && summary.totalQuestions > 0
            return AnswerSelectionResult(
                state = state.copy(
                    answers = newAnswers,
                    summary = summary,
                    showSummary = state.showSummary || isAllAnswered,
                    remainingQuestions = remaining,
                    isMinAnswersRequirementMet = met
                ),
                shouldTriggerAutoSave = false
            )
        }

        val newAnswerUI = AnswerUI(
            assessmentId = existingAnswer?.assessmentId,
            questionId = questionId,
            option = option,
            originalOptionId = existingAnswer?.originalOptionId
        )
        val newAnswers = state.answers.filterNot { it.questionId == questionId } + newAnswerUI
        val newPending = state.pendingAnswers + (questionId to Answer(questionId, optionId))
        val (remaining, met) = calculateRequirementMet(newAnswers, newPending, state.currentPeriod)
        val summary = state.currentPeriod.questions.toSummary(newAnswers)
        val isAllAnswered = summary.completed == summary.totalQuestions && summary.totalQuestions > 0
        return AnswerSelectionResult(
            state = state.copy(
                answers = newAnswers,
                pendingAnswers = newPending,
                summary = summary,
                showSummary = state.showSummary || isAllAnswered,
                remainingQuestions = remaining,
                isMinAnswersRequirementMet = met
            ),
            shouldTriggerAutoSave = true
        )
    }

    fun applyAnswerCleared(
        state: DevelopmentUiState,
        questionId: UUID
    ): DevelopmentUiState {
        val newAnswers = state.answers.map {
            if (it.questionId == questionId) it.copy(option = null) else it
        }
        val (remaining, met) = calculateRequirementMet(newAnswers, state.pendingAnswers, state.currentPeriod)
        val summary = state.currentPeriod?.questions?.toSummary(newAnswers) ?: state.summary
        return state.copy(
            answers = newAnswers,
            summary = summary,
            showSummary = false,
            remainingQuestions = remaining,
            isMinAnswersRequirementMet = met
        )
    }

    fun calculateRequirementMet(
        answers: List<AnswerUI>,
        pendingAnswers: Map<UUID, Answer>,
        period: LifePeriod?
    ): Pair<Int, Boolean> {
        val answeredIds = answers.filter {
            it.option != null && (it.assessmentId != null || pendingAnswers.containsKey(it.questionId))
        }.map { it.questionId }.toSet()
        return PeriodReadinessCalculator.calculateRequirementMet(period, answeredIds)
    }
}
