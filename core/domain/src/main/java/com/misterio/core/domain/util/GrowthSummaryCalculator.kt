package com.misterio.core.domain.util

import com.misterio.core.domain.model.ChartNormPoint
import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Measurement
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GrowthTrend {
    STABLE,
    INCREASING,
    DECREASING,
    UNKNOWN
}

enum class ZScoreStatus {
    NORMAL,
    ABOVE_NORMAL,
    MODERATE_DEFICIT,
    SIGNIFICANT_DEVIATION,
    UNKNOWN
}

data class GrowthSummary(
    val zScoreText: String,
    val zScoreStatus: ZScoreStatus,
    val percentile: Int?,
    val trend: GrowthTrend,
    val lastMeasurement: Measurement?
)

object GrowthSummaryCalculator {

    fun calculateBmi(weight: Double?, heightCm: Double?): Double? {
        if (weight == null || heightCm == null) return null
        if (heightCm <= 0.0 || weight <= 0.0) return null
        val heightMeters = heightCm / 100.0
        return weight / (heightMeters * heightMeters)
    }

    fun calculateSummary(
        child: Child?,
        measurements: List<Measurement>,
        norms: List<ChartNormPoint>,
        valueExtractor: (Measurement) -> Double?,
        zScoreExtractor: (Measurement) -> Double?,
        percentileExtractor: (Measurement) -> Double?,
        isWeightForHeight: Boolean = false
    ): GrowthSummary {
        val relevantMeasurements = measurements
            .sortedBy { it.date }
            .filter { m ->
                valueExtractor(m) != null && (!isWeightForHeight || m.height != null)
            }

        val last = relevantMeasurements.lastOrNull()
        val (zScoreText, zScoreStatus) = if (child != null && last != null) {
            resolveZScore(zScoreExtractor(last))
        } else {
            "—" to ZScoreStatus.UNKNOWN
        }
        val percentile = if (child != null && last != null) {
            resolvePercentile(
                child = child,
                last = last,
                norms = norms,
                valueExtractor = valueExtractor,
                percentileExtractor = percentileExtractor,
                isWeightForHeight = isWeightForHeight
            )
        } else {
            null
        }

        return GrowthSummary(
            zScoreText = zScoreText,
            zScoreStatus = zScoreStatus,
            percentile = percentile,
            trend = calculateTrend(relevantMeasurements, valueExtractor),
            lastMeasurement = last
        )
    }

    private fun resolveZScore(zValue: Double?): Pair<String, ZScoreStatus> {
        if (zValue == null) return "—" to ZScoreStatus.UNKNOWN
        val text = String.format(Locale.US, "%.2f", zValue)
        val status = when {
            zValue in -2.0..2.0 -> ZScoreStatus.NORMAL
            zValue > 2.0 && zValue <= 3.0 -> ZScoreStatus.ABOVE_NORMAL
            zValue < -2.0 && zValue >= -3.0 -> ZScoreStatus.MODERATE_DEFICIT
            else -> ZScoreStatus.SIGNIFICANT_DEVIATION
        }
        return text to status
    }

    private fun resolvePercentile(
        child: Child,
        last: Measurement,
        norms: List<ChartNormPoint>,
        valueExtractor: (Measurement) -> Double?,
        percentileExtractor: (Measurement) -> Double?,
        isWeightForHeight: Boolean
    ): Int? {
        percentileExtractor(last)?.let { return it.roundToInt() }
        if (norms.isEmpty()) return null

        val value = valueExtractor(last) ?: return null
        val x = if (isWeightForHeight) {
            last.height ?: 0.0
        } else {
            ChronoUnit.DAYS.between(child.effectiveBirthDate, last.date.toLocalDate()).toDouble()
        }
        val nearest = norms.minByOrNull { abs(it.x - x) } ?: return null
        return interpolatePercentile(value, nearest).toInt()
    }

    private fun calculateTrend(
        relevantMeasurements: List<Measurement>,
        valueExtractor: (Measurement) -> Double?
    ): GrowthTrend {
        if (relevantMeasurements.size < 2) return GrowthTrend.UNKNOWN
        val lastVal = valueExtractor(relevantMeasurements.last()) ?: return GrowthTrend.UNKNOWN
        val prevVal = valueExtractor(relevantMeasurements[relevantMeasurements.size - 2]) ?: return GrowthTrend.UNKNOWN
        val delta = lastVal - prevVal
        return when {
            abs(delta) < (abs(prevVal) * 0.01) -> GrowthTrend.STABLE
            delta > 0 -> GrowthTrend.INCREASING
            else -> GrowthTrend.DECREASING
        }
    }

    private fun interpolatePercentile(value: Double, norm: ChartNormPoint): Double {
        fun interp(pLow: Double, pHigh: Double, valLow: Double, valHigh: Double): Double {
            if (valHigh == valLow) return (pLow + pHigh) / 2.0
            val t = ((value - valLow) / (valHigh - valLow)).coerceIn(0.0, 1.0)
            return pLow + t * (pHigh - pLow)
        }

        return when {
            value <= norm.p3 -> 3.0
            value <= norm.p15 -> interp(3.0, 15.0, norm.p3, norm.p15)
            value <= norm.p50 -> interp(15.0, 50.0, norm.p15, norm.p50)
            value <= norm.p85 -> interp(50.0, 85.0, norm.p50, norm.p85)
            value <= norm.p97 -> interp(85.0, 97.0, norm.p85, norm.p97)
            else -> 97.0
        }
    }
}
