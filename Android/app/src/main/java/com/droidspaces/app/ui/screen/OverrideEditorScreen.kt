package com.droidspaces.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.util.FullScreenLoading
import com.droidspaces.app.ui.util.ProgressDialog
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.util.ContainerSystemdManager
import kotlinx.coroutines.launch

private const val OVERRIDE_TEMPLATE = "[Service]\n"

/**
 * Editor for a unit's override.conf drop-in (`/etc/systemd/system/<unit>.d/override.conf`),
 * equivalent to `systemctl edit <unit>` from the CLI. Reached from the
 * "Edit override" overflow-menu item on [SystemdScreen], or the edit icon on
 * [UnitDetailScreen].
 */
@Composable
fun OverrideEditorScreen(
    containerName: String,
    unitName: String,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var hasExistingOverride by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    // The text that is in the container, or the template: what differs from it is lost when leaving
    var savedText by remember { mutableStateOf("") }
    var askDelete by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }

    LaunchedEffect(containerName, unitName) {
        val existing = ContainerSystemdManager.getOverrideConf(containerName, unitName).getOrElse {
            snackbarHostState.showError(context.getString(R.string.failed_to_load_override))
            onNavigateBack()
            return@LaunchedEffect
        }
        hasExistingOverride = existing != null
        savedText = existing ?: OVERRIDE_TEMPLATE
        text = savedText
        isLoading = false
    }

    fun save() {
        isSaving = true
        val content = text
        scope.launch {
            val result = ContainerSystemdManager.setOverrideConf(containerName, unitName, content)
            isSaving = false
            if (result.isSuccess) {
                savedText = content
                hasExistingOverride = true
                snackbarHostState.showSuccess(context.getString(R.string.override_saved))
            } else {
                val message = (result.output + result.error).firstOrNull() ?: context.getString(R.string.failed_to_save_override)
                snackbarHostState.showError(message)
            }
        }
    }

    fun delete() {
        isSaving = true
        scope.launch {
            val result = ContainerSystemdManager.deleteOverrideConf(containerName, unitName)
            isSaving = false
            if (result.isSuccess) {
                savedText = OVERRIDE_TEMPLATE
                text = savedText
                hasExistingOverride = false
                snackbarHostState.showSuccess(context.getString(R.string.override_removed))
            } else {
                val message = (result.output + result.error).firstOrNull() ?: context.getString(R.string.failed_to_remove_override)
                snackbarHostState.showError(message)
            }
        }
    }

    val back = { if (text != savedText) askLeave = true else onNavigateBack() }
    BackHandler(enabled = text != savedText) { askLeave = true }

    Scaffold(
        topBar = {
            DsTopBar(
                stringResource(R.string.edit_override_title, unitName),
                onBack = back,
                titleStyle = MaterialTheme.typography.titleMedium
            ) {
                if (hasExistingOverride) {
                    IconButton(onClick = { askDelete = true }, enabled = !isSaving) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.delete_override))
                    }
                }
                IconButton(onClick = { save() }, enabled = !isLoading && !isSaving) {
                    Icon(Icons.Outlined.Save, stringResource(R.string.save_override))
                }
            }
        },
        snackbarHost = { DsSnackbarHost(snackbarHostState) }
    ) { padding ->
        // The keyboard takes its room from the field, so the line being typed stays in view
        Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            if (isLoading) {
                FullScreenLoading()
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxSize().padding(start = screenGutter(), end = screenGutter(), top = 8.dp, bottom = 16.dp),
                    textStyle = MonoMedium,
                    shape = MaterialTheme.shapes.large,
                    label = { Text("override.conf") },
                    placeholder = { Text(stringResource(R.string.override_placeholder), style = MonoMedium) }
                )
            }
        }
    }

    if (askDelete) {
        LoseTextDialog(
            title = stringResource(R.string.remove_override_title),
            body = stringResource(R.string.remove_override_body, unitName),
            keepLabel = stringResource(R.string.cancel),
            loseLabel = stringResource(R.string.remove),
            onKeep = { askDelete = false },
            onLose = { askDelete = false; delete() }
        )
    }
    if (askLeave) {
        LoseTextDialog(
            title = stringResource(R.string.discard_edits_title),
            body = stringResource(R.string.discard_override_body),
            keepLabel = stringResource(R.string.keep_editing),
            loseLabel = stringResource(R.string.discard),
            onKeep = { askLeave = false },
            onLose = { askLeave = false; onNavigateBack() }
        )
    }
    if (isSaving) {
        ProgressDialog(message = stringResource(if (hasExistingOverride) R.string.saving_override else R.string.applying_override))
    }
}

/** Asked before text is gone for good, the override's own or what was typed since. */
@Composable
private fun LoseTextDialog(title: String, body: String, keepLabel: String, loseLabel: String, onKeep: () -> Unit, onLose: () -> Unit) {
    DsDialog(
        onDismiss = onKeep,
        footer = { DialogFooterRow(keepLabel, loseLabel, onKeep, onLose, destructive = true) }
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
