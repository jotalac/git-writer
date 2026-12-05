package dev.jotalac.feature.editor.data

import dev.jotalac.core.utils.deleteRecursively
import dev.jotalac.core.utils.shrinkImage
import dev.jotalac.core.utils.suspendRunCatching
import dev.jotalac.core.utils.toSafeFileName
import dev.jotalac.core.utils.uniqueChildPath
import dev.jotalac.feature.editor.domain.EditorRepository
import io.github.vinceglb.filekit.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

class EditorRepositoryImpl(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : EditorRepository {
    override suspend fun fileExists(filePath: String): Boolean = withContext(ioDispatcher) {
        val file = PlatformFile(filePath)
        file.exists() && file.isRegularFile()
    }

    override suspend fun readNoteContent(filePath: String): Result<String> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                PlatformFile(filePath).readString()
            }
        }
    }

    override suspend fun saveFile(fileContent: String, filePath: String): Result<Unit> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val filePath = Path(filePath)

                if (!SystemFileSystem.exists(filePath)) throw IOException("File doesn't exist")

                SystemFileSystem.sink(filePath).buffered().use { buffer ->
                    buffer.writeString(fileContent)
                }
            }
        }
    }

    override suspend fun createNote(directoryPath: String, baseName: String, noteContent: String): Result<String> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val newFile = Path(directoryPath).uniqueChildPath(baseName.toSafeFileName(), ".md")
                SystemFileSystem.sink(newFile).buffered().use { buffer ->
                    buffer.writeString(noteContent)
                }
                newFile.toString()
            }
        }
    }

    override suspend fun addFolder(folderName: String, filePath: String): Result<String> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val newFolder = Path(filePath).uniqueChildPath(folderName.toSafeFileName())
                SystemFileSystem.createDirectories(newFolder)
                newFolder.toString()
            }
        }
    }

    override suspend fun moveItem(sourcePath: String, destinationDirectoryPath: String): Result<Unit> {
        // if the source and destination are the same - dont do anything
        if (sourcePath.substringBeforeLast("/") == destinationDirectoryPath) return Result.success(Unit)
        // if the folder 
        if (destinationDirectoryPath == sourcePath || destinationDirectoryPath.startsWith("$sourcePath/")) {
            return Result.failure(IllegalStateException("Cannot move a folder into itself or its subfolder."))
        }

        return suspendRunCatching {
            withContext(ioDispatcher) {
                val source = Path(sourcePath)
                val destDir = Path(destinationDirectoryPath)
                val destFile = Path(destDir, source.name)

                if (SystemFileSystem.exists(destFile)) {
                    throw IllegalStateException("A file or folder named '${source.name}' already exists in this directory.")
                }

                SystemFileSystem.atomicMove(source, destFile)
            }
        }
    }

    override suspend fun renameItem(sourcePath: String, newName: String): Result<Unit> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val source = Path(sourcePath)
                val destDir = source.parent ?: throw IllegalStateException("Invalid path")
                val destFile = Path(destDir, newName)

                if (SystemFileSystem.exists(destFile)) {
                    throw IllegalStateException("A file or folder named '$newName' already exists.")
                }

                SystemFileSystem.atomicMove(source, destFile)
            }
        }
    }

    override suspend fun deleteItem(path: String): Result<Unit> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                Path(path).deleteRecursively()
            }
        }
    }

    override suspend fun importItems(
        items: List<PlatformFile>,
        destinationDirectoryPath: String
    ): Result<Int> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val destination = Path(destinationDirectoryPath)
                items.sumOf { item ->
                    // iOS allows reading what is in a picked folder only while the folder itself is being accessed
                    val isAccessed = item.startAccessingSecurityScopedResource()
                    try {
                        item.toImportItem()?.copyTo(destination) ?: 0
                    } finally {
                        if (isAccessed) item.stopAccessingSecurityScopedResource()
                    }
                }
            }
        }
    }

    override suspend fun savePastedImage(
        notebookRootPath: String,
        imageBytes: ByteArray,
        filename: String
    ): Result<Unit> {
        return suspendRunCatching {
            withContext(ioDispatcher) {
                val imageDir = PlatformFile(PlatformFile(notebookRootPath), "images")
                if (!imageDir.exists()) {
                    imageDir.createDirectories()
                }

                // downsample the image to some capped max resolution
                val imageFile = PlatformFile(imageDir, filename)
                imageFile.write(shrinkImage(imageBytes))
            }
        }
    }
}