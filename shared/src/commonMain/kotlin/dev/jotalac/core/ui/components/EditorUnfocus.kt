package dev.jotalac.core.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalFocusManager

// unfocues the editor when outside of the editor is pressed
class EditorUnfocus {
    var onOutsidePress: (() -> Unit)? = null
}

val LocalEditorUnfocus = staticCompositionLocalOf { EditorUnfocus() }

fun Modifier.unfocusEditorOnPress(isInside: (windowPosition: Offset) -> Boolean = { false }): Modifier = composed {
    val editorUnfocus = LocalEditorUnfocus.current
    val focusManager = LocalFocusManager.current
    val currentIsInside by rememberUpdatedState(isInside)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    onPlaced { coordinates = it }.pointerInput(editorUnfocus) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val windowPosition = coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
            if (windowPosition != null && currentIsInside(windowPosition)) return@awaitEachGesture

            editorUnfocus.onOutsidePress?.invoke() ?: focusManager.clearFocus()
        }
    }
}
