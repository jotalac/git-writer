package dev.jotalac.core.database

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters
import dev.jotalac.feature.notebooks_management.data.NotebookDao
import dev.jotalac.feature.notebooks_management.data.NotebookEntity
import dev.jotalac.feature.notebooks_management.data.WorkspaceConverters
import dev.jotalac.feature.notebooks_management.data.WorkspaceDao
import dev.jotalac.feature.notebooks_management.data.WorkspaceEntity

@Database(
    entities = [
        NotebookEntity::class,
        WorkspaceEntity::class,
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [
        // 2: encrypted notebooks
        AutoMigration(from = 1, to = 2),
        // 3: tabs and expanded folders of each notebook
        AutoMigration(from = 2, to = 3),
    ],
)
@ConstructedBy(AppDatabaseConstructor::class)
@TypeConverters(WorkspaceConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun getNotebooksDao(): NotebookDao
    abstract fun getWorkspaceDao(): WorkspaceDao
}

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
