package dev.jotalac.feature.sidebar.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.jotalac.core.utils.ALLOWED_FILE_EXTENSIONS
import dev.jotalac.core.utils.SnackbarManager
import dev.jotalac.core.utils.SnackbarText
import dev.jotalac.core.utils.buildFileTree
import dev.jotalac.core.utils.isDesktopPlatform
import dev.jotalac.core.utils.suspendRunCatching
import dev.jotalac.core.utils.toSafeFileName
import dev.jotalac.feature.editor.domain.EditorRepository
import dev.jotalac.feature.sidebar.domain.FileNode
import dev.jotalac.feature.sidebar.domain.FlatFileNode
import dev.jotalac.feature.git_sync.domain.GitSyncRepository
import dev.jotalac.feature.git_sync.domain.GitSyncStatus
import dev.jotalac.feature.notebooks_management.domain.Notebook
import dev.jotalac.feature.notebooks_management.domain.NotebookRepository
import dev.jotalac.feature.pdf_export.PdfExportRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.io.files.Path
import kotlinx.io.files.SystemPathSeparator
import kotlin.time.Duration.Companion.milliseconds
import git_writer.shared.generated.resources.Res
import git_writer.shared.generated.resources.err_failed_add_folder
import git_writer.shared.generated.resources.err_failed_add_note
import git_writer.shared.generated.resources.err_failed_delete
import git_writer.shared.generated.resources.err_failed_export_pdf
import git_writer.shared.generated.resources.err_failed_import
import git_writer.shared.generated.resources.err_failed_move
import git_writer.shared.generated.resources.err_failed_rename
import git_writer.shared.generated.resources.msg_error_pdf_open
import git_writer.shared.generated.resources.msg_files_imported
import git_writer.shared.generated.resources.msg_nothing_to_import
import git_writer.shared.generated.resources.msg_path_copied
import git_writer.shared.generated.resources.msg_pdf_exported
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openDirectoryPicker
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileWithDefaultApplication

data class SidebarState(
    val activeNotebook: Notebook? = null,
    val activeNotePath: String? = null,
    val fileTree: FileNode.Directory? = null,
    val expandedFolders: Set<String> = emptySet(),
    val itemToRename: String? = null,
    val pdfExport: PdfExportRequest? = null,
)

