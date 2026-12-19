package com.misterio.curakid.feature.chat

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
class ChatBubblesUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `resolveChatAiMessageText maps all error markers and plain text`() {
        assertEquals(
            ChatAiTextDisplay.DefaultError,
            resolveChatAiMessageText(ChatViewModel.ERROR_DEFAULT_MARKER)
        )
        assertEquals(
            ChatAiTextDisplay.PrefixedError("Timeout"),
            resolveChatAiMessageText("${ChatViewModel.ERROR_PREFIX}Timeout")
        )
        assertEquals(
            ChatAiTextDisplay.InlineError("Partial "),
            resolveChatAiMessageText("Partial ${ChatViewModel.ERROR_INLINE_MARKER}")
        )
        assertEquals(
            ChatAiTextDisplay.Plain("Hello"),
            resolveChatAiMessageText("Hello")
        )
    }

    @Test
    fun `ScrollToBottomFAB displays when visible and invokes click`() {
        var clicked = false
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                ScrollToBottomFAB(isVisible = { true }, onClick = { clicked = true })
            }
        }

        composeTestRule.onNodeWithContentDescription(app.getString(R.string.chat_scroll_to_bottom))
            .assertIsDisplayed()
            .performClick()
        assertTrue(clicked)
    }

    @Test
    fun `UrgencyAlertCard displays warning text`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                UrgencyAlertCard(message = "Call pediatrician")
            }
        }

        composeTestRule.onNodeWithText("Call pediatrician").assertIsDisplayed()
    }

    @Test
    fun `VerifiedSourcesChips displays at most three sources`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                VerifiedSourcesChips(sources = listOf("WHO", "AAP", "CDC", "Extra"))
            }
        }

        composeTestRule.onNodeWithText(app.getString(R.string.chat_clinical_sources_title))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("📋 WHO").assertIsDisplayed()
        composeTestRule.onNodeWithText("📋 AAP").assertIsDisplayed()
        composeTestRule.onNodeWithText("📋 CDC").assertIsDisplayed()
    }

    @Test
    fun `MessageBubble renders user and AI variants`() {
        val cid = UUID.randomUUID()
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                MessageBubble(
                    message = ChatMessageUiModel(
                        id = UUID.randomUUID(),
                        childId = cid,
                        userText = "Hi doctor",
                        aiText = "",
                        isStreaming = false,
                        createdAt = "2026-12-19T12:00:00"
                    )
                )
                MessageBubble(
                    message = ChatMessageUiModel(
                        id = UUID.randomUUID(),
                        childId = cid,
                        userText = "",
                        aiText = "Plain reply",
                        isStreaming = false,
                        createdAt = "2026-12-19T12:00:01"
                    )
                )
                MessageBubble(
                    message = ChatMessageUiModel(
                        id = UUID.randomUUID(),
                        childId = cid,
                        userText = "",
                        aiText = ChatViewModel.ERROR_DEFAULT_MARKER,
                        isStreaming = false,
                        createdAt = "2026-12-19T12:00:02"
                    )
                )
                MessageBubble(
                    message = ChatMessageUiModel(
                        id = UUID.randomUUID(),
                        childId = cid,
                        userText = "",
                        aiText = "${ChatViewModel.ERROR_PREFIX}503",
                        isStreaming = false,
                        createdAt = "2026-12-19T12:00:03"
                    )
                )
                MessageBubble(
                    message = ChatMessageUiModel(
                        id = UUID.randomUUID(),
                        childId = cid,
                        userText = "",
                        aiText = "Intro ${ChatViewModel.ERROR_INLINE_MARKER}",
                        isStreaming = false,
                        createdAt = "2026-12-19T12:00:04"
                    )
                )
            }
        }

        composeTestRule.onNodeWithText("Hi doctor").assertIsDisplayed()
        composeTestRule.onNodeWithText("Plain reply").assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.chat_error_default)).assertIsDisplayed()
        composeTestRule.onNodeWithText(app.getString(R.string.chat_error_prefix, "503"))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Intro ${app.getString(R.string.chat_error_default)}")
            .assertIsDisplayed()
    }

    @Test
    fun `TypingIndicatorBubble displays optional status text`() {
        composeTestRule.setContent {
            CurakidTheme(dynamicColor = false) {
                TypingIndicatorBubble(statusText = "Analyzing symptoms...")
            }
        }

        composeTestRule.onNodeWithText("Analyzing symptoms...").assertIsDisplayed()
    }
}
