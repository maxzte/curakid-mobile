package com.misterio.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class RegisterDeviceTokenRequest(
    val token: String,
    val deviceType: String = "ANDROID"
)

@Serializable
data class DeviceTokenResponse(
    val id: String,
    val token: String,
    val deviceType: String,
    val lastActiveAt: String
)
