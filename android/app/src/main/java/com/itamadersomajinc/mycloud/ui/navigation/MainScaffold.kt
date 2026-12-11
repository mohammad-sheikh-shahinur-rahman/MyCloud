package com.itamadersomajinc.mycloud.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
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
    Tab("collections", "Collections", Icons.Filled.CollectionsBookmark, Icons.Outlined.CollectionsBookmark),
    Tab("search", "Search", Icons.Filled.Search, Icons.Outlined.Search),
    Tab("library", "Library", Icons.Filled.LibraryBooks, Icons.Outlined.LibraryBooks)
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

    val view = LocalView.current

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(30.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            tonalElevation = 16.dp,
                            shadowElevation = 18.dp,
                            border = BorderStroke(
                                1.dp,
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.82f), Color.White.copy(alpha = 0.18f))
                                )
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                tabs.forEach { tab ->
                                    val selected = route == tab.route
                                    val scale by animateFloatAsState(
                                        targetValue = if (selected) 1.04f else 1f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        ),
                                        label = "navScale"
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(
                                                if (selected)
                                                    androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                                                else Color.Transparent
                                            )
                                            .graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                            .padding(vertical = 6.dp)
                                            .clickable {
                                                if (!selected) {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    navController.navigate(tab.route) {
                                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                }
                                            },
                                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.icon,
                                            contentDescription = tab.label,
                                            tint = if (selected)
                                                androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
                                            else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(2.dp))
                                        Text(
                                            tab.label,
                                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                            color = if (selected)
                                                androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
                                            else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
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
                    onOpenFiles = { navController.navigate("library") },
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
            composable("collections") {
                AlbumsScreen(
                    library = libraryVm,
                    onOpenViewer = { id -> navController.navigate("viewer/media/$id") },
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
            composable("library") {
                FilesScreen(
                    vault = vaultVm,
                    onOpenFile = { id -> navController.navigate("vault/$id") },
                    onOpenOffline = { navController.navigate("offline") },
                    onOpenDownloads = { navController.navigate("downloads") },
                    onOpenStorage = { navController.navigate("storage") },
                    localMode = localMode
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
