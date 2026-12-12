package app.tessera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.tessera.core.navigation.DashboardRoute
import app.tessera.core.navigation.HistoryDetailRoute
import app.tessera.core.navigation.InspectorRoute
import app.tessera.core.navigation.SettingsPage
import app.tessera.core.navigation.SettingsPageRoute
import app.tessera.core.navigation.TopLevelDestination
import app.tessera.feature.dashboard.DashboardActions
import app.tessera.feature.dashboard.dashboardScreen
import app.tessera.feature.history.historyScreens
import app.tessera.feature.inspector.inspectorScreen
import app.tessera.feature.reader.readerScreen
import app.tessera.feature.settings.settingsScreens
import app.tessera.feature.writer.writerScreen

/** The shell: a navigation bar on phones, a rail on wide windows, and every screen behind them. */
@Composable
fun TesseraApp() {
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    val topLevel = TopLevelDestination.entries.firstOrNull { destination.isOn(it) }

    val windowInfo = LocalWindowInfo.current
    val wide = with(LocalDensity.current) { windowInfo.containerSize.width.toDp() } >= 600.dp
    val navigate: (TopLevelDestination) -> Unit = { navController.navigateTopLevel(it) }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                WideNavigationRail(
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
                ) {
                    TopLevelDestination.entries.forEach { item ->
                        WideNavigationRailItem(
                            selected = destination.isOn(item),
                            onClick = { navigate(item) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.label)) },
                            railExpanded = false,
                        )
                    }
                }
                Graph(navController, Modifier.weight(1f).consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)))
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                // Each screen handles the system bars itself; the shell only adds its own bar.
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    AnimatedVisibility(visible = topLevel != null, enter = expandVertically(), exit = shrinkVertically()) {
                        ShortNavigationBar {
                            TopLevelDestination.entries.forEach { item ->
                                ShortNavigationBarItem(
                                    selected = destination.isOn(item),
                                    onClick = { navigate(item) },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(stringResource(item.label)) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Graph(navController, Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding))
            }
        }
    }
}

@Composable
private fun Graph(navController: NavHostController, modifier: Modifier) {
    val openInspector: () -> Unit = { navController.navigate(InspectorRoute()) }
    val openWriter: () -> Unit = { navController.navigateTopLevel(TopLevelDestination.Writer) }
    val back: () -> Unit = { navController.popBackStack() }
    // Explicit motion: a short slide and fade that reads as intentional, and that the predictive
    // back gesture reuses, in place of the framework's default shrink-and-fade.
    val dur = 260
    NavHost(
        navController = navController,
        startDestination = DashboardRoute,
        modifier = modifier,
        enterTransition = { fadeIn(tween(dur)) + slideInHorizontally(tween(dur)) { it / 5 } },
        exitTransition = { fadeOut(tween(dur)) + slideOutHorizontally(tween(dur)) { -it / 5 } },
        popEnterTransition = { fadeIn(tween(dur)) + slideInHorizontally(tween(dur)) { -it / 5 } },
        popExitTransition = { fadeOut(tween(dur)) + slideOutHorizontally(tween(dur)) { it / 5 } },
    ) {
        dashboardScreen(
            DashboardActions(
                onRead = { navController.navigateTopLevel(TopLevelDestination.Reader) },
                onWrite = openWriter,
                onInspect = openInspector,
                onHistory = { navController.navigateTopLevel(TopLevelDestination.History) },
                onOpenEntry = { id -> navController.navigate(HistoryDetailRoute(id)) },
                onPrivacy = { navController.navigate(SettingsPageRoute(SettingsPage.Privacy)) },
            ),
        )
        readerScreen(onInspect = openInspector, onOpenWriter = openWriter)
        writerScreen()
        inspectorScreen(onBack = back, onOpenWriter = openWriter)
        historyScreens(
            onOpenEntry = { id -> navController.navigate(HistoryDetailRoute(id)) },
            onInspect = { id -> navController.navigate(InspectorRoute(id)) },
            onOpenWriter = openWriter,
            onBack = back,
        )
        settingsScreens(onOpenPage = { page -> navController.navigate(SettingsPageRoute(page)) }, onBack = back)
    }
}

private fun NavDestination?.isOn(item: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.hasRoute(item.route::class) } == true

/** Switches section the way a navigation bar should: one copy of each, its own back stack kept. */
private fun NavHostController.navigateTopLevel(item: TopLevelDestination) {
    navigate(item.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
