package com.droidspaces.app.ui.screen

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DialogDismissButton
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DsMenu
import com.droidspaces.app.ui.component.DsMenuItem
import com.droidspaces.app.ui.component.DsRefreshButton
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.ErrorState
import com.droidspaces.app.ui.component.TerminalConsole
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.ui.viewmodel.JournaldState
import com.droidspaces.app.ui.viewmodel.JournaldViewModel
import com.droidspaces.app.util.copyLog

private val LINE_COUNT_OPTIONS = listOf(50, 100, 500, 1000)

/**
 * Tail of a unit's journal, `journalctl -u <unit> -n <count>`. Reached from the
 * "View logs" overflow-menu item on [SystemdScreen] or the log icon on [UnitDetailScreen].
 */
@Composable
fun JournaldScreen(
    containerName: String,
    unitName: String,
    onNavigateBack: () -> Unit,
    viewModel: JournaldViewModel = viewModel()
) {
    val state = viewModel.state

    LaunchedEffect(containerName, unitName, viewModel.lineCount) {
        viewModel.loadLogs(containerName, unitName)
    }

    Scaffold(
        topBar = {
            DsTopBar(
                stringResource(R.string.logs_title, unitName),
                onBack = onNavigateBack,
                subtitle = containerName,
                titleStyle = MaterialTheme.typography.titleMedium
            ) {
                LineCountSelector(
                    selected = viewModel.lineCount,
                    onSelected = { viewModel.lineCount = it },
                    enabled = state !is JournaldState.Loading && !viewModel.reloading
                )
                DsRefreshButton(
                    stringResource(R.string.refresh),
                    onRefresh = { viewModel.loadLogs(containerName, unitName).join() },
                    enabled = state !is JournaldState.Loading,
                    refreshing = viewModel.reloading
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            LoadingContent(state is JournaldState.Loading, message = stringResource(R.string.fetching_logs)) {
                when (state) {
                    is JournaldState.Loading -> {}
                    is JournaldState.Error -> ErrorState(
                        title = stringResource(R.string.journal_load_error_title),
                        description = stringResource(R.string.journal_load_error_message),
                        onRetry = { viewModel.loadLogs(containerName, unitName) }
                    )
                    // A fresh log per answer, so each opens at its last line
                    is JournaldState.Ready -> key(state.logs) { JournaldContent(unitName, state.logs, viewModel.reloading) }
                }
            }
        }
    }
}

@Composable
private fun JournaldContent(unitName: String, logs: List<String>, reloading: Boolean) {
    val context = LocalContext.current
    val lines = remember(logs) {
        logs.map { line ->
            when {
                line.contains("error", ignoreCase = true) || line.contains("fail", ignoreCase = true) -> Log.ERROR
                line.contains("warn", ignoreCase = true) -> Log.WARN
                else -> Log.INFO
            } to line
        }
    }
    Column(Modifier.padding(start = screenGutter(), end = screenGutter(), top = 8.dp)) {
        // Not in a SelectionContainer: Compose crashes when a selection's handle is dragged after the
        // LazyColumn has dropped the line at its other end, and its Copy misses the lines dropped
        TerminalConsole(lines, Modifier.fillMaxWidth().weight(1f))
        DialogDismissButton(stringResource(R.string.copy_logs), { context.copyLog(unitName, logs) }, enabled = !reloading)
    }
}

@Composable
private fun LineCountSelector(
    selected: Int,
    onSelected: (Int) -> Unit,
    enabled: Boolean
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) {
            Text(pluralStringResource(R.plurals.journal_lines, selected, selected))
        }

        DsMenu(
            expanded,
            { expanded = false },
            LINE_COUNT_OPTIONS.map { option ->
                DsMenuItem(pluralStringResource(R.plurals.journal_lines, option, option), null, selected = option == selected) { onSelected(option) }
            } + DsMenuItem(context.getString(R.string.journal_line_count_custom), null, selected = selected !in LINE_COUNT_OPTIONS) { showCustomDialog = true }
        )
    }

    if (showCustomDialog) {
        var value by remember { mutableStateOf(selected.toString()) }
        val parsed = value.toIntOrNull()
        DsDialog(
            onDismiss = { showCustomDialog = false },
            footer = {
                DialogFooterRow(
                    dismissLabel = context.getString(R.string.cancel),
                    confirmLabel = context.getString(R.string.ok),
                    onDismiss = { showCustomDialog = false },
                    onConfirm = {
                        onSelected(parsed!!)
                        showCustomDialog = false
                    },
                    confirmEnabled = parsed != null && parsed > 0
                )
            }
        ) {
            Text(context.getString(R.string.journal_line_count_title), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.filter(Char::isDigit) },
                label = { Text(context.getString(R.string.journal_line_count_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
