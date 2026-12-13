package dev.jotalac.feature.notebooks_management.domain

/** The tabs and expanded folders of a notebook, with full paths. */
data class Workspace(
    val openTabs: List<String?> = emptyList(),
    val activeTabIndex: Int = 0,
    val expandedFolders: Set<String> = emptySet(),
)