class EditorSidebarViewModel(
    private val notebookRepository: NotebookRepository,
    private val editorRepository: EditorRepository,
    private val snackbarManager: SnackbarManager,
    private val gitSyncRepository: GitSyncRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SidebarState())
    val uiState: StateFlow<SidebarState> = _uiState.asStateFlow()

    private var filesRefreshJob: Job? = null

    private var expectedNotePath: String? = null

    // the notebook whose folders are shown - null while they are being restored, so nothing is saved meanwhile
    private var foldersNotebookId: Long? = null


    init {
        // save the open folders of the notebook whenever they change
        viewModelScope.launch {
            _uiState
                .map { it.expandedFolders }
                .distinctUntilChanged()
                .collect { folders ->
                    val notebookId = foldersNotebookId ?: return@collect
                    notebookRepository.saveExpandedFolders(notebookId, folders)
                }
        }

        viewModelScope.launch {
            notebookRepository.activeNotebookState
                .distinctUntilChanged()
                .collectLatest { notebook ->
                    if (notebook != null) {
                        _uiState.update { it.copy(activeNotebook = notebook) }

                        // another notebook opened (also on app start) - restore its open folders
                        if (notebook.id != foldersNotebookId) {
                            foldersNotebookId = null
                            val workspace = notebookRepository.loadWorkspace(notebook.id)
                            _uiState.update { it.copy(expandedFolders = workspace.expandedFolders) }
                            foldersNotebookId = notebook.id
                        }

                        refreshFileTree()
                    } else {
                        foldersNotebookId = null
                        _uiState.update { currentState ->
                            currentState.copy(
                                activeNotebook = null,
                                fileTree = null,
                                expandedFolders = emptySet()
                            )
                        }

                        gitSyncRepository.updateSyncStatus(null)
                    }
                }
        }

        viewModelScope.launch {
            // handle the initial sync state
            val activeNotebookRemoteUrl = notebookRepository.activeNotebookState.firstOrNull()?.remoteUrl
            gitSyncRepository.updateSyncStatus(activeNotebookRemoteUrl)

            // refresh file tree on git sync
            gitSyncRepository.gitSyncStatus.collect { status ->
                if (status is GitSyncStatus.UpToDate) {
                    refreshFileTree()
                }
            }
        }

        viewModelScope.launch {
            notebookRepository.activeNotePath.collect { notePath ->
                _uiState.update { it.copy(activeNotePath = notePath) }

                // a note created outside the sidebar (Ctrl+N) isn't in the tree yet - refresh and
                // start renaming it. Skip when we just created/moved/renamed the note ourselves, and for notes
                // outside the shown tree - while switching notebooks the other notebook's open note arrives
                val tree = _uiState.value.fileTree
                if (notePath != null && isExpectedNotePath(notePath)) {
                    expectedNotePath = null
                } else if (notePath != null && tree != null &&
                    notePath.startsWith("${tree.path}$SystemPathSeparator") && findNode(notePath) == null
                ) {
                    refreshFileTree()
                    setRenameItem(notePath)
                }
            }
        }
    }

    fun onAction(action: SidebarAction) {
        when (action) {
            is SidebarAction.MoveItem -> moveItem(action.sourcePath, action.destinationDirectoryPath)
            is SidebarAction.AddNote -> addNote(action.path)
            is SidebarAction.AddFolder -> addFolder(action.folderPath)
            is SidebarAction.DeleteItem -> {
                if (_uiState.value.itemToRename == null) deleteItem(action.path)
            }
            is SidebarAction.RenameItem -> renameItem(action.path, action.newName)
            is SidebarAction.OpenNote -> setActiveNote(action.notePath)
            is SidebarAction.SetRenameItem -> setRenameItem(action.path)
            is SidebarAction.DuplicateNote -> duplicateNote(action.notePath)
            is SidebarAction.ExportPdf -> exportPdf(action.notePath)
            is SidebarAction.PdfExportFinished -> finishPdfExport(action.result)
            is SidebarAction.ImportFromDevice -> importFromDevice(action.isFolder, action.folderPath)
            is SidebarAction.ImportDroppedFiles -> viewModelScope.launch {
                importItems(action.files, action.folderPath)
            }

            is SidebarAction.CopyItemPath -> {
                snackbarManager.showMessage(SnackbarText.resource(Res.string.msg_path_copied))
            }
        }
    }

    // the item itself, or a note inside a renamed / moved folder
    private fun isExpectedNotePath(notePath: String): Boolean {
        val expected = expectedNotePath ?: return false
        return notePath == expected || notePath.startsWith("$expected$SystemPathSeparator")
    }

    private fun setRenameItem(path: String?) {
        _uiState.update { it.copy(itemToRename = path) }
    }

    private fun deleteItem(path: String) {
        viewModelScope.launch {
            editorRepository.deleteItem(path)
                .onSuccess {
                    notebookRepository.syncActiveNotePathOnDeleted(path)
                    updateExpandedFolders { folder -> folder.takeUnless { it.isSameOrInside(path) } }
                    refreshFileTree()
                }.onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_delete, it.message))
                }
        }
    }

    private fun renameItem(path: String, newName: String) {
        if (newName.isBlank()) {
            setRenameItem(null)
            return
        }
        val fileExtension = Path(path).name.substringAfterLast('.', "")
        val node = findNode(path)
        val finalName =
            if (node is FileNode.File && fileExtension.isNotEmpty() && !newName.endsWith(".$fileExtension")) {
                "$newName.$fileExtension"
            } else {
                newName
            }
        val safeName = finalName.toSafeFileName()

        // check if the original and final names are the same
        if (node?.path?.substringAfterLast("/") == safeName) {
            setRenameItem(null)
            return
        }

        viewModelScope.launch {
            editorRepository.renameItem(path, safeName)
                .onSuccess {
                    setRenameItem(null)
                    val parentPath = Path(path).parent
                    val newPath = if (parentPath != null) Path(parentPath, safeName).toString() else safeName
                    expectedNotePath = newPath
                    notebookRepository.syncActiveNotePathOnMoved(path, newPath)
                    updateExpandedFolders { folder -> folder.afterMove(path, newPath) }
                    refreshFileTree()
                }.onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_rename, it.message))
                }
        }
    }

    private fun findNode(path: String, root: FileNode? = _uiState.value.fileTree): FileNode? {
        if (root == null) return null
        if (root.path == path) return root
        if (root is FileNode.Directory) {
            for (child in root.children) {
                val found = findNode(path, child)
                if (found != null) return found
            }
        }
        return null
    }

    fun onWindowFocusChanged(hasFocus: Boolean) {
        // debounce the file tree reload on fast alt-tabs
        if (hasFocus) {
            filesRefreshJob?.cancel()

            filesRefreshJob = viewModelScope.launch {
                delay(300.milliseconds)
                refreshFileTree()
            }
        }
    }

    private fun duplicateNote(notePath: String) {
        viewModelScope.launch {
            editorRepository.readNoteContent(notePath)
                .onSuccess { content ->
                    addNote(
                        parentPath = notePath.substringBeforeLast("/"),
                        defaultName = notePath.substringAfterLast("/").substringBeforeLast("."),
                        noteContent = content
                    )
                }
                .onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_add_note, it.message))
                }
        }
    }

    private fun exportPdf(notePath: String) {
        // one export at a time - another request would replace the running one halfway
        if (_uiState.value.pdfExport != null) return

        viewModelScope.launch {
            editorRepository.readNoteContent(notePath)
                .onSuccess { content ->
                    val noteName = Path(notePath).name.substringBeforeLast(".")
                    _uiState.update { it.copy(pdfExport = PdfExportRequest(noteName, content)) }
                }
                .onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_export_pdf, it.message))
                }
        }
    }

    private fun finishPdfExport(result: Result<String?>) {
        _uiState.update { it.copy(pdfExport = null) }
        result
            .onSuccess { fileName ->
                // null - the save dialog was cancelled, nothing to say
                fileName ?: return@onSuccess
                snackbarManager.showMessage(SnackbarText.resource(Res.string.msg_pdf_exported, fileName))
            }
            .onFailure {
                snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_export_pdf, it.message))
            }
    }

    private fun refreshFileTree() {
        val activeNotebook = _uiState.value.activeNotebook ?: return

        filesRefreshJob?.cancel()
        filesRefreshJob = viewModelScope.launch {
            val notebookPath = Path(activeNotebook.directoryPath)
            val filesTree = withContext(Dispatchers.IO) {
                notebookPath.buildFileTree()
            }

            _uiState.update { currentState ->
                currentState.copy(fileTree = filesTree)
            }
        }
    }

    fun setActiveNote(notePath: String) {
        // if it is a pdf, just open it with default pdf viewer
        if (notePath.endsWith(".pdf", ignoreCase = true)) {
            runCatching { FileKit.openFileWithDefaultApplication((PlatformFile(notePath))) }
                .onFailure { snackbarManager.showMessage(SnackbarText.resource(Res.string.msg_error_pdf_open)) }
            return
        }

        // if normal .md or image - display it
        viewModelScope.launch {
            val result = notebookRepository.activateNote(notePath)

            result.onFailure {
                println("Failed to open note: $it")
            }
        }
    }

    fun toggleFolder(path: String) {
        _uiState.update { currentState ->
            val currentSet = currentState.expandedFolders
            val newSet = if (currentSet.contains(path)) currentSet - path else currentSet + path

            currentState.copy(
                expandedFolders = newSet,
            )
        }
    }

    fun getVisibleNodes(root: FileNode.Directory, expandedPaths: Set<String>): List<FlatFileNode> {
        val result = mutableListOf<FlatFileNode>()

        fun traverse(node: FileNode, depth: Int) {
            when (node) {
                is FileNode.File -> {
                    result.add(FlatFileNode(node, depth))
                }

                is FileNode.Directory -> {
                    val isExpanded = expandedPaths.contains(node.path)
                    result.add(FlatFileNode(node, depth, isExpanded))

                    if (isExpanded) {
                        node.children.forEach { child ->
                            traverse(child, depth + 1)
                        }
                    }
                }
            }
        }

        root.children.forEach { traverse(it, 0) }
        return result
    }

    fun expandFolder(path: String) {
        _uiState.update { currentState ->
            if (currentState.expandedFolders.contains(path)) currentState
            else currentState.copy(expandedFolders = currentState.expandedFolders + path)
        }
    }

    private fun addNote(parentPath: String?, defaultName: String = "untitled", noteContent: String = "") {
        val rootPath = _uiState.value.fileTree?.path ?: return
        val targetPath = parentPath ?: rootPath

        viewModelScope.launch {
            editorRepository.createNote(targetPath, defaultName, noteContent)
                .onSuccess { newPath ->
                    expandFolder(targetPath)
                    refreshFileTree()
                    expectedNotePath = newPath
                    setActiveNote(newPath)
                    setRenameItem(newPath)
                }.onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_add_note, it.message))
                }
        }
    }

    private fun addFolder(parentPath: String?) {
        val rootPath = _uiState.value.fileTree?.path ?: return
        val targetPath = parentPath ?: rootPath

        viewModelScope.launch {
            val result = editorRepository.addFolder("untitled", targetPath)

            result.onSuccess { newPath ->
                expandFolder(targetPath)
                refreshFileTree()

                setRenameItem(newPath)
            }.onFailure {
                snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_add_folder, it.message))
            }
        }
    }

    private fun importFromDevice(isFolder: Boolean, parentPath: String?) {
        val rootPath = _uiState.value.fileTree?.path ?: return
        val targetPath = parentPath ?: rootPath

        viewModelScope.launch {
            suspendRunCatching { if (isFolder) pickFolder() else pickFiles() }
                .onSuccess { importItems(it, targetPath) }
                .onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_import, it.message))
                }
        }
    }

    private suspend fun pickFolder(): List<PlatformFile> = listOfNotNull(FileKit.openDirectoryPicker())

    private suspend fun pickFiles(): List<PlatformFile> {
        // picking file with specified extentions only on desktop, on mobile it is not very reliable
        val extensions = if (isDesktopPlatform) ALLOWED_FILE_EXTENSIONS.map { it.removePrefix(".") }.toSet() else null

        return FileKit.openFilePicker(type = FileKitType.File(extensions), mode = FileKitMode.Multiple()).orEmpty()
    }

    internal suspend fun importItems(items: List<PlatformFile>, targetPath: String) {
        // the dialog was cancelled
        if (items.isEmpty()) return

        editorRepository.importItems(items, targetPath)
            .onSuccess { count ->
                if (count == 0) {
                    snackbarManager.showMessage(SnackbarText.resource(Res.string.msg_nothing_to_import))
                } else {
                    expandFolder(targetPath)
                    snackbarManager.showMessage(SnackbarText.resource(Res.string.msg_files_imported, count))
                }
            }.onFailure {
                snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_import, it.message))
            }
        // after a failure too, some of the files may have been copied before it
        refreshFileTree()
    }

    private fun moveItem(sourcePath: String, destinationDirectoryPath: String) {
        viewModelScope.launch {
            editorRepository.moveItem(sourcePath, destinationDirectoryPath)
                .onSuccess {
                    val itemName = Path(sourcePath).name
                    val newPath = Path(Path(destinationDirectoryPath), itemName).toString()
                    expectedNotePath = newPath
                    notebookRepository.syncActiveNotePathOnMoved(sourcePath, newPath)
                    updateExpandedFolders { folder -> folder.afterMove(sourcePath, newPath) }
                    refreshFileTree()
                }.onFailure {
                    snackbarManager.showMessage(SnackbarText.message(Res.string.err_failed_move, it.message))
                }
        }
    }

    // a renamed, moved or deleted folder - the open folders follow it (null leaves the folder out)
    private fun updateExpandedFolders(transform: (String) -> String?) {
        _uiState.update { state -> state.copy(expandedFolders = state.expandedFolders.mapNotNull(transform).toSet()) }
    }

    private fun String.isSameOrInside(folder: String): Boolean =
        this == folder || (startsWith(folder) && getOrNull(folder.length).let { it == '/' || it == '\\' })

    // "nb/ideas/drafts" after "nb/ideas" moved to "nb/archive/ideas" is "nb/archive/ideas/drafts"
    private fun String.afterMove(oldPath: String, newPath: String): String =
        if (isSameOrInside(oldPath)) newPath + removePrefix(oldPath) else this

    fun toggleFolderCollapse() {
        if (_uiState.value.expandedFolders.isNotEmpty()) {
            // collapse
            _uiState.update {
                it.copy(
                    expandedFolders = emptySet(),
                )
            }
        } else {
            // expand
            _uiState.update { currentState ->
                val allDirs = mutableSetOf<String>()
                fun traverse(node: FileNode.Directory) {
                    allDirs.add(node.path)
                    node.children.forEach { child ->
                        if (child is FileNode.Directory) {
                            traverse(child)
                        }
                    }
                }
                currentState.fileTree?.let { traverse(it) }

                currentState.copy(expandedFolders = allDirs)
            }
        }
    }


}