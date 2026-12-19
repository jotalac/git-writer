package dev.jotalac.feature.notebooks_management.data

import dev.jotalac.core.data.ActiveNotebookManager
import dev.jotalac.core.utils.deleteRecursively
import dev.jotalac.core.utils.suspendRunCatching
import dev.jotalac.core.utils.toSafeFileName
import dev.jotalac.core.utils.uniqueName
import dev.jotalac.feature.git_sync.domain.GitSyncRepository
import dev.jotalac.feature.git_sync.encryption.EncryptedGitSync
import dev.jotalac.feature.git_sync.encryption.PasswordRequiredException
import dev.jotalac.feature.notebooks_management.domain.Notebook
import dev.jotalac.feature.notebooks_management.domain.NotebookPathProvider
import dev.jotalac.feature.notebooks_management.domain.NotebookRepository
import dev.jotalac.feature.notebooks_management.domain.Workspace
import io.github.vinceglb.filekit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import dev.jotalac.feature.git_sync.domain.canSync

// `/…/Containers/Data/Application/<uuid>/` — the part of an iOS app path that changes every install
private val APP_CONTAINER_PREFIX = Regex("^.*?/Application/[0-9A-Fa-f-]{36}/")

class NotebookRepositoryImpl(
    private val notebookDao: NotebookDao,
    private val workspaceDao: WorkspaceDao,
    private val activeNotebookManager: ActiveNotebookManager,
    private val gitSyncRepository: GitSyncRepository,
    private val notebookPathProvider: NotebookPathProvider,
    private val encryptedGitSync: EncryptedGitSync,
) : NotebookRepository {
    private val appContainerPrefix: String?
        get() = APP_CONTAINER_PREFIX.find(notebookPathProvider.getDefaultNotebookDirectory())?.value

    /* 
    * ios changes directory path per install, in the app we only use the part after the uuid
    * */
    
    //stored in database - without the .../Application/<uuid> ios prefix
    private fun String.toStoredPath(): String =
        APP_CONTAINER_PREFIX.find(this)?.let { removePrefix(it.value) } ?: this

    // in runtime to access the file we need the actual path
    private fun String.toRuntimePath(): String =
        appContainerPrefix?.let { prefix -> prefix + toStoredPath() } ?: this

    private fun NotebookEntity.withStoredPath(): NotebookEntity =
        copy(directoryPath = directoryPath.toStoredPath())

    private fun NotebookEntity.withRuntimePath(): NotebookEntity =
        copy(directoryPath = directoryPath.toRuntimePath())

    // a notebook folder is <notebooks directory>/<name> - Path also evens out separators and trailing slashes
    private fun isInNotebooksDirectory(directoryPath: String): Boolean =
        Path(directoryPath).parent?.toString() == Path(notebookPathProvider.getDefaultNotebookDirectory()).toString()

    override fun getAllNotebooks(): Flow<List<Notebook>> {
        return notebookDao.getNotebooksAsFlow().map { entityList ->
            entityList.map { entity -> entity.withRuntimePath().toNotebook() }
        }
    }


    private fun directoryExists(path: String): Boolean {
        val file = PlatformFile(path)
        return file.exists() && file.isDirectory()
    }

    override suspend fun createNotebook(
        name: String, directoryPath: String,
    ): Result<Notebook> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            requireUniqueName(name)
            if (directoryExists(directoryPath)) {
                throw IllegalStateException("Directory already exists")
            }

            // create the base directory
            val baseDirectory = PlatformFile(directoryPath)
            baseDirectory.createDirectories()

            // add images directory and default .gitignore
            val imagesDirectory = (baseDirectory / "images")
            imagesDirectory.createDirectories()
            addGitIgnoreToNotebook(baseDirectory)

            // make sure the image directory is not dropped on git sync
            (imagesDirectory / ".gitkeep").write(ByteArray(0))


            val gitInit = gitSyncRepository.initRepository(directoryPath)
            if (gitInit.isFailure) {
                Path(directoryPath).deleteRecursively()
                throw IllegalStateException(
                    "Failed to initialize git repository: ${gitInit.exceptionOrNull()?.message}"
                )
            }

            return@suspendRunCatching saveNotebookToDb(name, directoryPath).getOrElse { cause ->
                // delete folder when it fails
                Path(directoryPath).deleteRecursively()
                throw IllegalStateException("Failed to save notebook to database", cause)
            }
        }
    }

    private suspend fun addGitIgnoreToNotebook(directory: PlatformFile) {
        val defaultIgnored = listOf(
            ".DS_Store", "._*", "*.icloud", // macos
            "Thumbs.db", "desktop.ini", // windows
            ".directory", ".Trash-*", // linux
            "*~", "*.swp", ".obsidian" // other editors
        )

        suspendRunCatching {
            (directory / ".gitignore").writeString(defaultIgnored.joinToString(separator = "\n"))
        }
    }

    // nothing but the .git folder
    private fun isEmptyRepository(directoryPath: String): Boolean =
        SystemFileSystem.list(Path(directoryPath)).all { it.name == ".git" }

    override suspend fun openExistingNotebook(directoryPath: String): Result<Notebook> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                if (!directoryExists(directoryPath)) {
                    throw IllegalStateException("Directory does not exist")
                }

                val rootNotebookDirectory = PlatformFile(directoryPath)

                // a folder that is already a notebook is opened, not registered twice - looked up by its path,
                // another folder may have the same name
                notebookDao.getNotebookByDirectoryPath(directoryPath.toStoredPath())
                    ?.let { return@suspendRunCatching it.withRuntimePath().toNotebook() }

                // init git repo if the folder is not a git repository
                val isGitRepository = (rootNotebookDirectory / ".git").exists()
                val gitInit = if (isGitRepository) {
                    Result.success(Unit)
                } else {
                    gitSyncRepository.initRepository(directoryPath)
                }
                if (gitInit.isFailure) {
                    throw IllegalStateException(
                        "Failed to initialize git repository: ${gitInit.exceptionOrNull()?.message}"
                    )
                }

                saveNotebookToDb(freeNotebookName(rootNotebookDirectory.name), directoryPath).getOrElse { cause ->
                    // delete the .git directory if saving fails - only one created here, an existing one
                    // holds the user's history
                    if (!isGitRepository) Path(directoryPath, ".git").deleteRecursively()
                    throw IllegalStateException("Failed to save notebook to database", cause)
                }
            }
        }

    private suspend fun requireUniqueName(name: String) {
        if (!isNotebookNameUnique(name.trim())) {
            throw IllegalStateException("A notebook with this name already exists")
        }
    }

    // "Diary", or "Diary_1", "Diary_2"... when another notebook already has the name
    private suspend fun freeNotebookName(name: String): String =
        uniqueName(name.trim()) { !isNotebookNameUnique(it) }

    private suspend fun saveNotebookToDb(name: String, directoryPath: String): Result<Notebook> =
        suspendRunCatching {
            val notebook = Notebook(
                name = name.trim(),
                directoryPath = directoryPath,
                remoteUrl = null,
                remoteUsername = null,
                remotePassword = null,
            )
            // save the relative path to database (dont save the .../Application/<uuid>/)
            val generatedId = notebookDao.upsertNotebook(notebook.toNotebookEntity().withStoredPath())

            notebook.copy(id = generatedId)
        }

    override suspend fun cloneNotebook(
        name: String,
        directoryPath: String,
        remoteUrl: String,
        remotePasswordOrToken: String,
        remoteUsername: String?,
        encryptionPassword: String?,
    ): Result<Notebook> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            requireUniqueName(name)
            // first create the directory
            if (directoryExists(directoryPath)) {
                throw IllegalStateException("Directory already exists")
            }
            val baseDirectory = PlatformFile(directoryPath)
            baseDirectory.createDirectories()

            // validate remote credentials
            val credentialsVerificationResult =
                gitSyncRepository.validateCredentials(remoteUrl, remotePasswordOrToken, remoteUsername)
            if (credentialsVerificationResult.isFailure) {
                println(credentialsVerificationResult.exceptionOrNull())

                Path(directoryPath).deleteRecursively()
                throw IllegalStateException("Invalid remote credentials")
            }

            // clone the repository
            val repoCloneResult = gitSyncRepository.cloneRepository(
                remoteUrl,
                remotePasswordOrToken,
                directoryPath,
                remoteUsername
            )

            if (repoCloneResult.isFailure) {
                Path(directoryPath).deleteRecursively()
                throw IllegalStateException("Failed to clone repository")
            }

            // an encrypted notebook's remote only holds encrypted bundles - it is set up anew with its password
            val encryptionKey = if (EncryptedGitSync.isEncryptedRemote(directoryPath)) {
                Path(directoryPath).deleteRecursively()
                if (encryptionPassword.isNullOrEmpty()) throw PasswordRequiredException()
                baseDirectory.createDirectories()
                encryptedGitSync.open(directoryPath, remoteUrl, remotePasswordOrToken, remoteUsername, encryptionPassword)
                    .getOrElse {
                        Path(directoryPath).deleteRecursively()
                        throw it
                    }
            } else {
                null
            }

            // add the default .gitignore to the empty cloned repo
            if (encryptionKey == null && isEmptyRepository(directoryPath)) {
                addGitIgnoreToNotebook(baseDirectory)
            }

            // save notebook to database
            val notebook = Notebook(
                name = name.trim(),
                directoryPath = directoryPath,
                remoteUrl = remoteUrl,
                remoteUsername = remoteUsername,
                remotePassword = remotePasswordOrToken,
                isEncrypted = encryptionKey != null,
                encryptionKey = encryptionKey?.encoded,
            )
            val generatedId = notebookDao.upsertNotebook(notebook.toNotebookEntity().withStoredPath())

            notebook.copy(id = generatedId)
        }
    }

    override suspend fun deleteNotebook(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val notebook = (notebookDao.getNotebookById(id)
                ?: throw NullPointerException("Notebook with id $id not found")).withRuntimePath()

            // only a folder the app keeps in its notebooks directory is deleted - a folder opened from elsewhere, is the user's and stays. On mobile every notebook is in the notebooks directory.
            if (isInNotebooksDirectory(notebook.directoryPath)) {
                Path(notebook.directoryPath).deleteRecursively()
            }

            workspaceDao.deleteWorkspace(notebook.id)
            notebookDao.deleteNotebook(notebook.id)

            if (activeNotebookManager.activeNotebookIdFlow.firstOrNull() == id) {
                activeNotebookManager.clearActiveNotebook()
            }
        }
    }

    override suspend fun updateNotebook(
        id: Long,
        name: String,
        remoteUrl: String?,
        remoteUsername: String?,
        remotePassword: String?,
        encryptionPassword: String?,
    ): Result<Notebook> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val existing = (notebookDao.getNotebookById(id)
                ?: throw NullPointerException("Notebook with id $id not found")).withRuntimePath()

            //validate the name
            val newDirectoryPath = validateUpdateNotebookName(name, existing)

            val credentialsChanged = remoteUrl != existing.remoteUrl || remoteUsername != existing.remoteUsername ||
                remotePassword != existing.remotePassword
            var encryptionKey = existing.encryptionKey

            when {
                // its git remote is the local mirror - the remote repository holds its bundles and stays
                existing.isEncrypted -> {
                    if (remoteUrl != existing.remoteUrl) {
                        throw IllegalStateException("The remote of an encrypted notebook cannot be changed")
                    }
                    if (credentialsChanged && remoteUrl != null && canSync(remoteUrl, remotePassword)) {
                        validateUpdateNotebookRemote(remoteUrl, remoteUsername, remotePassword.orEmpty())
                    }
                }

                encryptionPassword != null -> {
                    if (remoteUrl == null || !canSync(remoteUrl, remotePassword)) {
                        throw IllegalStateException("Encryption needs a remote repository")
                    }
                    validateUpdateNotebookRemote(remoteUrl, remoteUsername, remotePassword.orEmpty())
                    encryptionKey = encryptedGitSync
                        .enable(existing.directoryPath, remoteUrl, remotePassword.orEmpty(), remoteUsername, encryptionPassword)
                        .getOrThrow()
                        .encoded
                    // saved right away - the remote is encrypted now, a step failing below must not lose the key
                    withContext(NonCancellable) {
                        notebookDao.upsertNotebook(
                            existing.copy(
                                remoteUrl = remoteUrl,
                                remoteUsername = remoteUsername,
                                remotePassword = remotePassword,
                                isEncrypted = true,
                                encryptionKey = encryptionKey,
                            ).withStoredPath()
                        )
                    }
                }

                else -> {
                    //validate the remote credentials - if changed
                    if (remoteUrl != null && canSync(remoteUrl, remotePassword) && credentialsChanged) {
                        validateUpdateNotebookRemote(remoteUrl, remoteUsername, remotePassword.orEmpty())
                        encryptedGitSync.undoInterruptedEnable(existing.directoryPath, remoteUrl).getOrThrow()
                        //update the git remote, when valid
                        gitSyncRepository.updateRemoteUrl(existing.directoryPath, remoteUrl).getOrThrow()
                    }

                    // remove the remote if it was deleted
                    if (remoteUrl.isNullOrBlank() && remoteUrl != existing.remoteUrl) gitSyncRepository.removeRemote(existing.directoryPath)
                }
            }

            gitSyncRepository.updateSyncStatus(remoteUrl)

            //rename the folder name to match the notebook name
            moveNotebookPaths(existing.directoryPath, newDirectoryPath)
            // the open note of a renamed notebook would still point into the old folder
            syncActiveNotePathOnMoved(existing.directoryPath, newDirectoryPath)

            val updated = existing.copy(
                name = name,
                directoryPath = newDirectoryPath,
                remoteUrl = remoteUrl,
                remoteUsername = remoteUsername,
                remotePassword = remotePassword,
                isEncrypted = encryptionKey != null,
                encryptionKey = encryptionKey,
            )
            notebookDao.upsertNotebook(updated.withStoredPath())

            updated.toNotebook()
        }
    }

    private suspend fun validateUpdateNotebookName(name: String, existingNotebook: NotebookEntity): String {
        // validate name uniqueness (excluding this notebook)
        if (!isNotebookNameUnique(name, excludeId = existingNotebook.id)) {
            throw IllegalStateException("A notebook with this name already exists")
        }

        var newDirectoryPath = existingNotebook.directoryPath

        // if the name changed, rename the folder
        if (existingNotebook.name != name) {
            val safeFolderName = name.toSafeFileName()
            val parentPath = Path(existingNotebook.directoryPath).parent?.toString()
                ?: throw IllegalStateException("Cannot determine parent directory")

            val newPath = "$parentPath/$safeFolderName"

            // check if target directory already exists (different from current)
            if (newPath != existingNotebook.directoryPath && directoryExists(newPath)) {
                throw IllegalStateException("A folder with this name already exists")
            }

            if (newPath != existingNotebook.directoryPath) {
                newDirectoryPath = newPath
            }
        }

        return newDirectoryPath
    }

    private fun moveNotebookPaths(oldPath: String, newPath: String) {
        if (oldPath == newPath) return

        val source = Path(oldPath)
        val destination = Path(newPath)
        SystemFileSystem.atomicMove(source, destination)
    }

    private suspend fun validateUpdateNotebookRemote(
        remoteUrl: String,
        remoteUsername: String?,
        remotePassword: String
    ) {
        val validationResult = gitSyncRepository.validateCredentials(remoteUrl, remotePassword, remoteUsername)
        if (validationResult.isFailure) {
            throw IllegalStateException("Invalid remote credentials")
        }
    }

    override suspend fun activateNotebook(id: Long): Result<Notebook> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val notebook = (notebookDao.getNotebookById(id)
                ?: throw NullPointerException("Notebook not found")).withRuntimePath()

            // check if the directory with the notebook content still exists
            if (!directoryExists(notebook.directoryPath)) {
                throw IllegalStateException("Notebook directory doesn't exist anymore (consider deleting the notebook)")
            }

            activeNotebookManager.setActiveNotebook(id)
            gitSyncRepository.updateSyncStatus(notebook.remoteUrl)

            notebook.toNotebook()
        }
    }



    // synchronized changes to the workspace - both sidebar and editor tabs change it
    private val workspaceMutex = Mutex()

    // on Windows a notebook's folder may be saved with both separators (C:\Users\me/Documents/...), while the
    // file tree only has "\" - compared as they are, no note would be in its notebook
    private fun String.withForwardSlashes(): String = replace('\\', '/').trimEnd('/')

    private fun relativePath(rootPath: String, path: String): String? {
        val root = rootPath.withForwardSlashes() + "/"
        return path.withForwardSlashes().takeIf { it.startsWith(root) }?.removePrefix(root)
    }

    // the full path on this device, written the same way as the paths in the file tree
    private fun absolutePath(rootPath: String, relativePath: String): String =
        Path(rootPath, *relativePath.split('/').toTypedArray()).toString()

    // "ideas/note.md" after "ideas" moved to "archive/ideas" is "archive/ideas/note.md"
    private fun String.afterMove(oldPath: String, newPath: String): String = when {
        this == oldPath -> newPath
        startsWith("$oldPath/") -> newPath + removePrefix(oldPath)
        else -> this
    }

    private suspend fun notebookRootPath(notebookId: Long): String? =
        notebookDao.getNotebookById(notebookId)?.withRuntimePath()?.directoryPath

    private suspend fun updateWorkspace(notebookId: Long, transform: (WorkspaceEntity) -> WorkspaceEntity) {
        workspaceMutex.withLock {
            val current = workspaceDao.getWorkspace(notebookId) ?: WorkspaceEntity(notebookId)
            val updated = transform(current)
            if (updated != current) workspaceDao.upsertWorkspace(updated)
        }
    }

    // changes the active note of the active notebook, given as a path relative to its folder
    private suspend fun updateActiveNote(transform: (rootPath: String, activeNote: String?) -> String?) {
        val notebookId = activeNotebookManager.activeNotebookIdFlow.firstOrNull() ?: return
        val rootPath = notebookRootPath(notebookId) ?: return
        updateWorkspace(notebookId) { it.copy(activeNotePath = transform(rootPath, it.activeNotePath)) }
    }

    override suspend fun activateNote(notePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            updateActiveNote { rootPath, _ ->
                relativePath(rootPath, notePath) ?: throw IllegalArgumentException("The note is not in the notebook")
            }
        }
    }

    override suspend fun closeActiveNote(): Result<Unit> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            updateActiveNote { _, _ -> null }
        }
    }

    override suspend fun syncActiveNotePathOnMoved(oldPath: String, newPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                updateActiveNote { rootPath, activeNote ->
                    val oldRelative = relativePath(rootPath, oldPath)
                    val newRelative = relativePath(rootPath, newPath)
                    if (oldRelative == null || newRelative == null) activeNote
                    else activeNote?.afterMove(oldRelative, newRelative)
                }
            }
        }

    override suspend fun syncActiveNotePathOnDeleted(deletedPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                updateActiveNote { rootPath, activeNote ->
                    val deleted = relativePath(rootPath, deletedPath)
                    if (deleted != null && (activeNote == deleted || activeNote?.startsWith("$deleted/") == true)) null
                    else activeNote
                }
            }
        }

    override suspend fun loadWorkspace(notebookId: Long): Workspace = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val rootPath = notebookRootPath(notebookId) ?: return@suspendRunCatching Workspace()
            val saved = workspaceDao.getWorkspace(notebookId) ?: return@suspendRunCatching Workspace()

            // notes and folders deleted in the meantime (also on another device and pulled by a sync) are left out
            val tabs = saved.openTabs.withIndex().filter { (_, note) ->
                note == null || SystemFileSystem.exists(Path(absolutePath(rootPath, note)))
            }
            Workspace(
                openTabs = tabs.map { (_, note) -> note?.let { absolutePath(rootPath, it) } },
                activeTabIndex = tabs.indexOfFirst { it.index == saved.activeTabIndex }.coerceAtLeast(0),
                expandedFolders = saved.expandedFolders
                    .map { absolutePath(rootPath, it) }
                    .filter { SystemFileSystem.metadataOrNull(Path(it))?.isDirectory == true }
                    .toSet(),
            )
        }.getOrElse { Workspace() }
    }

    override suspend fun saveTabs(notebookId: Long, openTabs: List<String?>, activeTabIndex: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val rootPath = notebookRootPath(notebookId) ?: return@suspendRunCatching
                val relativeTabs = openTabs.map { note -> note?.let { relativePath(rootPath, it) } }
                // a note outside the notebook - tabs of another notebook, while switching between them
                if (relativeTabs.zip(openTabs).any { (relative, note) -> note != null && relative == null }) {
                    return@suspendRunCatching
                }
                updateWorkspace(notebookId) { it.copy(openTabs = relativeTabs, activeTabIndex = activeTabIndex) }
            }
        }

    override suspend fun saveExpandedFolders(notebookId: Long, folders: Set<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val rootPath = notebookRootPath(notebookId) ?: return@suspendRunCatching
                // the notebook folder itself is always open ("expand all" adds it too)
                val subfolders = folders.filter { it.withForwardSlashes() != rootPath.withForwardSlashes() }
                val relativeFolders = subfolders.mapNotNull { relativePath(rootPath, it) }.toSet()
                // a folder outside the notebook - folders of another notebook, while switching between them
                if (relativeFolders.size != subfolders.size) return@suspendRunCatching
                updateWorkspace(notebookId) { it.copy(expandedFolders = relativeFolders) }
            }
        }

    override fun getNotebookByIdAsFlow(id: Long): Flow<Notebook?> {
        return notebookDao.getNotebookByIdAsFlow(id).map { entity ->
            entity?.withRuntimePath()?.toNotebook()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val activeNotebookState: Flow<Notebook?> = activeNotebookManager.activeNotebookIdFlow
        .distinctUntilChanged()
        .flatMapLatest { notebookId ->
            if (notebookId == null) flowOf(null) else getNotebookByIdAsFlow(notebookId)
        }

    // the active note of the active notebook - each notebook remembers its own
    @OptIn(ExperimentalCoroutinesApi::class)
    override val activeNotePath: Flow<String?> = activeNotebookManager.activeNotebookIdFlow
        .distinctUntilChanged()
        .flatMapLatest { notebookId ->
            if (notebookId == null) {
                flowOf(null)
            } else {
                combine(
                    notebookDao.getNotebookByIdAsFlow(notebookId),
                    workspaceDao.getWorkspaceAsFlow(notebookId),
                ) { notebook, workspace ->
                    val rootPath = notebook?.withRuntimePath()?.directoryPath
                    val activeNote = workspace?.activeNotePath
                    if (rootPath == null || activeNote == null) null else absolutePath(rootPath, activeNote)
                }
            }
        }
        // the workspace also changes with the tabs and folders - only a different note is a change
        .distinctUntilChanged()

    override suspend fun isNotebookNameUnique(name: String, excludeId: Long?): Boolean {
        return if (excludeId != null) {
            notebookDao.getNotebookByNameExcludingId(name, excludeId) == null
        } else {
            notebookDao.getNotebookByName(name) == null
        }
    }

    override fun createBaseNotebooksDirectory(basePath: String): Result<Unit> {
        val directory = PlatformFile(basePath)
        if (!directory.exists()) {
            directory.createDirectories()
        }

        return Result.success(Unit)
    }

}