package dev.jotalac.feature.editor.data

import dev.jotalac.core.utils.isAllowedFile
import dev.jotalac.core.utils.toSafeFileName
import dev.jotalac.core.utils.uniqueChildPath
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.isDirectory
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

// importing item from device, either file or full directory
internal sealed interface ImportItem {
    val name: String

    data class File(override val name: String, val source: PlatformFile) : ImportItem
    data class Directory(override val name: String, val children: List<ImportItem>) : ImportItem
}

/** Null when there is nothing to import - a hidden or not supported file, a folder without any supported ones. */
internal fun PlatformFile.toImportItem(): ImportItem? {
    val safeName = name.toSafeFileName()

    return when {
        safeName.isEmpty() || safeName.startsWith(".") -> null
        // by the name first - asking Android whether it is a folder lists all the files next to it
        isAllowedFile(safeName) -> ImportItem.File(safeName, source = this)
        isDirectory() -> list().mapNotNull { it.toImportItem() }
            .takeIf { it.isNotEmpty() }
            ?.let { ImportItem.Directory(safeName, children = it) }

        else -> null
    }
}

/** Returns how many files were copied. */
internal fun ImportItem.copyTo(directory: Path): Int = when (this) {
    is ImportItem.Directory -> {
        val target = directory.uniqueChildPath(name)
        SystemFileSystem.createDirectories(target)
        children.sumOf { it.copyTo(target) }
    }

    is ImportItem.File -> {
        val extension = ".${name.substringAfterLast('.')}"
        source.copyContentTo(directory.uniqueChildPath(name.removeSuffix(extension), extension))
        1
    }
}

private fun PlatformFile.copyContentTo(target: Path) {
    source().use { source ->
        try {
            SystemFileSystem.sink(target).buffered().use { it.transferFrom(source) }
        } catch (e: Exception) {
            // half of a file is worse than none - it would get synced
            SystemFileSystem.delete(target, mustExist = false)
            throw e
        }
    }
}
