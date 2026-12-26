package com.droidspaces.app.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ContainerConfigHost
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.util.ContainerConfigState
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ValidationUtils

@Composable
fun ContainerConfigScreen(
    initialState: ContainerConfigState = ContainerConfigState(),
    containerName: String = "",
    installedContainers: List<ContainerInfo> = emptyList(),
    onNext: (ContainerConfigState) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(initialState) }

    val errors = ValidationUtils.validateConfig(containerName, state, installedContainers, context)

    ContainerConfigHost(
        title = context.getString(R.string.configuration_title),
        onBack = onBack,
        bottomBar = {
            PrimaryActionBottomBar(
                label = context.getString(R.string.next_storage),
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                onClick = { onNext(state) },
                enabled = errors.isValid
            )
        },
        state = state,
        onStateChange = { state = it },
        installedContainers = installedContainers,
        selfName = containerName,
        errors = errors
    )
}
