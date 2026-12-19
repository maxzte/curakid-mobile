package com.misterio.curakid.feature.chat

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.halilibo.richtext.commonmark.CommonmarkAstNodeParser
import com.misterio.core.ui.theme.CurakidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatContentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun chatContent_emptyHistory_showsSuggestionsAndClickTriggersSend() {
        var sentText: String? = null
        var backClicked = false

        composeRule.setContent {
            CurakidTheme {
                ChatContent(
                    messages = emptyList(),
                    isLoading = false,
                    suggestedPrompts = listOf("Fever tips"),
                    onSendMessage = { sentText = it },
                    onBack = { backClicked = true }
                )
            }
        }

        composeRule.onNode(hasText("Fever tips") and hasClickAction())
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("Fever tips", sentText)

        composeRule.onNodeWithContentDescription(app.getString(R.string.chat_back)).performClick()
        assertTrue(backClicked)
    }

    @Test
    fun chatContent_populatedMessages_rendersUserAndAssistantText() {
        val aiText = "Monitor temperature and fluids."
        val childId = UUID.randomUUID()
        val userMessage = ChatMessageUiModel(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "Is 37.8 a fever?",
            aiText = "",
            isStreaming = false,
            createdAt = "2026-10-01T10:00:00Z"
        )
        val assistantMessage = ChatMessageUiModel(
            id = UUID.randomUUID(),
            childId = childId,
            userText = "",
            aiText = aiText,
            isStreaming = false,
            createdAt = "2026-10-01T10:00:05Z",
            parsedAstNode = StableAstNode(CommonmarkAstNodeParser().parse(aiText))
        )

        composeRule.setContent {
            CurakidTheme {
                ChatContent(
                    messages = listOf(userMessage, assistantMessage),
                    isLoading = false,
                    onSendMessage = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Is 37.8 a fever?").assertIsDisplayed()
        composeRule.onNodeWithText("Monitor temperature and fluids.").assertIsDisplayed()
    }

    @Test
    fun chatContent_inputAndSend_invokesSendCallback() {
        var sentText: String? = null

        composeRule.setContent {
            CurakidTheme {
                ChatContent(
                    messages = emptyList(),
                    isLoading = false,
                    onSendMessage = { sentText = it },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.chat_input_placeholder))
            .performTextInput("Sleep schedule question")
        composeRule.onNodeWithContentDescription(app.getString(R.string.chat_send_button))
            .performClick()

        assertEquals("Sleep schedule question", sentText)
    }

    @Test
    fun chatContent_loading_disablesSendButton() {
        composeRule.setContent {
            CurakidTheme {
                ChatContent(
                    messages = emptyList(),
                    isLoading = true,
                    streamingStatusText = "Thinking...",
                    onSendMessage = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText(app.getString(R.string.chat_input_placeholder))
            .performTextInput("Duplicate send")
        composeRule.onNodeWithContentDescription(app.getString(R.string.chat_send_button))
            .assertIsNotEnabled()
    }
}
