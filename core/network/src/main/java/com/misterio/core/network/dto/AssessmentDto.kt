@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class SaveAnswersResponse(
    @SerialName("assessments") val assessments: List<AssessmentResponse>,
    @SerialName("warnings") val warnings: List<String> = emptyList()
)

@Serializable
data class AssessmentResponse(
    @SerialName("assessmentId") val id: UUID,
    @SerialName("childId") val childId: UUID,
    @SerialName("answers") val answers: List<AssessmentAnswerResponse>,
    @SerialName("assessmentDate") val assessmentDate: String
)

@Serializable
data class AssessmentAnswerResponse(
    @SerialName("assessmentAnswerId") val id: UUID,
    @SerialName("question") var question: QuestionResponse?,
    @SerialName("selectedOption") var selectedOption: OptionResponse?,
    @SerialName("answeredAt") var answeredAt: String,
)

@Serializable
data class SaveAnswersRequest(
    @SerialName("answers") val answers: List<AnswerRequest>,
    @SerialName("assessmentDate") val assessmentDate: String? = null
)

@Serializable
data class AnswerRequest(
    @SerialName("questionId") val questionId: UUID,
    @SerialName("selectedOptionId") val selectedOptionId: UUID,
    @SerialName("answeredAt") val answeredAt: String? = null,
)

@Serializable
data class CompletePeriodAssessmentRequest(
    @SerialName("periodCode") val periodCode: String,
    @SerialName("allowEarlyTransition") val allowEarlyTransition: Boolean = false
)

@Serializable
data class CompletePeriodAssessmentResponse(
    @SerialName("periodCode") val periodCode: String,
    @SerialName("completionPercent") val completionPercent: Int,
    @SerialName("requiredPercent") val requiredPercent: Int,
    @SerialName("completedAt") val completedAt: String,
    @SerialName("assessments") val assessments: List<AssessmentResponse>,
    @SerialName("reportId") val reportId: UUID? = null,
)

@Serializable
data class PeriodReadinessResponse(
    @SerialName("isReady") val isReady: Boolean,
    @SerialName("completionPercent") val completionPercent: Int,
    @SerialName("requiredPercent") val requiredPercent: Int,
    @SerialName("domainStatus") val domainStatus: List<DomainReadinessResponse>,
    @SerialName("reasons") val reasons: List<String> = emptyList(),
    @SerialName("canTransitionEarly") val canTransitionEarly: Boolean = false
)

@Serializable
data class DomainReadinessResponse(
    @SerialName("domain") val domain: String,
    @SerialName("completionPercent") val completionPercent: Int,
    @SerialName("isReady") val isReady: Boolean,
    @SerialName("requiredPercent") val requiredPercent: Int
)
