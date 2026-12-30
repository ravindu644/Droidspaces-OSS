package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ConfigPageScaffold
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.RowIcon
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.netModeLabel
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.ResourceLimits
import com.droidspaces.app.util.ValidationUtils

/** What is about to be installed. Only what is set: an option that is off is not listed. */
@Composable
fun InstallationSummaryScreen(
    config: ContainerInfo,
    tarballName: String,
    onInstall: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    ConfigPageScaffold(
        title = stringResource(R.string.installation_setup_summary),
        onBack = onBack,
        bottomBar = {
            PrimaryActionBottomBar(
                label = stringResource(R.string.install_container),
                icon = Icons.Outlined.InstallMobile,
                onClick = onInstall
            )
        }
    ) {
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            SummaryRow(IconUtils.getDistroIcon(IconUtils.distroInFileName(tarballName)), stringResource(R.string.container_singular), config.name)
            SummaryRow(Icons.Outlined.Computer, stringResource(R.string.hostname), config.hostname, mono = true)
            SummaryRow(Icons.Outlined.FolderZip, stringResource(R.string.tarball_label), tarballName, mono = true)
        }
        SettingsGroup {
            SummaryRow(
                Icons.Outlined.Shield,
                stringResource(R.string.ctype_title),
                stringResource(if (config.unprivileged) R.string.unprivileged_option else R.string.privileged_option)
            )
            SummaryRow(Icons.Outlined.Public, stringResource(R.string.network_mode), stringResource(netModeLabel(config.netMode)))
            if (config.netMode == "nat" && config.staticNatIp.isNotEmpty()) {
                SummaryRow(Icons.Outlined.NetworkCheck, stringResource(R.string.static_ip_address), config.staticNatIp, mono = true)
            }
        }
        SettingsGroup {
            val storage = stringResource(R.string.storage_configuration)
            val imageSize = config.sparseImageSizeGB.takeIf { config.useSparseImage }
            if (imageSize != null) {
                SummaryRow(
                    painterResource(R.drawable.ic_disk),
                    storage,
                    "${stringResource(R.string.sparse_image_section)} (${stringResource(R.string.memory_gb, imageSize)})"
                )
            } else {
                SummaryRow(Icons.Outlined.Folder, storage, stringResource(R.string.directory_label))
            }
            // Derived from the resolved rootfs, not from the name, so a container
            // installed on another volume is not reported as living under /data.
            SummaryRow(
                Icons.Outlined.Folder,
                stringResource(R.string.installation_path_label),
                config.rootfsPath.substringBeforeLast('/'),
                mono = true
            )
        }

        val turnedOn = listOfNotNull(
            (Icons.Outlined.NetworkCheck to R.string.disable_ipv6).takeIf { config.disableIPv6 },
            (DsIcons.Logo to R.string.android_storage).takeIf { config.enableAndroidStorage },
            (Icons.Outlined.Devices to R.string.hardware_access).takeIf { config.enableHwAccess },
            (Icons.Outlined.DeveloperBoard to R.string.gpu_access).takeIf { !config.enableHwAccess && config.enableGpuMode },
            (Icons.Outlined.DesktopWindows to R.string.enable_anland).takeIf { config.enableAnland },
            (DsIcons.Zygone to R.string.enable_zygone).takeIf { config.enableZygone },
            (Icons.Outlined.Security to R.string.selinux_permissive).takeIf { config.selinuxPermissive },
            (Icons.Outlined.Groups to R.string.allow_userns).takeIf { config.allowSandboxing },
            (Icons.Outlined.AutoDelete to R.string.volatile_mode).takeIf { config.volatileMode },
            (Icons.Outlined.PowerSettingsNew to R.string.run_at_boot).takeIf { config.runAtBoot },
            (Icons.Outlined.Layers to R.string.force_cgroupv1).takeIf { config.forceCgroupv1 },
        )
        val memory = ResourceLimits.memoryLabel(context, config)
        val pids = ResourceLimits.pidsLabel(context, config)
        val cpu = ResourceLimits.cpuLabel(context, config)
        val pin = ResourceLimits.pinLabel(context, config.cpusetCpus)
        val hasLimits = listOf(memory, pids, cpu, pin).any { it != null }
        val envCount = ValidationUtils.countEnvVars(config.envFileContent)
        val hasPaths = envCount > 0 || config.bindMounts.isNotEmpty() || config.upstreamInterfaces.isNotEmpty() || config.portForwards.isNotEmpty()

        val hasOptions = turnedOn.isNotEmpty() || config.privileged.isNotEmpty()
        if (hasOptions || (!hasLimits && !hasPaths)) {
            GroupHeader(stringResource(R.string.summary_turned_on))
            SettingsGroup {
                turnedOn.forEach { (icon, label) -> OptionRow(icon, stringResource(label)) }
                if (config.privileged.isNotEmpty()) {
                    SummaryRow(Icons.Outlined.GppMaybe, stringResource(R.string.privileged_mode), config.privileged, mono = true)
                }
                if (!hasOptions) OptionRow(Icons.Outlined.Tune, stringResource(R.string.no_options_enabled))
            }
        }
        if (hasLimits) {
            GroupHeader(stringResource(R.string.summary_limits))
            SettingsGroup {
                if (memory != null) {
                    SummaryRow(
                        DsIcons.MemoryAlt,
                        stringResource(R.string.limit_memory),
                        if (config.allowSwap) stringResource(R.string.summary_memory_swap, memory) else memory
                    )
                }
                if (pids != null) SummaryRow(Icons.Outlined.AccountTree, stringResource(R.string.limit_pids), pids)
                if (cpu != null) SummaryRow(Icons.Outlined.Speed, stringResource(R.string.limit_cpu), cpu)
                if (pin != null) SummaryRow(Icons.Outlined.PushPin, stringResource(R.string.limit_pin), pin)
            }
        }
        if (hasPaths) {
            GroupHeader(stringResource(R.string.summary_paths_ports))
            SettingsGroup {
                if (envCount > 0) {
                    SummaryRow(
                        Icons.Outlined.Code,
                        stringResource(R.string.environment_variables),
                        pluralStringResource(R.plurals.environment_variable_count, envCount, envCount)
                    )
                }
                if (config.bindMounts.isNotEmpty()) {
                    SummaryRow(
                        Icons.Outlined.FolderOpen,
                        stringResource(R.string.bind_mounts),
                        config.bindMounts.joinToString("\n") { "${it.src} \u2192 ${it.dest}" },
                        mono = true
                    )
                }
                if (config.upstreamInterfaces.isNotEmpty()) {
                    SummaryRow(
                        Icons.Outlined.Public,
                        stringResource(R.string.upstream_interface_title),
                        config.upstreamInterfaces.joinToString(", "),
                        mono = true
                    )
                }
                if (config.portForwards.isNotEmpty()) {
                    SummaryRow(
                        Icons.Outlined.SwapHoriz,
                        stringResource(R.string.port_forwarding),
                        config.portForwards.joinToString("\n") { "${it.hostPort} \u2192 ${it.containerPort ?: it.hostPort} (${it.proto})" },
                        mono = true
                    )
                }
            }
        }
    }
}

/** An option that is on. The group's own label says so, so the row needs no second line. */
@Composable
private fun OptionRow(icon: ImageVector, label: String) =
    GroupRow(title = label, modifier = Modifier.groupRow(), leading = { RowIcon(icon) })

/** A setting with its choice: the other way round from a settings row, because here the choice is what you read. */
@Composable
private fun SummaryRow(icon: Painter, label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .groupRow()
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(horizontal = rowInset(), vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(rowInset()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = if (mono) MonoMedium else MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SummaryRow(icon: ImageVector, label: String, value: String, mono: Boolean = false) =
    SummaryRow(rememberVectorPainter(icon), label, value, mono)
