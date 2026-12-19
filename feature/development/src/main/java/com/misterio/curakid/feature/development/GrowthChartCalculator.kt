package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.ChartNormPoint
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Measurement
import com.misterio.core.domain.util.AgeCalculator
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

data class GrowthChartPeriod(val start: Double, val end: Double)

data class GrowthChartComputationResult(
    val filteredNorms: List<ChartNormPoint>,
    val filteredChildPoints: List<Pair<Double, Double>>,
    val minY: Double,
    val maxY: Double
)

object GrowthChartCalculator {

    fun roundForChart(value: Double): Double =
        String.format(Locale.US, "%.3f", value).toDouble()

    fun parsePeriod(label: String, lifePeriods: List<String>): GrowthChartPeriod {
        return if (label.contains("-")) {
            val parts = label.split("-")
            val start = parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0
            val end = parts.getOrNull(1)?.toDoubleOrNull() ?: 72.0
            GrowthChartPeriod(start, end)
        } else {
            val end = label.toDoubleOrNull() ?: 72.0
            val idx = lifePeriods.indexOf(label)
            val start = if (idx > 0) {
                val prevLabel = lifePeriods[idx - 1]
                if (prevLabel.contains("-")) prevLabel.split("-").last().toDoubleOrNull() ?: 0.0
                else prevLabel.toDoubleOrNull() ?: 0.0
            } else 0.0
            GrowthChartPeriod(start, end)
        }
    }

    fun getXScale(isWfh: Boolean, period: GrowthChartPeriod): Double {
        return when {
            isWfh -> 1.0
            (period.end - period.start) <= 3.0 -> 1.0 // Days
            (period.end - period.start) <= 6.0 -> 7.0 // Weeks
            else -> 30.44 // Months
        }
    }

    fun resolveAutoPeriodLabel(currentAgeMonths: Double, lifePeriods: List<String>): String =
        lifePeriods.find { label ->
            val period = parsePeriod(label, lifePeriods)
            currentAgeMonths >= period.start && currentAgeMonths <= period.end
        } ?: "0-72"

    fun filterAndSortChartMeasurements(
        child: Child?,
        measurements: List<Measurement>,
        chartType: GrowthChartType,
        autoPeriodLabel: String,
        lifePeriods: List<String>,
        maxAgeMonths: Double = 72.0
    ): List<Measurement> {
        if (child == null) return emptyList()

        val baseData = when (chartType) {
            GrowthChartType.WeightForAge -> measurements.filter { it.weight != null }
            GrowthChartType.HeightForAge -> measurements.filter { it.height != null }
            GrowthChartType.WeightForHeight -> measurements.filter { it.weight != null && it.height != null }
            GrowthChartType.BMI -> measurements.filter { it.weight != null && it.height != null }
            GrowthChartType.HeadCircumference -> measurements.filter { it.headCirc != null }
        }

        val filtered = if (chartType == GrowthChartType.WeightForHeight) {
            baseData.filter { m ->
                val month = AgeCalculator.calculateAgeInMonthsExact(child.effectiveBirthDate, m.date.toLocalDate())
                month <= maxAgeMonths
            }
        } else {
            val period = parsePeriod(autoPeriodLabel, lifePeriods)
            baseData.filter { m ->
                val month = AgeCalculator.calculateAgeInMonthsExact(child.effectiveBirthDate, m.date.toLocalDate())
                month >= period.start && month <= period.end
            }
        }

        return when (chartType) {
            GrowthChartType.WeightForHeight -> filtered.sortedBy { it.height }
            else -> filtered.sortedBy { it.date }
        }
    }

    fun buildMeasurementByXMap(
        child: Child?,
        chartData: List<Measurement>,
        chartType: GrowthChartType,
        autoPeriodLabel: String,
        lifePeriods: List<String>
    ): Map<Double, Measurement> {
        if (child == null) return emptyMap()

        val isWfh = chartType == GrowthChartType.WeightForHeight
        val period = parsePeriod(autoPeriodLabel, lifePeriods)
        val xUnitScale = getXScale(isWfh, period)

        return buildMap {
            for (m in chartData) {
                val x = if (isWfh) {
                    m.height?.takeIf { it > 0.0 } ?: continue
                } else {
                    val days = ChronoUnit.DAYS.between(child.effectiveBirthDate, m.date.toLocalDate()).toDouble()
                    (days - (period.start * 30.44)) / xUnitScale
                }
                put(roundForChart(x), m)
            }
        }
    }

