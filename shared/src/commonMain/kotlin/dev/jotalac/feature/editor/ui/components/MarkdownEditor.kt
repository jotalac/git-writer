package dev.jotalac.feature.editor.ui.components

import dev.jotalac.core.domain.AppFontFamily
import dev.jotalac.core.ui.theme.fontFamily
import dev.jotalac.core.ui.theme.withFontFamily
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import dev.jotalac.core.ui.components.LocalEditorUnfocus
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jotalac.core.ui.components.AppVerticalScrollbar
import dev.jotalac.core.ui.components.unfocusEditorOnPress
import dev.jotalac.core.utils.isDesktopPlatform
import dev.jotalac.core.utils.onExternalImageDrop
import dev.jotalac.core.utils.requestFocusSafely
import dev.jotalac.feature.editor.platform.isKeyboardVisible
import dev.jotalac.feature.editor.platform.pickCameraImage
import dev.jotalac.feature.editor.ui.EditorAction
import dev.jotalac.feature.editor.ui.MarkdownEditorState
import dev.jotalac.feature.editor.ui.components.dialogs_overlays.ImageDropOverlay
import dev.jotalac.feature.editor.ui.components.editor_find.FindMatch
import dev.jotalac.feature.editor.ui.components.editor_find.MarkdownFindBar
import dev.jotalac.feature.editor.ui.components.editor_find.MarkdownFindState
import dev.jotalac.feature.editor.ui.live_preview.LivePreviewField
import dev.jotalac.feature.editor.ui.rememberMarkdownEditorState
import dev.jotalac.feature.editor.ui.utils.ignoreLeftoverScroll
import dev.jotalac.feature.editor.ui.utils.restoreScroll
import git_writer.shared.generated.resources.Res
import git_writer.shared.generated.resources.empty_note_message
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

val LocalEditorFullWidth = compositionLocalOf { false }
val LocalNoteFont = compositionLocalOf { AppFontFamily.DEFAULT }

@Composable
fun MarkdownEditor(
    noteText: String,
    onAction: (EditorAction) -> Unit,
    modifier: Modifier = Modifier,
    initialScroll: Int = 0,
    onScrollOffsetChanged: (Int) -> Unit = {},
    findState: MarkdownFindState,
) {
    val editorState = rememberMarkdownEditorState(noteText, onAction)

    var isDraggingImageOver by remember { mutableStateOf(false) }

    val surfaceFocusRequester = remember { FocusRequester() }
    val findQueryFocusRequester = remember { FocusRequester() }

    val scrollState = rememberScrollState()
    val fullWidth = LocalEditorFullWidth.current

    // restore where this note was scrolled to, then report the position so it can be restored next time -
    // only after restoring, the positions on the way there are not where the user was
    LaunchedEffect(scrollState) {
        scrollState.restoreScroll(initialScroll)
        snapshotFlow { scrollState.value }
            .collect { onScrollOffsetChanged(it) }
    }

    val scope = rememberCoroutineScope()

    val isKeyboardOpen = isKeyboardVisible()
    val isToolbarShown = !isDesktopPlatform && editorState.isFocused && isKeyboardOpen
    var toolbarHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        if (isDesktopPlatform) surfaceFocusRequester.requestFocusSafely()
    }

    // the note's text and the space under it, in the window - a press there doesn't unfocus the editor
    var contentBounds by remember { mutableStateOf<Rect?>(null) }

    // click outside the editor text field unfocuses the editor
    val focusManager = LocalFocusManager.current
    val editorUnfocus = LocalEditorUnfocus.current
    DisposableEffect(editorUnfocus) {
        val onOutsidePress = {
            if (editorState.isFocused) {
                if (isDesktopPlatform) surfaceFocusRequester.requestFocusSafely() else focusManager.clearFocus()
            }
        }
        editorUnfocus.onOutsidePress = onOutsidePress
        onDispose { if (editorUnfocus.onOutsidePress === onOutsidePress) editorUnfocus.onOutsidePress = null }
    }

    // on a phone, hiding the keyboard ends the editing too - no cursor without a keyboard
    var wasKeyboardOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isKeyboardOpen) {
        if (wasKeyboardOpen && !isKeyboardOpen && !isDesktopPlatform) focusManager.clearFocus()
        wasKeyboardOpen = isKeyboardOpen
    }

    // the highlighted matches follow the edits made while the find bar is open
    LaunchedEffect(editorState.value.text) {
        findState.updateText(editorState.value.text)
    }

    val findHighlights = remember(findState.matches) { findState.matches.map { TextRange(it.start, it.end) } }

    fun selectMatch(match: FindMatch?) {
        match?.let { editorState.select(TextRange(it.start, it.end)) }
    }

    // Enter replaces while the replace field has the focus
    var isReplaceFocused by remember { mutableStateOf(false) }

    // the replace keeps the focus in the find bar, the next match is scrolled to - replace all only keeps the cursor
    fun replace(all: Boolean) {
        val text = editorState.value.text
        val newText = (if (all) findState.replaceAll(text) else findState.replaceCurrent(text)) ?: return
        val nextMatch = findState.currentMatch?.takeUnless { all }
        editorState.replaceText(newText, nextMatch?.let { TextRange(it.start, it.end) })
    }

    fun closeFindBar() {
        isReplaceFocused = false
        findState.close()
        surfaceFocusRequester.requestFocusSafely()
    }

    Box(
        modifier = modifier
            .ignoreLeftoverScroll()
            .focusRequester(surfaceFocusRequester)
            .focusable()
            .imePadding()
            .onExternalImageDrop(
                onDragOverChange = { isDraggingImageOver = it },
                onImageDropped = { imageBytesList ->
                    editorState.pasteImages(imageBytesList)
                }
            )
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && handleEditorShortcut(
                    event = event,
                    editorState = editorState,
                    findState = findState,
                    onAction = onAction,
                    onFindQueryFocus = { findQueryFocusRequester.requestFocusSafely() },
                    onSelectMatch = ::selectMatch,
                    onCloseFindBar = ::closeFindBar,
                    isReplaceFocused = isReplaceFocused && findState.isReplaceShown,
                    onReplace = { replace(all = false) },
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (isToolbarShown) toolbarHeight else 0.dp)
                .verticalScroll(scrollState)
                // only a press next to the note unfocuses it - one in the note just moves the cursor
                .unfocusEditorOnPress { contentBounds?.contains(it) == true }
                .padding(top = if (!findState.isOpen) 0.dp else if (findState.isReplaceShown) 100.dp else 50.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (fullWidth) Dp.Unspecified else 800.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .onGloballyPositioned { contentBounds = it.boundsInWindow() }
            ) {
                // text when the editor is empty
                if (editorState.value.text.trim().isEmpty() && !editorState.isFocused) {
                    Text(text = stringResource(Res.string.empty_note_message), color = MaterialTheme.colorScheme.outline)
                }

                MaterialTheme(typography = MaterialTheme.typography.withFontFamily(LocalNoteFont.current.fontFamily)) {
                    LivePreviewField(
                        editorState = editorState,
                        highlights = findHighlights,
                        currentHighlight = findState.currentIndex,
                    )
                }


                // the space under the note - a click there writes at its end
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { editorState.focusEnd() }
                        }
                )
            }
        }

        if (findState.isOpen) {
            MarkdownFindBar(
                findState = findState,
                focusRequester = findQueryFocusRequester,
                onQueryChange = { findState.updateQuery(it, editorState.value.text) },
                onNext = { selectMatch(findState.findNext()) },
                onPrevious = { selectMatch(findState.findPrevious()) },
                onClose = ::closeFindBar,
                onReplace = { replace(all = false) },
                onReplaceAll = { replace(all = true) },
                onReplaceFocusChange = { isReplaceFocused = it },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .widthIn(max = 500.dp)
                    .padding(16.dp),
            )
        }

        AppVerticalScrollbar(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            listState = scrollState
        )

        if (isDraggingImageOver) {
            ImageDropOverlay()
        }

        // show the action bar for phones while the note is being edited
        if (isToolbarShown) {
            MarkdownKeyboardToolbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } },
                textFieldValue = editorState.value,
                onValueChange = { editorState.updateValue(it, isSeparateEdit = true) },
                onImageAdd = {
                    scope.launch {
                        val files = FileKit.openFilePicker(type = FileKitType.Image, mode = FileKitMode.Multiple())
                            ?: return@launch
                        val bytesArray = files.map { it.readBytes() }
                        editorState.pasteImages(bytesArray)
                    }
                },
                onCameraOpen = {
                    scope.launch {
                        val bytesArray = pickCameraImage() ?: return@launch
                        editorState.pasteImages(listOf(bytesArray))
                    }
                },
                onUndoRedo = { isUndo ->
                    if (isUndo) editorState.undo() else editorState.redo()
                }
            )
        }
    }
}

