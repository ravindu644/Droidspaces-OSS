package com.droidspaces.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.unveilIn
import androidx.compose.animation.veilOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable as navComposable
import androidx.navigation.compose.rememberNavController
import com.droidspaces.app.service.LongOperation
import com.droidspaces.app.service.LongOperationService
import com.droidspaces.app.service.OperationPhase
import com.droidspaces.app.ui.component.rememberOperationNotificationGate
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.RootChecker
import com.droidspaces.app.util.RootStatus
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
import com.droidspaces.app.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import android.net.Uri
import android.os.SystemClock
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.droidspaces.app.ui.screen.JournaldScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every destination of the app. */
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
 *
 * When Android has killed the app meanwhile, the step comes back and what was entered does not.
 * The wizard then starts over, as nothing could be installed at the end of it.
 */
@Composable
private fun wizardScopedViewModel(
    navController: NavHostController,
    backStackEntry: NavBackStackEntry
): ContainerInstallationViewModel {
    val viewModel: ContainerInstallationViewModel = viewModel(
        remember(backStackEntry) {
            runCatching { navController.getBackStackEntry(Screen.ContainerName.route) }
                .getOrElse { backStackEntry }
        }
    )
    LaunchedEffect(viewModel) {
        if (viewModel.tarballUri == null) navController.popBackStack(Screen.ContainerName.route, false)
    }
    return viewModel
}

/**
 * One page back, but never past the first one, which would leave an empty screen: a page that is
 * still sliding away hears back once more.
 */
private fun NavHostController.back() {
    if (previousBackStackEntry != null) popBackStack()
}

/** Away for longer than this, somebody comes back to other containers than they left. */
private const val NEW_VISIT_MILLIS = 60_000L