    fun findNearestMarkerX(targetX: Double, keys: Set<Double>, tolerance: Double = 0.1): Double? =
        keys.minByOrNull { abs(it - targetX) }?.takeIf { abs(it - targetX) < tolerance }

    fun computeChartData(
        child: Child,
        chartData: List<Measurement>,
        norms: List<ChartNormPoint>,
        chartType: GrowthChartType,
        autoPeriodLabel: String,
        lifePeriods: List<String>
    ): GrowthChartComputationResult {
        val isWfh = chartType == GrowthChartType.WeightForHeight
        val period = parsePeriod(autoPeriodLabel, lifePeriods)
        val xUnitScale = getXScale(isWfh, period)

        val filteredChildPoints = chartData.mapNotNull { measurement ->
            val y = extractMeasurementY(measurement, chartType) ?: return@mapNotNull null
            val x = computeMeasurementX(child, measurement, isWfh, period, xUnitScale) ?: return@mapNotNull null
            roundForChart(x) to y
        }
        val filteredNorms = filterChartNorms(norms, isWfh, period, xUnitScale)

        val minChildY = filteredChildPoints.minOfOrNull { it.second } ?: Double.MAX_VALUE
        val maxChildY = filteredChildPoints.maxOfOrNull { it.second } ?: Double.MIN_VALUE
        val minNormY = filteredNorms.minOfOrNull { it.p3 } ?: Double.MAX_VALUE
        val maxNormY = filteredNorms.maxOfOrNull { it.p97 } ?: Double.MIN_VALUE

        val minY = minOf(minChildY, minNormY).takeIf { it != Double.MAX_VALUE } ?: 0.0
        val maxY = maxOf(maxChildY, maxNormY).takeIf { it != Double.MIN_VALUE } ?: 100.0

        return GrowthChartComputationResult(
            filteredNorms = filteredNorms,
            filteredChildPoints = filteredChildPoints,
            minY = minY,
            maxY = maxY
        )
    }

    private fun extractMeasurementY(m: Measurement, chartType: GrowthChartType): Double? = when (chartType) {
        GrowthChartType.WeightForAge, GrowthChartType.WeightForHeight -> m.weight
        GrowthChartType.HeightForAge -> m.height
        GrowthChartType.HeadCircumference -> m.headCirc
        GrowthChartType.BMI -> {
            val weight = m.weight
            val height = m.height?.takeIf { it > 0.0 }
            if (weight != null && height != null) {
                val hM = height / 100.0
                weight / (hM * hM)
            } else {
                null
            }
        }
    }

    private fun computeMeasurementX(
        child: Child,
        m: Measurement,
        isWfh: Boolean,
        period: GrowthChartPeriod,
        xUnitScale: Double
    ): Double? {
        if (isWfh) return m.height?.takeIf { it > 0.0 }
        val days = ChronoUnit.DAYS.between(child.effectiveBirthDate, m.date.toLocalDate()).toDouble()
        return (days - (period.start * 30.44)) / xUnitScale
    }

    private fun filterChartNorms(
        norms: List<ChartNormPoint>,
        isWfh: Boolean,
        period: GrowthChartPeriod,
        xUnitScale: Double
    ): List<ChartNormPoint> {
        if (norms.isEmpty()) return emptyList()
        val minXLimit = if (isWfh) 45.0 else period.start * 30.44
        val maxXLimit = if (isWfh) 120.0 else period.end * 30.44

        return norms
            .filter { it.x in minXLimit..maxXLimit }
            .map { norm ->
                val scaledX = if (isWfh) norm.x else (norm.x - (period.start * 30.44)) / xUnitScale
                norm.copy(x = roundForChart(scaledX))
            }
    }
}
