package com.droidspaces.app.ui.screen

import android.net.Uri
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.AppUpdateCard
import com.droidspaces.app.ui.component.DroidspacesStatus
import com.droidspaces.app.ui.component.DroidspacesStatusCard
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.GroupGap
import com.droidspaces.app.ui.component.NavRow
import com.droidspaces.app.ui.component.PullToRefreshWrapper
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.SystemInfoCard
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.isShortHeight
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import com.droidspaces.app.ui.viewmodel.BackendUpdate
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.util.AppUpdateInfo
import com.droidspaces.app.util.DroidspacesBackendStatus
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.SystemInfoManager
import com.droidspaces.app.util.openUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// The state card fades to its new face with the slow effects spring, which is at rest well before this
private const val STATE_CARD_SETTLES_MS = 600L

private const val EASTER_EGG_URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

enum class TabItem(val titleResId: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home(R.string.home_title, Icons.Outlined.Home, Icons.Filled.Home),
    Containers(R.string.containers, DsIcons.Logo, DsIcons.Logo),
    ControlPanel(R.string.panel, Icons.Outlined.Dashboard, Icons.Filled.Dashboard)
}

/**
 * Backend is only checked on:
 * 1. Cold app start
 * 2. Pull-to-refresh
 * 3. Post-installation (when returning from installation flow)
 */
