package dev.jotalac.core.data

import dev.jotalac.core.domain.*
import kotlinx.coroutines.flow.Flow

interface UserSettings {
    val userSettingsStateFlow: Flow<UserSettingsState>

    suspend fun setThemeMode(themeMode: AppThemeMode)
    suspend fun setThemeAccentColor(accentColor: AppThemeAccentColor)
    suspend fun setFont(font: AppFontFamily)
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setGitConflictStrategy(strategy: GitConflictResolutionStrategy)
    suspend fun setUseDynamicColor(useDynamicColor: Boolean)
    suspend fun setSpellcheckLanguage(language: SpellcheckLanguage)
    suspend fun setEditorFullWidth(fullWidth: Boolean)
    suspend fun setAutoSync(autoSync: Boolean)
}
