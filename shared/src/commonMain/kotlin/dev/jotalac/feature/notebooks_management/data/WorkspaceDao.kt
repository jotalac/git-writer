package dev.jotalac.feature.notebooks_management.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {

    @Query("SELECT * FROM workspaces WHERE notebookId = :notebookId")
    fun getWorkspaceAsFlow(notebookId: Long): Flow<WorkspaceEntity?>

    @Query("SELECT * FROM workspaces WHERE notebookId = :notebookId")
    suspend fun getWorkspace(notebookId: Long): WorkspaceEntity?

    @Upsert
    suspend fun upsertWorkspace(workspace: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE notebookId = :notebookId")
    suspend fun deleteWorkspace(notebookId: Long)
}
