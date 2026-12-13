package dev.jotalac.testing.fakes

import dev.jotalac.feature.notebooks_management.data.WorkspaceDao
import dev.jotalac.feature.notebooks_management.data.WorkspaceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The workspaces table in memory. */
class FakeWorkspaceDao : WorkspaceDao {

    val rows = MutableStateFlow<Map<Long, WorkspaceEntity>>(emptyMap())

    override fun getWorkspaceAsFlow(notebookId: Long): Flow<WorkspaceEntity?> = rows.map { it[notebookId] }

    override suspend fun getWorkspace(notebookId: Long): WorkspaceEntity? = rows.value[notebookId]

    override suspend fun upsertWorkspace(workspace: WorkspaceEntity) {
        rows.update { it + (workspace.notebookId to workspace) }
    }

    override suspend fun deleteWorkspace(notebookId: Long) {
        rows.update { it - notebookId }
    }
}