/** These share one frame, so they fade into each other. */
private val setupRoutes = setOf(Screen.Welcome.route, Screen.RootCheck.route, Screen.Installation.route)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenSetupPages(): Boolean =
    initialState.destination.route in setupRoutes && targetState.destination.route in setupRoutes

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun DroidspacesNavigation(
    navController: NavHostController = rememberNavController(),
    onContentReady: () -> Unit = {},
    pendingShortcut: String? = null,
    onShortcutHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefsManager = remember { PreferencesManager.getInstance(context) }
    val operationGate = rememberOperationNotificationGate()

    // Tab requested by a launcher shortcut (Containers / Panel). Fed into
    // MainTabScreen, which scrolls the pager to it and clears the request.
    var requestedTab by remember { mutableStateOf<TabItem?>(null) }

    // Composed inside setContent, so the store owner is the activity and these outlive
    // every screen.
    val sharedContainerViewModel: ContainerViewModel = viewModel()
    val sharedAppStateViewModel: AppStateViewModel = viewModel()

    // The process outlives a visit, so without this the pages come back with what was true hours ago
    var leftAt by remember { mutableLongStateOf(Long.MAX_VALUE) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { leftAt = SystemClock.elapsedRealtime() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (SystemClock.elapsedRealtime() - leftAt > NEW_VISIT_MILLIS) sharedContainerViewModel.startVisit()
    }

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

    // Determine initial destination immediately (synchronous read). A denied root check restarts
    // the app, and comes back to that page and not to the welcome ones. Saved, as the back
    // stack that a new activity restores was built on it.
    val initialDestination = rememberSaveable {
        when {
            prefsManager.isSetupCompleted -> Screen.Home.route
            prefsManager.rootChecked -> Screen.RootCheck.route
            else -> Screen.Welcome.route
        }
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

    // A page slides in from the end over the one underneath, which drifts back by a quarter and
    // dims. Back plays the same the other way round.
    val slide = MaterialTheme.motionScheme.slowSpatialSpec<IntOffset>()
    val dim = MaterialTheme.motionScheme.slowEffectsSpec<Color>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val dimmed = MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)

    // A page. It paints its own background, as two of them lie on top of each other while one slides.
    // The one that is left takes no more touches, or a double tap opens or closes two. It takes no
    // transitions: the one pair on the NavHost is everybody's.
    fun NavGraphBuilder.composable(
        route: String,
        arguments: List<NamedNavArgument> = emptyList(),
        content: @Composable (NavBackStackEntry) -> Unit
    ) = navComposable(route, arguments) { entry ->
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(entry.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (navController.currentBackStackEntry?.id != entry.id) event.changes.forEach { it.consume() }
                    }
                }
            }
        ) { content(entry) }
    }

    NavHost(
        navController = navController,
        startDestination = initialDestination,
        enterTransition = {
            if (betweenSetupPages()) fadeIn(fade) else slideIntoContainer(SlideDirection.Start, slide)
        },
        exitTransition = {
            if (betweenSetupPages()) fadeOut(fade)
            else slideOutOfContainer(SlideDirection.Start, slide) { it / 4 } + veilOut(dim, dimmed)
        },
        popEnterTransition = {
            if (betweenSetupPages()) fadeIn(fade)
            else slideIntoContainer(SlideDirection.End, slide) { it / 4 } + unveilIn(dim, dimmed)
        },
        popExitTransition = {
            if (betweenSetupPages()) fadeOut(fade) else slideOutOfContainer(SlideDirection.End, slide)
        }
    ) {
        composable(Screen.Welcome.route) {
            WelcomeScreen(
                onNavigateToRootCheck = {
                    navController.navigate(Screen.RootCheck.route)
                }
            )
        }

        composable(Screen.RootCheck.route) {
            RootCheckScreen(
                rootStatus = rootStatus,
                onRootCheck = { status ->
                    rootStatus = status
                    prefsManager.rootChecked = true
                    // Opened from the card on Home, which goes by this
                    sharedAppStateViewModel.checkRootStatus()
                },
                // From Home it goes back there, where the card says what the backend needs next
                onNavigateToInstallation = {
                    if (prefsManager.isSetupCompleted) {
                        sharedAppStateViewModel.checkBackendStatus(force = true)
                        navController.back()
                    } else {
                        navController.navigate(Screen.Installation.route)
                    }
                },
                onSkip = {
                    if (prefsManager.isSetupCompleted) {
                        navController.back()
                    } else {
                        prefsManager.isSetupCompleted = true
                        navController.navigate(Screen.Home.route) {
                            popUpTo(initialDestination) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable(Screen.Installation.route) {
            // Read once: it turns true on the way out
            val isSetupCompleted = remember { prefsManager.isSetupCompleted }
            InstallationScreen(
                appStateViewModel = sharedAppStateViewModel,
                isSetupCompleted = isSetupCompleted,
                onInstallationComplete = {
                    prefsManager.isSetupCompleted = true

                    // Navigate to home with fromInstallation=true to trigger refresh
                    val isFromSetup = navController.previousBackStackEntry?.destination?.route == Screen.RootCheck.route
                    navController.navigate(Screen.Home.createRoute(fromInstallation = true)) {
                        if (isFromSetup) {
                            popUpTo(initialDestination) { inclusive = true }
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
            )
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
                onNavigateToRootCheck = {
                    navController.navigate(Screen.RootCheck.route)
                },
                onNavigateToRequirements = {
                    navController.navigate(Screen.Requirements.route)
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
                onBack = { navController.back() }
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
                    onClose = { navController.back() }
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
                onBack = { navController.back() }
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
                    navController.back()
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
                    navController.back()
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
                            operationGate { LongOperationService.start(ctx, LongOperation.Install(config, tarballUri)) }
                        },
                        onBack = {
                            navController.back()
                        }
                    )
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
                FullScreenLoading()
            } else {
                containerInfo?.let { container ->
                    EditContainerScreen(
                        container = container,
                        containerViewModel = containerViewModel,
                        onBack = {
                            navController.back()
                        },
                        onConvert = { toUnprivileged ->
                            operationGate { navigateWithBackend(Screen.ConvertContainer.createRoute(containerName, toUnprivileged)) }
                        }
                    )
                } ?: LaunchedEffect(Unit) {
                    navController.back()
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
                    navController.back()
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
                    navController.back()
                }
            )
        }

        composable(Screen.AutoBootPriority.route) {
            AutoBootPriorityScreen(
                containerViewModel = sharedContainerViewModel,
                onBack = {
                    navController.back()
                }
            )
        }

        composable(Screen.Requirements.route) {
            RequirementsScreen(
                appStateViewModel = sharedAppStateViewModel,
                onNavigateBack = {
                    navController.back()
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
                        navController.back()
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
                navController.back()
            }
        }

        composable(Screen.Systemd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            SystemdScreen(
                containerName = containerName,
                onNavigateBack = { navController.back() },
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
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.UnitDetail.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            UnitDetailScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.back() },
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
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.Procd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            ProcdScreen(
                containerName = containerName,
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.OpenRC.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            OpenRCScreen(
                containerName = containerName,
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.Runit.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            RunitScreen(
                containerName = containerName,
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.Console.route) { backStackEntry ->
            ContainerConsoleScreen(
                containerName = backStackEntry.arguments?.getString("containerName") ?: "",
                onNavigateBack = { navController.back() }
            )
        }

        composable(Screen.Terminal.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            ContainerTerminalScreen(
                containerName = containerName,
                onNavigateBack = {
                    navController.back()
                    sharedContainerViewModel.refresh()
                }
            )
        }
    }
}
