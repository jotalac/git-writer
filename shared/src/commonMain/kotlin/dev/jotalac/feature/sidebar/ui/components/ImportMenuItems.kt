package dev.jotalac.feature.sidebar.ui.components

import androidx.compose.runtime.Composable
import dev.jotalac.core.ui.components.ContextMenuItem
import git_writer.shared.generated.resources.Res
import git_writer.shared.generated.resources.file_upload
import git_writer.shared.generated.resources.folder
import git_writer.shared.generated.resources.import_files
import git_writer.shared.generated.resources.import_folder
import org.jetbrains.compose.resources.stringResource

/** What can be imported from the device, in the menu of the import button and of a folder. */
@Composable
fun ImportMenuItems(
    onImport: (isFolder: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    ContextMenuItem(
        text = stringResource(Res.string.import_files),
        iconPainter = Res.drawable.file_upload,
        onClick = { onImport(false) },
        onDismissRequest = onDismissRequest,
    )
    ContextMenuItem(
        text = stringResource(Res.string.import_folder),
        iconPainter = Res.drawable.folder,
        onClick = { onImport(true) },
        onDismissRequest = onDismissRequest,
    )
}
