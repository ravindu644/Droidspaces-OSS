package com.droidspaces.app.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.BuildConfig
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.onWarningContainer
import com.droidspaces.app.ui.theme.warningContainer
import com.droidspaces.app.util.AppUpdateInfo
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.SystemInfoManager

/** Every state of the backend, as [DroidspacesStatusCard] shows it. The ones that [needsTap] carry a chevron. */
enum class DroidspacesStatus(val needsTap: Boolean = false) {
    Ready,
    Checking,
    Updating,
    Updated,
    RestartRecommended,
    UpdateFailed(needsTap = true),
    Damaged(needsTap = true),
    NotInstalled(needsTap = true),
    NoRoot(needsTap = true),
    KernelUnsupported(needsTap = true)
}

/** The state of the backend, first on Home. A ready one takes taps too, though they lead nowhere, so it has no chevron. */
@Composable
fun DroidspacesStatusCard(status: DroidspacesStatus, refreshTrigger: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager.getInstance(context) }
    // The last known answers stand until the backend has given new ones
    var version by remember { mutableStateOf(prefs.cachedDroidspacesVersion) }
    var mode by remember { mutableStateOf(prefs.cachedBackendMode) }
    LaunchedEffect(status, refreshTrigger) {
        // While it says Updated too, so the new version is there when the card goes back to Ready
        if (status == DroidspacesStatus.Ready || status == DroidspacesStatus.Updated) {
            version = SystemInfoManager.getDroidspacesVersion(context) ?: version ?: context.getString(R.string.unknown)
            mode = SystemInfoManager.getBackendMode(context) ?: mode
        }
    }

    val icon = when (status) {
        DroidspacesStatus.Ready -> Icons.Filled.CheckCircle
        DroidspacesStatus.Checking -> Icons.Filled.HourglassEmpty
        DroidspacesStatus.Updating -> null
        DroidspacesStatus.Updated -> Icons.Filled.DownloadDone
        DroidspacesStatus.RestartRecommended -> Icons.Filled.RestartAlt
        DroidspacesStatus.UpdateFailed -> Icons.Filled.SyncProblem
        DroidspacesStatus.Damaged -> Icons.Filled.Build
        DroidspacesStatus.NotInstalled -> Icons.Filled.Download
        DroidspacesStatus.NoRoot -> Icons.Filled.Tag
        DroidspacesStatus.KernelUnsupported -> Icons.Filled.Error
    }
    // The backend comes with the app and has its version
    val title = when (status) {
        DroidspacesStatus.Ready -> context.getString(R.string.backend_ready)
        DroidspacesStatus.Checking -> context.getString(R.string.backend_check)
        DroidspacesStatus.Updating -> context.getString(R.string.backend_updating_to, BuildConfig.VERSION_NAME)
        DroidspacesStatus.Updated -> context.getString(R.string.backend_updated)
        DroidspacesStatus.RestartRecommended -> context.getString(R.string.restart_recommended)
        DroidspacesStatus.UpdateFailed -> context.getString(R.string.update_failed)
        DroidspacesStatus.Damaged -> context.getString(R.string.backend_damaged)
        DroidspacesStatus.NotInstalled -> context.getString(R.string.backend_missing)
        DroidspacesStatus.NoRoot -> context.getString(R.string.root_needed)
        DroidspacesStatus.KernelUnsupported -> context.getString(R.string.kernel_unsupported)
    }
    val line = when (status) {
        // Empty for the moment before the first answer, so the card already has its height
        DroidspacesStatus.Ready -> version?.removePrefix("v")?.let {
            context.getString(
                when (mode) {
                    "DAEMON" -> R.string.backend_version_daemon
                    "DIRECT" -> R.string.backend_version_direct
                    else -> R.string.backend_version
                }, it
            )
        }.orEmpty()
        DroidspacesStatus.Checking -> context.getString(R.string.backend_check_hint)
        DroidspacesStatus.Updating -> context.getString(R.string.backend_updating_hint)
        DroidspacesStatus.Updated -> context.getString(R.string.backend_updated_hint, BuildConfig.VERSION_NAME)
        DroidspacesStatus.RestartRecommended -> context.getString(R.string.restart_recommended_hint)
        DroidspacesStatus.UpdateFailed -> context.getString(R.string.update_failed_hint)
        DroidspacesStatus.Damaged -> context.getString(R.string.backend_damaged_hint)
        DroidspacesStatus.NotInstalled -> context.getString(R.string.backend_missing_hint)
        DroidspacesStatus.NoRoot -> context.getString(R.string.root_needed_hint)
        DroidspacesStatus.KernelUnsupported -> context.getString(R.string.kernel_unsupported_hint)
    }
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (status) {
        DroidspacesStatus.Ready, DroidspacesStatus.Updated -> colors.primaryContainer to colors.onPrimaryContainer
        DroidspacesStatus.Checking -> colors.surfaceContainer to colors.onSurface
        DroidspacesStatus.Updating -> colors.tertiaryContainer to colors.onTertiaryContainer
        DroidspacesStatus.RestartRecommended -> colors.warningContainer to colors.onWarningContainer
        else -> colors.errorContainer to colors.onErrorContainer
    }
    StateCard(
        container = container,
        content = content,
        icon = icon,
        title = title,
        line = line,
        onClick = if (status.needsTap || status == DroidspacesStatus.Ready) onClick else null,
        chevron = status.needsTap,
        // The card changes by itself, so TalkBack says when it does
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/**
 * A newer version of the app, in a card of its own, so it never hides what the backend has to say.
 * The APK is never fetched in-app: this app holds a root shell, so an APK download path is a
 * supply-chain surface we do not want. A tap opens the GitHub release page instead.
 */
@Composable
fun AppUpdateCard(update: AppUpdateInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    StateCard(
        container = MaterialTheme.colorScheme.surfaceContainer,
        content = MaterialTheme.colorScheme.onSurface,
        icon = Icons.Filled.SystemUpdate,
        title = context.getString(R.string.app_update_available),
        line = context.getString(R.string.app_update_available_hint, update.version.removePrefix("v")),
        onClick = onClick
    )
}

@Composable
private fun StateCard(
    container: Color,
    content: Color,
    icon: ImageVector?,
    title: String,
    line: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    chevron: Boolean = true,
) {
    val motion = MaterialTheme.motionScheme
    // Read while drawing only, so a change of colour never recomposes the card
    val fill = animateColorAsState(container, motion.slowEffectsSpec(), label = "state_card_fill")
    AnimatedContent(
        targetState = CardFace(icon, title, line, content, chevron),
        modifier = modifier
            .padding(horizontal = screenGutter())
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .drawBehind { drawRect(fill.value) }
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.semantics(mergeDescendants = true) {}
            )
            .padding(20.dp),
        // Out fast and in slowly, so two titles are never readable on top of each other
        transitionSpec = {
            fadeIn(motion.slowEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using
                SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
        },
        // Another line under the same title just changes
        contentKey = { it.title },
        label = "state_card"
    ) { face ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                if (face.icon != null) Icon(face.icon, contentDescription = null, tint = face.content, modifier = Modifier.fillMaxSize())
                // As large as the circle of the tick that follows it
                else CircularProgressIndicator(Modifier.size(30.dp), face.content, strokeWidth = 3.dp, trackColor = Color.Transparent)
            }
            Column(Modifier.weight(1f)) {
                Text(face.title, style = MaterialTheme.typography.titleLarge, color = face.content)
                Text(face.line, style = MaterialTheme.typography.bodyMedium, color = face.content)
            }
            if (face.chevron) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = face.content)
        }
    }
}

/** What stands on a state card, so that the old state can fade out as it was. */
private data class CardFace(val icon: ImageVector?, val title: String, val line: String, val content: Color, val chevron: Boolean)
