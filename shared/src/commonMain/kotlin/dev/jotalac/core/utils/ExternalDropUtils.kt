package dev.jotalac.core.utils

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import io.github.vinceglb.filekit.PlatformFile

expect fun Modifier.onExternalImageDrop(
    onDragOverChange: (isDraggingOver: Boolean) -> Unit = {},
    onImageDropped: (imageBytesList: List<ByteArray>) -> Unit
): Modifier

/**
 * Files and folders dropped from the system - only on desktop, does nothing on phones.
 * [onDragMove] gets the pointer position in the window while files are dragged over, null when the drag leaves or ends.
 */
expect fun Modifier.onExternalFilesDrop(
    onDragMove: (windowPosition: Offset?) -> Unit,
    onFilesDropped: (files: List<PlatformFile>) -> Unit
): Modifier
