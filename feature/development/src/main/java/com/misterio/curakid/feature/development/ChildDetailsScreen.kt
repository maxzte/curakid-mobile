package com.misterio.curakid.feature.development

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.misterio.core.domain.UiState
import com.misterio.core.domain.model.ChartNormPoint
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.model.MeasurementAiReport
import com.misterio.core.domain.util.AgeCalculator
import com.misterio.core.ui.TrackFab
import com.misterio.core.ui.components.AiReportCard
import com.misterio.core.ui.components.LoadingScreen
import com.misterio.core.ui.components.ScreenHeader
import com.misterio.core.ui.components.SectionHeader
import com.misterio.core.ui.components.itemWrapper
import com.misterio.core.ui.components.rememberListContentPadding
import com.misterio.core.ui.theme.CurakidTheme
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer

@Composable
fun ChildDetailsScreen(
    lifePeriods: List<String>
) {
    val viewModel: ChildDetailsViewModel = hiltViewModel()

    val childState by viewModel.selectedChild.collectAsStateWithLifecycle()
    val measurementsState by viewModel.measurements.collectAsStateWithLifecycle()
    val lastReport by viewModel.lastAiReport.collectAsStateWithLifecycle()
    val reportLoading by viewModel.reportLoading.collectAsStateWithLifecycle()
    val norms by viewModel.norms.collectAsStateWithLifecycle()
    val selectedChartType by viewModel.selectedChartType.collectAsStateWithLifecycle()

    val child = childState.getOrNull()
    val measurements = measurementsState.getOrNull() ?: emptyList()

    if (childState is UiState.Loading || measurementsState is UiState.Loading) {
        LoadingScreen()
        return
    }

    val modelProducer = remember { CartesianChartModelProducer() }

    var showActionSelectionSheet by remember { mutableStateOf(false) }
    var showAddMeasurementSheet by remember { mutableStateOf(false) }
    var showAddHeadCircSheet by remember { mutableStateOf(false) }

    ChildDetailsModalSheets(
        child = child,
        measurements = measurements,
        showActionSelectionSheet = showActionSelectionSheet,
        showAddMeasurementSheet = showAddMeasurementSheet,
        showAddHeadCircSheet = showAddHeadCircSheet,
        getNormRange = viewModel::getNormRange,
        onDismissActionSelection = { showActionSelectionSheet = false },
        onSelectWeightHeight = {
            showActionSelectionSheet = false
            showAddMeasurementSheet = true
        },
        onSelectHeadCirc = {
            showActionSelectionSheet = false
            showAddHeadCircSheet = true
        },
        onDismissAddMeasurement = { showAddMeasurementSheet = false },
        onSaveWeightHeight = { weight, height ->
            viewModel.addMeasurement(weight, height, null)
            showAddMeasurementSheet = false
        },
        onDismissAddHeadCirc = { showAddHeadCircSheet = false },
        onSaveHeadCirc = { headCirc ->
            viewModel.addMeasurement(null, null, headCirc)
            showAddHeadCircSheet = false
        }
    )

    ScreenContent(
        child = child,
        measurements = measurements,
        norms = norms,
        lastReport = lastReport,
        reportLoading = reportLoading,
        modelProducer = modelProducer,
        selectedChartType = selectedChartType,
        lifePeriods = lifePeriods,
        onChartTypeChange = { viewModel.onChartTypeChange(it) },
        onAddMeasurementClick = { showActionSelectionSheet = true },
        computeChartData = viewModel::computeChartData
    )
}

