package dev.jotalac.core.utils

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import io.github.vinceglb.filekit.PlatformFile

actual fun Modifier.onExternalImageDrop(
    onDragOverChange: (isDraggingOver: Boolean) -> Unit,
    onImageDropped: (imageBytesList: List<ByteArray>) -> Unit
): Modifier = this

actual fun Modifier.onExternalFilesDrop(
    onDragMove: (windowPosition: Offset?) -> Unit,
    onFilesDropped: (files: List<PlatformFile>) -> Unit
): Modifier = this
