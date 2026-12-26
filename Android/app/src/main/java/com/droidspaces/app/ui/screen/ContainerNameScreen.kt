package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.GroupField
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.errorIcon
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.util.FocusUtils
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.ValidationUtils

/** Name and hostname. [close] is for the first page of the wizard; after the note about filled in settings it is the second. */
@Composable
fun ContainerNameScreen(
    initialName: String = "",
    initialHostname: String = "",
    existingContainerNames: List<String> = emptyList(),
    recommendationNotice: String? = null,
    close: Boolean,
    onNext: (String, String) -> Unit,
    onBack: () -> Unit
) {
    var containerName by remember { mutableStateOf(initialName) }
    var hostname by remember { mutableStateOf(initialHostname) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var hostnameError by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val nameFocusRequester = remember { FocusRequester() }
    val hostnameFocusRequester = remember { FocusRequester() }
    val clearFocus = rememberClearFocus()

    // Request focus on container name field when screen appears
    LaunchedEffect(Unit) {
        if (containerName.isEmpty()) {
            nameFocusRequester.requestFocus()
        }
    }

    // Check for duplicate name when container name changes (instant check using cached names)
    LaunchedEffect(containerName, existingContainerNames) {
        if (containerName.isNotBlank()) {
            // Validate format first (against the normalized name, which is what we store)
            val normalizedName = ValidationUtils.normalizeContainerName(containerName)
            val formatResult = ValidationUtils.validateContainerName(normalizedName, context)
            if (formatResult.isError) {
                nameError = formatResult.errorMessage
            } else {
                // Check for duplicate - instant check using cached names
                // Compare both exact names and sanitized names
                // This handles cases where user enters "My Container" and there's "My-Container" or vice versa
                val sanitizedInput = ContainerManager.sanitizeContainerName(normalizedName)
                val isDuplicate = existingContainerNames.any { existingName ->
                    // Check exact match (case-insensitive)
                    existingName.equals(normalizedName, ignoreCase = true) ||
                    // Check sanitized match (handles spaces vs dashes)
                    ContainerManager.sanitizeContainerName(existingName).equals(sanitizedInput, ignoreCase = true)
                }
                if (isDuplicate) {
                    nameError = context.getString(R.string.container_name_exists)
                } else {
                    nameError = null
                }
            }
        } else {
            nameError = null
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = { DsTopBar(context.getString(R.string.container_setup), onBack = onBack, close = close) },
        bottomBar = {
            val isNextValid = containerName.isNotBlank() && nameError == null && hostnameError == null
            PrimaryActionBottomBar(
                label = context.getString(R.string.next_container_type),
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                onClick = {
                    clearFocus()
                    val normalizedName = ValidationUtils.normalizeContainerName(containerName)
                    val nameResult = ValidationUtils.validateContainerName(normalizedName, context)
                    val hostnameResult = ValidationUtils.validateHostname(hostname.ifEmpty { ValidationUtils.sanitizeHostname(normalizedName) }, context)
                    if (!nameResult.isError && !hostnameResult.isError) {
                        onNext(normalizedName, hostname.ifEmpty { ValidationUtils.sanitizeHostname(normalizedName) })
                    } else {
                        nameError = nameResult.errorMessage
                        hostnameError = hostnameResult.errorMessage
                    }
                },
                enabled = isNextValid
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 24.dp)
            ) {
                recommendationNotice?.let {
                    WarningBlock(
                        BlockMeaning.Caution,
                        it,
                        Modifier.padding(horizontal = screenGutter()).padding(bottom = 12.dp),
                        title = context.getString(R.string.rootfs_config_unreadable)
                    )
                }

                SettingsGroup {
                    GroupField {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = containerName,
                                // Checked in the effect above, together with the names that are taken
                                onValueChange = { containerName = it },
                                label = { Text(context.getString(R.string.container_name_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text(context.getString(R.string.container_name_placeholder)) },
                                isError = nameError != null,
                                trailingIcon = errorIcon(nameError != null),
                                supportingText = nameError?.let { { Text(it) } },
                                modifier = Modifier.fillMaxWidth().focusRequester(nameFocusRequester),
                                singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                leadingIcon = { Icon(DsIcons.Logo, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = KeyboardType.Text),
                                keyboardActions = KeyboardActions(
                                    onNext = { if (nameError == null) hostnameFocusRequester.requestFocus() }
                                )
                            )
                            OutlinedTextField(
                                value = hostname,
                                onValueChange = {
                                    hostname = it
                                    hostnameError = ValidationUtils.validateHostname(it, context).errorMessage
                                },
                                label = { Text(context.getString(R.string.hostname)) },
                                placeholder = { Text(context.getString(R.string.hostname_placeholder)) },
                                isError = hostnameError != null,
                                trailingIcon = errorIcon(hostnameError != null),
                                supportingText = { Text(hostnameError ?: context.getString(R.string.hostname_hint)) },
                                modifier = Modifier.fillMaxWidth().focusRequester(hostnameFocusRequester),
                                singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                leadingIcon = { Icon(Icons.Outlined.Computer, contentDescription = null) },
                                keyboardOptions = FocusUtils.doneKeyboardOptions,
                                keyboardActions = FocusUtils.clearFocusKeyboardActions()
                            )
                        }
                    }
                }
            }
        }
    }
}
