package com.misterio.core.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.misterio.core.ui.R
import com.misterio.core.ui.theme.CurakidTheme

@Composable
fun CuraKidTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    error: String? = null,
    isPassword: Boolean = false
) {
    var passwordVisible by remember { mutableStateOf(false) }

    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CurakidTheme.colors.primary,
        unfocusedBorderColor = CurakidTheme.colors.inversePrimary,
        errorBorderColor = CurakidTheme.colors.errorContainer,
        focusedLabelColor = CurakidTheme.colors.primary,
        unfocusedLabelColor = CurakidTheme.colors.onSurfaceVariant,
        errorLabelColor = CurakidTheme.colors.errorContainer,
        cursorColor = CurakidTheme.colors.primary,
        focusedTextColor = CurakidTheme.colors.onSurface,
        unfocusedTextColor = CurakidTheme.colors.onSurface,
        errorTextColor = CurakidTheme.colors.onSurface,
        errorSupportingTextColor = CurakidTheme.colors.errorContainer
    )

    val leadingIconContent: (@Composable () -> Unit)? = leadingIcon?.let {
        {
            Icon(
                imageVector = it,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (error != null) CurakidTheme.colors.errorContainer
                else CurakidTheme.colors.onSurfaceVariant
            )
        }
    }

    if (isPassword) {
        CuraKidSecureTextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            modifier = modifier,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            error = error,
            passwordVisible = passwordVisible,
            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
            leadingIconContent = leadingIconContent,
            colors = colors
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            modifier = modifier.fillMaxWidth(),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            leadingIcon = leadingIconContent,
            shape = CurakidTheme.Radius.md,
            colors = colors
        )
    }
}

@Composable
private fun CuraKidSecureTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    error: String?,
    passwordVisible: Boolean,
    onTogglePasswordVisibility: () -> Unit,
    leadingIconContent: (@Composable () -> Unit)?,
    colors: androidx.compose.material3.TextFieldColors
) {
    val textFieldState = rememberTextFieldState(initialText = value)
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentKeyboardActions by rememberUpdatedState(keyboardActions)
    val currentImeAction by rememberUpdatedState(keyboardOptions.imeAction)

    LaunchedEffect(value) {
        if (textFieldState.text.toString() != value) {
            textFieldState.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { newText ->
            if (newText != currentValue) {
                currentOnValueChange(newText)
            }
        }
    }

    val keyboardActionHandler = KeyboardActionHandler { performDefaultAction ->
        val scope = object : KeyboardActionScope {
            override fun defaultKeyboardAction(imeAction: ImeAction) {
                performDefaultAction()
            }
        }
        val callback = currentKeyboardActions.callbackFor(currentImeAction)
        if (callback != null) {
            scope.callback()
        } else {
            performDefaultAction()
        }
    }

    OutlinedSecureTextField(
        state = textFieldState,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = keyboardOptions,
        onKeyboardAction = keyboardActionHandler,
        textObfuscationMode = if (passwordVisible) {
            TextObfuscationMode.Visible
        } else {
            TextObfuscationMode.System
        },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        leadingIcon = leadingIconContent,
        trailingIcon = {
            IconButton(onClick = onTogglePasswordVisibility) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = stringResource(
                        if (passwordVisible) R.string.cd_hide_password else R.string.cd_show_password
                    ),
                    modifier = Modifier.size(20.dp),
                    tint = CurakidTheme.colors.onSurfaceVariant
                )
            }
        },
        shape = CurakidTheme.Radius.md,
        colors = colors
    )
}

private fun KeyboardActions.callbackFor(imeAction: ImeAction): (KeyboardActionScope.() -> Unit)? =
    when (imeAction) {
        ImeAction.Done -> onDone
        ImeAction.Go -> onGo
        ImeAction.Next -> onNext
        ImeAction.Previous -> onPrevious
        ImeAction.Search -> onSearch
        ImeAction.Send -> onSend
        else -> null
    }
