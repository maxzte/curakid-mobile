package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.usecase.GetChildAiReportsUseCase
import com.misterio.core.domain.usecase.GetChildAssessmentsUseCase
import com.misterio.core.domain.usecase.GetLifePeriodsUseCase
import com.misterio.core.domain.usecase.GetMeasurementsUseCase
import com.misterio.core.domain.usecase.SyncChildAiReportsUseCase
import com.misterio.core.domain.usecase.SyncChildAssessmentsUseCase
import com.misterio.core.domain.usecase.SyncLifePeriodsUseCase
import com.misterio.core.domain.util.suspendRunCatching
import com.misterio.curakid.core.common.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

class DevelopmentSyncCoordinator @Inject constructor(
    private val getLifePeriodsUseCase: GetLifePeriodsUseCase,
    private val getChildAssessmentsUseCase: GetChildAssessmentsUseCase,
    private val getChildAiReportsUseCase: GetChildAiReportsUseCase,
    private val getMeasurementsUseCase: GetMeasurementsUseCase,
    private val syncLifePeriodsUseCase: SyncLifePeriodsUseCase,
    private val syncChildAssessmentsUseCase: SyncChildAssessmentsUseCase,
    private val syncChildAiReportsUseCase: SyncChildAiReportsUseCase,
) {
    internal fun observeSnapshot(child: Child): Flow<DevelopmentDataSnapshot> = combine(
        getLifePeriodsUseCase(),
        getChildAssessmentsUseCase(childId = child.id),
        getChildAiReportsUseCase(childId = child.id),
        getMeasurementsUseCase(childId = child.id),
    ) { periods, assessments, reports, measurements ->
        DevelopmentDataSnapshot(periods, assessments, reports, measurements, child)
    }

    fun syncChildData(scope: CoroutineScope, childId: UUID) {
        scope.launch {
            suspendRunCatching { syncLifePeriodsUseCase() }
                .onFailure { AppLogger.e(TAG, "Sync periods error", it) }
        }
        scope.launch {
            suspendRunCatching { syncChildAssessmentsUseCase(childId = childId) }
                .onFailure { AppLogger.e(TAG, "Sync assessments error", it) }
        }
        scope.launch {
            suspendRunCatching { syncChildAiReportsUseCase(childId = childId) }
                .onFailure { AppLogger.e(TAG, "Sync reports error", it) }
        }
    }

    suspend fun refresh(childId: UUID?): DomainError? {
        val periodsRes = syncLifePeriodsUseCase(force = true)
        val assessmentsRes = childId?.let { syncChildAssessmentsUseCase(childId = it) }
        val reportsRes = childId?.let { syncChildAiReportsUseCase(childId = it) }

        val firstFailure = periodsRes.exceptionOrNull()
            ?: assessmentsRes?.exceptionOrNull()
            ?: reportsRes?.exceptionOrNull()

        return firstFailure?.let {
            AppLogger.e(TAG, "Refresh error", it)
            DomainError.fromThrowable(it)
        }
    }

    private companion object {
        private const val TAG = "DevelopmentSyncCoord"
    }
}
