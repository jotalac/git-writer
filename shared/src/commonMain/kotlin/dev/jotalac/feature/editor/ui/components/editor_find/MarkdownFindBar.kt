package dev.jotalac.feature.editor.ui.components.editor_find

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import git_writer.shared.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The find bar - the arrow at its start shows the replace row under it. */
@Composable
fun MarkdownFindBar(
    findState: MarkdownFindState,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onReplaceFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(end = 12.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = findState::toggleReplace) {
                Icon(
                    painter = painterResource(if (findState.isReplaceShown) Res.drawable.arrow_down else Res.drawable.arrow_right),
                    contentDescription = stringResource(Res.string.find_toggle_replace),
                    tint = iconTint,
                )
            }

            FindBarField(
                value = findState.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(Res.string.find_placeholder),
                imeAction = ImeAction.Search,
                onImeAction = onNext,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )

            Text(
                text = if (findState.matches.isEmpty()) "0/0"
                else "${findState.currentIndex + 1}/${findState.matches.size}",
                style = MaterialTheme.typography.bodySmall,
                color = iconTint,
            )

            IconButton(onClick = onPrevious) {
                Icon(
                    painter = painterResource(Res.drawable.arrow_up_filled),
                    contentDescription = stringResource(Res.string.find_previous),
                    tint = iconTint,
                )
            }

            IconButton(onClick = onNext) {
                Icon(
                    painter = painterResource(Res.drawable.arrow_down_filled),
                    contentDescription = stringResource(Res.string.find_next),
                    tint = iconTint,
                )
            }

            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(Res.drawable.x_icon),
                    contentDescription = stringResource(Res.string.close),
                    tint = iconTint,
                )
            }
        }

        if (findState.isReplaceShown) {
            // under the query field, past the arrow
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 48.dp)) {
                FindBarField(
                    value = findState.replacement,
                    onValueChange = findState::updateReplacement,
                    placeholder = stringResource(Res.string.find_replace_placeholder),
                    imeAction = ImeAction.Done,
                    onImeAction = onReplace,
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { onReplaceFocusChange(it.isFocused) },
                )

                val hasMatches = findState.matches.isNotEmpty()
                TextButton(onClick = onReplace, enabled = hasMatches) {
                    Text(stringResource(Res.string.find_replace))
                }
                TextButton(onClick = onReplaceAll, enabled = hasMatches) {
                    Text(stringResource(Res.string.find_replace_all))
                }
            }
        }
    }
}

@Composable
private fun FindBarField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions { onImeAction() },
        decorationBox = { innerTextField ->
            Box {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
                innerTextField()
            }
        },
    )
}
