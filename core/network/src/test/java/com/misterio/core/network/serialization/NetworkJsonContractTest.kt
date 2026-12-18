package com.misterio.core.network.serialization

import com.misterio.core.network.dto.ChildResponse
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class NetworkJsonContractTest {

    @Test
    fun `decoding ChildResponse with missing required non-null name throws SerializationException`() {
        val json = """
            {
              "id": "${UUID.randomUUID()}",
              "birthDate": "2024-01-15",
              "gender": "FEMALE",
              "isPremature": false,
              "gestationalWeeks": null,
              "allergies": [],
              "chronicDiseases": [],
              "pastDiseases": [],
              "specialFeatures": []
            }
        """.trimIndent()

        assertThrows(SerializationException::class.java) {
            NetworkJson.json.decodeFromString<ChildResponse>(json)
        }
    }

    @Test
    fun `decoding ChildResponse with null required non-null name throws SerializationException`() {
        val json = """
            {
              "id": "${UUID.randomUUID()}",
              "name": null,
              "birthDate": "2024-01-15",
              "gender": "FEMALE",
              "isPremature": false,
              "gestationalWeeks": null,
              "allergies": [],
              "chronicDiseases": [],
              "pastDiseases": [],
              "specialFeatures": []
            }
        """.trimIndent()

        assertThrows(SerializationException::class.java) {
            NetworkJson.json.decodeFromString<ChildResponse>(json)
        }
    }

    @Test
    fun `decoding ChildResponse ignores unknown extra backend fields`() {
        val id = UUID.randomUUID()
        val json = """
            {
              "id": "$id",
              "name": "Оленка",
              "birthDate": "2024-01-15",
              "gender": "FEMALE",
              "isPremature": false,
              "gestationalWeeks": null,
              "allergies": ["milk"],
              "chronicDiseases": [],
              "pastDiseases": [],
              "specialFeatures": [],
              "futureBackendField": "should-be-ignored"
            }
        """.trimIndent()

        val response = NetworkJson.json.decodeFromString<ChildResponse>(json)

        assertEquals(id, response.id)
        assertEquals("Оленка", response.name)
        assertEquals(listOf("milk"), response.allergies)
    }

    @Test
    fun `UUIDSerializer round-trips canonical UUID string`() {
        val id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")

        val encoded = NetworkJson.json.encodeToString(UUIDSerializer, id)
        val decoded = NetworkJson.json.decodeFromString(UUIDSerializer, encoded)

        assertEquals("\"$id\"", encoded)
        assertEquals(id, decoded)
    }
}
