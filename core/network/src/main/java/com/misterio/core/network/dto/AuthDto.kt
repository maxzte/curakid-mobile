package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    @SerialName("email") val email: String,
    @SerialName("password") val password: String
)

@Serializable
data class AuthResponse(
    @SerialName("accessToken") val accessToken: String,
    @SerialName("refreshToken") val refreshToken: String,
    @SerialName("onboardingCompleted") val onboardingCompleted: Boolean,
)

@Serializable
data class LegalDocumentResponse(
    val type: String,
    val version: String,
    val url: String,
    val publishedAt: String,
)

@Serializable
data class RegisterRequest(
    @SerialName("email") val email: String,
    @SerialName("password") val password: String,
    @SerialName("name") val name: String,
    @SerialName("consent") val consent: ConsentRequest,
)

@Serializable
data class ConsentRequest(
    val termsAccepted: Boolean,        // true
    val privacyAccepted: Boolean,      // true
    val consentTimestamp: String,      // ISO 8601
    val consentVersion: String,        // "1.0.2"
    val appVersion: String,            // "1.2.0"
    val deviceLocale: String           // "uk-UA"
)

@Serializable
data class RefreshTokenRequest(
    @SerialName("refreshToken") val refreshToken: String
)

@Serializable
data class OAuthRequest(
    @SerialName("idToken") val idToken: String
)

@Serializable
data class VerifyEmailRequest(
    @SerialName("email") val email: String,
    @SerialName("code") val code: String
)

@Serializable
data class ForgotPasswordRequest(
    @SerialName("email") val email: String
)

@Serializable
data class ResetPasswordRequest(
    @SerialName("email") val email: String,
    @SerialName("code") val code: String,
    @SerialName("newPassword") val newPassword: String
)

@Serializable
data class MessageResponse(
    @SerialName("message") val message: String
)
