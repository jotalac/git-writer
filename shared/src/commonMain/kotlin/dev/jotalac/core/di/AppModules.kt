package dev.jotalac.core.di

import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.jotalac.AppViewModel
import dev.jotalac.core.data.ActiveNotebookManager
import dev.jotalac.core.data.UserSettings
import dev.jotalac.core.data.UserSettingsManager
import dev.jotalac.core.database.AppDatabase
import dev.jotalac.core.utils.AppExitTasks
import dev.jotalac.feature.git_sync.encryption.EncryptedGitSync
import dev.jotalac.core.utils.HttpRemoteReachability
import dev.jotalac.core.utils.RemoteReachability
import dev.jotalac.core.utils.RemoteStatusMonitor
import dev.jotalac.core.utils.SnackbarManager
import dev.jotalac.feature.editor.data.EditorRepositoryImpl
import dev.jotalac.feature.editor.domain.EditorRepository
import dev.jotalac.feature.editor.ui.EditorViewModel
import dev.jotalac.feature.sidebar.ui.EditorSidebarViewModel
import dev.jotalac.feature.notebooks_management.data.NotebookRepositoryImpl
import dev.jotalac.feature.notebooks_management.domain.NotebookRepository
import dev.jotalac.feature.notebooks_management.ui.create_notebook.CreateNotebookViewModel
import dev.jotalac.feature.notebooks_management.ui.edit_notebook.EditNotebookViewModel
import dev.jotalac.feature.notebooks_management.ui.list_notebooks.NotebookListViewModel
import dev.jotalac.feature.settings.ui.SettingsViewModel
import dev.jotalac.feature.app_update.data.AppUpdateRepository
import dev.jotalac.feature.app_update.data.GitHubReleaseSource
import dev.jotalac.feature.app_update.domain.ReleaseSource
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

// platform specific module
expect val platformModule: Module

val coreModule = module {
    includes(platformModule)

    //local database
    single {
        get<RoomDatabase.Builder<AppDatabase>>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }

    single { get<AppDatabase>().getNotebooksDao() }
    single { get<AppDatabase>().getWorkspaceDao() }

    single { SnackbarManager() }

    single { ActiveNotebookManager(get()) }

    single<UserSettings> { UserSettingsManager(get()) }

    single { AppExitTasks() }

    single { EncryptedGitSync(get(), get(), get()) }

    single { HttpClient() }
    single<RemoteReachability> { HttpRemoteReachability(get()) }
    single<ReleaseSource> { GitHubReleaseSource(get()) }
    single { AppUpdateRepository(get(), get()) }
    single { RemoteStatusMonitor(get(), get()) }


}

val featureModules = module {
    //notebook management
    single<NotebookRepository> {
        NotebookRepositoryImpl(
            notebookDao = get(),
            workspaceDao = get(),
            activeNotebookManager = get(),
            gitSyncRepository = get(),
            notebookPathProvider = get(),
            encryptedGitSync = get(),
        )
    }
    //files management
    single<EditorRepository> {
        EditorRepositoryImpl()
    }

    viewModelOf(::EditorViewModel)
    viewModelOf(::CreateNotebookViewModel)
    viewModelOf(::EditNotebookViewModel)
    viewModelOf(::NotebookListViewModel)
    viewModelOf(::EditorSidebarViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::AppViewModel)
}

val appModules = listOf(coreModule, featureModules)

// start koin, if not already started
fun initKoin() {
    if (KoinPlatform.getKoinOrNull() != null) return

    startKoin {
        modules(appModules)
    }
}