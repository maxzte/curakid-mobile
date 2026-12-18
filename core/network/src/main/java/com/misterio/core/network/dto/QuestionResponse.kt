@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class QuestionResponse(
    @SerialName("questionId") val id: UUID,
    @SerialName("text") val text: String,
    @SerialName("domain") val domain: String,
    @SerialName("weight") val weight: Double,
    @SerialName("options") val options: List<OptionResponse>,
)

@Serializable
data class OptionResponse(
    @SerialName("optionId") val id: UUID,
    @SerialName("text") val text: String,
    @SerialName("value") val value: Double,
    @SerialName("displayOrder") val displayOrder: Int,
)
