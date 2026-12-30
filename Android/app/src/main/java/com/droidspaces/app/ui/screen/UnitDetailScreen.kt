package com.droidspaces.app.ui.screen

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsRefreshButton
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.ErrorState
import com.droidspaces.app.ui.component.FactLine
import com.droidspaces.app.ui.component.GroupBlock
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.rememberCodeScrollState
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.util.ContainerSystemdManager
import com.droidspaces.app.util.ResourceLimits
import kotlinx.coroutines.launch
import java.util.Locale

/** A systemd property `inspectUnit` fetches, with its label. A [stacked] one is long and stands under it. */
private enum class UnitProperty(val key: String, @param:StringRes val label: Int, val stacked: Boolean = false) {
    DESCRIPTION("Description", R.string.property_description, stacked = true),
    LOAD_STATE("LoadState", R.string.property_load_state),
    ACTIVE_STATE("ActiveState", R.string.property_active_state),
    SUB_STATE("SubState", R.string.property_sub_state),
    ENABLEMENT("UnitFileState", R.string.property_enablement),
    UNIT_FILE("FragmentPath", R.string.property_unit_file, stacked = true),
    DROP_INS("DropInPaths", R.string.property_drop_ins, stacked = true),
    MAIN_PID("MainPID", R.string.property_main_pid),
    STARTED_AT("ExecMainStartTimestamp", R.string.property_started_at, stacked = true),
    RESTART("Restart", R.string.property_restart_policy),
    MEMORY("MemoryCurrent", R.string.property_memory),
    CPU("CPUUsageNSec", R.string.property_cpu),
}

/** The property as a person reads it, null where systemd has nothing to say. */
private fun UnitProperty.display(context: Context, raw: String?): String? {
    val value = raw?.takeIf { it.isNotBlank() && it != "0" && it != "n/a" } ?: return null
    return when (this) {
        UnitProperty.DROP_INS -> value.replace(" ", "\n")
        // Without accounting systemd prints "[not set]", or the largest number it has
        UnitProperty.MEMORY -> value.toLongOrNull()?.let(ResourceLimits::formatBytes)
        UnitProperty.CPU -> value.toLongOrNull()?.let { ns ->
            val ms = ns / 1_000_000
            if (ms < 1000) context.getString(R.string.cpu_time_ms, ms.toString())
            else context.getString(R.string.cpu_time_s, String.format(Locale.getDefault(), "%.1f", ms / 1000.0))
        }
        else -> value
    }
}

private sealed class UnitDetailState {
    data object Loading : UnitDetailState()
    data object Error : UnitDetailState()
    data class Ready(val inspection: ContainerSystemdManager.UnitInspection) : UnitDetailState()
}

/**
 * Read-only inspection screen for a single systemd unit: parsed properties,
 * raw `systemctl status` text, and its dependency tree. Reached from the
 * "Inspect unit" overflow-menu item on [SystemdScreen].
 */
@Composable
fun UnitDetailScreen(
    containerName: String,
    unitName: String,
    onNavigateBack: () -> Unit,
    onEditOverride: () -> Unit,
    onViewLogs: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UnitDetailState>(UnitDetailState.Loading) }

    suspend fun load() {
        // What is on screen stays until the new answer is in
        if (state !is UnitDetailState.Ready) state = UnitDetailState.Loading
        val inspection = ContainerSystemdManager.inspectUnit(containerName, unitName)
        state = if (inspection != null) UnitDetailState.Ready(inspection) else UnitDetailState.Error
    }

    LaunchedEffect(containerName, unitName) { load() }

    Scaffold(
        topBar = {
            DsTopBar(
                unitName,
                onBack = onNavigateBack,
                titleStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono)
            ) {
                DsRefreshButton(stringResource(R.string.refresh), onRefresh = { load() })
                IconButton(onClick = onViewLogs) { Icon(Icons.AutoMirrored.Outlined.Article, stringResource(R.string.view_logs)) }
                IconButton(onClick = onEditOverride) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_override)) }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            LoadingContent(state is UnitDetailState.Loading, message = stringResource(R.string.reading_unit)) {
                when (val s = state) {
                    is UnitDetailState.Loading -> {}
                    is UnitDetailState.Error -> ErrorState(
                        title = stringResource(R.string.unit_detail_load_error_title),
                        description = stringResource(R.string.unit_detail_load_error_message),
                        onRetry = { scope.launch { load() } }
                    )
                    is UnitDetailState.Ready -> UnitDetailContent(s.inspection)
                }
            }
        }
    }
}

@Composable
internal fun UnitDetailContent(inspection: ContainerSystemdManager.UnitInspection) {
    val context = LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp)) {
        item {
            GroupHeader(stringResource(R.string.properties_section))
            SettingsGroup {
                GroupBlock {
                    UnitProperty.entries.forEach { property ->
                        val value = property.display(context, inspection.properties[property.key]) ?: return@forEach
                        if (property.stacked) StackedFact(stringResource(property.label), value, mono = property != UnitProperty.DESCRIPTION)
                        else FactLine(stringResource(property.label), value, mono = true)
                    }
                }
            }
        }

        // Above the dependencies, which can run to pages
        item {
            GroupHeader(stringResource(R.string.systemctl_status_section))
            Column(
                Modifier
                    .padding(start = screenGutter(), end = screenGutter(), bottom = 12.dp)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.largeIncreased)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    // systemctl draws in columns, so its lines never wrap
                    .horizontalScroll(rememberCodeScrollState())
                    .padding(16.dp)
            ) {
                Text(inspection.statusText.joinToString("\n"), style = MonoSmall, softWrap = false)
            }
        }

        val dependencies = inspection.dependencies
        if (dependencies.isNotEmpty()) {
            item { GroupHeader(stringResource(R.string.dependencies_section)) }
            // One block to look at, an item per line to scroll through
            itemsIndexed(dependencies) { index, dependency ->
                val first = index == 0
                val last = index == dependencies.lastIndex
                val square = CornerSize(0.dp)
                val outer = MaterialTheme.shapes.largeIncreased
                Text(
                    dependency,
                    style = MonoSmall,
                    modifier = Modifier
                        .padding(horizontal = screenGutter())
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainer,
                            outer.copy(
                                topStart = if (first) outer.topStart else square,
                                topEnd = if (first) outer.topEnd else square,
                                bottomEnd = if (last) outer.bottomEnd else square,
                                bottomStart = if (last) outer.bottomStart else square
                            )
                        )
                        .padding(start = 16.dp, end = 16.dp, top = if (first) 16.dp else 4.dp, bottom = if (last) 16.dp else 4.dp)
                )
            }
        }
    }
}

/** A fact whose value is long: it stands under its label, on a line of its own. */
@Composable
private fun StackedFact(label: String, value: String, mono: Boolean) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = if (mono) MonoMedium else MaterialTheme.typography.titleMedium)
    }
}
