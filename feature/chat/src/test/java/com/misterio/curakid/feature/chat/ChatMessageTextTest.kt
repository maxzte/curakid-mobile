package com.misterio.curakid.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatMessageTextTest {

    @Test
    fun `default error marker resolves to DefaultError`() {
        val result = resolveChatAiMessageText(ChatViewModel.ERROR_DEFAULT_MARKER)

        assertEquals(ChatAiTextDisplay.DefaultError, result)
    }

    @Test
    fun `prefixed error strips prefix and returns detail`() {
        val result = resolveChatAiMessageText("${ChatViewModel.ERROR_PREFIX}Timeout")

        assertEquals(ChatAiTextDisplay.PrefixedError("Timeout"), result)
    }

    @Test
    fun `inline error marker strips marker and keeps prefix`() {
        val result = resolveChatAiMessageText("Partial response ${ChatViewModel.ERROR_INLINE_MARKER}")

        assertEquals(ChatAiTextDisplay.InlineError("Partial response "), result)
    }

    @Test
    fun `normal ai message resolves to Plain`() {
        val result = resolveChatAiMessageText("Hello parent!")

        assertEquals(ChatAiTextDisplay.Plain("Hello parent!"), result)
    }
}
