@file:OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)

package com.misterio.curakid.feature.development

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.misterio.core.domain.model.Answer
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.CompletePeriodResult
import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.model.LifePeriod
import com.misterio.core.domain.model.LifePeriodAiReport
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.PeriodReadiness
import com.misterio.core.domain.usecase.GetChildUseCase
import com.misterio.core.domain.util.GrowthSummaryCalculator
import com.misterio.curakid.core.common.log.AppLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@Immutable
data class AnswerUI(
    val assessmentId: UUID?,
    val questionId: UUID,
    val option: Option?,
    val originalOptionId: UUID? = null
)

@Immutable
data class DevelopmentUiState(
    val currentPeriod: LifePeriod? = null,
    val currentAiReport: LifePeriodAiReport? = null,
    val answers: List<AnswerUI> = emptyList(),
    val summary: MilestoneSummary = MilestoneSummary(0, 0, 0, 0),
    val showSummary: Boolean = false,
    val isLoading: Boolean = false,
    val isPollingReport: Boolean = false,
    val isCompleted: Boolean = false,
    val error: DomainError? = null,
    val isSaving: Boolean = false,
    val completionResult: CompletePeriodResult? = null,
    val showEarlyTransitionDialog: Boolean = false,
    val lifePeriods: List<LifePeriod> = emptyList(),
    val aiReports: List<LifePeriodAiReport> = emptyList(),
    val measurements: List<Measurement> = emptyList(),
    val pendingAnswers: Map<UUID, Answer> = emptyMap(),
    val remainingQuestions: Int = 0,
    val isMinAnswersRequirementMet: Boolean = false,
    val readiness: PeriodReadiness? = null,
    val showAgeTransitionPrompt: Boolean = false,
    val isRefreshing: Boolean = false,
)

internal fun getMeasurementValue(m: Measurement, type: GrowthChartType): Double? = when (type) {
    GrowthChartType.WeightForAge -> m.weight
    GrowthChartType.HeightForAge -> m.height
    GrowthChartType.WeightForHeight -> m.weight
    GrowthChartType.BMI -> GrowthSummaryCalculator.calculateBmi(m.weight, m.height)
    GrowthChartType.HeadCircumference -> m.headCirc
}

