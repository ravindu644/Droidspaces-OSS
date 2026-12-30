package com.droidspaces.app.ui.screen

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsMenu
import com.droidspaces.app.ui.component.DsMenuItem
import com.droidspaces.app.ui.component.DsRefreshButton
import com.droidspaces.app.ui.component.DsSearchBar
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.EmptyState
import com.droidspaces.app.ui.component.ErrorState
import com.droidspaces.app.ui.component.GroupGap
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.iconButtonInset
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.util.ErrorLogsDialog
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.ui.util.ProgressDialog
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.ui.viewmodel.InitScreenState
import com.droidspaces.app.ui.viewmodel.InitServiceViewModel
import com.droidspaces.app.util.CommandResult
import com.droidspaces.app.util.ServiceInfo
import com.droidspaces.app.util.ServiceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What can be done with a service: its word in the menu, and a whole sentence for each phase. */
enum class ServiceAction(
    @param:StringRes val label: Int,
    val icon: ImageVector,
    @param:StringRes val running: Int,
    @param:StringRes val done: Int,
    @param:StringRes val failed: Int,
) {
    START(R.string.start, Icons.Outlined.PlayArrow, R.string.service_start_running, R.string.service_start_done, R.string.service_start_failed),
    STOP(R.string.stop, Icons.Outlined.Stop, R.string.service_stop_running, R.string.service_stop_done, R.string.service_stop_failed),
    RESTART(R.string.restart, Icons.Outlined.RestartAlt, R.string.service_restart_running, R.string.service_restart_done, R.string.service_restart_failed),
    RELOAD(R.string.reload, Icons.Outlined.Cached, R.string.service_reload_running, R.string.service_reload_done, R.string.service_reload_failed),
    ENABLE(R.string.enable_service, Icons.Outlined.CheckCircle, R.string.service_enable_running, R.string.service_enable_done, R.string.service_enable_failed),
    DISABLE(R.string.disable_service, Icons.Outlined.Block, R.string.service_disable_running, R.string.service_disable_done, R.string.service_disable_failed),
    MASK(R.string.mask, Icons.Outlined.Lock, R.string.service_mask_running, R.string.service_mask_done, R.string.service_mask_failed),
    UNMASK(R.string.unmask, Icons.Outlined.LockOpen, R.string.service_unmask_running, R.string.service_unmask_done, R.string.service_unmask_failed),
    BOOT_ON(R.string.run_at_boot, Icons.Outlined.PowerSettingsNew, R.string.service_boot_on_running, R.string.service_boot_on_done, R.string.service_boot_on_failed),
    BOOT_OFF(R.string.dont_run_at_boot, Icons.Outlined.PowerSettingsNew, R.string.service_boot_off_running, R.string.service_boot_off_done, R.string.service_boot_off_failed),
}

/** One service and the actions that apply to it, in the menu's order, bound to its init system. */
class InitServiceRow(val info: ServiceInfo, val actions: List<Pair<ServiceAction, suspend () -> CommandResult>>)

/** How much a filter's rows say about their state: nothing where all of them share it. */
enum class StateWord { NONE, SHORT, FULL }

/**
 * A filter chip. [predicate] is used both to filter the list and to compute the
 * chip's count, so counts and filtering can never drift.
 */
class InitServiceFilterChip(
    val id: String,
    val labelRes: Int,
    val emptyRes: Int,
    val stateWord: StateWord = StateWord.NONE,
    val predicate: (ServiceInfo) -> Boolean,
)

/** The pages about one unit, which only systemd has. Each takes the unit's full name. */
class UnitPages(val inspect: (String) -> Unit, val logs: (String) -> Unit, val editOverride: (String) -> Unit)

internal fun ServiceInfo.isTemplate() = name.endsWith("@.service")

/**
 * The services of one container. Behaviour is identical across systemd / OpenRC / procd / runit;
 * the differences (title, availability probe, service fetch/mapping, and the filter set) are
 * supplied by the caller.
 */
