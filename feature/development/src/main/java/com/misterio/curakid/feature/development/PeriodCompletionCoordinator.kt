package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.CompletePeriodResult
import com.misterio.core.domain.model.PeriodReadiness
import com.misterio.core.domain.usecase.CompleteLifePeriodUseCase
import com.misterio.core.domain.usecase.GetPeriodReadinessUseCase
import com.misterio.core.domain.usecase.PollReportStatusUseCase
import com.misterio.core.domain.usecase.SaveAssessmentDraftUseCase
import com.misterio.core.domain.usecase.SyncChildAiReportsUseCase
import com.misterio.core.domain.util.suspendRunCatching
import com.misterio.curakid.core.common.log.AppLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import java.util.UUID
import javax.inject.Inject

class PeriodCompletionCoordinator @Inject constructor(
    private val saveAssessmentDraftUseCase: SaveAssessmentDraftUseCase,
    private val getPeriodReadinessUseCase: GetPeriodReadinessUseCase,
    private val completeLifePeriodUseCase: CompleteLifePeriodUseCase,
    private val pollReportStatusUseCase: PollReportStatusUseCase,
    private val syncChildAiReportsUseCase: SyncChildAiReportsUseCase,
) {
    suspend fun saveDraft(
        periodId: UUID,
        childId: UUID,
        answer: Answer,
        skillAssessmentId: UUID?
    ): Result<Unit> = suspendRunCatching {
        saveAssessmentDraftUseCase(
            periodId = periodId,
            childId = childId,
            answer = answer,
            skillAssessmentId = skillAssessmentId
        )
    }.fold(
        onSuccess = { it.map {} },
        onFailure = { Result.failure(it) }
    )

    suspend fun fetchReadiness(childId: UUID, periodCode: String): Result<PeriodReadiness> {
        val result = getPeriodReadinessUseCase(childId, periodCode)
        result.onSuccess { readiness ->
            AppLogger.d(
                TAG,
                "fetchReadiness SUCCESS: childId=$childId periodCode=$periodCode isReady=${readiness.isReady} completionPercent=${readiness.completionPercent} requiredPercent=${readiness.requiredPercent} reasons=${readiness.reasons}"
            )
        }.onFailure { e ->
            AppLogger.e(TAG, "fetchReadiness: Error childId=$childId periodCode=$periodCode", e)
        }
        return result
    }

    suspend fun completePeriod(
        childId: UUID,
        periodCode: String,
        allowEarlyTransition: Boolean
    ): Result<CompletePeriodResult> =
        completeLifePeriodUseCase(childId, periodCode, allowEarlyTransition)

    fun pollReport(reportId: UUID, childId: UUID): Flow<Result<Boolean>> =
        pollReportStatusUseCase(reportId).onEach { result ->
            result.onSuccess { isReady ->
                if (isReady) {
                    syncChildAiReportsUseCase(childId = childId)
                }
            }
        }

    private companion object {
        private const val TAG = "PeriodCompletionCoord"
    }
}
