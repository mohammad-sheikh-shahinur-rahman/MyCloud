package com.itamadersomajinc.mycloud.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.ui.ContainerViewModelFactory
import com.itamadersomajinc.mycloud.ui.LibraryViewModel
import com.itamadersomajinc.mycloud.ui.FolderSyncViewModel
import com.itamadersomajinc.mycloud.ui.SettingsViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.albums.AlbumsScreen
import com.itamadersomajinc.mycloud.ui.albums.PersonScreen
import com.itamadersomajinc.mycloud.media.AudioPlayerScreen
import com.itamadersomajinc.mycloud.media.PlaybackMiniPlayer
import com.itamadersomajinc.mycloud.media.MusicScreen
import com.itamadersomajinc.mycloud.media.VideoPlayerScreen
import com.itamadersomajinc.mycloud.media.VideosScreen
import com.itamadersomajinc.mycloud.ui.sync.FolderSyncScreen
import com.itamadersomajinc.mycloud.ui.storage.DownloadManagerScreen
import com.itamadersomajinc.mycloud.ui.storage.OfflineFilesScreen
import com.itamadersomajinc.mycloud.ui.storage.StorageManagerScreen
import com.itamadersomajinc.mycloud.ui.files.FilesScreen
import com.itamadersomajinc.mycloud.ui.files.VaultFileScreen
import com.itamadersomajinc.mycloud.ui.home.HomeScreen
import com.itamadersomajinc.mycloud.ui.photos.PhotosScreen
import com.itamadersomajinc.mycloud.ui.search.SearchScreen
import com.itamadersomajinc.mycloud.ui.settings.SettingsScreen
import com.itamadersomajinc.mycloud.ui.viewer.ViewerScreen

private data class Tab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val icon: ImageVector
)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("photos", "Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    Tab("videos", "Videos", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
    Tab("music", "Music", Icons.Filled.Audiotrack, Icons.Outlined.Audiotrack),
    Tab("files", "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    Tab("foldersync", "Sync", Icons.Filled.Sync, Icons.Outlined.Sync),
    Tab("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun MainScaffold(
    container: AppContainer,
    userName: String,
    userPhone: String,
    onLogout: () -> Unit,
    localMode: Boolean = false,
    onConnectTelegram: () -> Unit = onLogout
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val showBar = route in tabs.map { it.route }

    val factory = ContainerViewModelFactory(container)
    val libraryVm: LibraryViewModel = viewModel(factory = factory)
    val vaultVm: VaultViewModel = viewModel(factory = factory)
    val settingsVm: SettingsViewModel = viewModel(factory = factory)
    val folderSyncVm: FolderSyncViewModel = viewModel(factory = factory)

    Scaffold(
        bottomBar = {
            Column {
                if (route != "audio/{id}" && route != "video/{id}") {
                    PlaybackMiniPlayer { id, isVideo ->
                        navController.navigate("${if (isVideo) "video" else "audio"}/$id")
                    }
                }
                AnimatedVisibility(
                    visible = showBar,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it }
                ) {
                    NavigationBar(
                        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        tonalElevation = 12.dp
                    ) {
                        tabs.forEach { tab ->
                            val selected = route == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.icon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = null,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { insets ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(insets)
        ) {
            composable("home") {
                HomeScreen(
                    library = libraryVm,
                    vault = vaultVm,
                    settings = settingsVm,
                    userName = userName,
                    userPhone = userPhone,
                    localMode = localMode,
                    onOpenPhotos = { navController.navigate("photos") },
                    onOpenFiles = { navController.navigate("files") },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenSearch = { navController.navigate("search") }
                )
            }
            composable("photos") {
                PhotosScreen(
                    library = libraryVm,
                    vault = vaultVm,
                    onOpenViewer = { id -> navController.navigate("viewer/media/$id") },
                    onOpenSearch = { navController.navigate("search") },
                    onOpenPerson = { id -> navController.navigate("person/$id") }
                )
            }
            composable("videos") {
                VideosScreen(vaultVm) { id -> navController.navigate("video/$id") }
            }
            composable("music") {
                MusicScreen(vaultVm) { id -> navController.navigate("audio/$id") }
            }
            composable("foldersync") {
                FolderSyncScreen(folderSyncVm)
            }
            composable("audio/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                AudioPlayerScreen(
                    fileId = entry.arguments?.getString("id") ?: "",
                    vault = vaultVm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("video/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                VideoPlayerScreen(
                    fileId = entry.arguments?.getString("id") ?: "",
                    vault = vaultVm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("albums") {
                AlbumsScreen(
                    library = libraryVm,
                    onOpenViewer = { id -> navController.navigate("viewer/media/$id") },
                    onOpenPerson = { id -> navController.navigate("person/$id") }
                )
            }
            composable("files") {
                FilesScreen(
                    vault = vaultVm,
                    onOpenFile = { id -> navController.navigate("vault/$id") },
                    onOpenOffline = { navController.navigate("offline") },
                    onOpenDownloads = { navController.navigate("downloads") },
                    onOpenStorage = { navController.navigate("storage") },
                    localMode = localMode
                )
            }
            composable("offline") {
                OfflineFilesScreen(
                    vault = vaultVm,
                    onBack = { navController.popBackStack() },
                    onPlayAudio = { id -> navController.navigate("audio/$id") },
                    onPlayVideo = { id -> navController.navigate("video/$id") }
                )
            }
            composable("downloads") {
                DownloadManagerScreen(vaultVm) { navController.popBackStack() }
            }
            composable("storage") {
                StorageManagerScreen(vaultVm, folderSyncVm) { navController.popBackStack() }
            }
            composable("settings") {
                SettingsScreen(
                    settings = settingsVm,
                    vault = vaultVm,
                    userName = userName,
                    userPhone = userPhone,
                    localMode = localMode,
                    onLogout = onLogout,
                    onConnectTelegram = onConnectTelegram
                )
            }
            composable("search") {
                SearchScreen(
                    library = libraryVm,
                    onBack = { navController.popBackStack() },
                    onOpenViewer = { id -> navController.navigate("viewer/media/$id") }
                )
            }
            composable(
                route = "viewer/{kind}/{id}",
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType }
                )
            ) { entry ->
                val kind = entry.arguments?.getString("kind") ?: "media"
                val id = entry.arguments?.getString("id") ?: ""
                ViewerScreen(
                    kind = kind,
                    id = id,
                    library = libraryVm,
                    vault = vaultVm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = "vault/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType })
            ) { entry ->
                VaultFileScreen(
                    fileId = entry.arguments?.getString("id") ?: "",
                    vault = vaultVm,
                    onBack = { navController.popBackStack() },
                    onOpenPreview = { id -> navController.navigate("viewer/vault/$id") }
                )
            }
            composable(
                route = "person/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                PersonScreen(
                    personId = entry.arguments?.getLong("id") ?: 0L,
                    library = libraryVm,
                    onBack = { navController.popBackStack() },
                    onOpenViewer = { id -> navController.navigate("viewer/media/$id") }
                )
            }
        }
    }
}
