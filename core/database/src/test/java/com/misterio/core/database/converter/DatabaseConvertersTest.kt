package com.misterio.core.database.converter

import com.misterio.core.domain.model.AssessmentAnswer
import com.misterio.core.domain.model.LifePeriodDescription
import com.misterio.core.domain.model.Milestones
import com.misterio.core.domain.model.Option
import com.misterio.core.domain.model.Question
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Instant

class DatabaseConvertersTest {

    private val dateConverters = DateConverters()
    private val descriptionConverter = DescriptionConverter()
    private val listConverter = ListConverter()

    @Test
    fun `DateConverters round-trips LocalDate and LocalDateTime and handles nulls`() {
        val date = LocalDate.of(2025, 4, 12)
        val dateTime = LocalDateTime.of(2025, 4, 12, 9, 30, 15)

        assertEquals(date, dateConverters.toLocalDate(dateConverters.fromLocalDate(date)))
        assertEquals(dateTime, dateConverters.toLocalDateTime(dateConverters.fromLocalDateTime(dateTime)))
        assertNull(dateConverters.fromLocalDate(null))
        assertNull(dateConverters.toLocalDate(null))
        assertNull(dateConverters.fromLocalDateTime(null))
        assertNull(dateConverters.toLocalDateTime(null))
    }

    @Test
    fun `DescriptionConverter round-trips valid description and returns null on blank or malformed JSON`() {
        val description = LifePeriodDescription(
            title = "3-6 months",
            subtitle = "Motor exploration",
            milestones = Milestones(
                movement = "Rolls over",
                speech = "Babbles",
                cognition = "Tracks objects"
            ),
            tips = listOf("Tummy time", "Talk often")
        )

        val encoded = descriptionConverter.descriptionToJson(description)
        assertEquals(description, descriptionConverter.jsonToDescription(encoded))
        assertNull(descriptionConverter.descriptionToJson(null))
        assertNull(descriptionConverter.jsonToDescription(null))
        assertNull(descriptionConverter.jsonToDescription("   "))
        assertNull(descriptionConverter.jsonToDescription("{invalid-json"))
    }

    @Test
    fun `ListConverter round-trips strings, questions, and answers and falls back on malformed JSON`() {
        val strings = listOf("milk", "pollen")
        assertEquals(strings, listConverter.jsonToList(listConverter.listToJson(strings)))
        assertEquals(emptyList<String>(), listConverter.jsonToList(listConverter.listToJson(null)))
        assertEquals(emptyList<String>(), listConverter.jsonToList(null))
        assertEquals(emptyList<String>(), listConverter.jsonToList(""))
        assertEquals(emptyList<String>(), listConverter.jsonToList("{broken"))

        val option = Option(id = UUID.randomUUID(), text = "Yes", value = 1.0, displayOrder = 1)
        val question = Question(
            id = UUID.randomUUID(),
            text = "Smiles back?",
            domain = "SOCIAL",
            weight = 1.0,
            options = listOf(option),
        )
        assertEquals(listOf(question), listConverter.jsonToQuestions(listConverter.questionsToJson(listOf(question))))
        assertEquals(emptyList<Question>(), listConverter.jsonToQuestions("{broken"))

        val answer = AssessmentAnswer(
            id = UUID.randomUUID(),
            question = question,
            selectedOption = option,
            answeredAt = Instant.parse("2025-04-12T09:30:00Z"),
        )
        assertEquals(listOf(answer), listConverter.jsonToAnswers(listConverter.answersToJson(listOf(answer))))
        assertEquals(emptyList<AssessmentAnswer>(), listConverter.jsonToAnswers("{broken"))
    }
}
