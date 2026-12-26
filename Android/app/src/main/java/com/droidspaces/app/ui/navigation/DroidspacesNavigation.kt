package com.droidspaces.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.droidspaces.app.service.LongOperation
import com.droidspaces.app.service.LongOperationService
import com.droidspaces.app.service.OperationPhase
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.RootChecker
import com.droidspaces.app.util.RootStatus
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.AnimationUtils
import com.droidspaces.app.ui.screen.InstallationScreen
import com.droidspaces.app.ui.screen.MainTabScreen
import com.droidspaces.app.ui.screen.TabItem
import com.droidspaces.app.ui.screen.RootCheckScreen
import com.droidspaces.app.ui.screen.SettingsScreen
import com.droidspaces.app.ui.screen.RequirementsScreen
import com.droidspaces.app.ui.screen.AutoBootPriorityScreen
import com.droidspaces.app.ui.screen.TerminalAppearanceScreen
import com.droidspaces.app.ui.screen.WelcomeScreen
import com.droidspaces.app.ui.screen.ContainerNameScreen
import com.droidspaces.app.ui.screen.ContainerTypeScreen
import com.droidspaces.app.ui.screen.RecommendedConfigScreen
import com.droidspaces.app.ui.screen.SparseImageConfigScreen
import com.droidspaces.app.ui.screen.ContainerConfigScreen
import com.droidspaces.app.ui.screen.InstallationSummaryScreen
import com.droidspaces.app.ui.screen.OperationPage
import com.droidspaces.app.ui.screen.EditContainerScreen
import com.droidspaces.app.ui.screen.ContainerDetailsScreen
import com.droidspaces.app.ui.screen.SystemdScreen
import com.droidspaces.app.ui.screen.UnitDetailScreen
import com.droidspaces.app.ui.screen.OverrideEditorScreen
import com.droidspaces.app.ui.screen.ProcdScreen
import com.droidspaces.app.ui.screen.OpenRCScreen
import com.droidspaces.app.ui.screen.RunitScreen
import com.droidspaces.app.ui.screen.ContainerConsoleScreen
import com.droidspaces.app.ui.screen.ContainerTerminalScreen
import com.droidspaces.app.ui.viewmodel.ContainerInstallationViewModel
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.FilePickerUtils
import com.droidspaces.app.ui.util.FullScreenLoading
import com.droidspaces.app.ui.util.LoadingSize
import com.droidspaces.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.droidspaces.app.ui.screen.JournaldScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sealed class representing all navigation destinations.
 * Simplified to remove skipRefresh parameter - state is now managed by ViewModel.
 */
sealed class Screen(val route: String) {
    data object Welcome : Screen("welcome")
    data object RootCheck : Screen("rootcheck")
    data object Installation : Screen("installation")
    data object Home : Screen("home?fromInstallation={fromInstallation}") {
        fun createRoute(fromInstallation: Boolean = false) = "home?fromInstallation=$fromInstallation"
    }
    data object Settings : Screen("settings")
    data object Requirements : Screen("requirements")
    data object AutoBootPriority : Screen("auto_boot_priority")
    data object TerminalAppearance : Screen("terminal_appearance")

    // Container installation wizard screens
    data object ContainerName : Screen("container_name/{tarballUri}") {
        fun createRoute(tarballUri: String) = "container_name/${Uri.encode(tarballUri)}"
    }
    data object ContainerType : Screen("container_type")
    data object SparseImageConfig : Screen("sparse_image_config")
    data object ContainerNameAfterNote : Screen("container_name_after_note")
    data object ContainerConfig : Screen("container_config")
    data object InstallationSummary : Screen("installation_summary")

    // The one page of every long operation
    data object Operation : Screen("operation")

