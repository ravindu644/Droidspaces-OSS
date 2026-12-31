package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.EmptyState
import com.droidspaces.app.ui.component.ErrorState
import com.droidspaces.app.ui.component.KernelUnsupportedState
import com.droidspaces.app.ui.component.RootUnavailableState
import com.droidspaces.app.ui.component.RunningContainerCard
import com.droidspaces.app.ui.util.AnimatedListEntry
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.ui.util.rememberAnimatedEntries
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.ui.viewmodel.SystemStatsViewModel
import com.droidspaces.app.util.AnlandUtils
import com.droidspaces.app.util.ContainerOSInfoManager
import kotlinx.coroutines.launch

/**
 * The Panel: every running container with what it uses right now.
 *
 * No PullToRefreshWrapper of its own: MainTabScreen's pager wraps it, and a
 * second wrapper inside the first glitches the gesture.
 */
@Composable
fun ControlPanelScreen(
    isBackendAvailable: Boolean,
    isRootAvailable: Boolean = true,
    isKernelSupported: Boolean = true,
    containerViewModel: ContainerViewModel,
    onNavigateToContainerDetails: (String) -> Unit = {},
    onNavigateToTerminal: (String) -> Unit = {},
    bottomBarInset: Dp = 0.dp,
    // The tabs stay composed, so being composed does not mean being looked at
    isVisible: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val systemStatsViewModel: SystemStatsViewModel = viewModel()

    val runningContainers = containerViewModel.containerList.filter { it.isRunning }
    val entries = rememberAnimatedEntries(runningContainers, containerViewModel.isFirstLoad) { it.name }

    // Starts over whenever another set of containers runs, and stops while nobody looks
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(runningContainers, isVisible) {
        if (isVisible) lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch { ContainerOSInfoManager.endRunsThatAreOver() }
            // A container that died on its own (poweroff inside it) is only noticed by
            // this poll, so it has to tell the list, or its card stays up with no stats.
            systemStatsViewModel.monitorContainers(runningContainers, onStopped = containerViewModel::refresh)
        }
    }

    val openAnland = { name: String, socket: String ->
        if (!AnlandUtils.launchWindow(context, name, socket)) {
            scope.showError(snackbarHostState, context.getString(R.string.anland_not_installed))
        }
    }

    val addressCopied = { address: String ->
        // One held right after another: what the clipboard has now, and not in four seconds
        snackbarHostState.currentSnackbarData?.dismiss()
        scope.showSuccess(snackbarHostState, context.getString(R.string.address_copied, address))
    }

    Box(Modifier.fillMaxSize()) {
        // The bar floats over the page, so what is centred is centred in what is left
        val page = Modifier.padding(bottom = bottomBarInset)
        val usable = isRootAvailable && isBackendAvailable && isKernelSupported
        // The saved list a new start shows does not know what runs
        LoadingContent(usable && entries.isEmpty() && containerViewModel.isFirstLoad, indicatorModifier = page) {
            when {
                !isRootAvailable -> RootUnavailableState(page)
                !isBackendAvailable -> ErrorState(modifier = page)
                !isKernelSupported -> KernelUnsupportedState(page)
                entries.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.Dashboard,
                    title = stringResource(R.string.no_containers_running),
                    description = stringResource(R.string.start_container_first),
                    modifier = page
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomBarInset + 4.dp)
                ) {
                    items(entries, key = { it.key }) { entry ->
                        val name = entry.item.name
                        // A reading comes every two seconds, and only the card it is about draws again
                        val live by remember(name) { derivedStateOf { ContainerOSInfoManager.live[name] } }
                        AnimatedListEntry(entry) {
                            RunningContainerCard(name, live, live == null && !ContainerOSInfoManager.noAnswer, onNavigateToContainerDetails, onNavigateToTerminal, openAnland, addressCopied)
                        }
                    }
                }
            }
        }

        DsSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomBarInset + 16.dp)
        )
    }
}
