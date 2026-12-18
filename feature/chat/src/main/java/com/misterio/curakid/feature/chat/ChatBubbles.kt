package com.misterio.curakid.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.misterio.core.ui.theme.CurakidTheme

internal sealed interface ChatAiTextDisplay {
    data object DefaultError : ChatAiTextDisplay
    data class PrefixedError(val detail: String) : ChatAiTextDisplay
    data class InlineError(val prefix: String) : ChatAiTextDisplay
    data class Plain(val text: String) : ChatAiTextDisplay
}

internal fun resolveChatAiMessageText(aiText: String): ChatAiTextDisplay = when {
    aiText == ChatViewModel.ERROR_DEFAULT_MARKER -> ChatAiTextDisplay.DefaultError
    aiText.startsWith(ChatViewModel.ERROR_PREFIX) ->
        ChatAiTextDisplay.PrefixedError(aiText.removePrefix(ChatViewModel.ERROR_PREFIX))
    aiText.endsWith(ChatViewModel.ERROR_INLINE_MARKER) ->
        ChatAiTextDisplay.InlineError(aiText.removeSuffix(ChatViewModel.ERROR_INLINE_MARKER))
    else -> ChatAiTextDisplay.Plain(aiText)
}

@Composable
fun ScrollToBottomFAB(
    isVisible: () -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible(),
        modifier = modifier,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut()
    ) {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = CurakidTheme.colors.primary
            ),
            shape = CircleShape,
        ) {
            Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = stringResource(R.string.chat_scroll_to_bottom),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun UrgencyAlertCard(message: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = CurakidTheme.colors.errorContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "⚠️",
                style = CurakidTheme.typography.titleMedium
            )
            Text(
                text = message,
                style = CurakidTheme.typography.bodySmall,
                color = CurakidTheme.colors.onErrorContainer
            )
        }
    }
}

@Composable
fun VerifiedSourcesChips(sources: List<String>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(
            text = stringResource(R.string.chat_clinical_sources_title),
            style = CurakidTheme.typography.bodySmall,
            color = CurakidTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            sources.take(3).forEach { source ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CurakidTheme.colors.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "📋 $source",
                        style = CurakidTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun MessageBubble(
    message: ChatMessageUiModel,
    modifier: Modifier = Modifier
) {
    val isUser = remember(message.userText) { message.userText.isNotEmpty() }
    val shape = remember(isUser) {
        if (isUser) {
            RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
        } else {
            RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
        }
    }
    val bubbleAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    val containerColor =
        if (isUser) CurakidTheme.colors.primary else CurakidTheme.colors.surfaceVariant
    val contentColor = if (isUser) Color.White else CurakidTheme.colors.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        contentAlignment = bubbleAlignment
    ) {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor
        ) {
            Box(
                modifier = Modifier.padding(CurakidTheme.paddings.small)
            ) {
                if (isUser) {
                    Text(text = message.userText)
                } else {
                    val displayText = when (val resolved = resolveChatAiMessageText(message.aiText)) {
                        ChatAiTextDisplay.DefaultError -> stringResource(R.string.chat_error_default)
                        is ChatAiTextDisplay.PrefixedError ->
                            stringResource(R.string.chat_error_prefix, resolved.detail)
                        is ChatAiTextDisplay.InlineError ->
                            resolved.prefix + stringResource(R.string.chat_error_default)
                        is ChatAiTextDisplay.Plain -> resolved.text
                    }
                    Text(text = displayText)
                }
            }
        }
    }
}

@Composable
fun TypingIndicatorBubble(
    modifier: Modifier = Modifier,
    statusText: String? = null,
) {
    val d1 by animatedOffset(0)
    val d2 by animatedOffset(150)
    val d3 by animatedOffset(300)

    val density = LocalDensity.current

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            color = CurakidTheme.colors.surfaceVariant,
            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!statusText.isNullOrBlank()) {
                    Text(
                        text = statusText,
                        style = CurakidTheme.typography.bodySmall,
                        color = CurakidTheme.colors.primary
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    @Composable
                    fun Dot(offset: Float) {
                        val px = with(density) { offset.dp.toPx() }
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    translationY = px
                                }
                                .size(6.dp)
                                .background(
                                    CurakidTheme.colors.onSurfaceVariant,
                                    CircleShape
                                )
                        )
                    }

                    Dot(d1)
                    Dot(d2)
                    Dot(d3)
                }
            }
        }
    }
}

@Composable
fun animatedOffset(delay: Int) = rememberInfiniteTransition(label = "dot").animateFloat(
    initialValue = 0f,
    targetValue = -6f,
    animationSpec = infiniteRepeatable(
        animation = tween(
            durationMillis = 300,
            easing = EaseInOut
        ),
        repeatMode = RepeatMode.Reverse,
        initialStartOffset = StartOffset(delay)
    ),
    label = "offset"
)
