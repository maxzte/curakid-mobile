@file:OptIn(ExperimentalMaterial3Api::class)

package com.misterio.curakid.feature.development

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.misterio.core.domain.model.Child
import com.misterio.core.ui.components.CuraKidAlertDialog
import com.misterio.core.ui.components.CuraKidButton
import com.misterio.core.ui.theme.CurakidTheme
import kotlin.math.floor
import kotlin.math.round

@Composable
fun MeasurementActionSelectionSheet(
    onDismiss: () -> Unit,
    onWeightHeightClick: () -> Unit,
    onHeadCircClick: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp, start = 24.dp, end = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.what_to_add),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = CurakidTheme.paddings.medium)
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(
                        Icons.Default.MonitorWeight,
                        contentDescription = null,
                    )
                },
                modifier = Modifier.clickable { onWeightHeightClick() }
            ) {
                Text(stringResource(R.string.measurement_weight_and_height))
            }

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(Icons.Default.Face, contentDescription = null)
                },
                modifier = Modifier.clickable { onHeadCircClick() }
            ) {
                Text(stringResource(R.string.measurement_head_circ))
            }
        }
    }
}

@Composable
fun AddMeasurementBottomSheet(
    child: Child,
    initialWeight: Double? = null,
    initialHeight: Double? = null,
    weightNorm: ClosedFloatingPointRange<Float>? = null,
    heightNorm: ClosedFloatingPointRange<Float>? = null,
    onDismiss: () -> Unit,
    onDoneClick: (weight: Double?, height: Double?) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val weight = initialWeight ?: 0.0
    var weightWhole by rememberSaveable(weight) { mutableDoubleStateOf(floor(weight)) }
    var weightDecimal by rememberSaveable(weight) {
        mutableDoubleStateOf(
            round((weight - floor(weight)) * 10.0) / 10.0
        )
    }

    val height = initialHeight ?: 50.0
    var heightWhole by rememberSaveable(height) { mutableDoubleStateOf(floor(height)) }
    var heightDecimal by rememberSaveable(height) {
        mutableDoubleStateOf(
            round((height - floor(height)) * 10.0) / 10.0
        )
    }

    var showConfirmationDialog by remember { mutableStateOf(false) }

    if (showConfirmationDialog) {
        CuraKidAlertDialog(
            onDismissRequest = { showConfirmationDialog = false },
            onConfirm = {
                val w = floor(weightWhole) + weightDecimal
                val h = floor(heightWhole) + heightDecimal
                onDoneClick(
                    if (w == 0.0) null else w,
                    if (h == 0.0) null else h,
                )
                showConfirmationDialog = false
            },
            title = stringResource(R.string.measurements_out_of_norm_title),
            text = stringResource(R.string.measurements_out_of_norm_desc),
            confirmButtonColor = CurakidTheme.colors.error
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MeasurementInputSection(
                title = stringResource(R.string.child_weight, child.name),
                unit = stringResource(R.string.unit_kg),
                wholeValue = weightWhole,
                onWholeChange = { weightWhole = it },
                decimalValue = weightDecimal,
                onDecimalChange = { weightDecimal = it },
                range = 0f..32f,
                normRange = weightNorm
            )

            Spacer(modifier = Modifier.height(24.dp))

            MeasurementInputSection(
                title = stringResource(R.string.child_height, child.name),
                unit = stringResource(R.string.unit_cm),
                wholeValue = heightWhole,
                onWholeChange = { heightWhole = it },
                decimalValue = heightDecimal,
                onDecimalChange = { heightDecimal = it },
                range = 30f..125f,
                normRange = heightNorm
            )

            Spacer(modifier = Modifier.height(32.dp))

            CuraKidButton(
                text = stringResource(R.string.done),
                onClick = {
                    val w = floor(weightWhole) + weightDecimal
                    val h = floor(heightWhole) + heightDecimal
                    
                    val isWeightOut = weightNorm != null && w.toFloat() !in weightNorm
                    val isHeightOut = heightNorm != null && h.toFloat() !in heightNorm
                    
                    if (isWeightOut || isHeightOut) {
                        showConfirmationDialog = true
                    } else {
                        onDoneClick(
                             if (w == 0.0) null else w,
                             if (h == 0.0) null else h,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddHeadCircBottomSheet(
    childName: String,
    prevHeadCirc: Double? = null,
    normRange: ClosedFloatingPointRange<Float>? = null,
    onDismiss: () -> Unit,
    onDoneClick: (Double) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val initialValue = prevHeadCirc ?: 40.0
    var headCircWhole by rememberSaveable(initialValue) { mutableDoubleStateOf(floor(initialValue)) }
    var headCircDecimal by rememberSaveable(initialValue) {
        mutableDoubleStateOf(
            round((initialValue - floor(initialValue)) * 10.0) / 10.0
        )
    }

    var showConfirmationDialog by remember { mutableStateOf(false) }

    if (showConfirmationDialog) {
        CuraKidAlertDialog(
            onDismissRequest = { showConfirmationDialog = false },
            onConfirm = {
                onDoneClick(floor(headCircWhole) + headCircDecimal)
                showConfirmationDialog = false
            },
            title = stringResource(R.string.head_circ_out_of_norm_title),
            text = stringResource(R.string.head_circ_out_of_norm_desc),
            confirmButtonColor = CurakidTheme.colors.error
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MeasurementInputSection(
                title = stringResource(R.string.child_head_circ, childName),
                unit = stringResource(R.string.unit_cm),
                wholeValue = headCircWhole,
                onWholeChange = { headCircWhole = it },
                decimalValue = headCircDecimal,
                onDecimalChange = { headCircDecimal = it },
                range = 30f..60f,
                normRange = normRange
            )

            Spacer(modifier = Modifier.height(32.dp))

            CuraKidButton(
                text = stringResource(R.string.done),
                onClick = {
                    val currentVal = floor(headCircWhole) + headCircDecimal
                    if (normRange != null && currentVal.toFloat() !in normRange) {
                        showConfirmationDialog = true
                    } else {
                        onDoneClick(currentVal)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun NormStatus(
    value: Float,
    normRange: ClosedFloatingPointRange<Float>?,
    modifier: Modifier = Modifier
) {
    if (normRange == null) return

    val isWithinNorm = value in normRange
    val text = if (isWithinNorm) stringResource(R.string.norm_within) else stringResource(R.string.norm_out_of_range)
    val color = if (isWithinNorm) CurakidTheme.colors.tertiary else CurakidTheme.colors.error

    Surface(
        color = color.copy(alpha = 0.1f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.padding(vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                color = color,
                fontWeight = FontWeight.SemiBold
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}
