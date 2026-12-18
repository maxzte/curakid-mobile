@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class AddMeasurementRequest(
    val id: UUID,
    @SerialName("weightKg") val weightKg: Double?,
    @SerialName("heightCm") val heightCm: Double?,
    @SerialName("headCircCm") val headCircCm: Double?,
    @SerialName("measurementDate") val measurementDate: String
)

@Serializable
data class MeasurementResponse(
    @SerialName("id") val id: UUID,
    @SerialName("childId") val childId: UUID,
    @SerialName("measurementDate") val measurementDate: String,
    @SerialName("aiReportId") val aiReportId: UUID?,

    @SerialName("weightKg") val weightKg: Double?,
    @SerialName("heightCm") val heightCm: Double?,
    @SerialName("headCircCm") val headCircCm: Double?,

    @SerialName("wfaZscore") val wfaZscore: Double?,
    @SerialName("hfaZscore") val hfaZscore: Double?,
    @SerialName("wfhZscore") val wfhZscore: Double?,
    @SerialName("bmiZscore") val bmiZscore: Double?,
    @SerialName("hcfaZscore") val hcfaZscore: Double?,

    @SerialName("wfaPercentile") val wfaPercentile: Double?,
    @SerialName("hfaPercentile") val hfaPercentile: Double?,
    @SerialName("bmiPercentile") val bmiPercentile: Double?,
    @SerialName("hcfaPercentile") val hcfaPercentile: Double?,
    @SerialName("wfhPercentile") val wfhPercentile: Double?,
)
