package com.droidspaces.app.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.DistroIcon
import com.droidspaces.app.ui.component.DistroIconState
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.EmptyState
import com.droidspaces.app.ui.component.GroupGap
import com.droidspaces.app.ui.component.GroupIntro
import com.droidspaces.app.ui.component.SaveActionBottomBar
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.IconUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun AutoBootPriorityScreen(
    containerViewModel: ContainerViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Snapshot of run-at-boot containers, ordered by saved priority (unset goes
    // last, then alphabetical). Built once so user drags are not clobbered.
    val initialOrder = remember {
        containerViewModel.containerList
            .filter { it.runAtBoot }
            .sortedWith(
                compareBy(
                    { if (it.runAtBootPriority > 0) it.runAtBootPriority else Int.MAX_VALUE },
                    { it.name.lowercase() }
                )
            )
    }
    var items by remember { mutableStateOf(initialOrder) }
    // Baseline order persisted so far; updated after a successful save so the
    // button greys out again once there is nothing new to save.
    var savedNames by remember { mutableStateOf(initialOrder.map { it.name }) }
    val hasChanges by remember { derivedStateOf { items.map { it.name } != savedNames } }
    var isSaving by remember { mutableStateOf(false) }
    var isSaved by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val lazyListState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // By key, because the hint above the rows counts in the list's own indices
        val order = items.toMutableList()
        val moved = order.indexOfFirst { it.name == from.key }
        val target = order.indexOfFirst { it.name == to.key }
        if (moved >= 0 && target >= 0) {
            order.add(target, order.removeAt(moved))
            items = order
            isSaved = false
        }
    }

    fun saveChanges() {
        // A row can still be dragged while this runs, and that order is not the one saved here
        val order = items
        scope.launch {
            isSaving = true
            isSaved = false
            val failure = withContext(Dispatchers.IO) {
                // Assign 1..N by current order -- collision-free by construction.
                order.mapIndexedNotNull { index, info ->
                    ContainerManager.updateContainerConfig(
                        context,
                        info.name,
                        info.copy(runAtBootPriority = index + 1)
                    ).exceptionOrNull()
                }.firstOrNull()
            }
            containerViewModel.refresh()
            saveError = failure?.let { it.message ?: context.getString(R.string.failed_to_update_config) }
            if (failure == null) {
                savedNames = order.map { it.name }
                isSaved = !hasChanges
            }
            isSaving = false
        }
    }

    Scaffold(
        topBar = { DsTopBar(context.getString(R.string.auto_boot_priority), onBack = onBack) },
        bottomBar = {
            if (items.isNotEmpty()) {
                SaveActionBottomBar(
                    isSaved = isSaved,
                    isSaving = isSaving,
                    canSave = !isSaving && hasChanges,
                    onSave = { saveChanges() },
                    saveLabel = context.getString(R.string.save_changes),
                    savingLabel = context.getString(R.string.saving),
                    savedLabel = context.getString(R.string.saved),
                    failed = saveError != null
                )
            }
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.PowerSettingsNew,
                title = context.getString(R.string.boot_order_empty),
                description = context.getString(R.string.boot_order_empty_hint),
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            val gutter = screenGutter()
            val placement = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                verticalArrangement = Arrangement.spacedBy(GroupGap)
            ) {
                // Scrolls with the rows, which on a 320px tall screen need all the room
                item(key = 0) {
                    Column(Modifier.padding(top = 8.dp)) {
                        saveError?.let {
                            WarningBlock(BlockMeaning.Danger, it, Modifier.padding(start = gutter, end = gutter, bottom = 12.dp))
                        }
                        GroupIntro(context.getString(R.string.boot_order_hint))
                    }
                }
                itemsIndexed(items, key = { _, container -> container.name }) { index, container ->
                    ReorderableItem(
                        reorderableState,
                        key = container.name,
                        animateItemModifier = Modifier.animateItem(null, placement, null)
                    ) { isDragging ->
                        BootOrderRow(
                            position = index + 1,
                            container = container,
                            // The lifted row floats over the group, so it leaves the group's corners behind
                            modifier = Modifier.padding(horizontal = gutter).then(
                                if (isDragging) {
                                    Modifier
                                        .shadow(6.dp, MaterialTheme.shapes.extraSmall)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                } else {
                                    Modifier.groupRow(index, items.size)
                                }
                            ),
                            dragHandle = {
                                IconButton(modifier = Modifier.draggableHandle(), onClick = {}) {
                                    Icon(
                                        Icons.Outlined.DragHandle,
                                        contentDescription = context.getString(R.string.boot_order_handle, container.name),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

/** A row like GroupRow's, with the place in the order in a column of its own before the name. */
@Composable
private fun BootOrderRow(
    position: Int,
    container: ContainerInfo,
    modifier: Modifier,
    dragHandle: @Composable () -> Unit
) {
    val context = LocalContext.current
    val cacheVersion by ContainerOSInfoManager.iconCacheVersion
    val osInfo = remember(container.name, cacheVersion) {
        ContainerOSInfoManager.getCachedOSInfo(container.name, context)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            // The handle has 8 of its own around it
            .padding(start = rowInset(), end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DistroIcon(
            IconUtils.getDistroIcon(osInfo?.prettyName ?: osInfo?.name),
            if (container.isRunning) DistroIconState.Running else DistroIconState.Stopped
        )
        Row(Modifier.weight(1f).padding(horizontal = rowInset()).semantics(mergeDescendants = true) {}) {
            Text(
                position.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 24.dp)
            )
            Column {
                Text(
                    container.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    context.getString(if (container.isRunning) R.string.running else R.string.status_stopped),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        dragHandle()
    }
}
