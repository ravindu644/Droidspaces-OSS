package com.droidspaces.app.ui.component

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.util.FocusUtils
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.util.ConfigErrors
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.ContainerConfigState
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.ResourceLimits
import com.droidspaces.app.util.ValidationUtils
import com.droidspaces.app.util.openUrl
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The root of the container config screen: one group per section, switches
 * inline, and a row for each setting that needs a page of its own ([onOpenPage]).
 *
 * State is fully hoisted: the caller owns a [ContainerConfigState] and gets
 * every edit through [onStateChange]. [errors] are worked out by the caller,
 * which needs them to gate its action button, and only shown here so the
 * network row can say why Save is blocked.
 */
@Composable
fun ContainerConfigForm(
    state: ContainerConfigState,
    onStateChange: (ContainerConfigState) -> Unit,
    onOpenPage: (ConfigPage) -> Unit,
    showTypeRow: Boolean = false,
    errors: ConfigErrors,
) {
    val context = LocalContext.current
    val clearFocus = rememberClearFocus()
    var showHwAccessDialog by rememberSaveable { mutableStateOf(false) }

    // Every change goes through these two, which read the state when it is made instead of holding
    // on to it. So a row's callbacks stay the same objects while somebody types, and Compose skips
    // every row but the one that changed. That is why this long form can be a plain Column.
    val latest by rememberUpdatedState(state)
    val push by rememberUpdatedState(onStateChange)
    val edit: ((ContainerConfigState) -> ContainerConfigState) -> Unit = remember { { change -> push(change(latest)) } }
    // A tap on a switch also takes the keyboard away
    val set: ((ContainerConfigState) -> ContainerConfigState) -> Unit = { clearFocus(); edit(it) }

    val caps by HostCapabilities.state.collectAsState()
    // Null until the first check --json lands or the cache loads; nothing is greyed out before then.
    fun ok(key: String) = caps?.has(key) ?: true
    // The user leaves to install Anland and comes straight back. Zygone's daemon can stop
    // and start within a boot, which the cached check --json does not see, so it is run again.
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        HostCapabilities.refreshApps(context)
        scope.launch { HostCapabilities.refresh(context) }
        onPauseOrDispose {}
    }
    // The Anland 5.x app has minSdk 30, so below Android 11 there is nothing to install.
    val anlandOs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val anland = anlandOs && ok("anland")
    val gpu = state.enableHwAccess || state.enableGpuMode
    val zygoneOs = ok("zygone_os")
    val zygoneModule = ok("zygone")
    val zygoneDaemon = ok("zygone_daemon")

    val isSeccompDisabled = seccompOff(state.privileged)
    val usernsSupported = ok("user_ns")

    // One pass: drop what the kernel cannot do, then the seccomp rule, then a
    // single state write so the Edit screen sees one change, not several.
    // Keyed on gpu too, so turning GPU or Hardware Access off takes Anland
    // down with it instead of leaving it checked behind a greyed switch.
    LaunchedEffect(caps, isSeccompDisabled, state.netMode, gpu) {
        var s = HostCapabilities.coerce(caps, state)
        // Asked of the corrected value: the pass above may just have cleared the flags.
        if (seccompOff(s.privileged) && usernsSupported) s = s.copy(allowSandboxing = true)
        if (s != state) onStateChange(s)
    }

    if (showHwAccessDialog) {
        HardwareAccessDialog(
            onConfirm = {
                edit { it.copy(enableHwAccess = true) }
                showHwAccessDialog = false
            },
            onDismiss = { showHwAccessDialog = false }
        )
    }

    val motion = MaterialTheme.motionScheme
    GroupHeader(context.getString(R.string.cat_networking))
    SettingsGroup {
        NavRow(
            icon = Icons.Outlined.Public,
            title = context.getString(R.string.network_mode),
            value = listOfNotNull(context.getString(netModeLabel(state.netMode)), networkSummary(state)).joinToString("\n"),
            error = when (state.netMode) {
                "gateway" -> errors.gateway.run { container ?: iface ?: net ?: bridge }
                "macvlan" -> errors.macvlan.parent
                "nat" -> errors.ipHolder?.let { context.getString(R.string.error_ip_collision, it.name) }
                else -> null
            },
            onClick = { onOpenPage(ConfigPage.Network) }
        )
        // NAT without IPv6 NAT is IPv4 only anyway, so the switch is held on.
        val ipv6Forced = state.netMode == "nat" && !ok("ipv6_nat")
        SwitchItem(
            icon = Icons.Outlined.NetworkCheck,
            title = context.getString(R.string.disable_ipv6),
            // Only host mode shares the host's network stack, so only there can
            // turning IPv6 off break a VPN app running on the host.
            summary = when {
                ipv6Forced -> context.getString(R.string.disable_ipv6_forced)
                state.netMode == "host" -> context.getString(R.string.disable_ipv6_description)
                else -> context.getString(R.string.disable_ipv6_description_isolated)
            },
            checked = state.disableIPv6,
            enabled = !ipv6Forced,
            onCheckedChange = { on -> set { it.copy(disableIPv6 = on) } }
        )
        GroupField {
            MonoField(
                value = state.dnsServers,
                // A pasted line break or tab becomes a space: dropped, it would glue two addresses together
                onValueChange = { v -> edit { it.copy(dnsServers = v.map { c -> if (c.isWhitespace()) ' ' else c }.joinToString("")) } },
                label = context.getString(R.string.dns_servers_label),
                placeholder = context.getString(R.string.dns_servers_placeholder),
                supporting = context.getString(R.string.dns_servers_allowed),
                isError = !ValidationUtils.isValidDnsServers(state.dnsServers),
                leadingIcon = Icons.Outlined.Dns,
                keyboardType = KeyboardType.Uri
            )
        }
    }

    GroupHeader(context.getString(R.string.cat_integration))
    SettingsGroup {
        SwitchItem(
            icon = DsIcons.Logo,
            title = context.getString(R.string.android_storage),
            summary = if (state.unprivileged) context.getString(R.string.not_available_unprivileged)
                else context.getString(R.string.android_storage_description),
            checked = state.enableAndroidStorage,
            enabled = !state.unprivileged,
            onCheckedChange = { on -> set { it.copy(enableAndroidStorage = on) } }
        )
        SwitchItem(
            icon = Icons.Outlined.Devices,
            title = context.getString(R.string.hardware_access),
            summary = when {
                state.unprivileged -> context.getString(R.string.not_available_unprivileged)
                ok("devtmpfs") -> context.getString(R.string.hardware_access_description)
                else -> context.getString(R.string.hardware_access_not_supported)
            },
            checked = state.enableHwAccess,
            enabled = ok("devtmpfs") && !state.unprivileged,
            onCheckedChange = { on ->
                if (on) { clearFocus(); showHwAccessDialog = true } else set { it.copy(enableHwAccess = false) }
            }
        )
        SwitchItem(
            icon = Icons.Outlined.DeveloperBoard,
            title = context.getString(R.string.gpu_access),
            // Hardware access already passes the GPU through.
            summary = context.getString(if (state.enableHwAccess) R.string.gpu_access_comes_with_hardware else R.string.gpu_access_description),
            checked = state.enableHwAccess || state.enableGpuMode,
            enabled = !state.enableHwAccess,
            onCheckedChange = { on -> set { it.copy(enableGpuMode = on) } }
        )
        SwitchItem(
            icon = Icons.Outlined.DesktopWindows,
            title = context.getString(R.string.enable_anland),
            summary = when {
                !anlandOs -> context.getString(R.string.anland_needs_android_11)
                !anland -> context.getString(R.string.anland_not_installed)
                !gpu -> context.getString(R.string.anland_needs_gpu)
                else -> context.getString(R.string.enable_anland_description)
            },
            checked = state.enableAnland,
            enabled = anland && gpu,
            // A container has one display path, so each of the two switches turns the other off.
            onCheckedChange = { on -> set { it.copy(enableAnland = on, enableZygone = it.enableZygone && !on) } }
        )
        SwitchItem(
            icon = DsIcons.Zygone,
            title = context.getString(R.string.enable_zygone),
            summary = when {
                !zygoneOs -> context.getString(R.string.zygone_needs_android_10)
                !zygoneModule -> context.getString(R.string.zygone_not_installed)
                !zygoneDaemon -> context.getString(R.string.zygone_daemon_down)
                else -> context.getString(R.string.enable_zygone_description)
            },
            checked = state.enableZygone,
            // One that is on can always be turned off. A stopped daemon is not this
            // config's to correct, so coerce() leaves it on. Other containers are not asked:
            // any number can have the switch, and Zygone shows the first desktop that connects.
            enabled = state.enableZygone || (zygoneOs && zygoneModule && zygoneDaemon),
            onCheckedChange = { on -> set { it.copy(enableZygone = on, enableAnland = it.enableAnland && !on) } }
        )
        // The greyed switch above needs somewhere to send the user
        if (zygoneOs && !zygoneModule) {
            NavRow(
                icon = Icons.Outlined.School,
                external = true,
                title = context.getString(R.string.zygone_install_guide),
                onClick = { context.openUrl(Constants.ZYGONE_INSTALL_DOC_URL) }
            )
        }
    }

    GroupHeader(context.getString(R.string.cat_resource_limits))
    SettingsGroup {
        val totalMemMb = remember { ResourceLimits.totalMemoryMb(context) }
        val cpuCores = remember { ResourceLimits.cpuCores() }
        val mb = 1024L * 1024L
        val memStep = ResourceLimits.MEMORY_STEP_MB

        val memMb = (state.memoryLimit / mb).toInt()
        val shownMemMb = rememberWhileOn(memMb, memMb > 0)
        SwitchBlock(
            open = memMb > 0,
            switch = {
                SwitchItem(
                    icon = DsIcons.MemoryAlt,
                    title = context.getString(R.string.limit_memory),
                    summary = when {
                        !ok("memory_limit") -> context.getString(R.string.limit_not_supported, context.getString(R.string.limit_memory_requirement))
                        memMb > 0 -> context.getString(R.string.limit_memory_on, ResourceLimits.formatMemory(context, totalMemMb))
                        else -> context.getString(R.string.limit_memory_off, ResourceLimits.formatMemory(context, totalMemMb))
                    },
                    checked = memMb > 0,
                    enabled = ok("memory_limit"),
                    onCheckedChange = { on ->
                        // Half the device is a sane place to start dragging from
                        val half = (totalMemMb / 2 / memStep * memStep).coerceAtLeast(memStep)
                        set { it.copy(memoryLimit = if (on) half * mb else 0) }
                    }
                )
            }
        ) {
            LimitSlider(
                value = shownMemMb.coerceIn(memStep, totalMemMb).toFloat(),
                valueRange = memStep.toFloat()..totalMemMb.toFloat(),
                minLabel = ResourceLimits.formatMemory(context, memStep),
                valueLabel = ResourceLimits.formatMemory(context, shownMemMb),
                maxLabel = ResourceLimits.formatMemory(context, totalMemMb),
                onValueChange = { v ->
                    val snapped = ((v / memStep).roundToInt() * memStep).coerceIn(memStep, totalMemMb)
                    edit { it.copy(memoryLimit = snapped * mb) }
                }
            )
            if (ok("memory_limit")) {
                SwitchItem(
                    icon = Icons.Outlined.SwapVert,
                    title = context.getString(R.string.limit_swap),
                    summary = when {
                        !ok("swap_limit") -> context.getString(R.string.limit_not_supported, context.getString(R.string.limit_swap_requirement))
                        state.allowSwap -> context.getString(R.string.limit_swap_on)
                        else -> context.getString(R.string.limit_swap_off)
                    },
                    // A kernel that cannot cap swap lets the container use it, so show that
                    checked = state.allowSwap || !ok("swap_limit"),
                    enabled = ok("swap_limit"),
                    onCheckedChange = { on -> set { it.copy(allowSwap = on) } }
                )
            }
        }

        // Its own flag, not pidsLimit > 0: emptying the field while retyping a
        // number must not flip the switch off and fold the field away mid-edit.
        var pidsOn by rememberSaveable { mutableStateOf(state.pidsLimit > 0) }
        LaunchedEffect(state.pidsLimit) { if (state.pidsLimit > 0) pidsOn = true }
        val shownPids = rememberWhileOn(if (state.pidsLimit > 0) state.pidsLimit.toString() else "", pidsOn)
        SwitchBlock(
            open = pidsOn,
            switch = {
                SwitchItem(
                    icon = Icons.Outlined.AccountTree,
                    title = context.getString(R.string.limit_pids),
                    summary = when {
                        !ok("pids_limit") -> context.getString(R.string.limit_not_supported, context.getString(R.string.limit_pids_requirement))
                        pidsOn -> context.getString(R.string.limit_pids_on)
                        else -> context.getString(R.string.limit_pids_off)
                    },
                    checked = pidsOn,
                    enabled = ok("pids_limit"),
                    onCheckedChange = { on ->
                        pidsOn = on
                        set { it.copy(pidsLimit = if (on) ResourceLimits.DEFAULT_PIDS else 0) }
                    }
                )
            }
        ) {
            GroupField(top = 4.dp) {
                val valid = ResourceLimits.isValidPidsLimit(state.pidsLimit)
                OutlinedTextField(
                    value = shownPids,
                    onValueChange = { text ->
                        val n = text.filter { it.isDigit() }.take(7).toLongOrNull() ?: 0
                        edit { it.copy(pidsLimit = n.coerceAtMost(ResourceLimits.MAX_PIDS)) }
                    },
                    label = { Text(context.getString(R.string.limit_pids_label)) },
                    supportingText = {
                        Text(
                            if (valid) context.getString(R.string.limit_pids_hint)
                            else context.getString(R.string.limit_pids_error, ResourceLimits.MIN_PIDS)
                        )
                    },
                    isError = !valid,
                    trailingIcon = errorIcon(!valid),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = FocusUtils.clearFocusKeyboardActions()
                )
            }
        }

        val cpuLimit = state.cpuQuota.toFloat() / ResourceLimits.CPU_PERIOD_US
        val shownCpu = rememberWhileOn(cpuLimit, cpuLimit > 0)
        SwitchBlock(
            open = cpuLimit > 0,
            switch = {
                SwitchItem(
                    icon = Icons.Outlined.Speed,
                    title = context.getString(R.string.limit_cpu),
                    summary = when {
                        !ok("cpu_limit") -> context.getString(R.string.limit_not_supported, context.getString(R.string.limit_cpu_requirement))
                        cpuLimit > 0 -> context.getString(R.string.limit_cpu_on, ResourceLimits.formatCores(context, cpuCores.toFloat()))
                        else -> context.getString(R.string.limit_cpu_off, ResourceLimits.formatCores(context, cpuCores.toFloat()))
                    },
                    checked = cpuLimit > 0,
                    enabled = ok("cpu_limit"),
                    onCheckedChange = { on ->
                        // Half the device, as for memory. Always a multiple of half a core.
                        val half = (cpuCores / 2f).coerceAtLeast(0.5f)
                        set { it.copy(cpuQuota = if (on) (half * ResourceLimits.CPU_PERIOD_US).toLong() else 0) }
                    }
                )
            }
        ) {
            LimitSlider(
                value = shownCpu.coerceIn(0.5f, cpuCores.toFloat()),
                valueRange = 0.5f..cpuCores.toFloat(),
                minLabel = ResourceLimits.formatCores(context, 0.5f),
                valueLabel = ResourceLimits.formatCores(context, shownCpu),
                maxLabel = ResourceLimits.formatCores(context, cpuCores.toFloat()),
                onValueChange = { v ->
                    // Half-core steps
                    val snapped = ((v * 2).roundToInt() / 2f).coerceIn(0.5f, cpuCores.toFloat())
                    edit { it.copy(cpuQuota = (snapped * ResourceLimits.CPU_PERIOD_US).toLong()) }
                }
            )
        }
        NavRow(
            icon = Icons.Outlined.PushPin,
            title = context.getString(R.string.limit_pin),
            value = if (ok("cpu_pinning")) ResourceLimits.pinLabel(context, state.cpusetCpus) else null,
            summary = when {
                !ok("cpu_pinning") -> context.getString(R.string.limit_not_supported, context.getString(R.string.limit_pin_requirement))
                state.cpusetCpus.isEmpty() -> context.getString(R.string.limit_pin_off)
                else -> null
            },
            enabled = ok("cpu_pinning"),
            onClick = { clearFocus(); onOpenPage(ConfigPage.Cores) }
        )
    }

    GroupHeader(context.getString(R.string.cat_security))
    SettingsGroup {
        if (showTypeRow) {
            NavRow(
                icon = Icons.Outlined.Shield,
                title = context.getString(R.string.ctype_title),
                value = context.getString(if (state.unprivileged) R.string.unprivileged_option else R.string.privileged_option),
                onClick = { onOpenPage(ConfigPage.Unprivileged) }
            )
        }
        SwitchItem(
            icon = Icons.Outlined.Security,
            title = context.getString(R.string.selinux_permissive),
            summary = context.getString(R.string.selinux_permissive_description),
            checked = state.selinuxPermissive,
            onCheckedChange = { on -> set { it.copy(selinuxPermissive = on) } }
        )
        SwitchItem(
            icon = Icons.Outlined.Groups,
            title = context.getString(R.string.allow_userns),
            summary = context.getString(
                when {
                    !usernsSupported -> R.string.allow_userns_description_not_supported
                    isSeccompDisabled -> R.string.allow_userns_held
                    else -> R.string.allow_userns_description
                }
            ),
            checked = state.allowSandboxing,
            enabled = !isSeccompDisabled && usernsSupported,
            onCheckedChange = { on -> set { it.copy(allowSandboxing = on) } }
        )
        SwitchItem(
            icon = Icons.Outlined.AutoDelete,
            title = context.getString(R.string.volatile_mode),
            summary = if (ok("overlayfs")) context.getString(R.string.volatile_mode_description)
                else context.getString(R.string.volatile_mode_not_supported),
            checked = state.volatileMode,
            enabled = ok("overlayfs"),
            onCheckedChange = { on -> set { it.copy(volatileMode = on) } }
        )
        SwitchItem(
            icon = Icons.Outlined.Layers,
            title = context.getString(R.string.force_cgroupv1),
            summary = when {
                state.unprivileged -> context.getString(R.string.not_available_unprivileged)
                ok("cgroup2") -> context.getString(R.string.force_cgroupv1_description)
                else -> context.getString(R.string.force_cgroupv1_not_supported)
            },
            checked = state.forceCgroupv1,
            enabled = ok("cgroup2") && !state.unprivileged,
            onCheckedChange = { on -> set { it.copy(forceCgroupv1 = on) } }
        )
        // Not offered for an unprivileged container: its flags loosen what holds a normal
        // one, and there the user namespace is what holds it. coerce() clears a value
        // that came from the command line.
        if (!state.unprivileged) {
            NavRow(
                icon = Icons.Outlined.GppMaybe,
                title = context.getString(R.string.privileged_mode),
                value = state.privileged.ifEmpty { null },
                summary = if (state.privileged.isEmpty()) context.getString(R.string.not_configured) else null,
                mono = true,
                onClick = { onOpenPage(ConfigPage.Privileged) }
            )
        }
        SwitchItem(
            icon = Icons.Outlined.PowerSettingsNew,
            title = context.getString(R.string.run_at_boot),
            summary = context.getString(R.string.run_at_boot_description),
            checked = state.runAtBoot,
            onCheckedChange = { on -> set { it.copy(runAtBoot = on) } }
        )
    }

    GroupHeader(context.getString(R.string.cat_advanced))
    SettingsGroup {
        val envCount = ValidationUtils.countEnvVars(state.envFileContent)
        NavRow(
            icon = Icons.Outlined.Code,
            title = context.getString(R.string.environment_variables),
            value = if (envCount > 0) context.resources.getQuantityString(R.plurals.environment_variable_count, envCount, envCount) else null,
            summary = if (envCount > 0) null else context.getString(R.string.not_configured),
            onClick = { onOpenPage(ConfigPage.Env) }
        )
        NavRow(
            icon = Icons.Outlined.FolderOpen,
            title = context.getString(R.string.bind_mounts),
            value = if (state.bindMounts.isNotEmpty())
                context.resources.getQuantityString(R.plurals.bind_mount_count, state.bindMounts.size, state.bindMounts.size)
                else null,
            summary = if (state.bindMounts.isEmpty()) context.getString(R.string.not_configured) else null,
            onClick = { onOpenPage(ConfigPage.Mounts) }
        )
        // The field and the warning it unfolds stay over the keyboard together, for as long as somebody types
        val both = remember { BringIntoViewRequester() }
        var typing by remember { mutableStateOf(false) }
        var height by remember { mutableIntStateOf(0) }
        val keyboard = WindowInsets.ime
        val density = LocalDensity.current
        if (typing) LaunchedEffect(keyboard, density) {
            snapshotFlow { height to keyboard.getBottom(density) }.collect {
                // The page shrinks for the keyboard in the frame that follows
                withFrameNanos {}
                both.bringIntoView()
            }
        }
        Column(
            Modifier
                .bringIntoViewRequester(both)
                .onFocusChanged { typing = it.hasFocus }
                .onSizeChanged { height = it.height }
        ) {
            GroupField {
                val initError = !ValidationUtils.isValidCustomInit(state.customInit)
                MonoField(
                    value = state.customInit,
                    onValueChange = { v -> edit { it.copy(customInit = v.filter { c -> !c.isWhitespace() }) } },
                    label = context.getString(R.string.custom_init_label),
                    placeholder = context.getString(R.string.custom_init_placeholder),
                    supporting = context.getString(if (initError) R.string.custom_init_error_absolute else R.string.custom_init_hint),
                    isError = initError,
                    leadingIcon = Icons.Outlined.PlayCircle,
                    keyboardType = KeyboardType.Uri
                )
            }
            AnimatedVisibility(
                visible = state.customInit.isNotEmpty(),
                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
            ) {
                WarningBlock(
                    BlockMeaning.Danger,
                    title = context.getString(R.string.custom_init_warning_title),
                    text = context.getString(R.string.custom_init_warning_text),
                    icon = Icons.Outlined.WarningAmber,
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier.padding(top = GroupGap)
                )
            }
        }
    }
}