@Composable
fun InitServiceScreen(
    containerName: String,
    titleRes: Int,
    onNavigateBack: () -> Unit,
    isAvailable: suspend (String) -> Boolean,
    fetchServices: suspend (String) -> List<ServiceInfo>,
    toRow: (ServiceInfo) -> InitServiceRow,
    filters: List<InitServiceFilterChip>,
    defaultFilterId: String,
    unitPages: UnitPages? = null,
    viewModel: InitServiceViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    viewModel.open(containerName, defaultFilterId, toRow)
    val screenState = viewModel.screenState
    var working by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    suspend fun sayIfOld(fetch: Deferred<Boolean>?) {
        if (fetch?.await() == false)
            scope.showError(snackbarHostState, context.getString(R.string.no_answer_description, containerName))
    }

    suspend fun reload() = sayIfOld(viewModel.fetchRows(containerName, isAvailable, fetchServices, toRow))

    fun execute(service: String, action: ServiceAction, run: suspend () -> CommandResult) {
        viewModel.cancelFetch()
        working = context.getString(action.running, service)
        scope.launch {
            try {
                val result = run()
                val printed = result.output + result.error
                when {
                    result.isSuccess -> scope.showSuccess(snackbarHostState, context.getString(action.done, service))
                    printed.isNotEmpty() -> failure = service to printed
                    else -> scope.showError(snackbarHostState, context.getString(action.failed, service))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                scope.showError(snackbarHostState, context.getString(R.string.error_unknown, e.message ?: context.getString(R.string.unknown)))
            } finally {
                working = null
            }
            // After a failure too: a restart that failed has stopped the service all the same
            reload()
        }
    }

    LaunchedEffect(Unit) { sayIfOld(viewModel.loadOnce(containerName, isAvailable, fetchServices, toRow)) }

    Scaffold(
        topBar = {
            DsTopBar(stringResource(titleRes), onBack = onNavigateBack) {
                DsRefreshButton(
                    stringResource(R.string.refresh),
                    onRefresh = { reload() },
                    enabled = screenState !is InitScreenState.Loading,
                    refreshing = viewModel.reloading
                )
            }
        },
        snackbarHost = { DsSnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            LoadingContent(screenState is InitScreenState.Loading, message = stringResource(R.string.fetching_services)) {
                when (screenState) {
                    is InitScreenState.Loading -> {}
                    is InitScreenState.NotAvailable -> ErrorState(
                        title = stringResource(R.string.init_system_not_available),
                        description = stringResource(R.string.init_system_not_available_desc)
                    )
                    is InitScreenState.NoAnswer -> ErrorState(
                        title = stringResource(R.string.no_answer),
                        description = stringResource(R.string.no_answer_description, containerName),
                        onRetry = { scope.launch { reload() } }
                    )
                    is InitScreenState.Ready -> ServiceList(screenState.rows, filters, viewModel, unitPages, ::execute)
                }
            }
        }
    }

    working?.let { ProgressDialog(message = it) }
    failure?.let { (service, printed) ->
        ErrorLogsDialog(
            logs = printed,
            onDismiss = { failure = null },
            onViewLogs = unitPages?.let { { failure = null; it.logs(service) } }
        )
    }
}

/** The search bar, the filters and a page of rows for each filter. */
@Composable
private fun ServiceList(
    allRows: List<InitServiceRow>,
    filters: List<InitServiceFilterChip>,
    viewModel: InitServiceViewModel,
    unitPages: UnitPages?,
    onAction: (String, ServiceAction, suspend () -> CommandResult) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clearFocus = rememberClearFocus()
    val searchQuery = viewModel.searchQuery
    val matches = remember(allRows, searchQuery) {
        allRows.filter { it.info.name.contains(searchQuery.trim(), ignoreCase = true) }
            .sortedWith(compareByDescending<InitServiceRow> { it.info.isRunning }.thenBy { it.info.name })
    }
    val pages = remember(matches) {
        filters.associate { chip -> chip.id to matches.filter { chip.predicate(it.info) } }
    }
    // A search leaves only the filters it has hits in. The last one is All, which stays for no hits.
    val shownFilters = if (searchQuery.isBlank()) filters
        else filters.filter { pages.getValue(it.id).isNotEmpty() }.ifEmpty { filters.takeLast(1) }

    // A page is an index into shownFilters, so a new set of filters needs a new pager.
    // It opens on the selected filter, or on All when the search has hidden that one.
    val pagerState = key(shownFilters.map { it.id }) {
        rememberPagerState(
            initialPage = shownFilters.indexOfFirst { it.id == viewModel.selectedFilterId }.takeIf { it >= 0 } ?: shownFilters.lastIndex,
            pageCount = { shownFilters.size }
        )
    }
    // Only a page the user moved to is their choice. The one a pager opens on may be
    // the fallback above, and saving that would lose their filter after the search.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect { viewModel.selectedFilterId = shownFilters[it].id }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DsSearchBar(
            searchQuery,
            { viewModel.searchQuery = it },
            stringResource(R.string.search_services),
            Modifier.padding(start = screenGutter(), end = screenGutter(), top = 8.dp)
        )
        FilterChips(
            filters = shownFilters,
            counts = shownFilters.map { pages.getValue(it.id).size },
            selected = pagerState.currentPage,
            onSelect = { index ->
                clearFocus()
                scope.launch {
                    // Animate only for adjacent hops; jump directly for distant
                    // ones so we don't flip through every page in between.
                    if (kotlin.math.abs(index - pagerState.currentPage) <= 1) pagerState.animateScrollToPage(index)
                    else pagerState.scrollToPage(index)
                }
            }
        )
        key(pagerState) {
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                val filter = shownFilters[page]
                val rows = pages.getValue(filter.id)
                if (rows.isEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, stringResource(filter.emptyRes), description = null)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = screenGutter(), end = screenGutter(), bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(GroupGap)
                    ) {
                        itemsIndexed(rows, key = { _, row -> row.info.name }) { index, row ->
                            ServiceRow(row, filter.stateWord, unitPages, onAction, Modifier.groupRow(index, rows.size))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(filters: List<InitServiceFilterChip>, counts: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)
    // Keep the highlighted chip on-screen when the filter changes (swipe or tap) or a search changes the row.
    LaunchedEffect(selected, filters.map { it.id }) { listState.animateScrollToItem(selected) }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        // A chip has 8 of its 48dp touch area above and below it, which makes the gaps 12
        contentPadding = PaddingValues(horizontal = screenGutter(), vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(filters) { index, chip ->
            FilterChip(
                selected = index == selected,
                onClick = { onSelect(index) },
                label = { Text("${stringResource(chip.labelRes)} ${counts[index]}", style = MaterialTheme.typography.labelLarge) },
                leadingIcon = if (index == selected) {
                    { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null
            )
        }
    }
}

@Composable
private fun ServiceRow(
    row: InitServiceRow,
    stateWord: StateWord,
    unitPages: UnitPages?,
    onAction: (String, ServiceAction, suspend () -> CommandResult) -> Unit,
    modifier: Modifier,
) {
    val name = row.info.name
    // The list holds nothing but services, so the suffix goes. A sentence about one keeps the full name
    val title = name.removeSuffix(".service")
    // Null until the first tap: a row that is only scrolled past builds no menu
    var expanded by remember { mutableStateOf<Boolean?>(null) }
    GroupRow(
        title = title,
        modifier = modifier.semantics(mergeDescendants = true) {},
        supporting = supportingText(row.info, stateWord),
        titleStyle = MonoMedium,
        endPadding = iconButtonInset()
    ) {
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.more_options_for, title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            expanded?.let { open ->
                DsMenu(
                    expanded = open,
                    onDismiss = { expanded = false },
                    items = row.actions.map { (action, run) ->
                        DsMenuItem(stringResource(action.label), rememberVectorPainter(action.icon)) { onAction(name, action, run) }
                    },
                    more = if (unitPages == null) emptyList() else buildList {
                        add(DsMenuItem(stringResource(R.string.inspect_unit), rememberVectorPainter(Icons.Outlined.Info)) { unitPages.inspect(name) })
                        // A masked unit never runs, so it has no logs, and an override would change nothing
                        if (!row.info.isMasked) {
                            add(DsMenuItem(stringResource(R.string.view_logs), rememberVectorPainter(Icons.AutoMirrored.Outlined.Article)) { unitPages.logs(name) })
                            add(DsMenuItem(stringResource(R.string.edit_override), rememberVectorPainter(Icons.Outlined.Edit)) { unitPages.editOverride(name) })
                        }
                    }
                )
            }
        }
    }
}

/** The line under a service's name: what it is, after the word for its state where the filter mixes states. */
@Composable
private fun supportingText(service: ServiceInfo, stateWord: StateWord): String? {
    if (service.isTemplate() && !service.isMasked) return stringResource(R.string.template_needs_instance)
    val about = when {
        service.isMasked -> ""
        !service.runsAtBoot -> stringResource(R.string.state_not_at_boot)
        else -> service.description
    }
    val running = service.isRunning && service.status != ServiceStatus.ABNORMAL
    val state = when {
        stateWord == StateWord.NONE -> return about.ifEmpty { null }
        running && !service.isMasked -> stringResource(if (service.runsAtBoot) R.string.running else R.string.state_running_not_at_boot)
        stateWord == StateWord.SHORT -> stringResource(R.string.status_stopped)
        else -> stringResource(
            when (service.status) {
                ServiceStatus.MASKED -> R.string.masked_legend
                ServiceStatus.UNKNOWN -> R.string.unknown_legend
                ServiceStatus.STATIC -> R.string.state_stopped_static
                ServiceStatus.ABNORMAL -> R.string.running_not_enabled_legend
                ServiceStatus.ENABLED_STOPPED -> R.string.state_stopped_enabled
                else -> R.string.state_stopped_disabled
            }
        )
    }
    return when {
        about.isEmpty() || running && !service.runsAtBoot -> state
        !service.runsAtBoot -> "$state\n$about"
        running || stateWord == StateWord.SHORT || service.status == ServiceStatus.UNKNOWN ->
            stringResource(R.string.state_with_description, state, about)
        // A state of two words has the line to itself
        else -> "$state\n$about"
    }
}
