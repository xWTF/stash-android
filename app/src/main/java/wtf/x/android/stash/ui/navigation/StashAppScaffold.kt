package wtf.x.android.stash.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.labelRes
import wtf.x.android.stash.data.model.MainCategory
import wtf.x.android.stash.data.model.ServerProfile
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.ServerQuickSwitcherSheet
import wtf.x.android.stash.ui.screens.categories.CategoriesScreen
import wtf.x.android.stash.ui.screens.categories.GroupDetailScreen
import wtf.x.android.stash.ui.screens.categories.StudioDetailScreen
import wtf.x.android.stash.ui.screens.categories.TagDetailScreen
import wtf.x.android.stash.ui.screens.galleries.GalleriesScreen
import wtf.x.android.stash.ui.screens.galleries.GalleryDetailScreen
import wtf.x.android.stash.ui.screens.images.ImageViewerScreen
import wtf.x.android.stash.ui.screens.images.ImagesScreen
import wtf.x.android.stash.ui.screens.onboarding.ServerSetupScreen
import wtf.x.android.stash.ui.screens.performers.PerformerDetailScreen
import wtf.x.android.stash.ui.screens.performers.PerformersScreen
import wtf.x.android.stash.ui.screens.scenes.SceneDetailPlayerScreen
import wtf.x.android.stash.ui.screens.scenes.ScenesScreen
import wtf.x.android.stash.ui.screens.settings.ServerAdminScreen
import wtf.x.android.stash.ui.screens.settings.SettingsScreen
import javax.inject.Inject

@HiltViewModel
class AppScaffoldViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    fun selectServer(profile: ServerProfile) {
        viewModelScope.launch {
            repository.settingsStore.setActiveServer(profile.id)
            repository.triggerGlobalRefresh()
        }
    }
}

private fun MainCategory.toRoute(): StashRoute = when (this) {
    MainCategory.SCENES -> StashRoute.ScenesTab
    MainCategory.IMAGES -> StashRoute.ImagesTab
    MainCategory.GALLERIES -> StashRoute.GalleriesTab
    MainCategory.PERFORMERS -> StashRoute.PerformersTab
    MainCategory.CATEGORIES -> StashRoute.CategoriesTab
}

private fun MainCategory.icons(): Pair<Int, Int> = when (this) {
    MainCategory.SCENES -> R.drawable.ic_movie_filled to R.drawable.ic_movie
    MainCategory.IMAGES -> R.drawable.ic_image_filled to R.drawable.ic_image
    MainCategory.GALLERIES -> R.drawable.ic_collections_filled to R.drawable.ic_collections
    MainCategory.PERFORMERS -> R.drawable.ic_people_filled to R.drawable.ic_people
    MainCategory.CATEGORIES -> R.drawable.ic_category_filled to R.drawable.ic_category
}