private fun seccompOff(privileged: String) =
    privilegedTags(privileged).let { "noseccomp" in it || "full" in it }

/** What the network row shows under the mode, e.g. "172.28.1.12, 2 upstreams, 1 port rule". */
@Composable
private fun networkSummary(state: ContainerConfigState): String? {
    val context = LocalContext.current
    val res = context.resources
    return when (state.netMode) {
        "nat" -> buildList {
            if (state.staticNatIp.isNotEmpty()) add(state.staticNatIp)
            if (state.upstreamInterfaces.isNotEmpty())
                add(res.getQuantityString(R.plurals.upstream_count, state.upstreamInterfaces.size, state.upstreamInterfaces.size))
            if (state.portForwards.isNotEmpty())
                add(res.getQuantityString(R.plurals.port_rule_count, state.portForwards.size, state.portForwards.size))
        }.joinToString(", ").ifEmpty { null }
        "gateway" -> state.gatewayContainer.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.network_summary_gateway, it) }
        "macvlan" -> state.macvlanParent.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.network_summary_macvlan, it) }
        else -> null
    }
}

/**
 * The value a limit's controls should show. Switching a limit off zeroes it at
 * once, while its body is still animating closed, and a slider drawing that
 * zero would jump to its minimum on the way out. So hold the last value it had
 * while it was on.
 */
@Composable
private fun <T> rememberWhileOn(value: T, on: Boolean): T {
    val last = remember { mutableListOf(value) }
    if (on) last[0] = value
    return last[0]
}

/** A switch and the controls it opens under itself, as one block of the group with no gap inside. */
@Composable
fun SwitchBlock(open: Boolean, switch: @Composable () -> Unit, controls: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    Column(Modifier.groupRow()) {
        switch()
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
        ) {
            Column { controls() }
        }
    }
}

/** The value over a [DsSlider] and its two ends under it, starting where the switch's title does. */
@Composable
private fun LimitSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    minLabel: String,
    valueLabel: String,
    maxLabel: String,
    onValueChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(start = rowInset() * 2 + 40.dp, end = rowInset(), bottom = 16.dp)) {
        Text(valueLabel, style = MaterialTheme.typography.titleMedium)
        DsSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            // Read out as "2.0 GB", not as a percentage
            modifier = Modifier.semantics { stateDescription = valueLabel }
        )
        Row(Modifier.fillMaxWidth()) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            Text(minLabel, style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.weight(1f))
            Text(maxLabel, style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
}
