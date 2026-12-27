package com.droidspaces.app.ui.component

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.viewmodel.ActionState
import com.droidspaces.app.ui.viewmodel.ContainerAction
import com.droidspaces.app.util.AnimationUtils
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.ResourceLimits

/** What a [ContainerCard] can ask for. One object for the whole list, so that no card gets a new one when the list changes. */
@Immutable
data class ContainerCardActions(
    val onRun: (ContainerInfo, ContainerAction) -> Unit,
    val onOpen: (ContainerInfo) -> Unit,
    val onShowLog: (ContainerInfo) -> Unit,
    val onEdit: (ContainerInfo) -> Unit,
    val onChangeImage: (ContainerInfo) -> Unit,
    val onExport: (ContainerInfo) -> Unit,
    val onUninstall: (ContainerInfo) -> Unit,
)

/**
 * A container on the Containers tab: what it is over what can be done with it. [last] is the last
 * action on it. While that runs nothing on the card moves: the ring turns, the word changes, the
 * buttons fade and the log button blinks. [checking] is until the backend has said whether the
 * container runs: the saved list a new start shows does not know.
 */
@Composable
fun ContainerCard(
    container: ContainerInfo, checking: Boolean, last: ActionState?, actions: ContainerCardActions, icons: ContainerFactIcons, modifier: Modifier = Modifier
) {
    val busy = last?.busy == true
    val running = if (busy) last!!.wasRunning else container.isRunning
    SettingsGroup(modifier) {
        Info(container, running, checking, busy, last, actions, icons)
        Buttons(running, busy || checking) { actions.onRun(container, it) }
    }
}