@Composable
private fun ScreenContent(
    child: Child?,
    measurements: List<Measurement>,
    norms: List<ChartNormPoint>,
    lastReport: MeasurementAiReport?,
    reportLoading: Boolean,
    modelProducer: CartesianChartModelProducer,
    selectedChartType: GrowthChartType,
    lifePeriods: List<String>,
    onChartTypeChange: (GrowthChartType) -> Unit,
    onAddMeasurementClick: () -> Unit,
    computeChartData: suspend (
        Child,
        List<Measurement>,
        List<ChartNormPoint>,
        GrowthChartType,
        String,
        List<String>
    ) -> GrowthChartComputationResult,
    modifier: Modifier = Modifier
) {
    TrackFab(show = true, icon = Icons.Default.Add, onClick = onAddMeasurementClick)

    val currentAgeMonths = remember(child) {
        if (child == null) 0.0
        else AgeCalculator.calculateAgeInMonthsExact(child.effectiveBirthDate)
    }

    val autoPeriodLabel = remember(currentAgeMonths, lifePeriods) {
        GrowthChartCalculator.resolveAutoPeriodLabel(currentAgeMonths, lifePeriods)
    }

    val chartData = remember(measurements, selectedChartType, child, autoPeriodLabel, lifePeriods) {
        GrowthChartCalculator.filterAndSortChartMeasurements(
            child = child,
            measurements = measurements,
            chartType = selectedChartType,
            autoPeriodLabel = autoPeriodLabel,
            lifePeriods = lifePeriods
        )
    }

    var selectedMarkerX by remember { mutableStateOf<Double?>(null) }
    var chartRangeY by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var hasNormsDrawn by remember { mutableStateOf(false) }

    LaunchedEffect(selectedChartType) {
        chartRangeY = null
        hasNormsDrawn = false
        selectedMarkerX = null
    }

    val childMeasurementByX = remember(chartData, selectedChartType, child, autoPeriodLabel, lifePeriods) {
        GrowthChartCalculator.buildMeasurementByXMap(
            child = child,
            chartData = chartData,
            chartType = selectedChartType,
            autoPeriodLabel = autoPeriodLabel,
            lifePeriods = lifePeriods
        )
    }

    val selectedMeasurement = selectedMarkerX?.let { childMeasurementByX[it] }
    val markerVisibilityListener = rememberChartMarkerListener(
        childMeasurementByX = childMeasurementByX,
        onSelectedMarkerXChange = { selectedMarkerX = it }
    )

    var chartReady by remember(selectedChartType) { mutableStateOf(false) }

    GrowthChartProducerEffect(
        child = child,
        chartData = chartData,
        norms = norms,
        selectedChartType = selectedChartType,
        autoPeriodLabel = autoPeriodLabel,
        lifePeriods = lifePeriods,
        modelProducer = modelProducer,
        computeChartData = computeChartData,
        onChartReadyChange = { chartReady = it },
        onChartRangeYChange = { chartRangeY = it },
        onHasNormsDrawnChange = { hasNormsDrawn = it }
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(CurakidTheme.paddings.medium),
        contentPadding = rememberListContentPadding()
    ) {
        itemWrapper {
            Column {
                ScreenHeader(title = stringResource(R.string.add_measurement), childName = child?.name.orEmpty())

                Spacer(modifier = Modifier.height(8.dp))

                TopSummaryRow(
                    child = child,
                    measurements = measurements,
                    norms = norms,
                    selectedChartType = selectedChartType
                )
            }
        }

        item {
            GrowthChartTypeChips(
                selectedType = selectedChartType,
                onTypeSelected = onChartTypeChange
            )
        }

        itemWrapper {
            GrowthChartCard(
                chartData = chartData,
                selectedChartType = selectedChartType,
                chartReady = chartReady,
                chartRangeY = chartRangeY,
                hasNormsDrawn = hasNormsDrawn,
                modelProducer = modelProducer,
                markerVisibilityListener = markerVisibilityListener
            )
        }

        itemWrapper {
            AnimatedVisibility(
                visible = selectedMeasurement != null,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                MeasurementDetailsCard(
                    measurement = selectedMeasurement,
                    child = child,
                    selectedChartType = selectedChartType
                )
            }
        }

        itemWrapper {
            AnimatedVisibility(
                visible = reportLoading || (lastReport != null && (lastReport.text.isNotBlank() || lastReport.recommendations.isNotBlank())),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                AiReportCard(
                    title = stringResource(R.string.analysis_last_measurement),
                    reportText = lastReport?.text.orEmpty(),
                    recommendations = lastReport?.recommendations.orEmpty(),
                    isLoading = reportLoading
                )
            }
        }

        itemWrapper {
            SectionHeader(
                title = stringResource(R.string.measurement_history),
                actionLabel = ""
            ) { }
        }

        if (measurements.isEmpty()) {
            item {
                EmptyMeasurementsState()
            }
        } else {
            items(
                items = measurements,
                key = { it.id },
                contentType = { "measurement" }
            ) { measurement ->
                MeasurementItem(measurement)
            }
        }

        item {
            Spacer(Modifier.height(80.dp))
        }
    }
}
