@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class UserResponse(
    @SerialName("id") val id: UUID,
    @SerialName("email") val email: String,
    @SerialName("name") val name: String,
    @SerialName("role") val role: String?,
    @SerialName("onboardingCompleted") val onboardingCompleted: Boolean,
    @SerialName("active") val active: Boolean
)

@Serializable
data class UpdateUserRequest(
    @SerialName("name") val name: String
)
