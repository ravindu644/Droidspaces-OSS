package com.droidspaces.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.SetupActionBar
import com.droidspaces.app.ui.component.SetupBody
import com.droidspaces.app.ui.component.SetupFrame
import com.droidspaces.app.ui.component.SetupHero
import com.droidspaces.app.ui.component.SetupPage
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.theme.onWarningContainer
import com.droidspaces.app.ui.theme.warningContainer
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import com.droidspaces.app.util.HostCapabilities

private enum class InstallPhase { Installing, Success, Warning, Failed }

@Composable
fun InstallationScreen(
    appStateViewModel: AppStateViewModel,
    onInstallationComplete: () -> Unit,
    // After the first setup a failure can be left: the old backend may still run containers
    isSetupCompleted: Boolean
) {
    val context = LocalContext.current

    // Install orchestration and state live in AppStateViewModel, so they
    // survive rotation; these are Compose state reads and recompose.
    val isSuccess = appStateViewModel.isInstallSuccess
    val errorMessage = appStateViewModel.installErrorMessage
    val rebootRecommended = appStateViewModel.installRebootRecommended
    val kernelUnsupported = HostCapabilities.state.collectAsState().value?.requirementsMet == false

    // The ViewModel outlives this screen and performInstallation() resets the
    // previous outcome only once the effect below runs, which is after the
    // first frame. Until then, show the loader rather than the stale result.
    var started by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val phase = when {
        !started -> InstallPhase.Installing
        isSuccess && kernelUnsupported -> InstallPhase.Warning
        isSuccess -> InstallPhase.Success
        errorMessage != null -> InstallPhase.Failed
        else -> InstallPhase.Installing
    }
    val done = phase != InstallPhase.Installing
    val motion = MaterialTheme.motionScheme

    // Completely block the back gesture in every state. This screen must be
    // left only via Continue, whose handler decides the next
    // destination and triggers the post-install refresh. A raw back-stack pop
    // would skip that and strand the user on a stale screen (e.g. the
    // "update available" card still showing after the update finished).
    BackHandler(enabled = true) {
        // Intentionally no-op while installing, on success and on error.
    }

    LaunchedEffect(attempt) {
        // Built anew by a light or dark switch: the run it shows goes on, or has ended
        val ended = isSuccess || errorMessage != null
        if (started && attempt == 0 && ended) return@LaunchedEffect
        started = true
        appStateViewModel.install()
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // Disabled and invisible until the work is finished, whether it succeeded or
            // failed. It keeps its space the whole time so the content above does not jump
            // when it appears.
            val failed = phase == InstallPhase.Failed
            // The label holds while a new attempt fades the button out
            val retry = failed || (!done && attempt > 0)
            val barAlpha = animateFloatAsState(
                targetValue = if (done) 1f else 0f,
                animationSpec = motion.fastEffectsSpec(),
                label = "continue_alpha"
            )
            SetupActionBar(
                label = context.getString(if (retry) R.string.try_again else R.string.continue_button),
                icon = if (retry) Icons.Outlined.Refresh else Icons.Outlined.Check,
                onClick = { if (failed) attempt++ else onInstallationComplete() },
                modifier = Modifier.graphicsLayer { alpha = barAlpha.value },
                enabled = done
            )
        }
    ) { innerPadding ->
        val scheme = MaterialTheme.colorScheme
        // One switch for the whole hero, so a new phase cannot get a glyph on the wrong tint.
        val (glyph, container, onContainer) = when (phase) {
            InstallPhase.Warning -> Triple(Icons.Outlined.WarningAmber, scheme.warningContainer, scheme.onWarningContainer)
            InstallPhase.Failed -> Triple(Icons.Outlined.Close, scheme.errorContainer, scheme.onErrorContainer)
            else -> Triple(Icons.Outlined.Check, scheme.primaryContainer, scheme.onPrimaryContainer)
        }
        SetupPage(innerPadding = innerPadding) {
            SetupFrame(
                title = context.getString(
                    when (phase) {
                        InstallPhase.Installing -> R.string.installing_droidspaces
                        InstallPhase.Failed -> R.string.installation_failed
                        else -> R.string.installation_complete
                    }
                ),
                hero = {
                    SetupHero(
                        loading = phase == InstallPhase.Installing,
                        glyph = glyph,
                        container = container,
                        onContainer = onContainer
                    )
                }
            ) {
                SetupBody(
                    text = when (phase) {
                        InstallPhase.Installing -> context.getString(R.string.installing_backend_message)
                        InstallPhase.Warning -> context.getString(R.string.backend_installed_unsupported_kernel)
                        InstallPhase.Failed -> errorMessage.orEmpty()
                        else -> context.getString(R.string.backend_installed_success)
                    }
                )

                if (phase == InstallPhase.Failed && isSetupCompleted) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = onInstallationComplete) { Text(context.getString(R.string.continue_button)) }
                }
                if (phase == InstallPhase.Success && rebootRecommended) {
                    Spacer(modifier = Modifier.height(24.dp))
                    WarningBlock(BlockMeaning.Info, context.getString(R.string.reboot_recommended))
                }
            }
        }
    }
}
