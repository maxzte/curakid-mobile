package com.misterio.curakid.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.misterio.core.ui.components.shimmerEffect
import com.misterio.core.ui.theme.CurakidTheme

@Composable
internal fun ChatLoadingShimmer(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(5) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (index % 2 == 0) 0.65f else 0.85f)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .shimmerEffect()
            ) {
                Box(modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@Composable
internal fun ChatEmptyWelcomeState(
    suggestedPrompts: List<String>,
    onSuggestedPromptClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.chat_welcome_title),
            style = CurakidTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        if (suggestedPrompts.isNotEmpty() && onSuggestedPromptClick != null) {
            Text(
                text = stringResource(R.string.chat_suggested_prompts_title),
                style = CurakidTheme.typography.bodySmall,
                color = CurakidTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            suggestedPrompts.forEach { prompt ->
                Surface(
                    onClick = { onSuggestedPromptClick(prompt) },
                    shape = RoundedCornerShape(12.dp),
                    color = CurakidTheme.colors.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = prompt,
                        style = CurakidTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
