package com.droidspaces.app.ui.screen

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.droidspaces.app.R
import com.droidspaces.app.service.LongOperation
import com.droidspaces.app.service.LongOperationService
import com.droidspaces.app.ui.component.ConfirmPhraseField
import com.droidspaces.app.ui.component.ContainerCard
import com.droidspaces.app.ui.component.ContainerCardActions
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.EmptyState
import com.droidspaces.app.ui.component.ErrorState
import com.droidspaces.app.ui.component.ExportContainerDialog
import com.droidspaces.app.ui.component.rememberOperationNotificationGate
import com.droidspaces.app.ui.component.KernelUnsupportedState
import com.droidspaces.app.ui.component.LogSheet
import com.droidspaces.app.ui.component.NoLeavingLine
import com.droidspaces.app.ui.component.RootUnavailableState
import com.droidspaces.app.ui.component.RootfsRepoSheet
import com.droidspaces.app.ui.component.rememberContainerFactIcons
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.util.AnimatedListEntry
import com.droidspaces.app.ui.util.LoadingContent
import com.droidspaces.app.ui.util.ProgressDialog
import com.droidspaces.app.ui.util.rememberAnimatedEntries
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.util.showSuccess
import com.droidspaces.app.ui.viewmodel.ContainerAction
import com.droidspaces.app.ui.viewmodel.ContainerOperationsViewModel
import com.droidspaces.app.ui.viewmodel.ContainerViewModel
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.FilePickerUtils
import com.droidspaces.app.util.ValidationUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** The Containers tab: a card for every container, and the button that adds one. */
@Composable
fun ContainersScreen(
    isBackendAvailable: Boolean,
    isRootAvailable: Boolean = true,
    isKernelSupported: Boolean = true,
    onNavigateToInstallation: (Uri) -> Unit = {},
    onNavigateToEditContainer: (String) -> Unit = {},
    onNavigateToContainerDetails: (String) -> Unit = {},
    containerViewModel: ContainerViewModel,
    bottomBarInset: Dp = 0.dp,
    // The tabs stay composed, so being composed does not mean being looked at
    isVisible: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val operationGate = rememberOperationNotificationGate()
    val opsViewModel: ContainerOperationsViewModel = viewModel()
    val snackbarHostState = remember { SnackbarHostState() }

    var askUninstall by remember { mutableStateOf<ContainerInfo?>(null) }
    var askImageSize by remember { mutableStateOf<ContainerInfo?>(null) }
    var askExport by remember { mutableStateOf<ContainerInfo?>(null) }
    // Saved, because Android's own save page may take this one's memory
    var exportName by rememberSaveable { mutableStateOf<String?>(null) }
    var exportEnv by rememberSaveable { mutableStateOf(false) }
    var showRepoSheet by remember { mutableStateOf(false) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gzip")
    ) { uri: Uri? ->
        val name = exportName
        exportName = null
        if (uri != null && name != null) LongOperationService.start(context, LongOperation.Export(name, uri, exportEnv))
    }
    fun export(container: ContainerInfo, includeEnv: Boolean) {
        exportName = container.name
        exportEnv = includeEnv
        exportFileLauncher.launch(exportFileName(container.name))
    }

    // Any file at all: MIME types are unreliable for tar.xz and tar.gz, so the name decides
    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val (isValid, fileName) = FilePickerUtils.isValidTarball(context, uri)
            if (isValid && fileName != null) {
                onNavigateToInstallation(uri)
            } else {
                snackbarHostState.showError(
                    if (fileName != null) context.getString(R.string.file_picker_error, fileName)
                    else context.getString(R.string.file_picker_error_unknown)
                )
            }
        }
    }

    fun run(container: ContainerInfo, action: ContainerAction) =
        opsViewModel.run(container, action, containerViewModel::reload)

    // One object for as long as the screen lives, so that a new list alone draws no card again
    val factIcons = rememberContainerFactIcons()
    val cardActions = remember(onNavigateToContainerDetails, onNavigateToEditContainer) {
        ContainerCardActions(
            onRun = { container, action -> run(container, action) },
            onOpen = { onNavigateToContainerDetails(it.name) },
            onShowLog = { opsViewModel.showLog(it.name) },
            onEdit = { onNavigateToEditContainer(it.name) },
            // Asked here, before the size and before the save dialog makes its file: see the gate
            onChangeImage = { operationGate { askImageSize = it } },
            onExport = {
                operationGate {
                    // A stopped container without variables leaves nothing to ask or to say
                    if (it.isRunning || ValidationUtils.countEnvVars(it.envFileContent) > 0) askExport = it else export(it, false)
                }
            },
            onUninstall = { askUninstall = it }
        )
    }

    // Removed cards stay here until they finish leaving, so the empty state waits for them.
    val entries = rememberAnimatedEntries(containerViewModel.containerList, containerViewModel.isFirstLoad) { it.name }

    Box(Modifier.fillMaxSize()) {
        // The bar floats over the page, so what is centred is centred in what is left
        val page = Modifier.padding(bottom = bottomBarInset)
        val usable = isRootAvailable && isBackendAvailable && isKernelSupported
        LoadingContent(usable && entries.isEmpty() && containerViewModel.isFirstLoad, indicatorModifier = page) {
            when {
                !isRootAvailable -> RootUnavailableState(page)
                !isBackendAvailable -> ErrorState(modifier = page)
                !isKernelSupported -> KernelUnsupportedState(page)
                entries.isEmpty() -> EmptyState(
                    icon = DsIcons.Logo,
                    title = stringResource(R.string.no_containers_installed),
                    description = stringResource(R.string.install_container_description),
                    modifier = page
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    // The last card can be scrolled clear of the add button
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomBarInset + AddButtonSpace)
                ) {
                    items(entries, key = { it.key }) { entry ->
                        val container = entry.item
                        // Only the card an action is about draws again when it begins and ends
                        val last by remember(container.name) { derivedStateOf { opsViewModel.actions[container.name] } }
                        AnimatedListEntry(entry) { ContainerCard(container, containerViewModel.isFirstLoad, last, cardActions, factIcons) }
                    }
                }
            }
        }

        if (usable) {
            AddButton(
                isVisible = isVisible,
                bottomBarInset = bottomBarInset,
                onRepository = { showRepoSheet = true },
                onFile = { filePickerLauncher.launch("*/*") }
            )
        }

        DsSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomBarInset + if (usable) AddButtonSpace + 16.dp else 16.dp)
        )
    }

    if (showRepoSheet) {
        key(LocalConfiguration.current.orientation) {
            RootfsRepoSheet(
                onDismiss = { showRepoSheet = false },
                // The sheet is a window of its own, and would lie on the wizard until this page has slid away
                onInstall = {
                    showRepoSheet = false
                    onNavigateToInstallation(it)
                }
            )
        }
    }

    opsViewModel.openLog?.let { ContainerLogSheet(it, opsViewModel) }

    askExport?.let { container ->
        ExportContainerDialog(
            containerName = container.name,
            isRunning = container.isRunning,
            envCount = ValidationUtils.countEnvVars(container.envFileContent),
            onConfirm = { includeEnv ->
                askExport = null
                export(container, includeEnv)
            },
            onDismiss = { askExport = null }
        )
    }

    askImageSize?.let { container ->
        ImageSizeDialog(
            container = container,
            onConfirm = { size ->
                askImageSize = null
                LongOperationService.start(
                    context,
                    if (container.useSparseImage) LongOperation.Resize(container.name, size)
                    else LongOperation.Migrate(container.name, size)
                )
            },
            onDismiss = { askImageSize = null }
        )
    }

    askUninstall?.let { container ->
        UninstallConfirmationDialog(
            containerName = container.name,
            onConfirm = {
                askUninstall = null
                run(container, ContainerAction.UNINSTALL)
            },
            onDismiss = { askUninstall = null }
        )
    }

    val uninstalling by remember {
        derivedStateOf { opsViewModel.actions.entries.find { it.value.busy && it.value.action == ContainerAction.UNINSTALL }?.key }
    }
    uninstalling?.let {
        ProgressDialog(
            message = stringResource(if (opsViewModel.stoppingFirst) R.string.stopping_container else R.string.uninstalling_container),
            detail = it
        )
    }
    val uninstalled = opsViewModel.uninstalled
    LaunchedEffect(uninstalled) {
        if (uninstalled != null) {
            snackbarHostState.showSuccess(context.getString(R.string.container_uninstalled_success, uninstalled))
            opsViewModel.uninstalled = null
        }
    }
}

