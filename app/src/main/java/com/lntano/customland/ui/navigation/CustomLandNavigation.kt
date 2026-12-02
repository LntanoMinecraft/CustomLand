package com.lntano.customland.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.lntano.customland.ui.about.AboutScreen
import com.lntano.customland.ui.detail.DetailScreen
import com.lntano.customland.ui.engine.EngineScreen
import com.lntano.customland.ui.home.HomeScreen
import com.lntano.customland.ui.log.LogScreen
import com.lntano.customland.ui.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
data object RouteHome

@Serializable
data object RouteEngine

@Serializable
data object RouteSettings

@Serializable
data class RouteDetail(val recordId: Long)

@Serializable
data object RouteAbout

@Serializable
data class RouteLogs(val initialCategory: String? = null)

@Composable
fun CustomLandAppRoot(
    pendingRecordId: Long?,
    onPendingRecordConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    LaunchedEffect(pendingRecordId) {
        if (pendingRecordId != null && pendingRecordId > 0L) {
            navController.navigate(RouteDetail(pendingRecordId))
            onPendingRecordConsumed()
        }
    }

    val currentTab: MainTab? = when {
        currentDestination == null -> MainTab.HOME
        currentDestination.hasRoute<RouteHome>() -> MainTab.HOME
        currentDestination.hasRoute<RouteEngine>() -> MainTab.ENGINE
        currentDestination.hasRoute<RouteSettings>() -> MainTab.SETTINGS
        else -> null // Sub-screens (Detail / About / Logs) hide floating navigation bar
    }

    val navigateToTab: (MainTab) -> Unit = { tab ->
        val route: Any = when (tab) {
            MainTab.HOME -> RouteHome
            MainTab.ENGINE -> RouteEngine
            MainTab.SETTINGS -> RouteSettings
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val isWideScreen = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isWideScreen && currentTab != null) {
                CustomLandNavigationRail(
                    currentTab = currentTab,
                    onSelectTab = navigateToTab
                )
            }

            Box(modifier = Modifier.fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = RouteHome,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable<RouteHome> {
                        HomeScreen(
                            onOpenDetail = { id -> navController.navigate(RouteDetail(id)) },
                            onNavigateToSettings = { navigateToTab(MainTab.SETTINGS) }
                        )
                    }
                    composable<RouteEngine> {
                        EngineScreen(
                            onOpenLogs = { category -> navController.navigate(RouteLogs(category)) }
                        )
                    }
                    composable<RouteSettings> {
                        SettingsScreen(
                            onOpenAbout = { navController.navigate(RouteAbout) },
                            onOpenLogs = { category -> navController.navigate(RouteLogs(category)) }
                        )
                    }
                    composable<RouteDetail> { entry ->
                        val args = entry.toRoute<RouteDetail>()
                        DetailScreen(
                            recordId = args.recordId,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                    composable<RouteAbout> {
                        AboutScreen(
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                    composable<RouteLogs> { entry ->
                        val args = entry.toRoute<RouteLogs>()
                        LogScreen(
                            initialCategory = args.initialCategory,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }

                if (!isWideScreen && currentTab != null) {
                    FloatingPillNavBar(
                        currentTab = currentTab,
                        onSelectTab = navigateToTab,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }
}
