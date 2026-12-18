@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class CreateChildRequest(
    val id: UUID,
    val name: String,
    val birthDate: String, // LocalDate
    val gender: String,
    val isPremature: Boolean,
    val gestationalWeeks: Int?,
    val allergies: List<String>?,
    val chronicDiseases: List<String>?,
    val pastDiseases: List<String>?,
    val specialFeatures: List<String>?,
)

@Serializable
data class UpdateChildRequest(
    val name: String?,
    val birthDate: String?,
    val gender: String?,
    val gestationalWeeks: Int?,
    val allergies: List<String>?,
    val chronicDiseases: List<String>?,
    val pastDiseases: List<String>?,
    val specialFeatures: List<String>?,
)

@Serializable
data class ChildResponse(
    @SerialName("id") val id: UUID,
    @SerialName("name") val name: String,
    @SerialName("birthDate") val birthDate: String,
    @SerialName("gender") val gender: String,
    @SerialName("isPremature") val isPremature: Boolean,
    val gestationalWeeks: Int?,
    @SerialName("allergies") val allergies: List<String>,
    @SerialName("chronicDiseases") val chronicDiseases: List<String>,
    @SerialName("pastDiseases") val pastDiseases: List<String>,
    @SerialName("specialFeatures") val specialFeatures: List<String>,
)