    // Container editing screen
    data object EditContainer : Screen("edit_container/{containerName}") {
        fun createRoute(containerName: String) = "edit_container/${Uri.encode(containerName)}"
    }
    data object ConvertContainer : Screen("convert_container/{containerName}/{to}") {
        fun createRoute(containerName: String, toUnprivileged: Boolean) =
            "convert_container/${Uri.encode(containerName)}/${if (toUnprivileged) "unprivileged" else "privileged"}"
    }

    // Container management screens
    data object ContainerDetails : Screen("container_details/{containerName}") {
        fun createRoute(containerName: String) = "container_details/${Uri.encode(containerName)}"
    }
    data object Systemd : Screen("systemd/{containerName}") {
        fun createRoute(containerName: String) = "systemd/${Uri.encode(containerName)}"
    }
    data object JournaldDump : Screen("journald-dump/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "journald-dump/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object UnitDetail : Screen("unit-detail/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "unit-detail/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object OverrideEditor : Screen("unit-override/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "unit-override/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object Procd : Screen("procd/{containerName}") {
        fun createRoute(containerName: String) = "procd/${Uri.encode(containerName)}"
    }
    data object OpenRC : Screen("openrc/{containerName}") {
        fun createRoute(containerName: String) = "openrc/${Uri.encode(containerName)}"
    }
    data object Runit : Screen("runit/{containerName}") {
        fun createRoute(containerName: String) = "runit/${Uri.encode(containerName)}"
    }

    data object Console : Screen("console/{containerName}") {
        fun createRoute(containerName: String) = "console/${Uri.encode(containerName)}"
    }
    data object Terminal : Screen("terminal/{containerName}") {
        fun createRoute(containerName: String) = "terminal/${Uri.encode(containerName)}"
    }
}

/**
 * Resolve the install-wizard [ContainerInstallationViewModel] scoped to the first
 * wizard screen's back-stack entry (so all wizard steps share one instance),
 * falling back to the current entry if that route isn't on the stack.
 */
@Composable
private fun wizardScopedViewModel(
    navController: NavHostController,
    backStackEntry: NavBackStackEntry
): ContainerInstallationViewModel = viewModel(
    remember(backStackEntry) {
        runCatching { navController.getBackStackEntry(Screen.ContainerName.route) }
            .getOrElse { backStackEntry }
    }
)

@Composable
fun DroidspacesNavigation(
    navController: NavHostController = rememberNavController(),
    onContentReady: () -> Unit = {},
    pendingShortcut: String? = null,
    onShortcutHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefsManager = remember { PreferencesManager.getInstance(context) }

    // Tab requested by a launcher shortcut (Containers / Panel). Fed into
    // MainTabScreen, which scrolls the pager to it and clears the request.
    var requestedTab by remember { mutableStateOf<TabItem?>(null) }

    // Composed inside setContent, so the store owner is the activity and these outlive
    // every screen.
    val sharedContainerViewModel: ContainerViewModel = viewModel()
    val sharedAppStateViewModel: AppStateViewModel = viewModel()

    // The installer and the converter run on this APK's backend. Until it is in place they
    // go through the backend installer, which goes on to where the user was heading.
    var routeAfterBackend by rememberSaveable { mutableStateOf<String?>(null) }
    fun navigateWithBackend(route: String, builder: NavOptionsBuilder.() -> Unit = {}) {
        if (sharedAppStateViewModel.needsBackendUpdate) {
            routeAfterBackend = route
            navController.navigate(Screen.Installation.route, builder)
        } else {
            navController.navigate(route, builder)
        }
    }

    // Determine initial destination immediately (synchronous read)
    val initialDestination = remember(prefsManager) {
        if (prefsManager.isSetupCompleted) Screen.Home.route else Screen.Welcome.route
    }

    var rootStatus by remember { mutableStateOf<RootStatus?>(null) }

    // Signal content ready and check root in background if needed
    LaunchedEffect(Unit) {
        onContentReady()
        if (prefsManager.isSetupCompleted && prefsManager.rootChecked) {
            launch(Dispatchers.IO) {
                rootStatus = RootChecker.checkRootAccess()
            }
        }
    }

    // A long operation covers everything until its page is closed, wherever it was started. The
    // list is read again when it ends, so that it is current by the time that happens.
    val operation by LongOperationService.state.collectAsState()
    LaunchedEffect(operation == null) {
        if (operation != null && navController.currentDestination?.route != Screen.Operation.route) {
            navController.navigate(Screen.Operation.route) { popUpTo(Screen.Home.route) }
        }
    }
    LaunchedEffect(operation?.phase) {
        if (operation != null && operation?.phase != OperationPhase.RUNNING) sharedContainerViewModel.fetchContainerList()
    }

    // Route a launcher long-press shortcut to its destination. Containers/Panel
    // select a tab on the (reused) Home screen; Settings is pushed on top of it.
    // Ignored until onboarding is complete so we never deep-link past setup, and over a long
    // operation, which nobody leaves.
    LaunchedEffect(pendingShortcut) {
        val shortcut = pendingShortcut ?: return@LaunchedEffect
        if (prefsManager.isSetupCompleted && operation == null) {
            when {
                // Tap on a "download complete" notification, carries the tarball's URI
                shortcut.startsWith("install:") -> navigateWithBackend(
                    Screen.ContainerName.createRoute(shortcut.removePrefix("install:"))
                ) {
                    popUpTo(Screen.Home.route) { inclusive = false }
                    launchSingleTop = true
                }
                shortcut == "settings" -> navController.navigate(Screen.Settings.route) {
                    popUpTo(Screen.Home.route) { inclusive = false }
                    launchSingleTop = true
                }
                shortcut == "containers" || shortcut == "panel" -> {
                    requestedTab =
                        if (shortcut == "containers") TabItem.Containers else TabItem.ControlPanel
                    navController.navigate(Screen.Home.createRoute()) {
                        popUpTo(Screen.Home.route) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }
        }
        onShortcutHandled()
    }

    // The NavHost default: a 200 ms fade both ways. Pop transitions follow these too.
    val defaultEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        fadeIn(animationSpec = AnimationUtils.fastSpec())
    }
    val defaultExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        fadeOut(animationSpec = AnimationUtils.fastSpec())
    }

    val setupEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        fadeIn(animationSpec = AnimationUtils.mediumSpec())
    }
    val setupExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        fadeOut(animationSpec = AnimationUtils.mediumSpec())
    }

    // Home grows in over a finished installer, backend or container, so landing there
    // reads as arriving somewhere rather than the installer being torn away.
    val installers = setOf(Screen.Installation.route, Screen.Operation.route)
    val homeEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (initialState.destination.route in installers) {
            scaleIn(initialScale = 0.9f, animationSpec = AnimationUtils.mediumSpec()) +
                fadeIn(animationSpec = AnimationUtils.mediumSpec())
        } else {
            fadeIn(animationSpec = AnimationUtils.fastSpec())
        }
    }

