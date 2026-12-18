package com.misterio.curakid.feature.development

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.misterio.core.domain.model.Measurement
import com.misterio.core.ui.theme.CurakidTheme
import com.misterio.core.ui.toCompactFormatted

@Composable
fun MeasurementItem(measurement: Measurement) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.padding(horizontal = CurakidTheme.paddings.medium).fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(CurakidTheme.colors.surfaceVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = CurakidTheme.colors.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = measurement.date.toCompactFormatted(),
                    style = MaterialTheme.typography.bodySmall.copy(color = CurakidTheme.colors.onSurfaceVariant)
                )

                val unitKg = stringResource(R.string.unit_kg)
                val unitCm = stringResource(R.string.unit_cm)
                val locale = LocalLocale.current.platformLocale
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (measurement.weight != null) {
                        MeasurementValue(
                            value = "%.1f %s".format(locale, measurement.weight, unitKg),
                            label = stringResource(R.string.weight)
                        )
                    }
                    if (measurement.height != null) {
                        MeasurementValue(
                            value = "%.1f %s".format(locale, measurement.height, unitCm),
                            label = stringResource(R.string.height)
                        )
                    }
                    if (measurement.headCirc != null) {
                        MeasurementValue(
                            value = "%.1f %s".format(locale, measurement.headCirc, unitCm),
                            label = stringResource(R.string.head_circumference)
                        )
                    }
                }
            }

            if (!measurement.isSynced) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = stringResource(R.string.not_synced),
                    modifier = Modifier.size(16.dp),
                    tint = CurakidTheme.colors.error
                )
            }
        }
    }
}

@Composable
private fun MeasurementValue(value: String, label: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = CurakidTheme.colors.onSurfaceVariant,
                fontSize = 10.sp
            )
        )
    }
}
