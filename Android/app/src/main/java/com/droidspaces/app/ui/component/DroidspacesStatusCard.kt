package com.droidspaces.app.ui.component

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droidspaces.app.ui.viewmodel.BackendUpdate
import com.droidspaces.app.util.AppUpdateInfo
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.SystemInfoManager
import com.droidspaces.app.R

enum class DroidspacesStatus {
    Working,
    UpdateAvailable,
    NotInstalled,
    ModuleMissing
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DroidspacesStatusCard(
    status: DroidspacesStatus,
    backendUpdate: BackendUpdate = BackendUpdate.None,
    rebootRecommended: Boolean = false,
    version: String? = null,
    isChecking: Boolean = false,
    isRootAvailable: Boolean = true,
    refreshTrigger: Int = 0,
    appUpdate: AppUpdateInfo? = null,
    isKernelSupported: Boolean = true,
    onClick: () -> Unit = {}
) {
    val context = LocalContext.current
    // The update the app started by itself. Once it is done the card shows the new backend,
    // without waiting for the next status check to agree.
    val isUpdating = isRootAvailable && backendUpdate == BackendUpdate.Running
    val updateDone = isRootAvailable && backendUpdate == BackendUpdate.Done
    val updateFailed = isRootAvailable && backendUpdate == BackendUpdate.Failed &&
        status == DroidspacesStatus.UpdateAvailable
    val isWorking = isRootAvailable && isKernelSupported && !isUpdating &&
        (status == DroidspacesStatus.Working || updateDone)
    // Backend fine, kernel failed a MUST HAVE probe. Rendered like the root
    // state: no wordmark, no version, no mode pill, the whole card is the link.
    val kernelBlocked = isRootAvailable && !isKernelSupported && !isUpdating &&
        (status == DroidspacesStatus.Working || updateDone)

    var droidspacesVersion by remember {
        mutableStateOf(version ?: PreferencesManager.getInstance(context).cachedDroidspacesVersion)
    }
    // Never cleared: the pill below decides when it shows. Cleared for the length of an
    // update, the pill left the card when the update ended and came back in one frame,
    // once the new backend had answered.
    var backendMode by remember {
        mutableStateOf(PreferencesManager.getInstance(context).cachedBackendMode)
    }

    LaunchedEffect(status, backendUpdate, isRootAvailable, isKernelSupported, refreshTrigger) {
        if (isWorking) {
            droidspacesVersion = SystemInfoManager.getDroidspacesVersion(context)
            SystemInfoManager.getBackendMode(context)?.let { backendMode = it }
        }
    }

    val motion = MaterialTheme.motionScheme
    val accentColor by animateColorAsState(
        targetValue = when {
            isWorking -> MaterialTheme.colorScheme.primary
            isUpdating -> MaterialTheme.colorScheme.tertiary
            updateFailed || !isRootAvailable -> MaterialTheme.colorScheme.error
            status == DroidspacesStatus.UpdateAvailable -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.error
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "backend_accent"
    )
    val appVersion = remember {
        "v" + context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    val banner = when {
        !isRootAvailable -> context.getString(R.string.grant_root_message)
        kernelBlocked -> context.getString(R.string.kernel_unsupported_message)
        isUpdating -> context.getString(R.string.backend_updating_message, appVersion)
        updateDone && rebootRecommended -> context.getString(R.string.reboot_recommended)
        updateDone -> context.getString(R.string.backend_updated_message, appVersion)
        isWorking -> null
        updateFailed -> context.getString(R.string.backend_update_failed_message)
        status == DroidspacesStatus.UpdateAvailable -> context.getString(R.string.update_available_message)
        else -> context.getString(R.string.tap_to_fix_system)
    }
    // What the banner says while it folds away
    var lastBanner by remember { mutableStateOf("" to false) }
    SideEffect { if (banner != null) lastBanner = banner to updateDone }

    val cardShape = RoundedCornerShape(20.dp)
 
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().clip(cardShape),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(CardHeaderHeight),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Crossfade(
                    targetState = when {
                        !isRootAvailable -> context.getString(R.string.root_unavailable)
                        kernelBlocked -> context.getString(R.string.kernel_unsupported)
                        isUpdating -> context.getString(R.string.backend_updating)
                        updateFailed -> context.getString(R.string.backend_update_failed)
                        isChecking -> context.getString(R.string.backend_checking)
                        isWorking -> context.getString(R.string.backend_installed)
                        status == DroidspacesStatus.UpdateAvailable -> context.getString(R.string.backend_update_available)
                        else -> context.getString(R.string.backend_attention_required)
                    }.uppercase(),
                    animationSpec = motion.defaultEffectsSpec(),
                    label = "backend_status",
                    modifier = Modifier.weight(1f)
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Right side: mode pill. Fades, so a failed update does not drop it in one frame.
                AnimatedVisibility(
                    visible = (isWorking || isUpdating) && backendMode != null,
                    enter = fadeIn(motion.defaultEffectsSpec()),
                    exit = fadeOut(motion.defaultEffectsSpec())
                ) {
                    StatusPill(label = backendMode.orEmpty().uppercase(), color = accentColor, busy = isUpdating)
                }
            }

            HorizontalDivider(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            )

            // Wordmark and Version block
            Column {
                Text(
                    text = when {
                        isWorking || isUpdating -> "DROIDSPACES"
                        isRootAvailable && !kernelBlocked && status == DroidspacesStatus.UpdateAvailable -> "DROIDSPACES"
                        !isRootAvailable -> context.getString(R.string.root_unavailable)
                        kernelBlocked -> context.getString(R.string.kernel_unsupported)
                        status == DroidspacesStatus.NotInstalled -> context.getString(R.string.backend_not_installed)
                        else -> context.getString(R.string.backend_not_installed) // ModuleMissing: the click leads to the installer too
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp
                )

                if (isWorking || isUpdating || updateFailed) {
                    AnimatedContent(
                        targetState = droidspacesVersion ?: "---",
                        transitionSpec = {
                            (slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                                (slideOutVertically(motion.defaultSpatialSpec()) { -it } + fadeOut(motion.defaultEffectsSpec()))
                        },
                        label = "backend_version",
                        modifier = Modifier.padding(top = 4.dp)
                    ) { version ->
                        Text(
                            text = "${context.getString(R.string.version).uppercase()}: $version",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }

                // What is wrong, or what the update is doing
                AnimatedVisibility(
                    visible = banner != null,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                ) {
                    val (text, done) = if (banner != null) banner to updateDone else lastBanner
                    Surface(
                        // The gap is the banner's own, so that it folds with it: a column's
                        // spacing would go in one jump at the end.
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = accentColor.copy(alpha = 0.1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.Info,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = accentColor
                            )
                        }
                    }
                }
            }

            // App update banner, same slot and shape as the error banner above but
            // in tertiary, the "something to fetch" accent. Slides in once the
            // release check lands. The APK is never fetched in-app: this app holds
            // a root shell, so an APK download path is a supply-chain surface we
            // do not want. The row opens the GitHub release page instead.
            AnimatedVisibility(
                visible = appUpdate != null,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                val update = appUpdate ?: return@AnimatedVisibility
                val updateColor = MaterialTheme.colorScheme.tertiary
                Surface(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = updateColor.copy(alpha = 0.1f)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = updateColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = context.getString(R.string.app_update_message, update.version),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = updateColor,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = updateColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