@Composable
fun StashAppScaffold(
    viewModel: AppScaffoldViewModel = hiltViewModel()
) {
    val servers by viewModel.repository.settingsStore.serversFlow.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val settings by viewModel.repository.settingsStore.settingsFlow.collectAsStateWithLifecycle()

    if (servers.isEmpty()) {
        ServerSetupScreen(
            serverId = null,
            isInitialOnboarding = true,
            onBack = null,
            onCompleted = {}
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    var showServerSwitcher by rememberSaveable { mutableStateOf(false) }

    val visibleCategories = settings.visibleCategories
    val initialCategory = if (settings.defaultCategory in visibleCategories) {
        settings.defaultCategory
    } else {
        visibleCategories.first()
    }

    val activeTopCategory: MainCategory? = when {
        currentDestination?.hasRoute<StashRoute.ScenesTab>() == true -> MainCategory.SCENES
        currentDestination?.hasRoute<StashRoute.ImagesTab>() == true -> MainCategory.IMAGES
        currentDestination?.hasRoute<StashRoute.GalleriesTab>() == true -> MainCategory.GALLERIES
        currentDestination?.hasRoute<StashRoute.PerformersTab>() == true -> MainCategory.PERFORMERS
        currentDestination?.hasRoute<StashRoute.CategoriesTab>() == true -> MainCategory.CATEGORIES
        else -> null
    }

    // If user hid the currently selected tab in Settings and came back, redirect cleanly to first visible category
    LaunchedEffect(activeTopCategory, visibleCategories) {
        if (activeTopCategory != null && activeTopCategory !in visibleCategories) {
            navController.navigate(visibleCategories.first().toRoute()) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val showBottomBar = activeTopCategory != null && visibleCategories.size > 1

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    visibleCategories.forEach { cat ->
                        val selected = activeTopCategory == cat
                        val (filledIcon, outlinedIcon) = cat.icons()
                        val label = stringResource(cat.labelRes())
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(cat.toRoute()) {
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
                                    painter = painterResource(if (selected) filledIcon else outlinedIcon),
                                    contentDescription = label
                                )
                            },
                            label = { Text(label) },
                            alwaysShowLabel = settings.alwaysShowNavLabels
                        )
                    }
                }
            }
        }
    ) { scaffoldPadding ->
        NavHost(
            navController = navController,
            startDestination = initialCategory.toRoute(),
            modifier = if (showBottomBar) {
                Modifier.padding(bottom = scaffoldPadding.calculateBottomPadding())
            } else {
                Modifier
            }
        ) {
            composable<StashRoute.ScenesTab> {
                ScenesScreen(
                    onOpenScene = { id, startSec ->
                        navController.navigate(StashRoute.SceneDetail(id, startSec))
                    },
                    onOpenServerSwitcher = { showServerSwitcher = true },
                    onOpenSettings = { navController.navigate(StashRoute.Settings) }
                )
            }

            composable<StashRoute.ImagesTab> {
                ImagesScreen(
                    onOpenViewer = { navController.navigate(StashRoute.ImageViewer) },
                    onOpenServerSwitcher = { showServerSwitcher = true },
                    onOpenSettings = { navController.navigate(StashRoute.Settings) }
                )
            }

            composable<StashRoute.GalleriesTab> {
                GalleriesScreen(
                    onOpenGallery = { id -> navController.navigate(StashRoute.GalleryDetail(id)) },
                    onOpenServerSwitcher = { showServerSwitcher = true },
                    onOpenSettings = { navController.navigate(StashRoute.Settings) }
                )
            }

            composable<StashRoute.PerformersTab> {
                PerformersScreen(
                    onOpenPerformer = { id -> navController.navigate(StashRoute.PerformerDetail(id)) },
                    onOpenServerSwitcher = { showServerSwitcher = true },
                    onOpenSettings = { navController.navigate(StashRoute.Settings) }
                )
            }

            composable<StashRoute.CategoriesTab> {
                CategoriesScreen(
                    onOpenTag = { id -> navController.navigate(StashRoute.TagDetail(id)) },
                    onOpenStudio = { id -> navController.navigate(StashRoute.StudioDetail(id)) },
                    onOpenGroup = { id -> navController.navigate(StashRoute.GroupDetail(id)) },
                    onOpenServerSwitcher = { showServerSwitcher = true },
                    onOpenSettings = { navController.navigate(StashRoute.Settings) }
                )
            }

            composable<StashRoute.ServerEditor> { entry ->
                val route = entry.toRoute<StashRoute.ServerEditor>()
                ServerSetupScreen(
                    serverId = route.serverId,
                    isInitialOnboarding = false,
                    onBack = { navController.popBackStack() },
                    onCompleted = { navController.popBackStack() }
                )
            }

            composable<StashRoute.SceneDetail> { entry ->
                val route = entry.toRoute<StashRoute.SceneDetail>()
                SceneDetailPlayerScreen(
                    sceneId = route.sceneId,
                    startSeconds = route.startSeconds,
                    onBack = { navController.popBackStack() },
                    onOpenPerformer = { navController.navigate(StashRoute.PerformerDetail(it)) },
                    onOpenStudio = { navController.navigate(StashRoute.StudioDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) },
                    onOpenGallery = { navController.navigate(StashRoute.GalleryDetail(it)) },
                    onOpenGroup = { navController.navigate(StashRoute.GroupDetail(it)) }
                )
            }

            composable<StashRoute.ImageViewer> {
                ImageViewerScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPerformer = { navController.navigate(StashRoute.PerformerDetail(it)) },
                    onOpenStudio = { navController.navigate(StashRoute.StudioDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) },
                    onOpenGallery = { navController.navigate(StashRoute.GalleryDetail(it)) }
                )
            }

            composable<StashRoute.GalleryDetail> { entry ->
                val route = entry.toRoute<StashRoute.GalleryDetail>()
                GalleryDetailScreen(
                    galleryId = route.galleryId,
                    onBack = { navController.popBackStack() },
                    onOpenViewer = { navController.navigate(StashRoute.ImageViewer) },
                    onOpenPerformer = { navController.navigate(StashRoute.PerformerDetail(it)) },
                    onOpenStudio = { navController.navigate(StashRoute.StudioDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) },
                    onOpenScene = { navController.navigate(StashRoute.SceneDetail(it)) }
                )
            }

            composable<StashRoute.PerformerDetail> { entry ->
                val route = entry.toRoute<StashRoute.PerformerDetail>()
                PerformerDetailScreen(
                    performerId = route.performerId,
                    onBack = { navController.popBackStack() },
                    onOpenScene = { navController.navigate(StashRoute.SceneDetail(it)) },
                    onOpenViewer = { navController.navigate(StashRoute.ImageViewer) },
                    onOpenGallery = { navController.navigate(StashRoute.GalleryDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) }
                )
            }

            composable<StashRoute.StudioDetail> { entry ->
                val route = entry.toRoute<StashRoute.StudioDetail>()
                StudioDetailScreen(
                    studioId = route.studioId,
                    onBack = { navController.popBackStack() },
                    onOpenScene = { navController.navigate(StashRoute.SceneDetail(it)) },
                    onOpenViewer = { navController.navigate(StashRoute.ImageViewer) },
                    onOpenGallery = { navController.navigate(StashRoute.GalleryDetail(it)) },
                    onOpenStudio = { navController.navigate(StashRoute.StudioDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) }
                )
            }

            composable<StashRoute.TagDetail> { entry ->
                val route = entry.toRoute<StashRoute.TagDetail>()
                TagDetailScreen(
                    tagId = route.tagId,
                    onBack = { navController.popBackStack() },
                    onOpenScene = { navController.navigate(StashRoute.SceneDetail(it)) },
                    onOpenViewer = { navController.navigate(StashRoute.ImageViewer) },
                    onOpenGallery = { navController.navigate(StashRoute.GalleryDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) }
                )
            }

            composable<StashRoute.GroupDetail> { entry ->
                val route = entry.toRoute<StashRoute.GroupDetail>()
                GroupDetailScreen(
                    groupId = route.groupId,
                    onBack = { navController.popBackStack() },
                    onOpenScene = { navController.navigate(StashRoute.SceneDetail(it)) },
                    onOpenStudio = { navController.navigate(StashRoute.StudioDetail(it)) },
                    onOpenTag = { navController.navigate(StashRoute.TagDetail(it)) },
                    onOpenGroup = { navController.navigate(StashRoute.GroupDetail(it)) }
                )
            }

            composable<StashRoute.Settings> {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onAddServer = { navController.navigate(StashRoute.ServerEditor(null)) },
                    onEditServer = { id -> navController.navigate(StashRoute.ServerEditor(id)) },
                    onOpenServerAdmin = { navController.navigate(StashRoute.ServerAdmin) }
                )
            }

            composable<StashRoute.ServerAdmin> {
                ServerAdminScreen(
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    if (showServerSwitcher) {
        ServerQuickSwitcherSheet(
            servers = servers,
            activeServerId = activeServer?.id,
            onSelectServer = viewModel::selectServer,
            onEditServer = { profile ->
                navController.navigate(StashRoute.ServerEditor(profile.id))
            },
            onAddServer = {
                navController.navigate(StashRoute.ServerEditor(null))
            },
            onDismiss = { showServerSwitcher = false }
        )
    }
}
