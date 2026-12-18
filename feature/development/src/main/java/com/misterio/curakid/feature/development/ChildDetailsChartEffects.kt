package com.misterio.curakid.feature.development

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.misterio.core.domain.model.ChartNormPoint
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Measurement
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerVisibilityListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun rememberChartMarkerListener(
    childMeasurementByX: Map<Double, Measurement>,
    onSelectedMarkerXChange: (Double?) -> Unit
): CartesianMarkerVisibilityListener {
    val currentOnSelectedMarkerXChange by rememberUpdatedState(onSelectedMarkerXChange)
    return remember(childMeasurementByX) {
        object : CartesianMarkerVisibilityListener {
            override fun onShown(marker: CartesianMarker, targets: List<CartesianMarker.Target>) {
                val x = targets.firstOrNull()?.x ?: return
                currentOnSelectedMarkerXChange(GrowthChartCalculator.findNearestMarkerX(x, childMeasurementByX.keys))
            }

            override fun onUpdated(marker: CartesianMarker, targets: List<CartesianMarker.Target>) {
                val x = targets.firstOrNull()?.x ?: return
                currentOnSelectedMarkerXChange(GrowthChartCalculator.findNearestMarkerX(x, childMeasurementByX.keys))
            }

            override fun onHidden(marker: CartesianMarker) {
                currentOnSelectedMarkerXChange(null)
            }
        }
    }
}

@Composable
internal fun GrowthChartProducerEffect(
    child: Child?,
    chartData: List<Measurement>,
    norms: List<ChartNormPoint>,
    selectedChartType: GrowthChartType,
    autoPeriodLabel: String,
    lifePeriods: List<String>,
    modelProducer: CartesianChartModelProducer,
    computeChartData: suspend (
        Child,
        List<Measurement>,
        List<ChartNormPoint>,
        GrowthChartType,
        String,
        List<String>
    ) -> GrowthChartComputationResult,
    onChartReadyChange: (Boolean) -> Unit,
    onChartRangeYChange: (Pair<Double, Double>?) -> Unit,
    onHasNormsDrawnChange: (Boolean) -> Unit,
) {
    val currentComputeChartData by rememberUpdatedState(computeChartData)
    val currentOnChartReadyChange by rememberUpdatedState(onChartReadyChange)
    val currentOnChartRangeYChange by rememberUpdatedState(onChartRangeYChange)
    val currentOnHasNormsDrawnChange by rememberUpdatedState(onHasNormsDrawnChange)
    val chartJob = remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    DisposableEffect(chartData, child, norms, selectedChartType, autoPeriodLabel, lifePeriods, modelProducer) {
        chartJob.value?.cancel()
        currentOnChartReadyChange(false)

        chartJob.value = scope.launch {
            if (child == null || norms.isEmpty()) return@launch

            val result = currentComputeChartData(
                child,
                chartData,
                norms,
                selectedChartType,
                autoPeriodLabel,
                lifePeriods
            )

            if (isActive) {
                currentOnChartRangeYChange((result.minY * 0.95) to (result.maxY * 1.05))
                currentOnHasNormsDrawnChange(result.filteredNorms.isNotEmpty())

                modelProducer.runTransaction {
                    lineModel {
                        if (result.filteredNorms.isNotEmpty()) {
                            val normXValues = result.filteredNorms.map { it.x }
                            series(x = normXValues, y = result.filteredNorms.map { it.p3 })
                            series(x = normXValues, y = result.filteredNorms.map { it.p15 })
                            series(x = normXValues, y = result.filteredNorms.map { it.p50 })
                            series(x = normXValues, y = result.filteredNorms.map { it.p85 })
                            series(x = normXValues, y = result.filteredNorms.map { it.p97 })
                        }
                        if (result.filteredChildPoints.isNotEmpty()) {
                            series(
                                x = result.filteredChildPoints.map { it.first },
                                y = result.filteredChildPoints.map { it.second }
                            )
                        }
                    }
                }
                if (isActive) {
                    currentOnChartReadyChange(true)
                }
            }
        }

        onDispose {
            chartJob.value?.cancel()
        }
    }
}
