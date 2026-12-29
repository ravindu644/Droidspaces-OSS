package com.droidspaces.app.ui.component

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.R
import com.droidspaces.app.service.AssetDownloadState
import com.droidspaces.app.service.RootfsDownloadService
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.ui.viewmodel.RepoUiState
import com.droidspaces.app.ui.viewmodel.RootfsRepoViewModel
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.ResourceLimits
import com.droidspaces.app.util.RootfsAsset
import com.droidspaces.app.util.openUrl

@Composable
fun RootfsRepoSheet(
    onDismiss: () -> Unit,
    onInstall: (Uri) -> Unit
) {
    val vm: RootfsRepoViewModel = viewModel()
    val context = LocalContext.current

    var showRepoManager by remember { mutableStateOf(false) }

    val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    // API 26-28 has no MediaStore.Downloads, writing public Downloads needs the runtime permission
    val requestStorage = rememberPermissionRequest(
        permission = Manifest.permission.WRITE_EXTERNAL_STORAGE,
        title = context.getString(R.string.repo_storage_permission_title),
        rationale = context.getString(R.string.repo_storage_permission_rationale),
        settingsIntent = appSettings
    )
    // Downloads run without it, but then progress, Cancel and tap-to-install are all invisible
    val requestNotifications = rememberPermissionRequest(
        permission = Manifest.permission.POST_NOTIFICATIONS,
        title = context.getString(R.string.notification_permission_title),
        rationale = context.getString(R.string.repo_notification_permission_rationale),
        settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
    // Once per sheet, so a user who said no is not nagged on every Download tap
    var askedNotifications by remember { mutableStateOf(false) }
    val download: (RootfsAsset) -> Unit = { asset ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotifications) {
            askedNotifications = true
            requestNotifications {}
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            requestStorage { granted ->
                if (granted) vm.startDownload(asset)
                else vm.failDownload(asset, context.getString(R.string.repo_dl_error_storage_permission))
            }
        } else {
            vm.startDownload(asset)
        }
    }

    DsBottomSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.repo_title),
        titleAction = {
            LaunchedEffect(Unit) {
                awaitOpen()
                vm.load()
            }
            IconButton(onClick = { showRepoManager = true }) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.repo_manage_custom),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // With a list on screen the button turns, without one the page itself says that it loads
            val refreshing = (vm.uiState as? RepoUiState.Loading)?.previousAssets?.isNotEmpty() == true
            val firstLoad = !refreshing && vm.uiState.let { it is RepoUiState.Loading || it is RepoUiState.Idle }
            DsRefreshButton(
                stringResource(R.string.repo_refresh),
                { vm.load().join() },
                tint = if (firstLoad) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = !firstLoad,
                refreshing = refreshing
            )
        },
        footer = null,
        fillFraction = 1f
    ) {
        LoadingContent(
            vm.uiState.let { it !is RepoUiState.Error && it.assets.isEmpty() },
            Modifier.weight(1f),
            stringResource(R.string.fetching_distros),
            // Without a footer the sheet leaves the navigation bar to its content
            Modifier.navigationBarsPadding()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { RepoBody(vm, download, onInstall) }
        }
    }

    if (showRepoManager) {
        RepoManagerDialog(
            initialRepos = vm.getCustomRepos(),
            failedUrls = vm.failedFeeds,
            onDismiss = { showRepoManager = false },
            onSave = { toAdd, toRemove ->
                vm.saveCustomRepos(toAdd, toRemove)
                showRepoManager = false
            }
        )
    }
}

/** The list stays while it is read again. */
private val RepoUiState.assets: List<RootfsAsset>
    get() = when (this) {
        is RepoUiState.Success -> assets
        is RepoUiState.Loading -> previousAssets
        else -> emptyList()
    }

