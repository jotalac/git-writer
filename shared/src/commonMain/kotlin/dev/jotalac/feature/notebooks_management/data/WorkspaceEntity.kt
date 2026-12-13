package dev.jotalac.feature.notebooks_management.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import kotlinx.serialization.json.Json

// state of the notebook workspace
@Entity(
    tableName = "workspaces",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class WorkspaceEntity(
    @PrimaryKey val notebookId: Long,
    val activeNotePath: String? = null,
    val openTabs: List<String?> = emptyList(),
    val activeTabIndex: Int = 0,
    val expandedFolders: Set<String> = emptySet(),
)

// used for type conversions from db to list and sets
class WorkspaceConverters {
    @TypeConverter
    fun tabsToJson(tabs: List<String?>): String = Json.encodeToString(tabs)

    @TypeConverter
    fun tabsFromJson(json: String): List<String?> = Json.decodeFromString(json)

    @TypeConverter
    fun foldersToJson(folders: Set<String>): String = Json.encodeToString(folders)

    @TypeConverter
    fun foldersFromJson(json: String): Set<String> = Json.decodeFromString(json)
}
