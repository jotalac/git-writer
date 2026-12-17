package dev.jotalac.feature.git_sync.data

import dev.jotalac.core.utils.rootCauseMessage
import dev.jotalac.feature.git_sync.domain.GitSyncStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.eclipse.jgit.api.Git
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The index lock (.git/index.lock) - left behind by a killed sync, or taken by two syncs at once. */
class JGitIndexLockTest {

    private val root: File = Files.createTempDirectory("git-index-lock-test").toFile()
    private val repository = JGitSyncRepositoryImpl()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    /** A clone of a remote with one commit - a device. */
    private suspend fun device(): File {
        val seed = File(root, "seed")
        Git.init().setDirectory(seed).setInitialBranch("main").call().use { git ->
            File(seed, "README.md").writeText("README")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("README").call()
        }
        val remote = File(root, "remote.git")
        Git.cloneRepository().setBare(true).setURI(seed.toURI().toString()).setDirectory(remote).call().close()

        val device = File(root, "device")
        repository.cloneRepository(remote.toURI().toString(), "token", device.path, "user").getOrThrow()
        return device
    }

    private suspend fun sync(device: File) = repository.syncNotes(device.path, "token", "user", "sync")

    private fun indexLock(device: File) = File(device, ".git/index.lock")

    @Test
    fun `a lock left behind by a killed sync is removed and the sync works`() = runTest {
        val device = device()
        File(device, "note.md").writeText("note")
        indexLock(device).apply {
            writeText("")
            setLastModified(System.currentTimeMillis() - 5 * 60_000)
        }

        assertEquals(GitSyncStatus.UpToDate, sync(device).getOrThrow())
        assertFalse(indexLock(device).exists())
    }

    @Test
    fun `a fresh lock is kept and the error says what is wrong`() = runTest {
        // it may belong to git running in a terminal right now
        val device = device()
        File(device, "note.md").writeText("note")
        indexLock(device).writeText("")

        val error = sync(device).exceptionOrNull()

        assertTrue(indexLock(device).exists())
        assertTrue(error?.rootCauseMessage.orEmpty().contains("index.lock"), "message: ${error?.rootCauseMessage}")
    }

    @Test
    fun `two syncs started at once both work`() = runTest {
        val device = device()
        File(device, "note.md").writeText("note")

        val results = listOf(async { sync(device) }, async { sync(device) }).awaitAll()

        results.forEach { assertEquals(GitSyncStatus.UpToDate, it.getOrThrow()) }
    }
}
