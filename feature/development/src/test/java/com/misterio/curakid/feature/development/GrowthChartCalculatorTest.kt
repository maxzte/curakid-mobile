package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.Measurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class GrowthChartCalculatorTest {

    private val child = Child(
        id = UUID.randomUUID(),
        name = "Test",
        birthDate = LocalDate.of(2024, 1, 1),
        gender = Gender.MALE,
        isPremature = false,
        gestationalWeeks = null,
        allergies = emptyList(),
        chronicDiseases = emptyList(),
        pastDiseases = emptyList(),
        specialFeatures = emptyList()
    )

    private fun measurement(weight: Double?, height: Double?) = Measurement(
        id = UUID.randomUUID(),
        childId = child.id,
        date = LocalDateTime.of(2024, 7, 1, 12, 0),
        aiReportId = null,
        weight = weight,
        height = height,
        headCirc = null,
        wfaZscore = null,
        hfaZscore = null,
        wfhZscore = null,
        bmiZscore = null,
        hcfaZscore = null,
        wfaPercentile = null,
        hfaPercentile = null,
        wfhPercentile = null,
        bmiPercentile = null,
        hcfaPercentile = null
    )

    @Test
    fun `BMI chart skips measurements with zero height`() {
        val measurements = listOf(
            measurement(weight = 8.0, height = 0.0),
            measurement(weight = 8.0, height = 100.0)
        )

        val result = GrowthChartCalculator.computeChartData(
            child = child,
            chartData = measurements,
            norms = emptyList(),
            chartType = GrowthChartType.BMI,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )

        assertEquals(1, result.filteredChildPoints.size)
        assertTrue(result.filteredChildPoints.first().second.isFinite())
        assertEquals(8.0, result.filteredChildPoints.first().second, 0.01)
    }

    @Test
    fun `BMI chart skips measurements with negative height`() {
        val measurements = listOf(
            measurement(weight = 8.0, height = -10.0),
            measurement(weight = 8.0, height = 100.0)
        )

        val result = GrowthChartCalculator.computeChartData(
            child = child,
            chartData = measurements,
            norms = emptyList(),
            chartType = GrowthChartType.BMI,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )

        assertEquals(1, result.filteredChildPoints.size)
        assertTrue(result.filteredChildPoints.first().second.isFinite())
    }

    @Test
    fun `WeightForHeight chart skips measurements with negative height`() {
        val measurements = listOf(
            measurement(weight = 8.0, height = -10.0),
            measurement(weight = 8.0, height = 75.0)
        )

        val result = GrowthChartCalculator.computeChartData(
            child = child,
            chartData = measurements,
            norms = emptyList(),
            chartType = GrowthChartType.WeightForHeight,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )

        assertEquals(1, result.filteredChildPoints.size)
        assertEquals(75.0, result.filteredChildPoints.first().first, 0.01)
    }

    @Test
    fun `resolveAutoPeriodLabel returns matching period or falls back to 0-72`() {
        val periods = listOf("0-3", "3-12", "12-24")

        assertEquals("3-12", GrowthChartCalculator.resolveAutoPeriodLabel(6.5, periods))
        assertEquals("0-72", GrowthChartCalculator.resolveAutoPeriodLabel(40.0, periods))
    }

    @Test
    fun `filterAndSortChartMeasurements returns empty when child is null`() {
        val result = GrowthChartCalculator.filterAndSortChartMeasurements(
            child = null,
            measurements = listOf(measurement(weight = 7.0, height = 65.0)),
            chartType = GrowthChartType.WeightForAge,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `filterAndSortChartMeasurements sorts WeightForHeight by height and filters by chart type`() {
        val tall = measurement(weight = 11.0, height = 82.0)
        val short = measurement(weight = 8.0, height = 70.0)
        val noWeight = measurement(weight = null, height = 75.0)
        val headOnly = measurement(weight = null, height = null).copy(headCirc = 44.0)

        val wfh = GrowthChartCalculator.filterAndSortChartMeasurements(
            child = child,
            measurements = listOf(tall, noWeight, short, headOnly),
            chartType = GrowthChartType.WeightForHeight,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )
        assertEquals(listOf(short.id, tall.id), wfh.map { it.id })

        val hc = GrowthChartCalculator.filterAndSortChartMeasurements(
            child = child,
            measurements = listOf(tall, headOnly),
            chartType = GrowthChartType.HeadCircumference,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )
        assertEquals(listOf(headOnly.id), hc.map { it.id })
    }

    @Test
    fun `filterAndSortChartMeasurements sorts age-based charts by date within period`() {
        val later = measurement(weight = 9.0, height = 72.0).copy(date = LocalDateTime.of(2024, 9, 1, 12, 0))
        val earlier = measurement(weight = 7.0, height = 66.0).copy(date = LocalDateTime.of(2024, 5, 1, 12, 0))
        val outOfPeriod = measurement(weight = 12.0, height = 88.0).copy(date = LocalDateTime.of(2026, 5, 1, 12, 0))

        val result = GrowthChartCalculator.filterAndSortChartMeasurements(
            child = child,
            measurements = listOf(later, outOfPeriod, earlier),
            chartType = GrowthChartType.WeightForAge,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )

        assertEquals(listOf(earlier.id, later.id), result.map { it.id })
    }

    @Test
    fun `buildMeasurementByXMap returns empty for null child and maps WFH by height`() {
        assertTrue(
            GrowthChartCalculator.buildMeasurementByXMap(
                child = null,
                chartData = listOf(measurement(weight = 8.0, height = 70.0)),
                chartType = GrowthChartType.WeightForHeight,
                autoPeriodLabel = "0-12",
                lifePeriods = listOf("0-12")
            ).isEmpty()
        )

        val item = measurement(weight = 8.0, height = 70.0)
        val map = GrowthChartCalculator.buildMeasurementByXMap(
            child = child,
            chartData = listOf(item),
            chartType = GrowthChartType.WeightForHeight,
            autoPeriodLabel = "0-12",
            lifePeriods = listOf("0-12")
        )
        assertEquals(item, map[70.0])
    }

    @Test
    fun `findNearestMarkerX matches within tolerance and returns null otherwise`() {
        val keys = setOf(1.0, 2.5, 4.0)

        assertEquals(2.5, GrowthChartCalculator.findNearestMarkerX(2.55, keys))
        assertNull(GrowthChartCalculator.findNearestMarkerX(3.2, keys))
    }
}
