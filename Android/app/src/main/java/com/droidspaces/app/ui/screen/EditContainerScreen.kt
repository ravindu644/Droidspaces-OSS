package com.droidspaces.app.ui.screen

import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.WarningBlock
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ContainerConfigHost
import com.droidspaces.app.ui.component.GroupField
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.SaveActionBottomBar
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.errorIcon
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.util.FocusUtils
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.SystemInfoManager
import com.droidspaces.app.util.ValidationUtils
import com.droidspaces.app.util.toConfigState
import com.droidspaces.app.util.withConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.droidspaces.app.ui.component.ContainerTypePage
import androidx.compose.material3.Icon

@Composable
fun EditContainerScreen(
    container: ContainerInfo,
    containerViewModel: ContainerViewModel,
    onBack: () -> Unit,
    onConvert: (toUnprivileged: Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clearFocus = rememberClearFocus()

    // Editable config + baseline for change detection.
    var state by remember { mutableStateOf(container.toConfigState()) }
    var savedState by remember { mutableStateOf(container.toConfigState()) }

    // Hostname is edited here (the create wizard collects it on a separate screen).
    var hostname by remember { mutableStateOf(container.hostname) }
    var savedHostname by remember { mutableStateOf(container.hostname) }
    var hostnameError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hostname) {
        hostnameError = ValidationUtils.validateHostname(
            hostname.ifEmpty { ValidationUtils.sanitizeHostname(container.name) },
            context
        ).errorMessage
    }

    val errors = ValidationUtils.validateConfig(container.name, state, containerViewModel.containerList, context)

    val hasChanges by remember { derivedStateOf { state != savedState || hostname != savedHostname } }

    // A conversion that began and did not finish, for the Container Type page.
    var pendingConversion by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(container.name) { pendingConversion = ContainerManager.pendingConversion(container.name) }

    var isSaving by remember { mutableStateOf(false) }
    var isSaved by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasChanges) {
        if (hasChanges && isSaved) isSaved = false
    }

    // A config saved by an older app build may hold a value this kernel cannot
    // honour. Collect every correction, then write the file once, so the Save
    // pill stays idle for a change the user did not make.
    val caps by HostCapabilities.state.collectAsState()
    LaunchedEffect(caps) {
        val c = caps ?: return@LaunchedEffect
        state = c.coerce(state)
        val healed = c.coerce(savedState)
        if (healed == savedState) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            ContainerManager.updateContainerConfig(context, container.name, container.withConfig(healed))
        }.fold(
            onSuccess = { savedState = healed; containerViewModel.refresh() },
            onFailure = { errorMessage = it.message ?: context.getString(R.string.failed_to_update_config) }
        )
    }

    fun saveChanges() {
        scope.launch {
            isSaving = true
            isSaved = false
            saveFailed = false
            errorMessage = null
            try {
                val finalHostname = hostname.ifEmpty { ValidationUtils.sanitizeHostname(container.name) }
                val updatedConfig = container.withConfig(state).copy(hostname = finalHostname)
                withContext(Dispatchers.IO) {
                    ContainerManager.updateContainerConfig(context, container.name, updatedConfig)
                }.getOrThrow()
                hostname = finalHostname
                savedHostname = finalHostname
                savedState = state
                containerViewModel.refresh()
                SystemInfoManager.refreshSELinuxStatus()
                isSaved = true
            } catch (e: Exception) {
                errorMessage = e.message ?: context.getString(R.string.failed_to_update_config)
                saveFailed = true
            }
            isSaving = false
        }
    }

    val isReadyToSave = !isSaving && !isSaved && hasChanges && hostnameError == null && errors.isValid

    ContainerConfigHost(
        title = context.getString(R.string.edit_container_title, container.name),
        onBack = onBack,
        bottomBar = {
            SaveActionBottomBar(
                isSaved = isSaved,
                isSaving = isSaving,
                canSave = isReadyToSave,
                onSave = { clearFocus(); saveChanges() },
                saveLabel = context.getString(R.string.save_changes),
                savingLabel = context.getString(R.string.saving),
                savedLabel = context.getString(R.string.saved),
                failed = saveFailed
            )
        },
        state = state,
        onStateChange = { state = it },
        installedContainers = containerViewModel.containerList,
        selfName = container.name,
        errors = errors,
        unsaved = hasChanges && !isSaving,
        typePage = { close ->
            ContainerTypePage(
                containerName = container.name,
                unprivileged = container.unprivileged,
                pendingTo = pendingConversion,
                unsaved = hasChanges,
                saved = savedState,
                onConvert = onConvert,
                onClose = close
            )
        },
        leadingContent = {
            val gutter = Modifier.padding(start = screenGutter(), end = screenGutter(), bottom = 12.dp)
            errorMessage?.let { WarningBlock(BlockMeaning.Danger, it, gutter) }

            if (container.isRunning) {
                WarningBlock(BlockMeaning.Info, context.getString(R.string.changes_take_effect_after_restart), gutter, title = context.getString(R.string.container_is_running))
            }

            GroupHeader(context.getString(R.string.config_general))
            SettingsGroup {
                GroupField {
                    OutlinedTextField(
                        value = hostname,
                        onValueChange = { hostname = it },
                        label = { Text(context.getString(R.string.hostname)) },
                        placeholder = { Text(ValidationUtils.sanitizeHostname(container.name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        isError = hostnameError != null,
                        trailingIcon = errorIcon(hostnameError != null),
                        supportingText = { Text(hostnameError ?: context.getString(R.string.hostname_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        leadingIcon = { Icon(Icons.Outlined.Computer, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                        keyboardActions = FocusUtils.clearFocusKeyboardActions()
                    )
                }
            }
        }
    )
}