/** The shortcuts of the whole editor (a key down [event]) - undo, the tabs, the find and replace bar. */
private fun handleEditorShortcut(
    event: KeyEvent,
    editorState: MarkdownEditorState,
    findState: MarkdownFindState,
    onAction: (EditorAction) -> Unit,
    onFindQueryFocus: () -> Unit,
    onSelectMatch: (FindMatch?) -> Unit,
    onCloseFindBar: () -> Unit,
    isReplaceFocused: Boolean,
    onReplace: () -> Unit,
): Boolean {
    val isShortcut = event.isCtrlPressed || event.isMetaPressed

    if (isShortcut) {
        val action: (() -> Unit)? = when (event.key) {
            Key.Z -> if (event.isShiftPressed) editorState::redo else editorState::undo
            Key.Y -> editorState::redo
            Key.W -> { -> onAction(EditorAction.CloseActiveTab) }
            Key.T -> { -> onAction(EditorAction.NewTab) }
            Key.Tab -> { -> onAction(if (event.isShiftPressed) EditorAction.PreviousTab else EditorAction.NextTab) }
            else -> null
        }
        if (action != null) {
            action()
            return true
        }
    }

    // open the find bar (Ctrl+F, or / outside the text), or focus its query field when it is open already -
    // a / typed into the open find bar is just typed
    if (isShortcut && event.key == Key.F || event.key == Key.Slash && !editorState.isFocused && !findState.isOpen) {
        if (findState.isOpen) onFindQueryFocus() else findState.open()
        return true
    }

    // the same with the replace row shown (Ctrl+R)
    if (isShortcut && event.key == Key.R) {
        val wasOpen = findState.isOpen
        findState.open(withReplace = true)
        if (wasOpen) onFindQueryFocus()
        return true
    }

    // moving between the matches while the find bar is open - in the replace field, Enter replaces
    if (findState.isOpen) {
        when (event.key) {
            Key.Enter -> when {
                isReplaceFocused && !event.isShiftPressed -> onReplace()
                else -> onSelectMatch(if (event.isShiftPressed) findState.findPrevious() else findState.findNext())
            }
            Key.Escape -> onCloseFindBar()
            else -> return false
        }
        return true
    }

    return false
}