@Composable
private fun Info(
    container: ContainerInfo, running: Boolean, checking: Boolean, busy: Boolean, last: ActionState?, actions: ContainerCardActions, icons: ContainerFactIcons
) {
    val context = LocalContext.current
    // A failed start says nothing any more once the container runs, however it got there
    val failed = last != null && last.failed && when (last.action) {
        ContainerAction.START -> !running
        ContainerAction.STOP -> running
        else -> true
    }
    val word = when {
        busy -> last!!.action.running
        failed -> last!!.action.failed
        checking -> R.string.checking
        running -> R.string.status_running
        else -> R.string.status_stopped
    }
    // Written behind our back once the distro is known, so it is read again when that happens
    val iconVersion by ContainerOSInfoManager.iconCacheVersion
    val distro = remember(container.name, iconVersion) {
        ContainerOSInfoManager.getCachedOSInfo(container.name, context)?.let { it.prettyName ?: it.name }
    }
    val options = remember(container, context) { enabledOptions(context, container) }
    val compact = isCompactWidth()
    val logButton = @Composable {
        LogButton(container.name, busy, unread = last?.unread == true, onClick = { actions.onShowLog(container) })
    }

    Column(
        Modifier
            .groupRow()
            .then(if (running) Modifier.clickable { actions.onOpen(container) } else Modifier.semantics(mergeDescendants = true) {})
    ) {
        GroupRow(
            title = container.name,
            leading = {
                DistroIcon(
                    IconUtils.getDistroIcon(distro),
                    when {
                        busy -> DistroIconState.Changing
                        running -> DistroIconState.Running
                        failed -> DistroIconState.Failed
                        else -> DistroIconState.Stopped
                    }
                )
            },
            supporting = stringResource(word),
            supportingModifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            live = !checking || busy || failed,
            // An icon button has 12dp of its own around the glyph, which stands on the row's inset
            endPadding = iconButtonInset()
        ) {
            if (!compact) logButton()
            MoreButton(container, enabled = !busy, actions)
        }
        // Up by 4, so that the facts stand 8 under the name and its state
        Row(
            Modifier
                .offset(y = (-4).dp)
                .padding(start = rowInset(), end = if (compact) rowInset() - 12.dp else rowInset(), bottom = if (compact || options != null) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Facts(container, icons, Modifier.weight(1f))
            // Not in the menu: a hidden button cannot blink
            if (compact) logButton()
        }
        if (options != null) Text(
            options,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.offset(y = (-4).dp).padding(start = rowInset(), end = rowInset(), bottom = 8.dp)
        )
    }
}

/**
 * What is switched on in [container], or null when nothing is. Two are said elsewhere: IPv6 stands
 * with the network in [Facts], and hardware access includes the GPU.
 */
private fun enabledOptions(context: Context, container: ContainerInfo): String? = listOfNotNull(
    R.string.unprivileged_option.takeIf { container.unprivileged },
    R.string.android_storage.takeIf { container.enableAndroidStorage },
    R.string.hw_access_option.takeIf { container.enableHwAccess },
    R.string.gpu_option.takeIf { container.enableGpuMode && !container.enableHwAccess },
    R.string.anland_option.takeIf { container.enableAnland },
    R.string.zygone_option.takeIf { container.enableZygone },
    R.string.selinux_permissive.takeIf { container.selinuxPermissive },
    R.string.userns_option.takeIf { container.allowSandboxing },
    R.string.volatile_option.takeIf { container.volatileMode },
    R.string.cgroupv1_option.takeIf { container.forceCgroupv1 },
    R.string.privileged_option.takeIf { container.privileged.isNotEmpty() },
    R.string.custom_init.takeIf { container.customInit.isNotEmpty() },
    R.string.run_at_boot.takeIf { container.runAtBoot },
).takeIf { it.isNotEmpty() }?.joinToString { context.getString(it) }

/**
 * Network, disk, memory, processes, CPU and cores, in the config form's order and without what is
 * not set. Each value stands by its icon, which is why no two of them may look alike.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(container: ContainerInfo, icons: ContainerFactIcons, modifier: Modifier) {
    val context = LocalContext.current
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val network = when (container.netMode) {
            "nat" -> R.string.network_mode_nat_short
            "none" -> R.string.network_mode_none_short
            "gateway" -> R.string.network_mode_gateway_short
            "macvlan" -> R.string.network_mode_macvlan_short
            else -> R.string.network_mode_host_short
        }
        val ipv6 = if (container.disableIPv6) ", " + stringResource(R.string.ipv6_off) else ""
        IconFact(icons.network, stringResource(network) + ipv6, stringResource(R.string.network_mode))
        if (container.useSparseImage) container.sparseImageSizeGB?.let {
            IconFact(icons.disk, ResourceLimits.usageLabel(context, it * 1048576L, null), stringResource(R.string.sparse_image_section))
        }
        if (container.memoryLimit > 0) {
            IconFact(icons.memory, ResourceLimits.usageLabel(context, container.memoryLimit / 1024, null), stringResource(R.string.limit_memory))
        }
        if (container.pidsLimit > 0) IconFact(icons.processes, "${container.pidsLimit}", stringResource(R.string.limit_pids))
        if (container.cpuQuota > 0) IconFact(icons.cpu, ResourceLimits.cpuShare(container.cpuQuota), stringResource(R.string.limit_cpu))
        ResourceLimits.coresShort(container.cpusetCpus)?.let { IconFact(icons.cores, it, stringResource(R.string.limit_pin)) }
    }
}

/** The icons of [Facts]. Built once for the list, so a card that scrolls in has none to build. */
@Immutable
class ContainerFactIcons(val network: Painter, val disk: Painter, val memory: Painter, val processes: Painter, val cpu: Painter, val cores: Painter)

@Composable
fun rememberContainerFactIcons(): ContainerFactIcons {
    val network = rememberVectorPainter(Icons.Outlined.Public)
    val disk = painterResource(R.drawable.ic_disk)
    val memory = rememberVectorPainter(DsIcons.MemoryAlt)
    val processes = rememberVectorPainter(Icons.Outlined.AccountTree)
    val cpu = rememberVectorPainter(Icons.Outlined.Speed)
    val cores = rememberVectorPainter(Icons.Outlined.Memory)
    return remember { ContainerFactIcons(network, disk, memory, processes, cpu, cores) }
}

/** Blinks while there is something to watch, and stays lit in the error colours until a failure has been read. */
@Composable
private fun LogButton(name: String, busy: Boolean, unread: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val effects = MaterialTheme.motionScheme
    val glyph = animateColorAsState(
        when {
            busy -> colors.onSecondaryContainer
            unread -> colors.onErrorContainer
            else -> colors.onSurfaceVariant
        },
        effects.defaultEffectsSpec(), label = "log_glyph"
    )
    IconButton(onClick) {
        // Both fade, so the blink never stops halfway
        AnimatedVisibility(busy, enter = fadeIn(effects.defaultEffectsSpec()), exit = fadeOut(effects.defaultEffectsSpec())) { Blink() }
        AnimatedVisibility(unread, enter = fadeIn(effects.defaultEffectsSpec()), exit = fadeOut(effects.defaultEffectsSpec())) {
            Box(Modifier.size(40.dp).background(colors.errorContainer, CircleShape))
        }
        Icon(
            rememberVectorPainter(Icons.AutoMirrored.Outlined.Article),
            tint = ColorProducer { glyph.value },
            contentDescription = stringResource(R.string.view_logs_of, name)
        )
    }
}

@Composable
private fun Blink() {
    val color = MaterialTheme.colorScheme.secondaryContainer
    // From 0 to 1 on purpose: with animations off, Compose jumps to the target, so it stays lit
    val alpha = rememberInfiniteTransition(label = "log")
        .animateFloat(initialValue = 0f, targetValue = 1f, animationSpec = AnimationUtils.blinkSpec(), label = "blink")
    Box(Modifier.size(40.dp).drawBehind { drawCircle(color, alpha = alpha.value) })
}

@Composable
private fun MoreButton(container: ContainerInfo, enabled: Boolean, actions: ContainerCardActions) {
    // Null until the first tap: a card that is only scrolled past builds no menu
    var open by remember { mutableStateOf<Boolean?>(null) }
    Box {
        IconButton(
            onClick = { open = true },
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        ) {
            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.more_options_for, container.name))
        }
        if (open != null) DsMenu(
            expanded = open == true && enabled,
            onDismiss = { open = false },
            items = listOf(
                DsMenuItem(stringResource(R.string.edit_configuration), rememberVectorPainter(Icons.Outlined.Edit)) { actions.onEdit(container) },
                DsMenuItem(
                    stringResource(if (container.useSparseImage) R.string.resize_dialog_title else R.string.migrate_dialog_title),
                    painterResource(R.drawable.ic_disk)
                ) { actions.onChangeImage(container) },
                DsMenuItem(stringResource(R.string.export_as_tarball), rememberVectorPainter(Icons.Outlined.FileDownload)) { actions.onExport(container) }
            ),
            destructive = DsMenuItem(stringResource(R.string.uninstall_container_menu), rememberVectorPainter(Icons.Outlined.Delete)) {
                actions.onUninstall(container)
            }
        )
    }
}

