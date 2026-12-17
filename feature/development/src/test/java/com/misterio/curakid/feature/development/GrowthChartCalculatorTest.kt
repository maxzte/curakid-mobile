package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.Measurement
import org.junit.Assert.assertEquals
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
}
