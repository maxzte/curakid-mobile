@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class LifePeriodResponse(
    @SerialName("id") val id: UUID,
    @SerialName("code") val code: String,
    @SerialName("label") val label: String,
    @SerialName("description") val description: LifePeriodDescriptionResponse,
    @SerialName("minMonths") val minMonths: Int,
    @SerialName("maxMonths") val maxMonths: Int,
    @SerialName("questions") val questions: List<QuestionResponse>,
)

@Serializable
data class LifePeriodDescriptionResponse(
    val title: String,
    val subtitle: String,
    val milestones: LifePeriodMilestonesResponse,
    val tips: List<String>
)

@Serializable
data class LifePeriodMilestonesResponse(
    val movement: String,
    val speech: String,
    val cognition: String
)