@Composable
private fun ColumnScope.RepoBody(vm: RootfsRepoViewModel, onDownload: (RootfsAsset) -> Unit, onInstall: (Uri) -> Unit) {
    val state = vm.uiState
    val assets = state.assets
    if (assets.isEmpty()) {
        if (state is RepoUiState.Error) {
            EmptyState(
                icon = Icons.Outlined.CloudOff,
                title = stringResource(R.string.repo_failed_to_load),
                description = state.message,
                modifier = Modifier.weight(1f).navigationBarsPadding(),
                onRetry = { vm.load() }
            )
        }
        return
    }

    var query by remember { mutableStateOf("") }
    val filtered = remember(assets, query) {
        if (query.isBlank()) assets
        else assets.filter { asset ->
            listOf(asset.name, asset.description, asset.author, asset.sourceRepoName).any { it.contains(query, ignoreCase = true) }
        }
    }
    DsSearchBar(query, { query = it }, stringResource(R.string.search) + "...")
    if (filtered.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.SearchOff,
            title = stringResource(R.string.repo_not_found_in_repo, query),
            description = null,
            modifier = Modifier.weight(1f).navigationBarsPadding()
        )
        return
    }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(filtered, key = { it.downloadUrl }) { asset ->
            // The map changes with every percent of any download. This keeps the change to its own card.
            val download by remember(asset.downloadUrl) {
                derivedStateOf { vm.downloadStates[asset.downloadUrl] ?: AssetDownloadState.Idle }
            }
            RootfsAssetCard(
                asset = asset,
                state = download,
                onDownload = { onDownload(asset) },
                onCancel = { vm.cancelDownload(asset) },
                onInstall = onInstall,
                onRetry = { vm.resetAsset(asset.downloadUrl) }
            )
        }
        if (query.isBlank()) item { RepoSourceBanner() }
    }
}

@Composable
private fun RootfsAssetCard(
    asset: RootfsAsset,
    state: AssetDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: (Uri) -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    RowGroup {
        Column(
            Modifier
                .groupRow()
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
        ) {
            GroupRow(
                title = asset.name,
                leading = { RowIcon(IconUtils.getDistroIcon(asset.name)) },
                supporting = asset.author
            )
            Column(Modifier.padding(start = rowInset(), end = rowInset(), bottom = 16.dp)) {
                if (asset.description.isNotEmpty()) AssetDescription(asset.description)
                AssetFacts(asset)
                // One line for how the download goes, right above its button, so nothing else on the card moves
                when (state) {
                    is AssetDownloadState.Downloading -> DownloadProgress(state.percent)
                    is AssetDownloadState.Failed -> Text(
                        stringResource(R.string.repo_dl_failed, state.reason),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    else -> {}
                }
            }
        }
        Box(Modifier.groupRow().fillMaxWidth().padding(horizontal = rowInset(), vertical = 12.dp)) {
            val wide = Modifier.fillMaxWidth()
            when (state) {
                is AssetDownloadState.Idle ->
                    DsTonalButton(stringResource(R.string.repo_download), onDownload, wide, Icons.Outlined.Download)
                is AssetDownloadState.Downloading ->
                    DsTonalButton(stringResource(R.string.repo_cancel), onCancel, wide, Icons.Outlined.Close, neutral = true)
                is AssetDownloadState.Failed ->
                    DsTonalButton(stringResource(R.string.repo_retry), onRetry, wide, Icons.Outlined.Refresh)
                is AssetDownloadState.Done -> Button(
                    onClick = {
                        RootfsDownloadService.dismissDone(context, asset.downloadUrl)
                        onInstall(state.uri)
                    },
                    modifier = wide.heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    ButtonLabel(stringResource(R.string.repo_install), Icons.Outlined.InstallMobile)
                }
            }
        }
    }
}

/** Two lines of a description. A longer one ends in "More", and a tap opens the rest and folds it again. */
@Composable
private fun AssetDescription(text: String) {
    val style = MaterialTheme.typography.bodyMedium
    val moreLabel = stringResource(R.string.repo_more)
    val moreStyle = MaterialTheme.typography.labelLarge.toSpanStyle().copy(color = MaterialTheme.colorScheme.primary)
    val more = remember(moreLabel, moreStyle) {
        buildAnnotatedString {
            append("\u2026 ")
            withStyle(moreStyle) { append(moreLabel) }
        }
    }
    val measurer = rememberTextMeasurer()
    var open by rememberSaveable { mutableStateOf(false) }
    // What fits in front of "More" on the second line, null as long as nothing had to be cut
    var cut by remember(text, more, LocalConfiguration.current.screenWidthDp, LocalDensity.current) { mutableStateOf<String?>(null) }

    fun cutToFit(result: TextLayoutResult): String {
        val room = measurer.measure(more, style).size.width
        val rtl = result.getParagraphDirection(result.getLineStart(1)) == ResolvedTextDirection.Rtl
        val end = result.getOffsetForPosition(
            Offset((if (rtl) room else result.size.width - room).toFloat(), result.getLineTop(1) + 1f)
        )
        return text.take(end - 1).let { it.substringBeforeLast(' ', it) }
    }

    Text(
        text = buildAnnotatedString {
            append(cut.takeIf { !open } ?: text)
            if (cut != null && !open) append(more)
        },
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (open) Int.MAX_VALUE else 2,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!open && cut == null && it.hasVisualOverflow) cut = cutToFit(it) },
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (cut == null && !open) Modifier
                else Modifier.clickable(onClickLabel = if (open) stringResource(R.string.repo_less) else moreLabel) { open = !open }
            )
            // Brings the two lines to a finger's 48dp
            .padding(vertical = 4.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetFacts(asset: RootfsAsset) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconFact(rememberVectorPainter(Icons.Outlined.FolderZip), ResourceLimits.formatBytes(asset.sizeBytes))
        if (asset.architecture.isNotEmpty()) IconFact(rememberVectorPainter(Icons.Outlined.Memory), asset.architecture)
        if (asset.buildDate.isNotEmpty()) IconFact(rememberVectorPainter(Icons.Outlined.CalendarToday), formatBuildDate(asset.buildDate))
    }
}