    NavHost(
        navController = navController,
        startDestination = initialDestination,
        enterTransition = defaultEnterTransition,
        exitTransition = defaultExitTransition
    ) {
        composable(
            route = Screen.Welcome.route,
            enterTransition = setupEnterTransition,
            exitTransition = setupExitTransition
        ) {
            WelcomeScreen(
                onNavigateToRootCheck = {
                    navController.navigate(Screen.RootCheck.route)
                }
            )
        }

        composable(
            route = Screen.RootCheck.route,
            enterTransition = setupEnterTransition,
            exitTransition = setupExitTransition
        ) {
            RootCheckScreen(
                rootStatus = rootStatus,
                onRootCheck = { status ->
                    rootStatus = status
                    prefsManager.rootChecked = true
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onSkip = {
                    prefsManager.isSetupCompleted = true
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Welcome.route) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Screen.Installation.route,
            enterTransition = setupEnterTransition,
            // Home scales in over this screen, so the result hero has to be gone before
            // the new screen has settled or the two cross-paint; the fast spec does that.
            exitTransition = { fadeOut(animationSpec = AnimationUtils.fastSpec()) }
        ) {
            InstallationScreen(
                appStateViewModel = sharedAppStateViewModel,
                onInstallationComplete = {
                    prefsManager.isSetupCompleted = true

                    // Navigate to home with fromInstallation=true to trigger refresh
                    val isFromSetup = navController.previousBackStackEntry?.destination?.route == Screen.RootCheck.route
                    navController.navigate(Screen.Home.createRoute(fromInstallation = true)) {
                        if (isFromSetup) {
                            popUpTo(Screen.Welcome.route) { inclusive = true }
                        } else {
                            popUpTo(Screen.Home.route) { inclusive = true }
                        }
                    }
                    // After a failure Home says what is wrong
                    routeAfterBackend?.let { if (!sharedAppStateViewModel.needsBackendUpdate) navController.navigate(it) }
                    routeAfterBackend = null
                }
            )
        }

        composable(
            route = Screen.Home.route,
            arguments = listOf(
                navArgument("fromInstallation") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            ),
            enterTransition = homeEnterTransition,
            popEnterTransition = homeEnterTransition,
        ) { backStackEntry ->
            val fromInstallation = backStackEntry.arguments?.getBoolean("fromInstallation") ?: false

            MainTabScreen(
                appStateViewModel = sharedAppStateViewModel,
                containerViewModel = sharedContainerViewModel,
                // skipInitialRefresh=false when fromInstallation=true (invert the logic)
                skipInitialRefresh = !fromInstallation,
                requestedTab = requestedTab,
                onRequestedTabConsumed = { requestedTab = null },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onNavigateToContainerInstallation = { uri ->
                    navigateWithBackend(Screen.ContainerName.createRoute(uri.toString()))
                },
                onNavigateToEditContainer = { containerName ->
                    navController.navigate(Screen.EditContainer.createRoute(containerName))
                },
                onNavigateToContainerDetails = { containerName ->
                    navController.navigate(Screen.ContainerDetails.createRoute(containerName))
                },
                onNavigateToTerminal = { containerName ->
                    navController.navigate(Screen.Terminal.createRoute(containerName))
                }
            )
        }

        // Container installation wizard screens. The first one is the name, or the note about settings
        // that came with the archive, which puts the name on a page of its own.
        val namePage: @Composable (ContainerInstallationViewModel, Boolean) -> Unit = { viewModel, first ->
            ContainerNameScreen(
                initialName = viewModel.containerName,
                initialHostname = viewModel.hostname,
                recommendationNotice = viewModel.recommendationNotice,
                existingContainerNames = sharedContainerViewModel.containerList.map { it.name },
                close = first,
                onNext = { name, hostname ->
                    viewModel.setName(name, hostname)
                    navController.navigate(Screen.ContainerType.route)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.ContainerName.route) { backStackEntry ->
            val viewModel: ContainerInstallationViewModel = viewModel(backStackEntry)
            val tarballUriString = backStackEntry.arguments?.getString("tarballUri") ?: ""
            val tarballUri = Uri.parse(tarballUriString)

            LaunchedEffect(tarballUri) {
                viewModel.setTarball(context, tarballUri)
            }

            // ContainerNameScreen only reads its initial values once, so hold it until
            // the archive has been checked for settings to prefill.
            if (viewModel.readingRecommendation) {
                FullScreenLoading(context.getString(R.string.rootfs_config_loading))
            } else if (viewModel.recommendationLoaded) {
                RecommendedConfigScreen(
                    onNext = { navController.navigate(Screen.ContainerNameAfterNote.route) },
                    onClose = { navController.popBackStack() }
                )
            } else {
                namePage(viewModel, true)
            }
        }

        composable(Screen.ContainerNameAfterNote.route) { backStackEntry ->
            namePage(wizardScopedViewModel(navController, backStackEntry), false)
        }

        composable(Screen.ContainerType.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)

            ContainerTypeScreen(
                containerName = viewModel.containerName,
                initialUnprivileged = viewModel.configState.unprivileged,
                onNext = { unprivileged ->
                    viewModel.setUnprivileged(unprivileged)
                    navController.navigate(Screen.ContainerConfig.route)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.ContainerConfig.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)

            ContainerConfigScreen(
                initialState = viewModel.configState,
                containerName = viewModel.containerName,
                installedContainers = sharedContainerViewModel.containerList,
                onNext = { state ->
                    viewModel.setConfig(state)
                    navController.navigate(Screen.SparseImageConfig.route)
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.SparseImageConfig.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)

            SparseImageConfigScreen(
                initialUseSparseImage = viewModel.useSparseImage,
                initialSizeGB = viewModel.sparseImageSizeGB,
                initialStorageDir = viewModel.storageDir,
                unprivileged = viewModel.configState.unprivileged,
                onNext = { useSparseImage, sizeGB, storageDir ->
                    viewModel.setSparseImageConfig(useSparseImage, sizeGB, storageDir)
                    navController.navigate(Screen.InstallationSummary.route)
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.InstallationSummary.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)
            val config = viewModel.buildConfig()
            val tarballUri = viewModel.tarballUri
            val ctx = LocalContext.current

            if (config != null && tarballUri != null) {
                // Extract filename from URI using FilePickerUtils (handles recent files properly)
                var tarballName by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(tarballUri) {
                    tarballName = FilePickerUtils.getFileName(ctx, tarballUri) ?: "container.tar.gz"
                }

                // Show loading while extracting filename
                if (tarballName == null) {
                    FullScreenLoading()
                } else {
                    InstallationSummaryScreen(
                        config = config,
                        tarballName = tarballName!!,
                        onInstall = {
                            LongOperationService.start(ctx, LongOperation.Install(config, tarballUri))
                        },
                        onBack = {
                            navController.popBackStack()
                        }
                    )
                }
            } else {
                // Error state - navigate back
                LaunchedEffect(Unit) {
                    navController.popBackStack(Screen.Home.route, false)
                }
            }
        }

        composable(Screen.Operation.route) {
            // What it showed last, for its way out: the state is gone by then
            var shown by remember { mutableStateOf(operation) }
            LaunchedEffect(operation) { operation?.let { shown = it } }
            shown?.let { state ->
                OperationPage(
                    state = operation ?: state,
                    logs = LongOperationService.logs,
                    onClose = {
                        navController.popBackStack(Screen.Home.route, false)
                        LongOperationService.clear()
                    }
                )
            } ?: LaunchedEffect(Unit) {
                navController.popBackStack(Screen.Home.route, false)
            }
        }

        composable(Screen.EditContainer.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            // Use shared ViewModel to ensure updates are reflected in other screens
            val containerViewModel: ContainerViewModel = sharedContainerViewModel

            var containerInfo by remember { mutableStateOf<com.droidspaces.app.util.ContainerInfo?>(null) }
            var isLoading by remember { mutableStateOf(true) }

            LaunchedEffect(containerName) {
                isLoading = true
                containerInfo = withContext(Dispatchers.IO) {
                    // No answer from the backend leaves the screen, like a container that is gone
                    try { ContainerManager.getContainerInfo(containerName) } catch (e: java.io.IOException) { null }
                }
                isLoading = false
            }

            if (isLoading) {
                FullScreenLoading(size = LoadingSize.Small)
            } else {
                containerInfo?.let { container ->
                    EditContainerScreen(
                        container = container,
                        containerViewModel = containerViewModel,
                        onBack = {
                            navController.popBackStack()
                        },
                        onConvert = { toUnprivileged ->
                            navigateWithBackend(Screen.ConvertContainer.createRoute(containerName, toUnprivileged))
                        }
                    )
                } ?: LaunchedEffect(Unit) {
                    navController.popBackStack()
                }
            }
        }

        composable(Screen.ConvertContainer.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val toUnprivileged = backStackEntry.arguments?.getString("to") == "unprivileged"
            // A stop on the way to the page of the operation, for navigateWithBackend: the backend
            // may have to be updated first
            LaunchedEffect(Unit) { LongOperationService.start(context, LongOperation.Convert(containerName, toUnprivileged)) }
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                appStateViewModel = sharedAppStateViewModel,
                onBack = {
                    // Simply pop back - no refresh needed (ViewModel preserves state)
                    navController.popBackStack()
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onNavigateToRequirements = {
                    navController.navigate(Screen.Requirements.route)
                },
                onNavigateToAutoBootPriority = {
                    navController.navigate(Screen.AutoBootPriority.route)
                },
                onNavigateToTerminalAppearance = {
                    navController.navigate(Screen.TerminalAppearance.route)
                }
            )
        }

        composable(Screen.TerminalAppearance.route) {
            TerminalAppearanceScreen(
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.AutoBootPriority.route) {
            AutoBootPriorityScreen(
                containerViewModel = sharedContainerViewModel,
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.Requirements.route) {
            RequirementsScreen(
                appStateViewModel = sharedAppStateViewModel,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.ContainerDetails.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            // Use shared ViewModel to ensure we see updated details
            val containerViewModel: ContainerViewModel = sharedContainerViewModel
            val container = containerViewModel.containerList.find { it.name == containerName }

            container?.let {
                ContainerDetailsScreen(
                    container = it,
                    onNavigateBack = {
                        navController.popBackStack()
                        sharedContainerViewModel.refresh()
                    },
                    onNavigateToServices = { initSystem ->
                        when (initSystem) {
                            com.droidspaces.app.ui.screen.InitSystem.SYSTEMD ->
                                navController.navigate(Screen.Systemd.createRoute(containerName))
                            com.droidspaces.app.ui.screen.InitSystem.PROCD ->
                                navController.navigate(Screen.Procd.createRoute(containerName))
                            com.droidspaces.app.ui.screen.InitSystem.OPENRC ->
                                navController.navigate(Screen.OpenRC.createRoute(containerName))
                            com.droidspaces.app.ui.screen.InitSystem.RUNIT ->
                                navController.navigate(Screen.Runit.createRoute(containerName))
                        }
                    },
                    onNavigateToConsole = {
                        navController.navigate(Screen.Console.createRoute(containerName))
                    },
                    onNavigateToTerminal = {
                        navController.navigate(Screen.Terminal.createRoute(containerName))
                    }
                )
            } ?: LaunchedEffect(Unit) {
                navController.popBackStack()
            }
        }

        composable(Screen.Systemd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            SystemdScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() },
                onInspectUnit = { unitName -> navController.navigate(Screen.UnitDetail.createRoute(containerName, unitName)) },
                onEditOverride = { unitName -> navController.navigate(Screen.OverrideEditor.createRoute(containerName, unitName)) },
                onViewLogs = { unitName -> navController.navigate(Screen.JournaldDump.createRoute(containerName, unitName)) }
            )
        }

        composable(Screen.JournaldDump.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            JournaldScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.UnitDetail.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            UnitDetailScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() },
                onEditOverride = { navController.navigate(Screen.OverrideEditor.createRoute(containerName, unitName)) },
                onViewLogs = { navController.navigate(Screen.JournaldDump.createRoute(containerName, unitName)) }
            )
        }

        composable(Screen.OverrideEditor.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            OverrideEditorScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Procd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            ProcdScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.OpenRC.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            OpenRCScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Runit.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            RunitScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Console.route) { backStackEntry ->
            ContainerConsoleScreen(
                containerName = backStackEntry.arguments?.getString("containerName") ?: "",
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Terminal.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            ContainerTerminalScreen(
                containerName = containerName,
                onNavigateBack = {
                    navController.popBackStack()
                    sharedContainerViewModel.refresh()
                }
            )
        }
    }
}
