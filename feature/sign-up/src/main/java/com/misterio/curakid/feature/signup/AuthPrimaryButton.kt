package com.misterio.curakid.feature.signup

import androidx.compose.runtime.Composable

import com.misterio.core.ui.components.CuraKidButton

@Composable
internal fun AuthPrimaryButton(
    text: String,
    isLoading: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    CuraKidButton(
        text = text,
        onClick = onClick,
        loading = isLoading,
        enabled = enabled
    )
}