@Composable
fun MainTabScreen(
    appStateViewModel: AppStateViewModel,
    containerViewModel: ContainerViewModel,
    skipInitialRefresh: Boolean = false,
    requestedTab: TabItem? = null,
    onRequestedTabConsumed: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToInstallation: () -> Unit = {},
    onNavigateToRootCheck: () -> Unit = {},
    onNavigateToRequirements: () -> Unit = {},
    onNavigateToContainerInstallation: (Uri) -> Unit = {},
    onNavigateToEditContainer: (String) -> Unit = {},
    onNavigateToContainerDetails: (String) -> Unit = {},
    onNavigateToTerminal: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val tabs = TabItem.entries
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })

    // Read once here and handed down as a Boolean, so Home, Containers and the
    // Panel can never disagree. Unknown counts as supported until the probe lands.
    val caps by HostCapabilities.state.collectAsState()
    val isKernelSupported = caps?.requirementsMet != false

    // A tap fades the old tab out, jumps, and fades the new one in, so nothing slides past the tabs
    // between. The bar shows the tapped tab at once. A swipe has none of this: the page follows the finger.
    var tappedTab by remember { mutableStateOf<TabItem?>(null) }
    val selectedTab = tappedTab ?: tabs[pagerState.currentPage]
    val tabAlpha = remember { Animatable(1f) }
    val tabScale = remember { Animatable(1f) }
    val motion = MaterialTheme.motionScheme
    val lists = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    LaunchedEffect(tappedTab) {
        val tab = tappedTab
        if (tab != null) {
            tabAlpha.animateTo(0f, motion.fastEffectsSpec())
            lists[tab.ordinal].toTop()
            try {
                pagerState.scrollToPage(tab.ordinal)
            } finally {
                // Also when a finger on the pager won over the jump, or the screen would stay empty.
                // A newer tap keeps its own tab.
                if (tappedTab == tab) tappedTab = null
            }
        } else if (tabAlpha.value < 1f) {
            tabScale.snapTo(0.97f)
            launch { tabScale.animateTo(1f, motion.defaultSpatialSpec()) }
            tabAlpha.animateTo(1f, motion.defaultEffectsSpec())
        }
    }
    // A tab starts at the top again. It goes there once it is out of sight and the new one stands,
    // so nobody sees it and it takes no time from the fade. A page opened over the tabs changes nothing.
    LaunchedEffect(Unit) {
        snapshotFlow { pagerState.settledPage.takeIf { tappedTab == null && tabAlpha.value == 1f && !pagerState.isScrollInProgress } }
            .filterNotNull()
            .collect { open -> lists.forEachIndexed { i, list -> if (i != open) list.toTop() } }
    }
    fun openTab(tab: TabItem) {
        if (tab != selectedTab) tappedTab = tab
    }

    // All three tabs stay composed, or a tap builds a whole one in the middle of its fade. The two out of
    // sight wait until this page has slid in, whose first frame would otherwise have to build all of them.
    var composedAhead by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.withResumed {}
        // Not while the state card turns, nor while it changes its face afterwards: building a tab takes
        // the frames that motion needs, and on the first start after an update, when nothing is compiled
        // yet, it takes a second of them
        if (appStateViewModel.backendUpdate == BackendUpdate.Running) {
            snapshotFlow { appStateViewModel.backendUpdate }.first { it != BackendUpdate.Running }
            delay(STATE_CARD_SETTLES_MS)
        }
        while (composedAhead < tabs.lastIndex) {
            composedAhead++
            withFrameNanos {}
        }
    }

    // Jump to the tab requested by a launcher shortcut, then clear the request.
    LaunchedEffect(requestedTab) {
        val target = requestedTab ?: return@LaunchedEffect
        pagerState.scrollToPage(target.ordinal)
        onRequestedTabConsumed()
    }

    // Handle back press - return to Home tab if not already there
    BackHandler(enabled = selectedTab != TabItem.Home) {
        openTab(TabItem.Home)
    }

    // The process that did the initial load. Saved, as Home is composed anew after every page over
    // it. Not a plain flag: Android brings the page of a killed app back with what was saved, and
    // the new process has checked nothing yet
    var loadedBy by rememberSaveable { mutableIntStateOf(0) }

    // Initial setup - only runs ONCE per app session
    // DO NOT use loadedBy as a key, because changing it cancels the effect!
    LaunchedEffect(skipInitialRefresh) {
        if (loadedBy != Process.myPid()) {
            loadedBy = Process.myPid()

            if (!skipInitialRefresh) {
                // Post-installation: reset and force refresh
                appStateViewModel.resetForPostInstallation()
            }

            // Always force check on initial boot
            appStateViewModel.checkBackendStatus(force = true)

            // Proactive recovery on first launch: Always run scan if backend available
            if (appStateViewModel.isBackendAvailable) {
                containerViewModel.scan(showIndicator = true)
            } else {
                // If not available immediately, ensure we fetch when it does become available
                containerViewModel.fetchContainerList()
            }
        }
    }

    // Fetch containers when backend BECOMES available or evaluates to true
    LaunchedEffect(appStateViewModel.isBackendAvailable) {
        if (appStateViewModel.isBackendAvailable) {
            // Re-probe only after a reboot or a backend update, the cache covers the rest.
            HostCapabilities.refreshIfStale(context)
            // Because scan might be running, fetchContainerList is safe because it only
            // cancels previous fetch jobs, and runs concurrently (which is fine, UI populates fast).
            // We only trigger this if it's currently empty, to avoid double-fetching if scan succeeded,
            // or just always run it since it's cheap and ensures sync.
            if (containerViewModel.containerList.isEmpty()) {
                containerViewModel.fetchContainerList()
            }
        }
    }

    val backendUpdate = appStateViewModel.backendUpdate
    val droidspacesStatus = when {
        !appStateViewModel.isRootAvailable -> DroidspacesStatus.NoRoot
        backendUpdate == BackendUpdate.Running -> DroidspacesStatus.Updating
        else -> when (appStateViewModel.backendStatus) {
            DroidspacesBackendStatus.Checking -> DroidspacesStatus.Checking
            DroidspacesBackendStatus.NotInstalled -> DroidspacesStatus.NotInstalled
            DroidspacesBackendStatus.Damaged -> DroidspacesStatus.Damaged
            // A backend that differs with no failed update behind it was put there by hand, and is left alone
            DroidspacesBackendStatus.Available, DroidspacesBackendStatus.UpdateAvailable -> when {
                backendUpdate == BackendUpdate.Failed -> DroidspacesStatus.UpdateFailed
                !isKernelSupported -> DroidspacesStatus.KernelUnsupported
                backendUpdate == BackendUpdate.Done && appStateViewModel.installRebootRecommended -> DroidspacesStatus.RestartRecommended
                backendUpdate == BackendUpdate.Done -> DroidspacesStatus.Updated
                else -> DroidspacesStatus.Ready
            }
        }
    }
    val isBackendAvailable = appStateViewModel.isBackendAvailable
    val containerCount = containerViewModel.containerCount
    val runningCount = containerViewModel.runningCount

    /**
     * Combined refresh function for pull-to-refresh.
     * Refreshes both backend status and container list with specialized logic per tab.
     */
    suspend fun performRefresh(tab: TabItem) {
        // Check root status first (in case user denied root access)
        appStateViewModel.checkRootStatus()
        // Then refresh backend status
        appStateViewModel.checkBackendStatus(force = true)
        // Force refresh droidspaces version to get latest after backend updates
        if (appStateViewModel.isBackendAvailable) {
            SystemInfoManager.getDroidspacesVersion(context, force = true)
            SystemInfoManager.getBackendMode(context, force = true)
            HostCapabilities.refresh(context)

            when (tab) {
                TabItem.Home, TabItem.Containers -> {
                    // Home/Containers: Always run a full scan on refresh for maximum visibility
                    containerViewModel.scan(showIndicator = true)
                }
                TabItem.ControlPanel -> {
                    // Control Panel: snappy refresh, but background recovery
                    // No answer from the backend: the list on screen stands
                    if (!containerViewModel.reload()) return

                    if (containerViewModel.containerList.none { it.isRunning }) {
                        // Metadata missing for running containers? attempt foreground recovery
                        containerViewModel.scan(showIndicator = true)
                    } else {
                        // Running containers found, so scan in background silently to catch orphans
                        scope.launch {
                            containerViewModel.scan(showIndicator = false)
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            DsTopBar(
                // Home carries the name of the app
                title = context.getString(if (selectedTab == TabItem.Home) R.string.app_name else selectedTab.titleResId),
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = context.getString(R.string.settings))
                    }
                }
            )
        },
        bottomBar = {
            MainBottomBar(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    openTab(tab)
                }
            )
        },
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        // The tabs draw under the bar, so anything pinned to their bottom edge offsets by its
        // measured height. A fixed dp guess fits gesture nav and lands behind the bar on
        // three-button nav, whose 48dp inset is much taller.
        val bottomBarHeight = innerPadding.calculateBottomPadding()
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .graphicsLayer {
                    alpha = tabAlpha.value
                    scaleX = tabScale.value
                    scaleY = tabScale.value
                },
            beyondViewportPageCount = composedAhead
        ) { page ->
            when (tabs[page]) {
                TabItem.Home -> {
                    HomeTabContent(
                        appUpdate = appStateViewModel.appUpdate,
                        droidspacesStatus = droidspacesStatus,
                        // The counts lead to the other tabs, so they hide when those tabs
                        // would only show the root or kernel state
                        showCounts = appStateViewModel.isRootAvailable && isKernelSupported,
                        onNavigateToInstallation = onNavigateToInstallation,
                        onNavigateToRootCheck = onNavigateToRootCheck,
                        onNavigateToRequirements = onNavigateToRequirements,
                        onNavigateToContainers = { openTab(TabItem.Containers) },
                        onNavigateToControlPanel = { openTab(TabItem.ControlPanel) },
                        containerCount = containerCount,
                        runningCount = runningCount,
                        onRefresh = { performRefresh(TabItem.Home) },
                        bottomBarInset = bottomBarHeight,
                        listState = lists[page]
                    )
                }

                TabItem.Containers -> {
                    PullToRefreshWrapper(onRefresh = { performRefresh(TabItem.Containers) }) {
                        ContainersScreen(
                            isVisible = selectedTab == TabItem.Containers,
                            isBackendAvailable = isBackendAvailable,
                            isRootAvailable = appStateViewModel.isRootAvailable,
                            isKernelSupported = isKernelSupported,
                            onNavigateToInstallation = onNavigateToContainerInstallation,
                            onNavigateToEditContainer = onNavigateToEditContainer,
                            onNavigateToContainerDetails = onNavigateToContainerDetails,
                            containerViewModel = containerViewModel,
                            bottomBarInset = bottomBarHeight,
                            listState = lists[page]
                        )
                    }
                }

                TabItem.ControlPanel -> {
                    PullToRefreshWrapper(onRefresh = { performRefresh(TabItem.ControlPanel) }) {
                        ControlPanelScreen(
                            isVisible = selectedTab == TabItem.ControlPanel,
                            isBackendAvailable = isBackendAvailable,
                            isRootAvailable = appStateViewModel.isRootAvailable,
                            isKernelSupported = isKernelSupported,
                            containerViewModel = containerViewModel,
                            onNavigateToContainerDetails = onNavigateToContainerDetails,
                            onNavigateToTerminal = onNavigateToTerminal,
                            bottomBarInset = bottomBarHeight,
                            listState = lists[page]
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListState.toTop() {
    if (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0) requestScrollToItem(0)
}

@Composable
private fun HomeTabContent(
    appUpdate: AppUpdateInfo?,
    droidspacesStatus: DroidspacesStatus,
    showCounts: Boolean,
    onNavigateToInstallation: () -> Unit,
    onNavigateToRootCheck: () -> Unit,
    onNavigateToRequirements: () -> Unit,
    onNavigateToContainers: () -> Unit,
    onNavigateToControlPanel: () -> Unit,
    containerCount: Int,
    runningCount: Int,
    onRefresh: suspend () -> Unit,
    bottomBarInset: Dp,
    listState: LazyListState
) {
    val context = LocalContext.current

    // Goes up after every pull, so the cards read their facts again
    var refreshTrigger by remember { mutableStateOf(0) }

    // Taps on a healthy status card do nothing useful, so count them for the
    // easter egg. Reset whenever the backend state changes so a tap that was
    // meant for the installer never lands on YouTube instead.
    var idleTaps by remember(droidspacesStatus) { mutableStateOf(0) }

    PullToRefreshWrapper(
        onRefresh = {
            onRefresh()
            refreshTrigger++
        }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomBarInset)
        ) {
            item {
                DroidspacesStatusCard(status = droidspacesStatus, refreshTrigger = refreshTrigger) {
                    when (droidspacesStatus) {
                        DroidspacesStatus.NotInstalled, DroidspacesStatus.Damaged, DroidspacesStatus.UpdateFailed -> onNavigateToInstallation()
                        DroidspacesStatus.NoRoot -> onNavigateToRootCheck()
                        DroidspacesStatus.KernelUnsupported -> onNavigateToRequirements()
                        DroidspacesStatus.Ready -> when (++idleTaps) {
                            5 -> Toast.makeText(context, R.string.easter_egg_warning, Toast.LENGTH_SHORT).show()
                            10 -> {
                                idleTaps = 0
                                Toast.makeText(context, R.string.easter_egg_reward, Toast.LENGTH_SHORT).show()
                                context.openUrl(EASTER_EGG_URL)
                            }
                        }
                        else -> {}
                    }
                }
                // Lands a moment after the app opens, so it unfolds rather than pushing the rest down at once
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = appUpdate != null,
                    enter = expandVertically(motion.defaultSpatialSpec(), Alignment.Top) + fadeIn(motion.defaultEffectsSpec()),
                    exit = shrinkVertically(motion.defaultSpatialSpec(), Alignment.Top) + fadeOut(motion.defaultEffectsSpec())
                ) {
                    appUpdate?.let { AppUpdateCard(it) { context.openUrl(it.releaseUrl) } }
                }
            }
            if (showCounts) item {
                SettingsGroup {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                        CountTile(containerCount, context.getString(R.string.containers), onNavigateToContainers, Modifier.weight(1f))
                        CountTile(runningCount, context.getString(R.string.running), onNavigateToControlPanel, Modifier.weight(1f))
                    }
                }
            }
            item { SystemInfoCard(refreshTrigger = refreshTrigger) }
            item {
                SettingsGroup {
                    NavRow(
                        title = context.getString(R.string.help_card_title),
                        icon = Icons.Outlined.School,
                        summary = context.getString(R.string.help_card_summary),
                        external = true,
                        onClick = { context.openUrl(context.getString(R.string.help_card_url)) }
                    )
                }
            }
        }
    }
}

/** One of the two counts on Home, leading to the tab it counts. */
@Composable
private fun CountTile(count: Int, label: String, onClick: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxHeight().groupRow().clickable(role = Role.Button, onClick = onClick).padding(rowInset(), 16.dp)) {
        Text(count.toString(), style = MaterialTheme.typography.headlineLarge)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainBottomBar(selectedTab: TabItem, onTabSelected: (TabItem) -> Unit) {
    // Null as the label says the same
    val icon: @Composable (TabItem) -> Unit = { Icon(if (it == selectedTab) it.selectedIcon else it.icon, contentDescription = null) }
    val label: @Composable (TabItem) -> Unit = {
        Text(LocalContext.current.getString(it.titleResId), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val selectedText = MaterialTheme.colorScheme.onSurface
    if (isShortHeight()) {
        ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            TabItem.entries.forEach { tab ->
                ShortNavigationBarItem(
                    selected = tab == selectedTab,
                    onClick = { onTabSelected(tab) },
                    icon = { icon(tab) },
                    label = { label(tab) },
                    colors = ShortNavigationBarItemDefaults.colors(selectedTextColor = selectedText)
                )
            }
        }
    } else {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            TabItem.entries.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selectedTab,
                    onClick = { onTabSelected(tab) },
                    icon = { icon(tab) },
                    label = { label(tab) },
                    colors = NavigationBarItemDefaults.colors(selectedTextColor = selectedText)
                )
            }
        }
    }
}