/** From the bottom bar to the top of the add button: 16 and its own 56. */
private val AddButtonSpace = 72.dp

/** The plus, which turns into a cross while the two ways to install a container stand above it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.AddButton(isVisible: Boolean, bottomBarInset: Dp, onRepository: () -> Unit, onFile: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // On another tab it must neither stay open nor keep the back button
    LaunchedEffect(isVisible) { if (!isVisible) expanded = false }
    BackHandler(expanded && isVisible) { expanded = false }

    if (expanded) {
        // A tap anywhere behind closes it. TalkBack has the button itself and "Close menu" for that
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null) { expanded = false }
                .clearAndSetSemantics {}
        )
    }
    val description = stringResource(R.string.add_container)
    val state = stringResource(if (expanded) R.string.fab_menu_expanded else R.string.fab_menu_collapsed)
    val close = stringResource(R.string.close_menu)
    FloatingActionButtonMenu(
        // It brings 16dp of its own on every side
        modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = bottomBarInset),
        expanded = expanded,
        button = {
            ToggleFloatingActionButton(
                modifier = Modifier.semantics {
                    traversalIndex = -1f
                    contentDescription = description
                    stateDescription = state
                },
                checked = expanded,
                onCheckedChange = { expanded = it }
            ) {
                val icon by remember { derivedStateOf { if (checkedProgress > 0.5f) Icons.Outlined.Close else Icons.Outlined.Add } }
                Icon(rememberVectorPainter(icon), contentDescription = null, modifier = Modifier.animateIcon({ checkedProgress }))
            }
        }
    ) {
        FloatingActionButtonMenuItem(
            onClick = {
                expanded = false
                onRepository()
            },
            icon = { Icon(Icons.Outlined.CloudDownload, contentDescription = null) },
            text = { Text(stringResource(R.string.repo_fab_label)) }
        )
        // Last item, nearest the thumb. TalkBack reaches the close button before the
        // first item, so the last one offers a close action of its own.
        FloatingActionButtonMenuItem(
            modifier = Modifier.semantics {
                isTraversalGroup = true
                customActions = listOf(CustomAccessibilityAction(close) { expanded = false; true })
            },
            onClick = {
                expanded = false
                onFile()
            },
            icon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
            text = { Text(stringResource(R.string.install_from_file)) }
        )
    }
}

/** A container's last action, live while it runs. The one from before the app started comes from its saved log. */
@Composable
private fun ContainerLogSheet(name: String, opsViewModel: ContainerOperationsViewModel) {
    val saved = remember(name) { opsViewModel.savedLog(name) }
    LogSheet(
        title = name,
        logs = opsViewModel.logs[name] ?: saved,
        onDismiss = opsViewModel::closeLog,
        subtitle = opsViewModel.actions[name]?.logLine(LocalContext.current),
        onClear = { opsViewModel.clearLog(name) }
    )
}