@Composable
private fun DownloadProgress(percent: Int) {
    // The service reports whole percents, so the bar would step 1% at a time
    val progress by animateFloatAsState(percent / 100f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "download")
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(
                stringResource(R.string.repo_status_downloading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text("$percent%", style = MaterialTheme.typography.labelLarge)
        }
        LinearWavyProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
            stopSize = 0.dp,
            // The default flattens the wave below 10% and above 95%; a bar that
            // only starts waving part way through a download looks broken.
            amplitude = { 1f }
        )
    }
}

@Composable
private fun RepoSourceBanner() {
    val context = LocalContext.current
    val url = stringResource(R.string.repo_banner_url)
    WarningBlock(
        BlockMeaning.Info,
        stringResource(R.string.repo_banner_tap),
        Modifier
            .clip(MaterialTheme.shapes.largeIncreased)
            .clickable { context.openUrl(url) },
        title = stringResource(R.string.repo_banner_title)
    )
}

/** Formats "20260525" -> "2026-05-25" for display. Returns raw string if not 8 digits. */
private fun formatBuildDate(raw: String): String {
    if (raw.length == 8 && raw.all { it.isDigit() }) {
        return "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}"
    }
    return raw
}

@Composable
private fun RepoManagerDialog(
    initialRepos: List<Pair<String, String>>,
    failedUrls: Set<String>,
    onDismiss: () -> Unit,
    onSave: (toAdd: List<Pair<String, String>>, toRemove: List<String>) -> Unit
) {
    val context = LocalContext.current

    // Local mutable state so deletes reflect immediately without waiting for VM
    var repos by remember { mutableStateOf(initialRepos) }
    val originalUrls = remember { initialRepos.map { it.second }.toSet() }

    var newName   by remember { mutableStateOf("") }
    var newUrl    by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf("") }
    var urlError  by remember { mutableStateOf("") }

    fun tryAdd() {
        val n = newName.trim(); val u = newUrl.trim()
        nameError = if (n.isEmpty()) context.getString(R.string.repo_custom_name_empty) else ""
        urlError = when {
            u.isEmpty()               -> context.getString(R.string.repo_custom_url_empty)
            !u.startsWith("https://") -> context.getString(R.string.repo_custom_url_invalid)
            repos.any { it.second == u } -> context.getString(R.string.repo_custom_url_duplicate)
            else -> ""
        }
        if (nameError.isEmpty() && urlError.isEmpty()) {
            repos = repos + (n to u)
            newName = ""; newUrl = ""
        }
    }

    DsDialog(
        onDismiss = onDismiss,
        scrollableContent = false,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = onDismiss,
                onConfirm = {
                    val currentUrls = repos.map { it.second }.toSet()
                    val toRemove = originalUrls.filter { it !in currentUrls }
                    val toAdd = repos.filter { it.second !in originalUrls }
                    onSave(toAdd, toRemove)
                },
            )
        }
    ) {
        Text(stringResource(R.string.repo_manage_custom), style = MaterialTheme.typography.titleLarge)
        ListOverForm(
            modifier = Modifier.weight(1f, fill = false),
            intro = {
                Text(
                    stringResource(R.string.repo_manager_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            list = {
                if (repos.isNotEmpty()) {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.scrollbar(listState).clip(MaterialTheme.shapes.largeIncreased),
                        verticalArrangement = Arrangement.spacedBy(GroupGap)
                    ) {
                        items(repos, key = { it.second }) { (name, url) ->
                            FeedRow(name, url, failed = url in failedUrls, onDelete = { repos = repos.filter { it.second != url } })
                        }
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.repo_add_custom),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { heading() }
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it; nameError = "" },
                    label = { Text(stringResource(R.string.repo_custom_name_hint)) },
                    isError = nameError.isNotEmpty(),
                    trailingIcon = errorIcon(nameError.isNotEmpty()),
                    supportingText = if (nameError.isNotEmpty()) { { Text(nameError) } } else null,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = newUrl,
                    onValueChange = { newUrl = it; urlError = "" },
                    label = { Text(stringResource(R.string.repo_custom_url_hint)) },
                    isError = urlError.isNotEmpty(),
                    trailingIcon = errorIcon(urlError.isNotEmpty()),
                    supportingText = if (urlError.isNotEmpty()) { { Text(urlError) } } else null,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                AddEntryButton(stringResource(R.string.repo_custom_add), { tryAdd() }, Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** A subscribed feed. One that could not be read says so under its address. */
@Composable
private fun FeedRow(name: String, url: String, failed: Boolean, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .groupRow()
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(start = rowInset(), end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(url, style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (failed) {
                Text(stringResource(R.string.repo_feed_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.delete_item, name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * A list under its [intro] and over the fields that add to it, in a dialog. The list is three and a half rows tall at most
 * and gives way first, down to one row and a bit, so the fields stay in view with the keyboard up.
 * Where even that is too tall, all of it scrolls as one.
 */
@Composable
private fun ListOverForm(
    intro: @Composable () -> Unit,
    list: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    form: @Composable () -> Unit
) {
    // Written and read while measuring, so the keyboard sliding in never recomposes the dialog
    var room by remember { mutableIntStateOf(0) }
    Layout(
        contents = listOf(intro, list, form),
        modifier = modifier
            .layout { measurable, constraints ->
                room = constraints.maxHeight
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .verticalScroll(rememberScrollState())
    ) { (intros, lists, forms), constraints ->
        val gap = 16.dp.roundToPx()
        val head = intros.first().measure(constraints)
        val fields = forms.first().measure(constraints)
        val listMax = (room - head.height - fields.height - gap * 2).coerceIn(92.dp.roundToPx(), 256.dp.roundToPx())
        // There is none while nothing is subscribed
        val rows = lists.firstOrNull()?.measure(constraints.copy(maxHeight = listMax))
        val stack = listOfNotNull(head, rows, fields)
        layout(constraints.maxWidth, stack.sumOf { it.height } + gap * (stack.size - 1)) {
            var y = 0
            stack.forEach {
                it.placeRelative(0, y)
                y += it.height + gap
            }
        }
    }
}
