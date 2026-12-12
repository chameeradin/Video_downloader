package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.viewmodel.BrowserViewModel
import com.example.ui.viewmodel.DownloadsViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object DownloadsRoute
@Serializable data object BrowserRoute
@Serializable data object SettingsRoute
@Serializable data class PlayerRoute(
    val downloadId: String? = null,
    val previewUrl: String? = null,
    val previewTitle: String? = null
)

private data class TopLevelTab(
    val labelRes: Int,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val topLevelTabs = listOf(
    TopLevelTab(R.string.nav_home, HomeRoute, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelTab(R.string.nav_downloads, DownloadsRoute, Icons.Rounded.Download, Icons.Outlined.Download, "nav_downloads"),
    TopLevelTab(R.string.nav_browser, BrowserRoute, Icons.Rounded.Public, Icons.Outlined.Public, "nav_browser"),
    TopLevelTab(R.string.nav_settings, SettingsRoute, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun VidLoadRoot(
    sharedIncomingUrl: String?,
    onConsumeSharedUrl: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isPlayerScreen = currentDestination?.hasRoute<PlayerRoute>() == true

    val homeViewModel: HomeViewModel = viewModel()
    val downloadsViewModel: DownloadsViewModel = viewModel()
    val browserViewModel: BrowserViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val activeCount by homeViewModel.activeCount.collectAsStateWithLifecycle()

    LaunchedEffect(sharedIncomingUrl) {
        if (!sharedIncomingUrl.isNullOrBlank()) {
            homeViewModel.analyzeUrl(sharedIncomingUrl)
            onConsumeSharedUrl()
            navController.navigate(HomeRoute) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
    }

    fun navigateTopTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail && !isPlayerScreen) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelTabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        activeCount = activeCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isPlayerScreen) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelTabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        activeCount = activeCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            viewModel = homeViewModel,
                            onNavigateToDownloads = { navigateTopTab(DownloadsRoute) },
                            onNavigateToBrowser = { targetUrl ->
                                if (!targetUrl.isNullOrBlank()) {
                                    browserViewModel.navigateTo(targetUrl)
                                }
                                navigateTopTab(BrowserRoute)
                            },
                            onPreviewMedia = { url, title ->
                                navController.navigate(
                                    PlayerRoute(previewUrl = url, previewTitle = title)
                                )
                            }
                        )
                    }

                    composable<DownloadsRoute> {
                        DownloadsScreen(
                            viewModel = downloadsViewModel,
                            onPlayMedia = { downloadId ->
                                navController.navigate(PlayerRoute(downloadId = downloadId))
                            }
                        )
                    }

                    composable<BrowserRoute> {
                        BrowserScreen(
                            viewModel = browserViewModel,
                            onPreviewMedia = { url, title ->
                                navController.navigate(
                                    PlayerRoute(previewUrl = url, previewTitle = title)
                                )
                            },
                            onDownloadQueued = { navigateTopTab(DownloadsRoute) }
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(viewModel = settingsViewModel)
                    }

                    composable<PlayerRoute> { entry ->
                        val args = entry.toRoute<PlayerRoute>()
                        PlayerScreen(
                            downloadId = args.downloadId,
                            previewUrl = args.previewUrl,
                            previewTitle = args.previewTitle,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: TopLevelTab,
    selected: Boolean,
    activeCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    val label = stringResource(tab.labelRes)
    if (tab.route is DownloadsRoute && activeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(activeCount.toString()) }
            }
        ) {
            Icon(icon, contentDescription = label)
        }
    } else {
        Icon(icon, contentDescription = label)
    }
}
