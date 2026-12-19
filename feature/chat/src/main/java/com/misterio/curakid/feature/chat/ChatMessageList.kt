package com.misterio.curakid.feature.chat

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.halilibo.richtext.markdown.BasicMarkdown
import com.halilibo.richtext.ui.material3.RichText
import com.misterio.core.ui.theme.CurakidTheme
import java.util.UUID

@Composable
fun MessageList(
    messages: List<ChatMessageUiModel>,
    isLoading: Boolean,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    streamingStatusText: String? = null,
    activeRedFlag: Boolean = false,
    onSuggestedPromptClick: ((String) -> Unit)? = null,
    suggestedPrompts: List<String> = emptyList(),
) {
    val reversedMessages = remember(messages) { messages.reversed() }

    if (isLoading && messages.isEmpty()) {
        ChatLoadingShimmer(modifier = modifier)
    } else if (messages.isEmpty()) {
        ChatEmptyWelcomeState(
            suggestedPrompts = suggestedPrompts,
            onSuggestedPromptClick = onSuggestedPromptClick,
            modifier = modifier
        )
    } else {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 16.dp, horizontal = 16.dp),
            reverseLayout = true
        ) {
            if (activeRedFlag) {
                item(key = "active_red_flag_alert") {
                    UrgencyAlertCard(message = stringResource(R.string.chat_urgency_emergency_alert))
                }
            }

            if (isLoading && reversedMessages.firstOrNull()?.userText.orEmpty().isNotEmpty()) {
                item(key = "typing_indicator") {
                    TypingIndicatorBubble(
                        statusText = streamingStatusText?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.chat_analyzing_status)
                    )
                }
            }

            reversedMessages.forEach { message ->
                val isUser = message.userText.isNotEmpty()
                val parsedNode = message.parsedAstNode
                val isStreaming = message.isStreaming

                if (!isUser && !isStreaming && parsedNode != null) {
                    // If AI message had URGENT_RED_FLAG
                    if (message.urgencyLevel == "URGENT_RED_FLAG") {
                        item(key = "${message.id}_alert") {
                            UrgencyAlertCard(message = stringResource(R.string.chat_urgency_red_flag_alert))
                        }
                    }
                    renderMarkdownLazy(parsedNode, message.id)
                    if (message.verifiedSources.isNotEmpty()) {
                        item(key = "${message.id}_sources") {
                            VerifiedSourcesChips(sources = message.verifiedSources)
                        }
                    }
                } else {
                    item(
                        key = message.id,
                        contentType = if (isUser) "user" else "ai_streaming"
                    ) {
                        MessageBubble(message = message)
                    }
                }
            }
        }
    }
}

fun LazyListScope.renderMarkdownLazy(parsedNode: StableAstNode, messageId: UUID) {
    val nodes = parsedNode.nodes
    nodes.forEachIndexed { index, node ->
        item(
            key = "${messageId}_$index",
            contentType = "markdown_block"
        ) {
            RichText(modifier = Modifier.padding(CurakidTheme.paddings.small)) {
                BasicMarkdown(astNode = node)
            }
        }
    }
}
