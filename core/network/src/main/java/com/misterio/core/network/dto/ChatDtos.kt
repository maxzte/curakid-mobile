@file:UseContextualSerialization(UUID::class)

package com.misterio.core.network.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import java.util.UUID

@Serializable
data class ChatRequest(
    val id: UUID,
    val childId: UUID,
    val text: String
)

@Serializable
data class ChatMessageResponse(
    val id: UUID,
    val childId: UUID,
    val userText: String,
    val aiText: String,
    val createdAt: String,
    val urgencyLevel: String = "ROUTINE",
    val verifiedSources: List<String> = emptyList()
)