/**
 * Restart and Stop, or Start alone. When the container has changed, Restart closes and Stop widens
 * over the whole row while it turns into Start, or the same backwards.
 */
@Composable
private fun Buttons(running: Boolean, busy: Boolean, onRun: (ContainerAction) -> Unit) {
    val motion = MaterialTheme.motionScheme
    val dim = animateFloatAsState(if (busy) 0.38f else 1f, motion.defaultEffectsSpec(), label = "dim")
    // 1 is Restart and Stop, 0 is Start alone
    val split by animateFloatAsState(if (running) 1f else 0f, motion.defaultSpatialSpec(), label = "split")
    Row(
        Modifier
            .groupRow()
            .fillMaxWidth()
            .padding(horizontal = rowInset(), vertical = 12.dp)
            .graphicsLayer { alpha = dim.value }
    ) {
        if (split > 0f) { // weight() throws on 0, and a closed button must not be there to tap
            ActionButton(
                onClick = { onRun(ContainerAction.RESTART) },
                enabled = running && !busy,
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .weight(split)
                    .graphicsLayer { alpha = (split * 2 - 1).coerceIn(0f, 1f) }
            ) {
                ActionLabel(stringResource(R.string.restart), Icons.Outlined.RestartAlt)
            }
            Spacer(Modifier.width(8.dp * split.coerceAtMost(1f)))
        }
        // One button that stays in place and turns from one into the other
        ActionButton(
            onClick = { onRun(if (running) ContainerAction.STOP else ContainerAction.START) },
            enabled = !busy,
            container = lerp(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceContainerHighest, split),
            content = lerp(MaterialTheme.colorScheme.onPrimary, MaterialTheme.colorScheme.onSurface, split),
            modifier = Modifier.weight(1f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                ActionLabel(stringResource(R.string.start), Icons.Outlined.PlayArrow, shown = 1f - split, silent = running)
                ActionLabel(stringResource(R.string.stop), Icons.Outlined.Stop, shown = split, silent = !running)
            }
        }
    }
}

/** Disabled it keeps its colours, because the row fades as a whole. */
@Composable
private fun ActionButton(
    onClick: () -> Unit,
    enabled: Boolean,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    label: @Composable () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(container, content, container, content),
        contentPadding = PaddingValues(8.dp)
    ) { label() }
}

/** [silent] is the label on its way out, which TalkBack must not read. */
@Composable
private fun ActionLabel(label: String, icon: ImageVector, shown: Float = 1f, silent: Boolean = false) {
    Row(
        modifier = Modifier
            .graphicsLayer { alpha = shown.coerceIn(0f, 1f) }
            .then(if (silent) Modifier.clearAndSetSemantics {} else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isCompactWidth()) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        // Never wraps or ellipsizes while the button moves, which clips it
        Text(label, maxLines = 1, softWrap = false)
    }
}