/** <name>_yyyyMMdd_HHmmss.tar.gz, the name the save dialog suggests. */
private fun exportFileName(containerName: String): String =
    "${containerName}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.tar.gz"

/** How big the image will be: for a container that has one, or for one that moves into its first. */
@Composable
private fun ImageSizeDialog(container: ContainerInfo, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    val resize = container.useSparseImage
    val current = container.sparseImageSizeGB.takeIf { resize }
    // A resize starts empty: with the size it has filled in, the first tap on Continue would resize nothing
    var text by rememberSaveable { mutableStateOf(if (resize) "" else "8") }
    val size = text.toIntOrNull()
    val error = when {
        text.isEmpty() -> null
        size == null || size !in 4..512 -> stringResource(R.string.enter_size_between_4_512_gb)
        size == current -> stringResource(R.string.resize_same_as_current, size)
        else -> null
    }

    DsDialog(
        onDismiss = onDismiss,
        footer = {
            DialogFooterRow(
                dismissLabel = stringResource(R.string.cancel),
                confirmLabel = stringResource(R.string.continue_button),
                onDismiss = onDismiss,
                onConfirm = { size?.let(onConfirm) },
                confirmEnabled = size != null && error == null
            )
        }
    ) {
        Text(
            stringResource(if (resize) R.string.resize_dialog_title else R.string.migrate_dialog_title),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            stringResource(if (resize) R.string.resize_dialog_message else R.string.migrate_dialog_message, container.name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = text,
            onValueChange = { new -> if (new.all(Char::isDigit)) text = new },
            label = { Text(stringResource(R.string.size_gb)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            isError = error != null,
            trailingIcon = if (error != null) {
                { Icon(Icons.Outlined.ErrorOutline, contentDescription = null) }
            } else null,
            supportingText = {
                Text(
                    error ?: if (current != null) stringResource(R.string.size_now_hint, current)
                    else stringResource(R.string.size_range_hint)
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        NoLeavingLine(container.name, container.isRunning)
    }
}

@Composable
private fun UninstallConfirmationDialog(containerName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var confirmText by rememberSaveable { mutableStateOf("") }

    DsDialog(
        onDismiss = onDismiss,
        footer = {
            DialogFooterRow(
                dismissLabel = stringResource(R.string.cancel),
                confirmLabel = stringResource(R.string.uninstall),
                onDismiss = onDismiss,
                onConfirm = onConfirm,
                confirmEnabled = confirmText == containerName,
                destructive = true
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.uninstall_container_title), style = MaterialTheme.typography.titleLarge)
        }
        // The name stands out by its colour, in a sentence every language builds its own way
        val message = stringResource(R.string.uninstall_container_message, containerName)
        val at = message.indexOf(containerName)
        Text(
            buildAnnotatedString {
                append(message)
                if (at >= 0) addStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface), at, at + containerName.length)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ConfirmPhraseField(
            value = confirmText,
            onValueChange = { confirmText = it },
            instruction = stringResource(R.string.type_container_name_to_confirm),
            phrase = containerName,
            // A container name is case-sensitive; the keyboard must not upper-case it.
            capitalization = KeyboardCapitalization.None
        )
    }
}