@HiltViewModel
class DevelopmentViewModel @Inject constructor(
    getChildUseCase: GetChildUseCase,
    private val syncCoordinator: DevelopmentSyncCoordinator,
    private val completionCoordinator: PeriodCompletionCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DevelopmentUiState())
    val uiState: StateFlow<DevelopmentUiState> = _uiState.asStateFlow()

    val selectedChild: StateFlow<Child?> = getChildUseCase()
        .distinctUntilChanged { old, new -> old?.id == new?.id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _saveTrigger = MutableSharedFlow<Unit>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    init {
        AppLogger.i(TAG, "INIT")
        observeChildSync()
        observeData()
        observeAutoSave()
    }

    private fun observeChildSync() {
        viewModelScope.launch {
            selectedChild.collectLatest { child ->
                if (child == null) return@collectLatest
                syncCoordinator.syncChildData(this, child.id)
            }
        }
    }

    private fun observeData() {
        viewModelScope.launch {
            AppLogger.d(TAG, "observeData: Starting flow")
            selectedChild
                .flatMapLatest { child ->
                    if (child == null) {
                        AppLogger.d(TAG, "observeData: Child is null")
                        flowOf(null)
                    } else {
                        AppLogger.d(TAG, "observeData: Child selected ${child.id}")
                        syncCoordinator.observeSnapshot(child)
                    }
                }
                .collectLatest { snapshot ->
                    if (snapshot == null) return@collectLatest

                    AppLogger.d(
                        TAG,
                        "observeData: New snapshot - Periods: ${snapshot.periods.size}, Assessments: ${snapshot.assessments.size}, Reports: ${snapshot.reports.size}, Measurements: ${snapshot.measurements.size}"
                    )

                    _uiState.update { state -> DevelopmentStateReducer.applySnapshot(state, snapshot) }

                    val activePeriod = _uiState.value.currentPeriod
                    if (activePeriod != null) {
                        fetchReadiness(snapshot.child.id, activePeriod.code)
                    }
                }
        }
    }

    private fun fetchReadiness(childId: UUID, periodCode: String) {
        viewModelScope.launch {
            completionCoordinator.fetchReadiness(childId, periodCode).onSuccess { readiness ->
                _uiState.update { it.copy(readiness = readiness) }
            }
        }
    }

    private fun observeAutoSave() {
        viewModelScope.launch {
            _saveTrigger
                .debounce(1000L.milliseconds)
                .collectLatest {
                    val childId = selectedChild.value?.id ?: return@collectLatest
                    val state = _uiState.value
                    val answersToSave = state.pendingAnswers.toMap()
                    if (answersToSave.isEmpty()) return@collectLatest

                    _uiState.update { currentState -> currentState.copy(isSaving = true) }

                    answersToSave.forEach { (qId, answer) ->
                        val periodId = state.currentPeriod?.id ?: return@forEach
                        val periodCode = state.currentPeriod.code
                        val skillAssessmentId = state.answers.find { it.questionId == qId }?.assessmentId
                        val result = completionCoordinator.saveDraft(
                            periodId = periodId,
                            childId = childId,
                            answer = answer,
                            skillAssessmentId = skillAssessmentId
                        )

                        result.onSuccess {
                            _uiState.update { currentState ->
                                currentState.copy(pendingAnswers = currentState.pendingAnswers - qId)
                            }
                            fetchReadiness(childId, periodCode)
                        }.onFailure { e ->
                            _uiState.update { it.copy(error = DomainError.fromThrowable(e)) }
                        }
                    }

                    _uiState.update { currentState -> currentState.copy(isSaving = false) }
                }
        }
    }

    fun selectPeriod(period: LifePeriod) {
        val child = selectedChild.value
        val ageInMonths = child?.ageInMonths ?: 0

        _uiState.update { state ->
            DevelopmentStateReducer.applyPeriodSelection(state, period, ageInMonths)
        }
        child?.let {
            fetchReadiness(it.id, period.code)
        }
    }

    fun onAnswerChange(questionId: UUID, value: Double?) {
        if (value == null) {
            onAnswerCleared(questionId)
            return
        }
        val period = _uiState.value.currentPeriod ?: return
        val question = period.questions.find { it.id == questionId } ?: return
        val optionId = question.options.find { it.value == value }?.id ?: return
        onAnswerSelected(questionId, optionId)
    }

    fun onToggleSummary(show: Boolean) {
        _uiState.update { it.copy(showSummary = show) }
    }

    fun onAnswerSelected(questionId: UUID, optionId: UUID) {
        var shouldTriggerSave = false
        _uiState.update { state ->
            val result = DevelopmentStateReducer.applyAnswerSelection(state, questionId, optionId)
            shouldTriggerSave = result?.shouldTriggerAutoSave ?: false
            result?.state ?: state
        }
        if (shouldTriggerSave) {
            _saveTrigger.tryEmit(Unit)
        }
    }

    fun onAnswerCleared(questionId: UUID) {
        _uiState.update { state -> DevelopmentStateReducer.applyAnswerCleared(state, questionId) }
    }

    fun completePeriod(allowEarlyTransition: Boolean = false) {
        val childId = selectedChild.value?.id ?: return
        val period = _uiState.value.currentPeriod ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    showEarlyTransitionDialog = false
                )
            }

            if (!_uiState.value.isMinAnswersRequirementMet && !allowEarlyTransition) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showEarlyTransitionDialog = true,
                        error = null
                    )
                }
                return@launch
            }

            val readiness = completionCoordinator.fetchReadiness(childId, period.code).getOrNull()
            AppLogger.d(
                TAG,
                "completePeriod READINESS: childId=$childId periodCode=${period.code} readiness=$readiness reasons=${readiness?.reasons} isReady=${readiness?.isReady}"
            )

            if (readiness != null) {
                _uiState.update { it.copy(readiness = readiness) }
                if (!readiness.isReady && !allowEarlyTransition) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            showEarlyTransitionDialog = true,
                            error = DomainError.UnknownError(readiness.reasons.joinToString(", "))
                        )
                    }
                    return@launch
                }
            }

            val state = _uiState.value
            for ((qId, pending) in state.pendingAnswers) {
                val saveResult = completionCoordinator.saveDraft(
                    periodId = period.id,
                    childId = childId,
                    skillAssessmentId = state.answers.find { it.questionId == qId }?.assessmentId,
                    answer = pending
                )
                saveResult.onFailure { error ->
                    AppLogger.e(TAG, "completePeriod: Failed to flush pending draft for question=$qId", error)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = DomainError.fromThrowable(error)
                        )
                    }
                    return@launch
                }
            }

            val result = completionCoordinator.completePeriod(childId, period.code, allowEarlyTransition)

            if (result.isSuccess) {
                val completionResult = result.getOrThrow()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isCompleted = true,
                        completionResult = completionResult
                    )
                }
                completionResult.reportId?.let { reportId ->
                    waitForReport(reportId = reportId, childId = childId)
                }
            } else {
                val error = result.exceptionOrNull()
                AppLogger.e(TAG, "completePeriod FAILED: childId=$childId periodCode=${period.code}", error)
                val domainError = (error as? DomainError)
                    ?: DomainError.UnknownError(error?.message ?: "Unknown error", error)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = domainError
                    )
                }
            }
        }
    }

    private fun waitForReport(reportId: UUID, childId: UUID) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPollingReport = true) }
            completionCoordinator.pollReport(reportId, childId).collect { result ->
                result.onSuccess { isReady ->
                    if (isReady) {
                        _uiState.update { it.copy(isPollingReport = false) }
                    }
                }.onFailure { error ->
                    val domainError = (error as? DomainError)
                        ?: DomainError.UnknownError(error.message ?: "Unknown error", error)
                    _uiState.update { it.copy(isPollingReport = false, error = domainError) }
                }
            }
        }
    }

    fun dismissEarlyTransitionDialog() {
        _uiState.update { it.copy(showEarlyTransitionDialog = false, error = null) }
    }

    fun dismissAgeTransitionPrompt() {
        _uiState.update { it.copy(showAgeTransitionPrompt = false) }
    }

    fun refresh() {
        val child = selectedChild.value
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, error = null) }
            val error = syncCoordinator.refresh(child?.id)
            _uiState.update { it.copy(error = error, isRefreshing = false) }
        }
    }

    private companion object {
        private const val TAG = "DevelopmentVM"
    }
}
