package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

enum class VaultTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    LIBRARY(R.string.nav_library, Icons.Filled.FolderCopy, Icons.Outlined.FolderCopy, "nav_library"),
    SEARCH(R.string.nav_search, Icons.Filled.Search, Icons.Outlined.Search, "nav_search"),
    ASSISTANT(R.string.nav_assistant, Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat, "nav_assistant"),
    GRAPH(R.string.nav_graph, Icons.Filled.Hub, Icons.Outlined.Hub, "nav_graph")
}

sealed interface AppScreen {
    data object MainTabs : AppScreen
    data class Editor(val noteId: Long?) : AppScreen
    data object Settings : AppScreen
    data object Review : AppScreen
}
