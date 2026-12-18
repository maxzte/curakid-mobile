package com.misterio.core.database

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppDatabaseSchemaTest {

    @Test
    fun `exported Room schema v4 exists and contains all expected tables`() {
        val schemaFile = File("schemas/com.misterio.core.database.AppDatabase/4.json")
        assertTrue("Expected Room schema file at ${schemaFile.absolutePath}", schemaFile.exists())

        val root = Json.parseToJsonElement(schemaFile.readText()).jsonObject
        val database = root.getValue("database").jsonObject
        val version = database.getValue("version").jsonPrimitive.int
        val tableNames = database.getValue("entities").jsonArray
            .map { it.jsonObject.getValue("tableName").jsonPrimitive.content }
            .toSet()

        assertEquals(4, version)
        assertEquals(
            setOf(
                "children",
                "measurements",
                "assessments",
                "events",
                "life_periods",
                "child_skill_assessments",
                "child_reports",
                "chart_norms",
                "chat_messages",
            ),
            tableNames,
        )
    }
}
