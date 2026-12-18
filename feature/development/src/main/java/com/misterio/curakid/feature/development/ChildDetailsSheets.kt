package com.misterio.curakid.feature.development

import androidx.compose.runtime.Composable
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Measurement

@Composable
internal fun ChildDetailsModalSheets(
    child: Child?,
    measurements: List<Measurement>,
    showActionSelectionSheet: Boolean,
    showAddMeasurementSheet: Boolean,
    showAddHeadCircSheet: Boolean,
    getNormRange: (GrowthChartType) -> ClosedFloatingPointRange<Float>?,
    onDismissActionSelection: () -> Unit,
    onSelectWeightHeight: () -> Unit,
    onSelectHeadCirc: () -> Unit,
    onDismissAddMeasurement: () -> Unit,
    onSaveWeightHeight: (Double?, Double?) -> Unit,
    onDismissAddHeadCirc: () -> Unit,
    onSaveHeadCirc: (Double) -> Unit,
) {
    if (showActionSelectionSheet) {
        MeasurementActionSelectionSheet(
            onDismiss = onDismissActionSelection,
            onWeightHeightClick = onSelectWeightHeight,
            onHeadCircClick = onSelectHeadCirc
        )
    }

    if (showAddMeasurementSheet && child != null) {
        AddMeasurementBottomSheet(
            child = child,
            initialWeight = measurements.firstOrNull { it.weight != null }?.weight,
            initialHeight = measurements.firstOrNull { it.height != null }?.height,
            weightNorm = getNormRange(GrowthChartType.WeightForAge),
            heightNorm = getNormRange(GrowthChartType.HeightForAge),
            onDismiss = onDismissAddMeasurement,
            onDoneClick = onSaveWeightHeight
        )
    }

    if (showAddHeadCircSheet && child != null) {
        AddHeadCircBottomSheet(
            childName = child.name,
            prevHeadCirc = measurements.firstOrNull { it.headCirc != null }?.headCirc,
            normRange = getNormRange(GrowthChartType.HeadCircumference),
            onDismiss = onDismissAddHeadCirc,
            onDoneClick = onSaveHeadCirc
        )
    }
}
